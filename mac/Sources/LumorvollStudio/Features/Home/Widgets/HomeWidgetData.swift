import SwiftUI
import Observation

/// Everything the Home widgets show, gathered once per refresh from the existing stores (nothing new on the server).
struct HomeWidgetData {
    var now: Date
    var today: String
    var loaded: Bool
    var connected: Bool
    var plan: [HomePlanItem] = []
    var upcoming: [DashUpcoming] = []
    var commentTotal = 0
    var commentPerPlatform: [(platform: String, count: Int)] = []
    var latestComments: [Comment] = []
    var gigs: [Gig] = []
    var applyCandidates: [StudioFormat] = []
    var applyPick: ApplySuggester.Pick?
    var deadlines: [StudioFormat] = []
    var analyst: DashAnalyst?
    var top: [HomeTopItem] = []
    var pinned: [Idea] = []
    var ideaCounts: [IdeaStage: Int] = [:]
    var newIdeas = 0
    var dash: DashDashboard?
    var live: [OverviewPlatform] = []
    var newFormats: [StudioFormat] = []

    var missing: [HomePlanItem] { plan.filter { $0.check == .missing } }

    /// Planned posts still ahead (any day), soonest first.
    var nextPosts: [(item: DashUpcoming, at: Date)] {
        upcoming.compactMap { u in
            guard !u.done, let at = HomeLogic.instant(PostCheck.effective(u)), at > now else { return nil }
            return (PostCheck.effective(u), at)
        }
        .sorted { $0.at < $1.at }
    }

    func kpi(_ m: DashMetric) -> DashKpi? { dash.map { $0.kpi(m) } }

    /// "in 45 min", "in 3 h 10 min", "tomorrow 16:00", "Thu 16:00".
    func until(_ at: Date) -> String {
        let secs = at.timeIntervalSince(now)
        if secs < 12 * 3600 { return HomeLogic.untilText(at, now: now) }
        let cal = HomeLogic.calendar
        let f = DateFormatter(); f.timeZone = HomeLogic.berlin; f.dateFormat = "HH:mm"
        if let t = cal.date(byAdding: .day, value: 1, to: now), cal.isDate(at, inSameDayAs: t) { return "tomorrow " + f.string(from: at) }
        if cal.isDate(at, inSameDayAs: now) { return "today " + f.string(from: at) }
        f.dateFormat = "EEE HH:mm"
        return f.string(from: at)
    }

    /// Follows reported for the latest week (sum of followers_gained) and the change since the week before.
    var newFollowers: DashKpi? {
        guard let d = dash else { return nil }
        func sum(_ w: String?) -> Double? {
            let v = d.weekly.filter { $0.week == w }.compactMap(\.followersGained)
            return v.isEmpty ? nil : v.reduce(0, +)
        }
        let now = sum(d.latest), prev = sum(d.previousWeek)
        let change: Double? = (now != nil && prev != nil) ? now! - prev! : nil
        return DashKpi(label: "New followers", total: now, change: change)
    }

    /// Weekly totals across platforms, oldest first (last `weeks`).
    func weeklyTotals(_ m: DashMetric, weeks: Int = 12) -> [(week: String, value: Double)] {
        guard let d = dash else { return [] }
        return d.chartWeeks.suffix(weeks).compactMap { w in
            let v = d.weekly.filter { $0.week == w }.compactMap { m.value($0) }
            return v.isEmpty ? nil : (w, v.reduce(0, +))
        }
    }

    /// Watch hours per platform this week, largest first.
    var watchByPlatform: [(platform: String, hours: Double)] {
        guard let d = dash else { return [] }
        return d.weekly.filter { $0.week == d.latest }
            .compactMap { w in w.watchH.flatMap { $0 > 0 ? (w.platform, $0) : nil } }
            .sorted { $0.hours > $1.hours }
    }

    /// Posts published in the last 7 days, by views.
    var bestPosts: [DashPost] {
        guard let d = dash else { return [] }
        let from = now.addingTimeInterval(-7 * 86_400)
        return d.latestPosts.filter { p in
            guard (p.views ?? 0) > 0, let pub = ISODate.parse(p.published) ?? ISODate.day(p.published) else { return false }
            return pub >= from
        }
        .sorted { ($0.views ?? 0) > ($1.views ?? 0) }
    }
}

/// The Apply next pick, shared by the widget at every size (kept for the day by ApplySuggester).
@MainActor
@Observable
final class ApplyNextModel {
    static let shared = ApplyNextModel()
    var pick: ApplySuggester.Pick?
    var busy = false
    private var lastKey = ""

    func update(_ candidates: [StudioFormat], today: String) async {
        let key = today + candidates.map { String($0.id) }.joined(separator: ",")
        guard key != lastKey else { return }
        lastKey = key
        if candidates.isEmpty { pick = nil; return }
        if let c = ApplySuggester.cached(candidates, today: today) { pick = c; return }
        busy = true
        defer { busy = false }
        pick = await ApplySuggester.suggest(candidates, today: today)
    }

    func another(_ candidates: [StudioFormat], today: String) async {
        busy = true
        defer { busy = false }
        if let p = await ApplySuggester.suggest(candidates, today: today, another: true) {
            withAnimation(.smooth) { pick = p }
        }
    }
}
