import SwiftUI

// "Possible matches" (port of Merge.kt): other content items that look like the same video, offered for merging.

/// Another content item that looks like the same video: `posts` are its posts (all would be linked to the open item),
/// `platforms` where it is.
struct ContentMergeCandidate: Identifiable, Hashable {
    let item: ContentItem
    let platforms: [String]
    let posts: [APIPost]
    var id: Int { item.id }
}

let contentMergeToleranceS = 1.0
let contentMergeWindowDays = 14.0

private func mergeSeconds(_ p: APIPost) -> Double? {
    guard let d = p.durationS, d > 0 else { return nil }
    return d
}

private func mergeMatches(_ a: APIPost, _ b: APIPost) -> Bool {
    guard let da = mergeSeconds(a), let db = mergeSeconds(b) else { return false }
    guard let ta = a.publishedDate, let tb = b.publishedDate else { return false }
    return abs(da - db) <= contentMergeToleranceS && abs(ta.timeIntervalSince(tb)) <= contentMergeWindowDays * 86_400
}

/// Content items (of `content`, posts from `allPosts`) that have a video post of the same length (+-1 s) published within
/// 14 days of one of the open item's video posts, and that are on at least one platform the open item is not on.
/// Durations of 0 or nil are ignored. Newest first.
func contentMergeCandidates(open: ContentDetail?, content: [ContentItem], allPosts: [APIPost]) -> [ContentMergeCandidate] {
    guard let open else { return [] }
    let openPosts = open.allPosts
    let mine = openPosts.filter { mergeSeconds($0) != nil }
    if mine.isEmpty { return [] }
    let myPlatforms = Set(openPosts.map { $0.platform })
    var byContent: [Int: [APIPost]] = [:]
    for p in allPosts where !p.isHidden {
        if let c = p.contentId { byContent[c, default: []].append(p) }
    }
    var found: [(ContentMergeCandidate, String)] = []
    for item in content where item.id != open.id {
        let ps = byContent[item.id] ?? []
        var platforms: [String] = []
        for p in ps where !platforms.contains(p.platform) { platforms.append(p.platform) }
        if !platforms.contains(where: { !myPlatforms.contains($0) }) { continue }
        let hit = ps.contains { b in mine.contains { a in mergeMatches(a, b) } }
        if !hit { continue }
        let newest = ps.compactMap { $0.publishedAt }.max() ?? (item.createdAt ?? "")
        found.append((ContentMergeCandidate(item: item, platforms: platforms, posts: ps), newest))
    }
    found.sort { $0.1 > $1.1 }
    return found.map { $0.0 }
}

/// Shows the matches under a content detail with a Merge button (links all of the other item's posts to this one).
struct ContentMatchesSection: View {
    let detail: ContentDetail
    let store: ContentStore
    var range: String = "7d"
    @Environment(AppModel.self) private var model
    @State private var pending: ContentMergeCandidate?
    @State private var merging = false
    @State private var error: String?

    private var matches: [ContentMergeCandidate] {
        contentMergeCandidates(open: detail, content: store.content, allPosts: store.posts)
    }

    var body: some View {
        let list = matches
        if !list.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 8) {
                    Image(systemName: "rectangle.on.rectangle").foregroundStyle(Brand.tealText)
                    Text("Possible matches").font(.title3.weight(.semibold))
                }
                Text("Same video length (±1 s), published within 14 days, on other platforms.")
                    .font(.callout).foregroundStyle(.secondary)
                if let error { Text(error).font(.callout).foregroundStyle(.red) }
                ForEach(list) { c in row(c) }
            }
            .confirmationDialog(dialogTitle, isPresented: Binding(get: { pending != nil }, set: { if !$0 { pending = nil } }),
                                titleVisibility: .visible, presenting: pending) { c in
                Button("Merge \(c.posts.count) post" + (c.posts.count == 1 ? "" : "s")) { merge(c) }
                Button("Cancel", role: .cancel) { pending = nil }
            } message: { c in
                Text("All posts of \"\(c.item.title)\" move to \"\(detail.title)\". The other item stays empty and can be hidden.")
            }
        }
    }

    private var dialogTitle: String { "Merge into this content?" }

    private func row(_ c: ContentMergeCandidate) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                Text(c.item.title).lineLimit(2)
                HStack(spacing: 8) {
                    PlatformRow(keys: c.platforms, size: 14)
                    Text(c.item.kindLabel).font(.caption).foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 8)
            Button {
                pending = c
            } label: {
                Label("Merge", systemImage: "arrow.triangle.merge")
            }
            .buttonStyle(.glass)
            .disabled(merging)
            .help("Link all posts of this item to \"\(detail.title)\"")
        }
        .dashRow()
    }

    private func merge(_ c: ContentMergeCandidate) {
        guard let api = model.api else { return }
        pending = nil
        merging = true
        error = nil
        let target = detail.id
        let range = self.range
        Task {
            do {
                for p in c.posts { _ = try await api.linkPost(id: p.id, to: target) }
            } catch {
                self.error = error.localizedDescription
            }
            await store.load(api: api)
            await store.loadDetail(api: api, id: target, range: range)
            merging = false
        }
    }
}
