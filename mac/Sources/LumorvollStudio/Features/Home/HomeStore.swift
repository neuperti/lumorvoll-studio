import SwiftUI
import Observation

// Data and selection logic of the Home screen (port of Home.kt / UpcomingPlan.kt).

struct HomeCommentSummary: Equatable {
    let total: Int
    let perPlatform: [(platform: String, count: Int)]

    static func == (a: HomeCommentSummary, b: HomeCommentSummary) -> Bool {
        a.total == b.total && a.perPlatform.map { $0.platform + String($0.count) } == b.perPlatform.map { $0.platform + String($0.count) }
    }
}

struct HomeTopItem: Identifiable {
    let contentId: Int
    let title: String
    let views: Double
    let platforms: [String]
    var id: Int { contentId }
}

/// Today's slots of stats.json, split at "now".
struct HomePlanItem: Identifiable {
    /// With its effective time (Pixelfed and Mastodon 18:05 → 17:40).
    let upcoming: DashUpcoming
    let at: Date?
    let past: Bool
    /// For a passed slot: whether the server has it.
    var check: PostCheckState = .unknown
    var id: Int { upcoming.uid }
}

enum HomeLogic {
    static let berlin = TimeZone(identifier: "Europe/Berlin") ?? .current

    static var calendar: Calendar {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = berlin
        return c
    }

    /// Planned time of a post: date and "HH:MM" are Europe/Berlin local time. Without a time the day counts until its end.
    static func instant(_ u: DashUpcoming) -> Date? {
        guard let day = ISODate.day(u.date) else { return nil }
        let cal = calendar
        if let t = u.time {
            let parts = t.trimmingCharacters(in: .whitespaces).split(separator: ":")
            if parts.count >= 2, let h = Int(parts[0]), let m = Int(parts[1].prefix(2)),
               let d = cal.date(bySettingHour: h, minute: m, second: 0, of: day) {
                return d
            }
        }
        return cal.date(byAdding: .day, value: 1, to: day)
    }

    /// Today's posts (Berlin date vs. `now`), in time order.
    static func todayPlan(_ items: [DashUpcoming], now: Date, posts: [APIPost]? = nil) -> [HomePlanItem] {
        let today = ISODate.dayString(now)
        let sorted = items.filter { $0.day == today }.map(PostCheck.effective).sorted { ($0.time ?? "") < ($1.time ?? "") }
        return sorted.map { u in
            let at = instant(u)
            let past = u.done || (at.map { $0 <= now } ?? false)
            let check = past ? PostCheck.check(u, now: now, posts: posts, plan: items) : .unknown
            return HomePlanItem(upcoming: u, at: at, past: past, check: check)
        }
    }

    /// "in 2 h 15 min", "in 45 min", "in 3 h", "in <1 min"; empty for a time that has passed.
    static func untilText(_ target: Date, now: Date) -> String {
        let secs = target.timeIntervalSince(now)
        if secs < 0 { return "" }
        let m = Int(secs / 60)
        let h = m / 60, min = m % 60
        if h == 0 && min == 0 { return "in <1 min" }
        if h == 0 { return "in \(min) min" }
        if min == 0 { return "in \(h) h" }
        return "in \(h) h \(min) min"
    }

    static func nextGig(_ gigs: [Gig], today: String) -> Gig? {
        gigs.filter { $0.gigsIsUpcoming(today) }
            .sorted { ($0.date, $0.startTime ?? "") < ($1.date, $1.startTime ?? "") }
            .first
    }

    static func deadlines(_ formats: [StudioFormat], today: String, days: Int = 14) -> [StudioFormat] {
        let done: Set<String> = ["applied", "accepted", "rejected"]
        let list = formats.filter { f in
            guard f.formatsIsOpen(today), !done.contains(f.status), let d = f.formatsDeadlineKey,
                  let n = FormatsText.daysUntil(d, today: today) else { return false }
            return n >= 0 && n <= days
        }
        return list.sorted { a, b in
            let da = a.formatsDeadlineKey ?? "", db = b.formatsDeadlineKey ?? ""
            return da != db ? da < db : a.name.lowercased() < b.name.lowercased()
        }
    }

    static func commentSummary(_ comments: [Comment], serverTotal: Int?) -> HomeCommentSummary? {
        let open = comments.filter { !$0.isAnswered && !$0.isHidden && !$0.isMine }
        let total = serverTotal ?? open.count
        if total <= 0 { return nil }
        let counts = Dictionary(grouping: open, by: { $0.platform }).map { (platform: $0.key, count: $0.value.count) }
        let sorted = counts.sorted { $0.count != $1.count ? $0.count > $1.count : Platform.before($0.platform, $1.platform) }
        return HomeCommentSummary(total: total, perPlatform: sorted)
    }

    /// Content whose newest post is at most `days` days old, by views.
    static func topContent(_ rows: [ContentRow], now: Date, days: Double = 7, n: Int = 3) -> [HomeTopItem] {
        let from = now.addingTimeInterval(-days * 86_400)
        let recent = rows.filter { r in
            guard let d = ISODate.parse(r.newest) else { return false }
            return d >= from && r.views > 0
        }
        return recent.sorted { $0.views > $1.views }.prefix(n).map {
            HomeTopItem(contentId: $0.item.id, title: $0.item.title, views: $0.views, platforms: $0.platforms)
        }
    }

    static func pinnedIdeas(_ ideas: [Idea]) -> [Idea] {
        ideas.filter { $0.boardState == "pinned" && $0.deletedAt == nil }
            .sorted { ($0.pinOrder ?? Int.max) < ($1.pinOrder ?? Int.max) }
    }

    static func greeting(_ now: Date) -> String {
        let h = calendar.component(.hour, from: now)
        switch h {
        case 5..<12: return "Good morning"
        case 12..<18: return "Good afternoon"
        case 18..<23: return "Good evening"
        default: return "Hello"
        }
    }

    static func longDate(_ now: Date) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US")
        f.timeZone = berlin
        f.dateFormat = "EEEE, d MMMM"
        return f.string(from: now)
    }
}

@MainActor
@Observable
final class HomeStore {
    var gigs: [Gig] = []
    var formats: [StudioFormat] = []
    var comments: [Comment] = []
    var content: [ContentItem] = []
    var posts: [APIPost] = []
    var ideas: [Idea] = []
    var loaded = false
    var loading = false

    /// Loads everything in parallel; every source degrades on its own (a failure keeps what was there).
    func load(api: APIClient?) async {
        guard let api else { loaded = true; return }
        loading = true
        async let g = try? api.gigs()
        async let f = try? api.formats()
        async let c = try? api.comments(unansweredOnly: true)
        async let ct = try? api.content()
        async let ps = try? api.posts()
        async let i = try? api.ideas()
        let (gr, fr, cr, ctr, pr, ir) = await (g, f, c, ct, ps, i)
        if Task.isCancelled { return }
        if let gr { gigs = gr.items.filter { $0.deletedAt == nil } }
        if let fr { formats = fr.items }
        if let cr { comments = cr.items }
        if let ctr { content = ctr.items.filter { $0.deletedAt == nil && !$0.isHidden } }
        if let pr { posts = pr.items.filter { !$0.isHidden } }
        if let ir { ideas = ir.items.filter { $0.deletedAt == nil } }
        loaded = true
        loading = false
    }

    var topRows: [ContentRow] { contentBuildRows(content, posts) }
}
