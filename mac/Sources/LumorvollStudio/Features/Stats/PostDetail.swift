import SwiftUI
import AppKit

// One post in detail (port of Android 2.25): header, the post's numbers, its chart with range chips and a metric
// picker, "Open on <Platform>" and "Show in Content". Opened from Stats > Posts, from a posted slot in Upcoming
// and from a post card in a content item's detail.

// MARK: - Matching stats.json items to server posts

enum PostMatch {
    /// A key that is the same for every spelling of a post's URL (port of Android postUrlKey).
    static func urlKey(_ raw: String?) -> String? {
        guard var s = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !s.isEmpty else { return nil }
        if !s.contains("://") { s = "https://" + s }
        guard let c = URLComponents(string: s), var host = c.host?.lowercased() else { return s.lowercased() }
        for p in ["www.", "m."] where host.hasPrefix(p) { host.removeFirst(p.count) }
        var path = c.path
        while path.hasSuffix("/") { path.removeLast() }
        let segs = path.split(separator: "/").map(String.init).filter { !$0.isEmpty }
        if host == "youtu.be", let id = segs.first { return "yt:" + id }
        if host.hasSuffix("youtube.com") {
            if segs.first == "watch", let v = c.queryItems?.first(where: { $0.name == "v" })?.value, !v.isEmpty { return "yt:" + v }
            if segs.count >= 2, ["shorts", "live", "embed", "v"].contains(segs[0]) { return "yt:" + segs[1] }
        }
        if host.hasSuffix("instagram.com"),
           let i = segs.firstIndex(where: { ["reel", "reels", "p", "tv"].contains($0) }), i + 1 < segs.count {
            return "ig:" + segs[i + 1]
        }
        return host + path
    }

    /// Lowercase, letters/digits/spaces only, single spaces.
    static func normTitle(_ s: String?) -> String {
        let kept = (s ?? "").lowercased().unicodeScalars.map { sc -> Character in
            CharacterSet.letters.contains(sc) || CharacterSet.decimalDigits.contains(sc) || CharacterSet.whitespacesAndNewlines.contains(sc)
                ? Character(sc) : " "
        }
        return String(kept).split(whereSeparator: { $0.isWhitespace }).joined(separator: " ")
    }

    static func titlesMatch(_ a: String?, _ b: String?) -> Bool {
        let x = normTitle(a), y = normTitle(b)
        guard !x.isEmpty, !y.isEmpty else { return false }
        return x == y || x.hasPrefix(y) || y.hasPrefix(x)
    }

    /// "2026-12-15" stays; an ISO instant becomes its Berlin day.
    static func berlinDay(_ s: String?) -> String? {
        guard let s, !s.isEmpty else { return nil }
        if s.count <= 10 { return s }
        return ISODate.parse(s).map(ISODate.dayString)
    }

    /// stats.json says "youtube shorts" where the server says "youtube".
    static func platform(_ s: String) -> String {
        String(s.lowercased().split(separator: " ").first ?? "")
    }

    /// The content item a post most likely belongs to, by title (port of Android findContentId): server posts
    /// with a content item and a matching title, the one published closest to `day`; else a content item with that title.
    static func findContentId(title: String?, day: String?, posts: [APIPost], content: [ContentItem]) -> Int? {
        guard normTitle(title).count >= 8 else { return nil }
        let target = berlinDay(day).flatMap { ISODate.day($0) }
        func distance(_ p: APIPost) -> Int {
            guard let target else { return 0 }
            guard let d = berlinDay(p.publishedAt).flatMap({ ISODate.day($0) }) else { return 9999 }
            return Int((abs(d.timeIntervalSince(target)) / 86400).rounded())
        }
        let candidates = posts.filter { $0.contentId != nil && !$0.isHidden && titlesMatch($0.title, title) }
        if let best = candidates.min(by: { distance($0) < distance($1) }) { return best.contentId }
        return content.first { $0.deletedAt == nil && titlesMatch($0.title, title) }?.id
    }

    static func find(in posts: [APIPost], platform: String, url: String?, title: String?, day: String?) -> APIPost? {
        if let k = urlKey(url), let hit = posts.first(where: { urlKey($0.url) == k }) { return hit }
        let pf = self.platform(platform)
        guard let d = berlinDay(day) else { return nil }
        let sameDay = posts.filter { $0.platform == pf && berlinDay($0.publishedAt) == d }
        if let hit = sameDay.first(where: { titlesMatch($0.title, title) }) { return hit }
        return sameDay.count == 1 ? sameDay[0] : nil
    }
}

/// All server posts, loaded once per refresh, to match stats.json items against.
@MainActor
@Observable
final class PostsIndex {
    static let shared = PostsIndex()
    private(set) var posts: [APIPost] = []
    private(set) var content: [ContentItem] = []
    private(set) var loadedTick: Int?
    /// When the posts were last loaded; nil = never.
    private(set) var lastLoad: Date?
    @ObservationIgnored private var loading: Task<Void, Never>?

    func ensure(api: APIClient?, tick: Int) async {
        guard loadedTick != tick else { return }
        await reload(api: api, tick: tick)
    }

    func reload(api: APIClient?, tick: Int) async {
        guard let api else { return }
        if let t = loading { await t.value; return }
        let t = Task { @MainActor in
            async let p = try? await api.posts(sort: "newest")
            async let c = try? await api.content()
            let (pp, cc) = await (p, c)
            if let pp {
                posts = pp.items
                loadedTick = tick
                lastLoad = Date()
            }
            if let cc { content = cc.items.filter { $0.deletedAt == nil } }
        }
        loading = t
        await t.value
        loading = nil
    }

    func match(_ p: DashPost) -> APIPost? {
        PostMatch.find(in: posts, platform: p.platform, url: p.nonBlankURL, title: p.title, day: p.published)
    }

    func contentID(title: String?, day: String?) -> Int? {
        PostMatch.findContentId(title: title, day: day, posts: posts, content: content)
    }

    func match(_ u: DashUpcoming) -> APIPost? {
        PostMatch.find(in: posts, platform: u.platform, url: nil, title: u.title, day: u.date)
    }
}

// MARK: - Detail view

enum PostDetailSource: Hashable {
    case server(Int)
    case dash(DashPost)
    case plan(DashUpcoming)
}

struct PostDetailView: View {
    let source: PostDetailSource
    /// Shown as a back/close button when set.
    var backTitle: String? = nil
    var onBack: (() -> Void)? = nil
    /// Off when the detail is already shown inside its content item.
    var showContentLink = true

    @Environment(AppModel.self) private var model
    @Environment(\.openURL) private var openURL
    private let index = PostsIndex.shared
    @State private var range = "7d"
    @State private var metric = "views"
    @State private var post: APIPost?
    @State private var error: String?
    @State private var loading = false

    private var serverID: Int? {
        switch source {
        case .server(let id): return id
        case .dash(let p): return index.match(p)?.id
        case .plan(let u): return index.match(u)?.id
        }
    }

    private struct LoadKey: Hashable { let source: PostDetailSource; let range: String; let tick: Int }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                if let onBack {
                    Button(action: onBack) {
                        Label(backTitle ?? "Back", systemImage: "chevron.left")
                    }
                    .buttonStyle(.glass)
                }
                header
                buttons
                tiles
                if let post, serverID != nil {
                    chartCard(post)
                } else if loading && error == nil {
                    SkeletonList(rows: 2)
                } else {
                    fallbackNote
                }
                if let error { ErrorBanner(message: error) { Task { await load() } } }
            }
            .padding(20)
            .frame(maxWidth: 920, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
        .task(id: LoadKey(source: source, range: range, tick: model.refreshTick)) { await load() }
    }

    private func load() async {
        loading = true
        defer { loading = false }
        if case .server = source {} else { await index.ensure(api: model.api, tick: model.refreshTick) }
        guard let id = serverID, let api = model.api else { post = nil; return }
        do {
            let p = try await api.post(id: id, range: range)
            if Task.isCancelled { return }
            post = p
            error = nil
            let keys = metricKeys(p)
            if !keys.contains(metric), let first = keys.first { metric = first }
        } catch {
            // A newer load (other range, refresh) replaced this one: not an error.
            if Task.isCancelled || (error as? URLError)?.code == .cancelled || error is CancellationError { return }
            if let e = error as? APIError, e.code == "offline", e.message.lowercased().contains("cancel") { return }
            self.error = error.localizedDescription
        }
    }

    // MARK: Header and buttons

    private var platform: String {
        if let post { return post.platform }
        switch source {
        case .dash(let p): return PostMatch.platform(p.platform)
        case .plan(let u): return PostMatch.platform(u.platform)
        case .server: return ""
        }
    }

    private var fullTitle: String {
        if let t = post?.title, !t.isEmpty { return t.trimmingCharacters(in: .whitespacesAndNewlines) }
        switch source {
        case .dash(let p): return p.title ?? "(untitled)"
        case .plan(let u): return u.title ?? "(untitled)"
        case .server: return post?.displayTitle ?? ""
        }
    }

    private var typeText: String? {
        if let t = post?.type { return ContentFmt.capitalized(t) }
        switch source {
        case .dash(let p): return DashStyle.pretty(p.type)
        case .plan(let u): return DashStyle.pretty(u.type)
        case .server: return nil
        }
    }

    private var publishedText: String? {
        if let p = post?.publishedAt { return "Published " + Fmt.dateTime(p) + "  ·  " + Fmt.relative(p) }
        switch source {
        case .dash(let p): return p.published.map { "Published " + Fmt.day($0) }
        case .plan(let u): return "Planned " + Fmt.day(u.date) + (u.time.map { ", " + $0 } ?? "")
        case .server: return nil
        }
    }

    /// "Show in Content" for a post without a server match: found by title.
    private var fallbackContentID: Int? {
        switch source {
        case .dash(let p): return index.contentID(title: p.title, day: p.published)
        case .plan(let u): return index.contentID(title: u.title, day: u.date)
        case .server: return nil
        }
    }

    private var url: String? {
        if let u = post?.url, !u.isEmpty { return u }
        if case .dash(let p) = source { return p.nonBlankURL }
        return nil
    }

    private var header: some View {
        HStack(alignment: .top, spacing: 14) {
            PlatformGlyph(key: platform, size: 34).padding(.top, 4)
            VStack(alignment: .leading, spacing: 6) {
                Text([Platform.name(platform), typeText].compactMap { $0 }.joined(separator: " · "))
                    .font(.callout.weight(.medium)).foregroundStyle(.secondary)
                Text(fullTitle)
                    .font(.system(size: 24, weight: .bold, design: .rounded))
                    .textSelection(.enabled)
                    .fixedSize(horizontal: false, vertical: true)
                if let publishedText {
                    Label(publishedText, systemImage: "calendar").font(.callout).foregroundStyle(.secondary)
                }
            }
        }
    }

    @ViewBuilder
    private var buttons: some View {
        let contentID = showContentLink ? (post?.contentId ?? fallbackContentID) : nil
        if url != nil || contentID != nil {
            HStack(spacing: 10) {
                if let url {
                    Button { openURLString(url, with: openURL) } label: {
                        Label("Open on \(Platform.name(platform))", systemImage: "arrow.up.right.square")
                    }
                    .buttonStyle(.glass)
                }
                if let contentID {
                    Button {
                        model.showContent(contentID)
                    } label: {
                        Label("Show in Content", systemImage: "square.grid.2x2")
                    }
                    .buttonStyle(.glass)
                }
            }
        }
    }

    // MARK: Numbers

    @ViewBuilder
    private var tiles: some View {
        let items = tileItems
        if !items.isEmpty {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 160), spacing: 12)], spacing: 12) {
                ForEach(items, id: \.label) { t in
                    StatTile(label: t.label, value: t.value, detail: t.detail, symbol: t.symbol, tint: t.tint)
                }
            }
        }
    }

    private struct Tile { let label: String; let value: String; var detail: String? = nil; let symbol: String; var tint: Color = Brand.teal }

    private var tileItems: [Tile] {
        var out: [Tile] = []
        if let l = post?.latest {
            if let v = l.views, Platform.countsViews(platform) { out.append(Tile(label: "Views", value: Fmt.compact(v), symbol: "eye")) }
            if let v = l.reach { out.append(Tile(label: "Reach", value: Fmt.compact(v), symbol: "person.3", tint: .teal)) }
            if let v = l.likes { out.append(Tile(label: "Likes", value: Fmt.compact(v), symbol: "heart", tint: Brand.pink)) }
            if let v = l.comments { out.append(Tile(label: "Comments", value: Fmt.compact(v), symbol: "bubble.left", tint: .orange)) }
            if let v = l.shares { out.append(Tile(label: "Shares", value: Fmt.compact(v), symbol: "square.and.arrow.up", tint: .blue)) }
            if let v = l.saves { out.append(Tile(label: "Saves", value: Fmt.compact(v), symbol: "bookmark", tint: .purple)) }
            if let v = l.reposts { out.append(Tile(label: "Reposts", value: Fmt.compact(v), symbol: "arrow.2.squarepath", tint: .green)) }
            if let m = l.watchMinutes {
                out.append(Tile(label: "Watch time", value: Fmt.watchTime(minutes: m), symbol: "clock", tint: .indigo))
            }
            if let s = l.avgViewDurationS ?? l.avgWatchMs.map({ $0 / 1000 }) {
                out.append(Tile(label: "Avg view", value: Fmt.duration(seconds: s), symbol: "timer", tint: .indigo))
            }
            if let p = l.avgViewPct {
                out.append(Tile(label: "Viewed", value: Fmt.percent(p), symbol: "chart.pie", tint: .indigo))
            } else if let e = post?.estViewPct {
                out.append(Tile(label: "Viewed", value: "≈ " + Fmt.percent(e), detail: "estimated", symbol: "chart.pie", tint: .indigo))
            }
            if let v = l.skipRate {
                out.append(Tile(label: "Skip rate", value: Fmt.percent(skipPercent(v)), symbol: "forward.end", tint: .gray))
            }
            if l.subsGained != nil || l.subsLost != nil {
                out.append(Tile(label: "Subs", value: "+\(Int(l.subsGained ?? 0))", detail: "−\(Int(l.subsLost ?? 0)) lost",
                                symbol: "person.badge.plus", tint: .green))
            }
            return out
        }
        if case .dash(let p) = source {
            if let v = p.views, Platform.countsViews(platform) { out.append(Tile(label: "Views", value: Fmt.compact(v), symbol: "eye")) }
            if let v = p.likes { out.append(Tile(label: "Likes", value: Fmt.compact(v), symbol: "heart", tint: Brand.pink)) }
            if let v = p.comments { out.append(Tile(label: "Comments", value: Fmt.compact(v), symbol: "bubble.left", tint: .orange)) }
            if let v = p.shares { out.append(Tile(label: "Shares", value: Fmt.compact(v), symbol: "square.and.arrow.up", tint: .blue)) }
            if let v = p.saves { out.append(Tile(label: "Saves", value: Fmt.compact(v), symbol: "bookmark", tint: .purple)) }
            if let r = p.reachText, !r.isEmpty { out.append(Tile(label: "Reach", value: r, symbol: "person.3", tint: .teal)) }
            if let a = p.avgWatch, !a.isEmpty { out.append(Tile(label: "Avg view", value: a, symbol: "timer", tint: .indigo)) }
            if let v = p.follows { out.append(Tile(label: "Follows", value: Fmt.compact(v), symbol: "person.badge.plus", tint: .green)) }
        }
        return out
    }

    @ViewBuilder
    private var fallbackNote: some View {
        switch source {
        case .dash:
            Label("Not found on the server: numbers from the weekly stats file, no chart.", systemImage: "info.circle")
                .font(.callout).foregroundStyle(.secondary)
        case .plan(let u):
            Card {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Planned post").font(.headline)
                    Text([Fmt.day(u.date), u.time, DashStyle.pretty(u.type), Platform.name(PostMatch.platform(u.platform))]
                        .compactMap { $0 }.joined(separator: " · "))
                        .foregroundStyle(.secondary)
                    Text("Not matched to a published post on the server yet, so there are no numbers.")
                        .font(.callout).foregroundStyle(.secondary)
                }
            }
        case .server:
            EmptyView()
        }
    }

    // MARK: Chart

    private static let metrics: [(key: String, label: String)] = [
        ("views", "Views"), ("likes", "Likes"), ("comments", "Comments"), ("shares", "Shares"),
        ("saves", "Saves"), ("reach", "Reach"), ("watchMinutes", "Watch minutes")
    ]

    private static func pick(_ key: String) -> (Metrics) -> Double? {
        switch key {
        case "views": return { $0.views }
        case "likes": return { $0.likes }
        case "comments": return { $0.comments }
        case "shares": return { $0.shares }
        case "saves": return { $0.saves }
        case "reach": return { $0.reach }
        default: return { $0.watchMinutes }
        }
    }

    private func metricKeys(_ p: APIPost) -> [String] {
        Self.metrics.map(\.key).filter { k in p.points.contains { Self.pick(k)($0) != nil } }
    }

    private func chartCard(_ p: APIPost) -> some View {
        let keys = metricKeys(p)
        let label = Self.metrics.first { $0.key == metric }?.label ?? metric
        let pts = contentPoints(p, Self.pick(metric))
        let line = ContentLine(key: p.platform, label: label, color: Platform.color(p.platform), metric: metric, points: pts)
        let win = contentWindow(pts, range: range, serverTime: p.serverTime)
        return Card {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 12) {
                    Text("Over time").font(.headline)
                    Spacer()
                    if keys.count > 1 {
                        Picker("Metric", selection: $metric) {
                            ForEach(keys, id: \.self) { k in
                                Text(Self.metrics.first { $0.key == k }?.label ?? k).tag(k)
                            }
                        }
                        .labelsHidden()
                        .fixedSize()
                    }
                }
                GlassChips(options: ContentFmt.ranges, selection: $range, label: { ContentFmt.rangeLabel($0) })
                if let win, !pts.isEmpty {
                    ContentTimeChart(lines: [line], from: win.0, to: win.1, height: 240, area: true)
                } else {
                    Text("No readings in this range.").foregroundStyle(.secondary)
                }
            }
        }
    }
}
