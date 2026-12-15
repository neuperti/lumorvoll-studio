import SwiftUI

/// Whether a planned slot really went up (port of Android 2.31). A slot counts as posted only when a matching
/// post is on the server; until its deadline it is "checking", after that it is missing.
enum PostCheckState: Equatable {
    /// Found on the server.
    case confirmed
    /// Not found yet, still within the deadline. The label says why ("checking", "after 06:12").
    case pending(String)
    /// Not found after the deadline: something went wrong uploading.
    case missing
    /// Missing, but Luca dismissed the warning (e.g. it goes up later with a batch).
    case dismissed
    /// Can't tell: in the future, no server data, or a platform the server doesn't collect.
    case unknown
}

enum PostCheck {
    /// Platforms the server polls through the day.
    static let polled: Set<String> = ["youtube", "instagram", "mastodon", "pixelfed", "dailymotion", "peertube", "loops", "linkedin"]
    /// Platforms read once a day, so a post shows up the next morning. Empty since 2.36: Loops is polled by
    /// the server (update 26) and a Mac Mini task pushes each LinkedIn post 1–31 min after its slot.
    static let dailyPush: Set<String> = []

    static func platform(_ u: DashUpcoming) -> String { PostMatch.platform(u.platform) }

    /// "platform|yyyy-MM-dd|HH:mm" with the effective time: the key a dismissed warning is stored under.
    static func warningKey(_ u: DashUpcoming) -> String {
        let e = effective(u)
        return "\(platform(u))|\(e.day)|\((e.time ?? "").trimmingCharacters(in: .whitespaces))"
    }

    /// Pixelfed and Mastodon slots planned at 18:05 really go up at 17:40.
    static func effective(_ u: DashUpcoming) -> DashUpcoming {
        var c = u
        if ["pixelfed", "mastodon"].contains(platform(u)), u.time?.trimmingCharacters(in: .whitespaces) == "18:05" {
            c.time = "17:40"
        }
        return c
    }

    private static func titlesMatch(_ a: String?, _ b: String?) -> Bool {
        let x = PostMatch.normTitle(a), y = PostMatch.normTitle(b)
        guard x.count >= 8, y.count >= 8 else { return false }
        return x == y || x.hasPrefix(y) || y.hasPrefix(x)
    }

    /// Placeholder rows ("Platzhalter") are never checked.
    static func isPlaceholder(_ u: DashUpcoming) -> Bool {
        let s = ((u.title ?? "") + " " + (u.type ?? "")).lowercased()
        return s.contains("platzhalter") || s.contains("placeholder")
    }

    /// Berlin days from `day` + `from` to `day` + `to`.
    private static func dayWindow(_ day: String, _ from: Int, _ to: Int) -> Set<String> {
        guard let d = ISODate.day(day) else { return [day] }
        let cal = HomeLogic.calendar
        return Set((from...to).compactMap { cal.date(byAdding: .day, value: $0, to: d).map(ISODate.dayString) })
    }

    /// `u` and `plan` as in stats.json; times are made effective here (port of Android 2.32).
    static func check(_ u: DashUpcoming, now: Date, posts allPosts: [APIPost]?, plan: [DashUpcoming]) -> PostCheckState {
        guard let allPosts else { return .unknown }
        let e = effective(u)
        guard let slot = HomeLogic.instant(e), slot <= now else { return .unknown }
        let pf = platform(u)
        guard polled.contains(pf) || dailyPush.contains(pf) else { return .unknown }
        // 1. Placeholders are never checked.
        if isPlaceholder(u) { return .unknown }
        let posts = allPosts.filter { !$0.isHidden }
        // 2. A platform with no posts on the server at all can't be checked.
        let onPlatform = posts.filter { $0.platform == pf }
        if onPlatform.isEmpty { return .unknown }

        // 3. Same-day title match.  4. Enough posts that day for the slots planned up to this one.
        let sameDay = onPlatform.filter { PostMatch.berlinDay($0.publishedAt) == e.day }
        if sameDay.contains(where: { titlesMatch($0.title, u.title) }) { return .confirmed }
        let upToThis = plan.map(effective).filter { p in
            platform(p) == pf && p.day == e.day && (p.time ?? "") <= (e.time ?? "")
        }.count
        if upToThis >= 1 && upToThis <= sameDay.count { return .confirmed }

        // 5. Posted a day early or up to three days late under the same title.
        let window = dayWindow(e.day, -1, 3)
        let inWindow = posts.filter { PostMatch.berlinDay($0.publishedAt).map(window.contains) ?? false }
        if inWindow.contains(where: { $0.platform == pf && titlesMatch($0.title, u.title) }) { return .confirmed }

        // 6. Same content item: a post with this title on any platform in the window, and a post of this
        //    platform in the window linked to the same content (Mastodon boosts carry another title).
        let ids = Set(inWindow.filter { titlesMatch($0.title, u.title) }.compactMap(\.contentId))
        if !ids.isEmpty, inWindow.contains(where: { $0.platform == pf && $0.contentId.map(ids.contains) == true }) {
            return .confirmed
        }

        // 6b. Mastodon boosts the same day's Pixelfed / PeerTube post: find the post each of those plan rows
        //     stands for (title match, else that day's only post there) and look for a Mastodon post of the
        //     same content in the window. Not "any boost in the window": that would hide real missed boosts.
        if pf == "mastodon" {
            var sourceIds = Set<Int>()
            for p in plan.map(effective) where p.day == e.day {
                let sp = platform(p)
                guard sp == "pixelfed" || sp == "peertube" else { continue }
                let there = posts.filter { $0.platform == sp && PostMatch.berlinDay($0.publishedAt) == e.day }
                if let match = there.first(where: { titlesMatch($0.title, p.title) }) ?? (there.count == 1 ? there.first : nil) {
                    if let id = match.contentId { sourceIds.insert(id) }
                } else {
                    // Nothing to go by on its own platform: any same-day post on any platform with its title.
                    for q in posts where PostMatch.berlinDay(q.publishedAt) == e.day && titlesMatch(q.title, p.title) {
                        if let id = q.contentId { sourceIds.insert(id) }
                    }
                }
            }
            if !sourceIds.isEmpty,
               inWindow.contains(where: { $0.platform == "mastodon" && $0.contentId.map(sourceIds.contains) == true }) {
                return .confirmed
            }
        }

        // 7. Not found: wait until the deadline, then it's missing.

        let deadline: Date
        if dailyPush.contains(pf) {
            let cal = HomeLogic.calendar
            let next = cal.date(byAdding: .day, value: 1, to: cal.startOfDay(for: slot)) ?? slot
            deadline = cal.date(bySettingHour: 8, minute: 0, second: 0, of: next) ?? slot
        } else {
            deadline = slot.addingTimeInterval(3600)
        }
        if now < deadline { return .pending(dailyPush.contains(pf) ? "after 06:12" : "checking") }
        return DismissedWarnings.contains(warningKey(u)) ? .dismissed : .missing
    }
}

extension PostsIndex {
    /// Reloads the server posts at most every `maxAge` seconds (Upcoming and Home recheck every minute).
    func refreshIfStale(api: APIClient?, tick: Int, maxAge: TimeInterval = 120) async {
        if let at = lastLoad, Date().timeIntervalSince(at) < maxAge, loadedTick == tick { return }
        await reload(api: api, tick: tick)
    }
}

/// Warnings Luca dismissed in the "didn't go up" banner, stored in UserDefaults ("dismissedWarnings", string array).
/// `version` changes on every dismiss so screens that read it redraw.
@MainActor @Observable
final class DismissedWarningsStore {
    static let shared = DismissedWarningsStore()
    private(set) var version = 0

    func dismiss(_ key: String) {
        var keys = UserDefaults.standard.stringArray(forKey: DismissedWarnings.defaultsKey) ?? []
        guard !keys.contains(key) else { return }
        keys.append(key)
        UserDefaults.standard.set(keys, forKey: DismissedWarnings.defaultsKey)
        version += 1
    }
}

enum DismissedWarnings {
    static let defaultsKey = "dismissedWarnings"
    static func contains(_ key: String) -> Bool {
        (UserDefaults.standard.stringArray(forKey: defaultsKey) ?? []).contains(key)
    }
}
