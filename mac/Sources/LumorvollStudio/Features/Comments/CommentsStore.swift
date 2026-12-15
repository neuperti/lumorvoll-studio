import SwiftUI

/// Where "open to like" goes (port of CommentLinks.kt).
enum CommentsLinks {
    static func youtubeVideoId(_ url: String?) -> String? {
        guard let s = url?.trimmingCharacters(in: .whitespaces), let c = URLComponents(string: s),
              let host = c.host?.lowercased() else { return nil }
        guard host == "youtube.com" || host.hasSuffix(".youtube.com") else { return nil }
        var path = c.path
        while path.hasSuffix("/") { path.removeLast() }
        guard path == "/watch" else { return nil }
        for item in c.queryItems ?? [] where item.name == "v" {
            if let v = item.value, !v.isEmpty { return v }
        }
        return nil
    }

    static func openURL(_ c: Comment) -> String? {
        if c.platform == "youtube", let vid = youtubeVideoId(c.postUrl),
           let cid = c.platformCommentId, !cid.isEmpty {
            let enc = cid.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? cid
            return "https://www.youtube.com/watch?v=\(vid)&lc=\(enc)"
        }
        if let u = c.postUrl, !u.isEmpty { return u }
        return nil
    }
}

enum CommentsMark { case answered, hidden }

@MainActor
@Observable
final class CommentsStore {
    static let maxReplyLength = 2200

    var comments: [Comment] = []
    var outbox: [OutboxItem] = []
    var state: LoadState = .idle
    var unansweredOnly = true
    var platform: String? = nil          // nil = all
    var toast: String? = nil
    var drafts: [Int: String] = [:]
    var sending: Set<Int> = []
    var unsupportedPlatforms: Set<String> = ["linkedin"]
    var selection: Set<Int> = []
    /// A comment whose reply box should take the keyboard when it opens (set by the Home card).
    var focusReply: Int?

    private var api: APIClient?
    private var replyKeys: [String: String] = [:]
    private var toastTask: Task<Void, Never>?

    // MARK: Derived

    var platformsPresent: [String] {
        let present = Set(comments.map { $0.platform })
        let ordered = Platform.order.filter { present.contains($0) }
        let others = present.subtracting(Platform.order).sorted()
        return ordered + others
    }

    var visible: [Comment] {
        comments.filter { c in
            if c.isHidden { return false }
            if unansweredOnly && c.isAnswered { return false }
            if let p = platform, c.platform != p { return false }
            return true
        }
    }

    var hasInFlight: Bool { outbox.contains { $0.inFlight } }

    func outboxItems(for commentId: Int) -> [OutboxItem] {
        outbox.filter { $0.commentId == commentId && $0.status != "cancelled" }
            .sorted { ($0.createdAt ?? "") < ($1.createdAt ?? "") }
    }

    /// The outbox state worth a pill on the row: in flight first, then failed, else nil.
    func outboxPill(for commentId: Int) -> OutboxItem? {
        let items = outboxItems(for: commentId)
        return items.last(where: { $0.inFlight }) ?? items.last(where: { $0.status == "failed" })
    }

    func comment(id: Int) -> Comment? { comments.first { $0.id == id } }

    func canReply(_ c: Comment) -> Bool { !c.isMine && !unsupportedPlatforms.contains(c.platform) }

    // MARK: Loading

    func load(api: APIClient?) async {
        self.api = api
        guard let api else { return }
        if comments.isEmpty { state = .loading }
        do {
            async let c = api.comments(unansweredOnly: unansweredOnly)
            async let o = api.outbox()
            let (cs, os) = try await (c, o)
            comments = cs.items
            outbox = os
            state = .loaded
            selection = selection.filter { id in comments.contains { $0.id == id } }
        } catch {
            // Leaving the screen cancels the load: not an error, the next visit loads again.
            if error is CancellationError || (error as? URLError)?.code == .cancelled {
                if comments.isEmpty { state = .idle }
                return
            }
            state = .failed(error.localizedDescription)
        }
    }

    func reloadOutbox() async {
        guard let api else { return }
        if let o = try? await api.outbox() { outbox = o }
    }

    func showToast(_ message: String) {
        toastTask?.cancel()
        withAnimation(.smooth) { toast = message }
        toastTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(4))
            if Task.isCancelled { return }
            withAnimation(.smooth) { self?.toast = nil }
        }
    }

    // MARK: Actions

    /// The id to select after `ids` leave the visible list (the next remaining one, else the previous).
    private func nextSelection(removing ids: Set<Int>) -> Set<Int> {
        let list = visible
        guard let first = list.firstIndex(where: { ids.contains($0.id) }) else { return [] }
        let after = list[first...].first(where: { !ids.contains($0.id) })
        let before = list[..<first].last(where: { !ids.contains($0.id) })
        if let n = after ?? before { return [n.id] }
        return []
    }

    func mark(_ ids: Set<Int>, _ kind: CommentsMark, model: AppModel) async {
        guard let api, !ids.isEmpty else { return }
        let snapshot = comments
        let wasSelected = !selection.isDisjoint(with: ids)
        let next = wasSelected ? nextSelection(removing: ids) : selection
        withAnimation(.smooth) {
            for i in comments.indices where ids.contains(comments[i].id) {
                switch kind {
                case .answered: comments[i].answered = true
                case .hidden: comments[i].hiddenInApp = true
                }
            }
            if wasSelected { selection = next }
        }
        var failed: [Int] = []
        for id in ids {
            do {
                switch kind {
                case .answered: _ = try await api.markComment(id: id, answered: true)
                case .hidden: _ = try await api.markComment(id: id, hidden: true)
                }
            } catch {
                failed.append(id)
                showToast(error.localizedDescription)
            }
        }
        if !failed.isEmpty {
            withAnimation(.smooth) {
                for id in failed {
                    if let old = snapshot.first(where: { $0.id == id }), let i = comments.firstIndex(where: { $0.id == id }) {
                        comments[i] = old
                    }
                }
            }
        }
        await model.loadOverview()
    }

    func toggleLike(_ id: Int, model: AppModel) async {
        guard let api, let i = comments.firstIndex(where: { $0.id == id }) else { return }
        let old = comments[i]
        let target = !old.liked
        comments[i].myLike = target
        comments[i].likeCount = max(0, (old.likeCount ?? 0) + (target ? 1 : -1))
        do {
            let updated = try await api.likeComment(id: id, liked: target)
            if let j = comments.firstIndex(where: { $0.id == id }) { comments[j] = updated }
        } catch {
            if let j = comments.firstIndex(where: { $0.id == id }) { comments[j] = old }
            showToast(error.localizedDescription)
        }
    }

    func likeAll(_ ids: Set<Int>, model: AppModel) async {
        for id in ids {
            if let c = comment(id: id), c.canLike ?? false, !c.liked { await toggleLike(id, model: model) }
        }
    }

    func send(_ c: Comment, model: AppModel) async {
        guard let api else { return }
        let text = (drafts[c.id] ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, text.count <= Self.maxReplyLength, canReply(c), !sending.contains(c.id) else { return }
        sending.insert(c.id)
        defer { sending.remove(c.id) }
        let keyId = "\(c.id)|\(text)"
        let key = replyKeys[keyId] ?? UUID().uuidString
        replyKeys[keyId] = key
        do {
            let item = try await api.reply(to: c.id, text: text, idempotencyKey: key)
            replyKeys[keyId] = nil
            withAnimation(.smooth) {
                outbox.removeAll { $0.id == item.id }
                outbox.append(item)
                drafts[c.id] = ""
            }
            await model.loadOverview()
        } catch let e as APIError {
            if e.code == "reply_not_supported" { unsupportedPlatforms.insert(c.platform) }
            showToast(e.localizedDescription)
        } catch {
            showToast(error.localizedDescription)
        }
    }

    func retry(_ item: OutboxItem) async {
        guard let api else { return }
        let old = outbox
        replace(item.id) { $0.status = "queued"; $0.lastError = nil }
        do { replaceItem(try await api.retryOutbox(id: item.id)) }
        catch { outbox = old; showToast(error.localizedDescription) }
    }

    func cancel(_ item: OutboxItem) async {
        guard let api else { return }
        let old = outbox
        replace(item.id) { $0.status = "cancelled" }
        do { replaceItem(try await api.cancelOutbox(id: item.id)) }
        catch { outbox = old; showToast(error.localizedDescription) }
    }

    private func replace(_ id: Int, _ f: (inout OutboxItem) -> Void) {
        if let i = outbox.firstIndex(where: { $0.id == id }) { f(&outbox[i]) }
    }

    private func replaceItem(_ item: OutboxItem) {
        if let i = outbox.firstIndex(where: { $0.id == item.id }) { outbox[i] = item }
    }
}
