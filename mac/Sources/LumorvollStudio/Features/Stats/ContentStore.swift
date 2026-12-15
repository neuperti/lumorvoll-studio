import SwiftUI
import Observation

enum ContentSort: String, CaseIterable, Hashable {
    case newest, views
    var label: String { self == .newest ? "Newest" : "Most views" }
}

/// A row of the content list: the item joined with its (non-hidden) posts.
struct ContentRow: Identifiable, Hashable {
    let item: ContentItem
    let platforms: [String]
    let views: Double
    let newest: String
    var id: Int { item.id }
}

func contentBuildRows(_ content: [ContentItem], _ posts: [APIPost]) -> [ContentRow] {
    var byContent: [Int: [APIPost]] = [:]
    for p in posts where !p.isHidden {
        if let c = p.contentId { byContent[c, default: []].append(p) }
    }
    return content.map { c in
        let ps = byContent[c.id] ?? []
        let agg = contentAggregate(ps)
        let newest = ps.compactMap { $0.publishedAt }.max() ?? (c.createdAt ?? "")
        return ContentRow(item: c, platforms: agg.platforms.map { $0.platform }, views: agg.views, newest: newest)
    }
}

func contentFilterSort(_ rows: [ContentRow], query: String, sort: ContentSort, singlePlatform: Bool, kind: String? = nil) -> [ContentRow] {
    let q = query.trimmingCharacters(in: .whitespaces)
    var out = rows
    if let kind { out = out.filter { ContentKind.of($0.item.kind) == kind } }
    if singlePlatform { out = out.filter { $0.platforms.count == 1 } }
    if !q.isEmpty { out = out.filter { $0.item.title.localizedCaseInsensitiveContains(q) } }
    switch sort {
    case .newest: return out.sorted { $0.newest > $1.newest }
    case .views: return out.sorted { $0.views > $1.views }
    }
}

struct ContentUndo: Equatable {
    enum Kind { case content, posts }
    let seq: Int
    let text: String
    let kind: Kind
    let ids: [Int]
}

@MainActor
@Observable
final class ContentStore {
    var content: [ContentItem] = []
    var posts: [APIPost] = []
    var rows: [ContentRow] = []
    var state: LoadState = .idle
    /// Transient error from an action (shown as banner).
    var message: String?

    var detail: ContentDetail?
    var detailLoading = false
    var detailError: String?

    var undo: ContentUndo?

    var hiddenContent: [ContentItem] = []
    var hiddenPosts: [APIPost] = []
    var hiddenLoading = false
    var hiddenError: String?

    private var undoSeq = 0
    private var stashContent: [Int: ContentItem] = [:]
    private var stashPosts: [Int: APIPost] = [:]

    private func rebuild() { rows = contentBuildRows(content, posts) }

    func item(_ id: Int) -> ContentItem? { content.first { $0.id == id } }

    // MARK: Loading

    func load(api: APIClient?) async {
        guard let api else { return }
        if content.isEmpty { state = .loading }
        do {
            async let c = api.content()
            async let p = api.posts()
            let (cc, pp) = try await (c, p)
            if Task.isCancelled { return }
            content = cc.items.filter { $0.deletedAt == nil && !$0.isHidden }
            posts = pp.items.filter { !$0.isHidden }
            rebuild()
            state = .loaded
        } catch {
            if Task.isCancelled { return }
            state = .failed(error.localizedDescription)
        }
    }

    func loadDetail(api: APIClient?, id: Int, range: String) async {
        guard let api else { return }
        detailLoading = true
        detailError = nil
        do {
            let d = try await api.contentDetail(id: id, range: range)
            if Task.isCancelled { return }
            detail = d
        } catch {
            if Task.isCancelled { return }
            detailError = error.localizedDescription
        }
        detailLoading = false
    }

    // MARK: Hide content (optimistic, with undo)

    func hideContent(_ ids: [Int], api: APIClient?) {
        guard let api, !ids.isEmpty else { return }
        let set = Set(ids)
        for c in content where set.contains(c.id) { stashContent[c.id] = c }
        for p in posts where set.contains(p.contentId ?? -1) { stashPosts[p.id] = p }
        content.removeAll { set.contains($0.id) }
        posts.removeAll { set.contains($0.contentId ?? -1) }
        rebuild()
        undoSeq += 1
        undo = ContentUndo(seq: undoSeq, text: ids.count == 1 ? "Hid 1 content item" : "Hid \(ids.count) content items", kind: .content, ids: ids)
        Task {
            do { _ = try await api.hideContent(ids: ids) }
            catch {
                restoreContent(ids)
                undo = nil
                message = error.localizedDescription
            }
        }
    }

    private func restoreContent(_ ids: [Int]) {
        for id in ids {
            if let c = stashContent.removeValue(forKey: id), !content.contains(where: { $0.id == id }) { content.append(c) }
        }
        let back = stashPosts.values.filter { ids.contains($0.contentId ?? -1) }
        for p in back {
            stashPosts.removeValue(forKey: p.id)
            if !posts.contains(where: { $0.id == p.id }) { posts.append(p) }
        }
        rebuild()
    }

    // MARK: Hide posts

    func hidePost(_ post: APIPost, api: APIClient?) {
        guard let api else { return }
        stashPosts[post.id] = post
        posts.removeAll { $0.id == post.id }
        if var d = detail, var ps = d.posts {
            ps.removeAll { $0.id == post.id }
            d.posts = ps
            detail = d
        }
        rebuild()
        undoSeq += 1
        undo = ContentUndo(seq: undoSeq, text: "Hid 1 post", kind: .posts, ids: [post.id])
        Task {
            do { _ = try await api.hidePosts(ids: [post.id]); await load(api: api) }
            catch {
                restorePosts([post.id])
                undo = nil
                message = error.localizedDescription
            }
        }
    }

    private func restorePosts(_ ids: [Int]) {
        for id in ids {
            guard let p = stashPosts.removeValue(forKey: id) else { continue }
            if !posts.contains(where: { $0.id == id }) { posts.append(p) }
            if var d = detail, d.id == p.contentId {
                var ps = d.posts ?? []
                if !ps.contains(where: { $0.id == id }) { ps.append(p) }
                d.posts = ps.sorted { ($0.publishedAt ?? "") > ($1.publishedAt ?? "") }
                detail = d
            }
        }
        rebuild()
    }

    func performUndo(api: APIClient?) {
        guard let e = undo, let api else { return }
        undo = nil
        switch e.kind {
        case .content:
            restoreContent(e.ids)
            Task {
                do { _ = try await api.hideContent(ids: e.ids, hidden: false); await load(api: api) }
                catch { message = error.localizedDescription }
            }
        case .posts:
            restorePosts(e.ids)
            Task {
                do { _ = try await api.hidePosts(ids: e.ids, hidden: false); await load(api: api) }
                catch { message = error.localizedDescription }
            }
        }
    }

    // MARK: Re-grouping and editing

    /// Moves a post to another content item, or splits it out (`contentId == nil`).
    func movePost(_ post: APIPost, to contentId: Int?, api: APIClient?, reloadDetail id: Int, range: String) async {
        guard let api else { return }
        do {
            _ = try await api.linkPost(id: post.id, to: contentId)
            await load(api: api)
            await loadDetail(api: api, id: id, range: range)
        } catch {
            message = error.localizedDescription
        }
    }

    /// Returns an error message, or nil on success.
    func saveItem(id: Int, title: String, kind: String, notes: String, api: APIClient?) async -> String? {
        guard let api else { return "No server key" }
        do {
            let updated = try await api.patchContent(id: id, title: title, kind: kind, notes: notes)
            if let i = content.firstIndex(where: { $0.id == id }) { content[i] = updated }
            if var d = detail, d.id == id {
                d.title = updated.title
                d.kind = updated.kind
                d.notes = updated.notes
                detail = d
            }
            rebuild()
            return nil
        } catch {
            return error.localizedDescription
        }
    }

    // MARK: Hidden items

    func loadHidden(api: APIClient?) async {
        guard let api else { return }
        hiddenLoading = true
        hiddenError = nil
        do {
            async let c = api.content(includeHidden: true)
            async let p = api.posts(includeHidden: true)
            let (cc, pp) = try await (c, p)
            hiddenContent = cc.items.filter { $0.isHidden && $0.deletedAt == nil }
            hiddenPosts = pp.items.filter { $0.isHidden }
        } catch {
            hiddenError = error.localizedDescription
        }
        hiddenLoading = false
    }

    /// Keys are "c:<id>" for content and "p:<id>" for posts.
    func unhide(keys: Set<String>, api: APIClient?) async {
        guard let api else { return }
        let cIds = keys.filter { $0.hasPrefix("c:") }.compactMap { Int($0.dropFirst(2)) }
        let pIds = keys.filter { $0.hasPrefix("p:") }.compactMap { Int($0.dropFirst(2)) }
        hiddenContent.removeAll { cIds.contains($0.id) }
        hiddenPosts.removeAll { pIds.contains($0.id) }
        do {
            if !cIds.isEmpty { _ = try await api.hideContent(ids: cIds, hidden: false) }
            if !pIds.isEmpty { _ = try await api.hidePosts(ids: pIds, hidden: false) }
            await load(api: api)
        } catch {
            hiddenError = error.localizedDescription
            await loadHidden(api: api)
        }
    }
}
