import SwiftUI
import WidgetKit
import StudioWidgetShared

/// Hands the Home data to the desktop widgets: a display-ready snapshot in the shared app-group folder,
/// then asks WidgetKit to reload (only when something changed). The extension never calls the server.
@MainActor
enum DesktopWidgetExport {
    static func export(_ d: HomeWidgetData) {
        guard d.loaded else { return }
        var s = StudioWidgetSnapshot(generated: d.now)
        s.week = d.dash?.latest.map(dashWeekLabel)
        s.todayPosts = d.plan.map { it in
            let st: String
            if !it.past { st = "upcoming" } else {
                switch it.check {
                case .missing: st = "missing"
                case .pending: st = "checking"
                case .dismissed: st = "dismissed"
                default: st = "done"
                }
            }
            return .init(time: it.upcoming.time ?? "", platform: it.upcoming.platform, title: it.upcoming.firstLine, state: st)
        }
        s.nextPosts = d.nextPosts.prefix(6).map { .init(at: $0.at, platform: $0.item.platform, title: $0.item.firstLine) }
        s.commentTotal = d.commentTotal
        s.commentPlatforms = d.commentPerPlatform.map { .init(platform: $0.platform, count: $0.count) }
        s.comments = d.latestComments.prefix(8).map {
            .init(id: $0.id, platform: $0.platform, author: $0.authorTitle, text: $0.text, post: $0.postTitle, at: ISODate.parse($0.createdAt))
        }
        s.gigs = d.gigs.prefix(4).map { g in
            let org = GigsOrganizer.of(g)
            var when = Fmt.day(g.date)
            if let t = g.startTime, !t.isEmpty { when += " · " + t }
            let place = [g.venue, g.city].compactMap { $0?.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.joined(separator: ", ")
            return .init(id: g.id, date: g.date, dayNumber: g.day.map { GigsDates.dayNumber($0) } ?? "?",
                         weekday: g.day.map { GigsDates.weekday($0) } ?? "", when: when, title: g.title,
                         place: place.isEmpty ? nil : place, hotel: (g.hotel ?? "").isEmpty ? nil : g.hotel,
                         color: org == .scienceStories ? 0xFFED00 : org == .scienceSlam ? 0x319D55 : 0xFA7CE8,
                         onColor: org == .scienceStories ? 0x111111 : 0xFFFFFF)
        }
        if let p = d.applyPick, let f = d.applyCandidates.first(where: { $0.id == p.id }) {
            s.apply = .init(id: f.id, name: f.name, host: FormatsText.siteHost(f.url),
                            deadlineDays: f.formatsDeadlineKey.flatMap { FormatsText.daysUntil($0, today: d.today) },
                            estimated: f.formatsEstimated, reason: p.reason, byModel: p.byModel)
        }
        if d.dash != nil {
            let views = d.kpi(.views), followers = d.kpi(.followers), inter = d.kpi(.interactions), nf = d.newFollowers
            s.kpis = [.init(label: "Views", symbol: "eye", value: views?.total, change: views?.change),
                      .init(label: "Followers", symbol: "person.2", value: followers?.total, change: followers?.change),
                      .init(label: "New followers", symbol: "person.badge.plus", value: nf?.total, change: nf?.change),
                      .init(label: "Interactions", symbol: "heart", value: inter?.total, change: inter?.change)]
            // Weeks before the first post count nothing; the chart starts at the first week with views.
            s.weekly = Array(d.weeklyTotals(.views).drop { $0.value == 0 }).map { .init(week: dashWeekLabel($0.week), value: $0.value) }
            let w = d.kpi(.watch)
            s.watch = .init(label: "Watch hours", symbol: "play.circle", value: w?.total, change: w?.change)
        }
        s.live = d.live.map { .init(platform: $0.platform, followers: $0.followers, change7d: $0.change7d?.followers) }
        s.top = d.top.map { .init(title: $0.title, views: $0.views, platforms: $0.platforms) }
        s.pinned = d.pinned.prefix(10).map { .init(emoji: $0.ideasEmoji, title: $0.title) }
        s.pinnedCount = d.pinned.count
        s.ideaCounts = [IdeaStage.inbox, .pinned, .backlog, .archive].map { d.ideaCounts[$0] ?? 0 }
        s.newIdeas = d.newIdeas
        s.deadlines = d.deadlines.prefix(6).compactMap { f in
            guard let k = f.formatsDeadlineKey, let n = FormatsText.daysUntil(k, today: d.today) else { return nil }
            return .init(name: f.name, days: n, estimated: f.formatsEstimated)
        }
        s.newFormats = d.newFormats.prefix(5).map(\.name)
        if StudioWidgetStore.write(s) { WidgetCenter.shared.reloadAllTimelines() }
    }
}
