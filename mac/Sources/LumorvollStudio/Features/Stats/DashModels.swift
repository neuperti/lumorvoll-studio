import Foundation

// Lenient model of the Nextcloud stats.json (port of the Android Model.kt / Stats.kt).
// Everything is optional; wrong types and unknown keys are ignored instead of failing the whole file.

private extension KeyedDecodingContainer {
    func dStr(_ k: Key) -> String? {
        if let s = try? decode(String.self, forKey: k) { return s }
        if let n = try? decode(Double.self, forKey: k) { return Fmt.compact(n) }
        return nil
    }
    func dNum(_ k: Key) -> Double? {
        if let n = try? decode(Double.self, forKey: k) { return n }
        if let s = try? decode(String.self, forKey: k) { return Double(s.trimmingCharacters(in: .whitespaces)) }
        return nil
    }
    func dBool(_ k: Key) -> Bool? {
        if let b = try? decode(Bool.self, forKey: k) { return b }
        if let n = try? decode(Double.self, forKey: k) { return n != 0 }
        if let s = try? decode(String.self, forKey: k) { return ["true", "yes", "1"].contains(s.lowercased()) }
        return nil
    }
    func dList<T: Decodable>(_ type: T.Type, _ k: Key) -> [T] {
        guard let items = try? decode([DashLossy<T>].self, forKey: k) else { return [] }
        return items.compactMap { $0.value }
    }
}

private struct DashLossy<T: Decodable>: Decodable {
    let value: T?
    init(from decoder: Decoder) throws { value = try? T(from: decoder) }
}

struct DashPlatform: Decodable, Hashable, Identifiable, Sendable {
    var key = ""
    var name: String?
    var role: String?
    var studio: String?
    var profile: String?
    var viewsMeans: String?
    var id: String { key }

    init(key: String) { self.key = key }

    private enum CodingKeys: String, CodingKey { case key, name, role, studio, profile, viewsMeans = "views_means" }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        key = c.dStr(.key) ?? ""
        name = c.dStr(.name); role = c.dStr(.role); studio = c.dStr(.studio); profile = c.dStr(.profile)
        viewsMeans = c.dStr(.viewsMeans)
    }
}

struct DashWeekly: Decodable, Hashable, Sendable {
    var week = ""
    var platform = ""
    var views: Double?
    var reach: Double?
    var watchH: Double?
    var followers: Double?
    var followersGained: Double?
    var interactions: Double?
    var posts: Double?
    var note: String?
    var partial: Bool?
    var asOf: String?

    private enum CodingKeys: String, CodingKey {
        case week, platform, views, reach, followers, interactions, posts, note, partial
        case watchH = "watch_h", followersGained = "followers_gained", asOf = "as_of"
    }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        week = c.dStr(.week) ?? ""; platform = c.dStr(.platform) ?? ""
        views = c.dNum(.views); reach = c.dNum(.reach); watchH = c.dNum(.watchH)
        followers = c.dNum(.followers); followersGained = c.dNum(.followersGained)
        interactions = c.dNum(.interactions); posts = c.dNum(.posts)
        note = c.dStr(.note); partial = c.dBool(.partial); asOf = c.dStr(.asOf)
    }
}

struct DashPost: Decodable, Hashable, Identifiable, Sendable {
    var readOn: String?
    var week: String?
    var platform = ""
    var title: String?
    var type: String?
    var published: String?
    var views: Double?
    /// A number or free text such as "3.6K impressions".
    var reachText: String?
    var avgWatch: String?
    var likes: Double?
    var comments: Double?
    var shares: Double?
    var saves: Double?
    var follows: Double?
    var url: String?

    var id: String { platform + "|" + (nonBlankURL ?? title ?? "") }
    var nonBlankURL: String? {
        guard let u = url?.trimmingCharacters(in: .whitespacesAndNewlines), !u.isEmpty else { return nil }
        return u
    }
    var firstLine: String {
        let lines = (title ?? "").split(whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: .whitespaces) }
        return lines.first(where: { !$0.isEmpty }) ?? "(untitled)"
    }

    private enum CodingKeys: String, CodingKey {
        case week, platform, title, type, published, views, reach, likes, comments, shares, saves, follows, url
        case readOn = "read_on", avgWatch = "avg_watch"
    }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        readOn = c.dStr(.readOn); week = c.dStr(.week); platform = c.dStr(.platform) ?? ""
        title = c.dStr(.title); type = c.dStr(.type); published = c.dStr(.published)
        views = c.dNum(.views); reachText = c.dStr(.reach); avgWatch = c.dStr(.avgWatch)
        likes = c.dNum(.likes); comments = c.dNum(.comments); shares = c.dNum(.shares)
        saves = c.dNum(.saves); follows = c.dNum(.follows); url = c.dStr(.url)
    }
}

struct DashUpcoming: Decodable, Hashable, Identifiable, Sendable {
    var date = ""
    var time: String?
    var platform = ""
    var title: String?
    var type: String?
    var done = false
    var uid = 0
    var id: Int { uid }

    var firstLine: String {
        let lines = (title ?? "").split(whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: .whitespaces) }
        return lines.first(where: { !$0.isEmpty }) ?? "(untitled)"
    }
    var day: String { String(date.prefix(10)) }

    private enum CodingKeys: String, CodingKey { case date, time, platform, title, type, done }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        date = c.dStr(.date) ?? ""; time = c.dStr(.time); platform = c.dStr(.platform) ?? ""
        title = c.dStr(.title); type = c.dStr(.type); done = c.dBool(.done) ?? false
    }
}

struct DashLink: Decodable, Hashable, Identifiable, Sendable {
    var label: String?
    var url: String?
    var uid = 0
    var id: Int { uid }

    private enum CodingKeys: String, CodingKey { case label, url }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        label = c.dStr(.label); url = c.dStr(.url)
    }
}

/// The weekly Analyst summary (optional in stats.json, newest first).
struct DashAnalyst: Decodable, Hashable, Identifiable, Sendable {
    var week = ""
    var title: String?
    var summary: String?
    var shows: [String] = []
    var lessons: [String] = []
    var decisions: [String] = []
    /// The week's whole Analyst file (server /v1/analyst/{week}, or ?markdown=1).
    var markdown: String?
    var id: String { week }

    private enum CodingKeys: String, CodingKey { case week, title, summary, shows, lessons, decisions, markdown }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        week = c.dStr(.week) ?? ""; title = c.dStr(.title); summary = c.dStr(.summary)
        shows = c.dList(String.self, .shows); lessons = c.dList(String.self, .lessons); decisions = c.dList(String.self, .decisions)
        markdown = c.dStr(.markdown)
    }
}

struct DashDashboard: Decodable, Sendable {
    var schema: Int?
    var generated: String?
    var today: String?
    var weeks: [String] = []
    var latestWeek: String?
    var platforms: [DashPlatform] = []
    var weekly: [DashWeekly] = []
    var posts: [DashPost] = []
    var upcoming: [DashUpcoming] = []
    var links: [DashLink] = []
    /// Optional weekly Analyst summaries, newest first.
    var analyst: [DashAnalyst] = []

    private enum CodingKeys: String, CodingKey {
        case schema, generated, today, weeks, platforms, weekly, posts, upcoming, links, analyst
        case latestWeek = "latest_week"
    }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        schema = (try? c.decode(Int.self, forKey: .schema)) ?? nil
        generated = c.dStr(.generated); today = c.dStr(.today); latestWeek = c.dStr(.latestWeek)
        weeks = c.dList(String.self, .weeks)
        platforms = c.dList(DashPlatform.self, .platforms)
        weekly = c.dList(DashWeekly.self, .weekly)
        posts = c.dList(DashPost.self, .posts)
        var up = c.dList(DashUpcoming.self, .upcoming)
        for i in up.indices { up[i].uid = i }
        upcoming = up
        analyst = c.dList(DashAnalyst.self, .analyst)
        var ln = c.dList(DashLink.self, .links)
        for i in ln.indices { ln[i].uid = i }
        links = ln
    }

    var isEmpty: Bool { weekly.isEmpty && posts.isEmpty && upcoming.isEmpty && platforms.isEmpty }

    /// Returns nil for blank, malformed or structurally wrong content.
    static func parse(_ data: Data) -> DashDashboard? {
        guard !data.isEmpty else { return nil }
        return try? JSONDecoder().decode(DashDashboard.self, from: data)
    }
}

// MARK: - Stats helpers (port of Stats.kt)

enum DashMetric: String, CaseIterable, Hashable, Identifiable {
    case views, followers, interactions, watch
    var id: String { rawValue }
    var label: String {
        switch self {
        case .views: return "Views"
        case .followers: return "Followers"
        case .interactions: return "Interactions"
        case .watch: return "Watch hours"
        }
    }
    func value(_ w: DashWeekly) -> Double? {
        switch self {
        case .views: return w.views
        case .followers: return w.followers
        case .interactions: return w.interactions
        case .watch: return w.watchH
        }
    }
}

struct DashKpi {
    let label: String
    let total: Double?
    let change: Double?
}

enum DashPostSort: String, CaseIterable, Hashable {
    case views = "Views", likes = "Likes", newest = "Newest"
}

extension DashDashboard {
    func platformName(_ key: String) -> String {
        if let n = platforms.first(where: { $0.key == key })?.name, !n.isEmpty { return n }
        return Platform.name(key)
    }

    /// In the default platform order (Platform.order).
    var platformKeys: [String] {
        let k = platforms.map { $0.key }
        if !k.isEmpty { return k.sorted(by: Platform.before) }
        var seen = Set<String>(); var out: [String] = []
        for w in weekly where !seen.contains(w.platform) { seen.insert(w.platform); out.append(w.platform) }
        return out.sorted(by: Platform.before)
    }

    var latest: String? {
        if let l = latestWeek, !l.isEmpty { return l }
        if let l = weeks.last { return l }
        return weekly.map { $0.week }.max()
    }

    var chartWeeks: [String] {
        if !weeks.isEmpty { return weeks }
        return Array(Set(weekly.map { $0.week })).sorted()
    }

    var previousWeek: String? {
        let w = chartWeeks
        guard let l = latest, let i = w.firstIndex(of: l), i > 0 else { return nil }
        return w[i - 1]
    }

    func row(_ week: String?, _ platform: String) -> DashWeekly? {
        weekly.first { $0.week == week && $0.platform == platform }
    }

    func kpi(_ metric: DashMetric) -> DashKpi {
        let cur = latest, prev = previousWeek
        let now = weekly.filter { $0.week == cur }.compactMap { metric.value($0) }
        let total: Double? = now.isEmpty ? nil : now.reduce(0, +)
        var change: Double?
        if prev != nil {
            var diffs: [Double] = []
            for k in platformKeys {
                if let a = row(cur, k).flatMap({ metric.value($0) }), let b = row(prev, k).flatMap({ metric.value($0) }) {
                    diffs.append(a - b)
                }
            }
            if !diffs.isEmpty { change = diffs.reduce(0, +) }
        }
        return DashKpi(label: metric.label, total: total, change: change)
    }

    /// Newest reading per (platform, url or title).
    var latestPosts: [DashPost] {
        var best: [String: DashPost] = [:]
        var order: [String] = []
        for p in posts {
            let k = p.id
            if let old = best[k] {
                if (p.readOn ?? "") >= (old.readOn ?? "") { best[k] = p }
            } else {
                best[k] = p; order.append(k)
            }
        }
        return order.compactMap { best[$0] }
    }

    func viewsLabel(_ key: String) -> String {
        switch platforms.first(where: { $0.key == key })?.viewsMeans {
        case "impressions": return "Impressions"
        case "no views": return "Views (n/a)"
        default: return "Views"
        }
    }
}

extension Array where Element == DashPost {
    func dashSorted(_ s: DashPostSort) -> [DashPost] {
        switch s {
        case .views: return sorted { ($0.views ?? -1) > ($1.views ?? -1) }
        case .likes: return sorted { ($0.likes ?? -1) > ($1.likes ?? -1) }
        case .newest: return sorted { ($0.published ?? "") > ($1.published ?? "") }
        }
    }
}

func dashWeekLabel(_ w: String) -> String {
    if let i = w.firstIndex(of: "-") { return String(w[w.index(after: i)...]) }
    return w
}
