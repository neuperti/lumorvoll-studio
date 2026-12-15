import Foundation

// Models of the Studio API (see studio-backend/API.md). Decoded with `.convertFromSnakeCase`,
// so `published_at` maps to `publishedAt`. Almost everything is optional so a missing field never breaks a screen.

struct Page<T: Decodable>: Decodable {
    var items: [T]
    var nextCursor: String?
    var serverTime: String?
}

/// One reading of a post: the `latest` field and every `series` point.
struct Metrics: Codable, Hashable, Sendable {
    var ts: String?
    var views: Double?
    var reach: Double?
    var likes: Double?
    var comments: Double?
    var shares: Double?
    var saves: Double?
    var reposts: Double?
    var avgWatchMs: Double?
    var skipRate: Double?
    var watchMinutes: Double?
    var avgViewDurationS: Double?
    var avgViewPct: Double?
    var subsGained: Double?
    var subsLost: Double?

    var date: Date? { ISODate.parse(ts) }
}

struct HourGain: Codable, Hashable, Sendable {
    var hour: String?
    var gain: Double?
    var hours: Int?
    var perHour: Double?
}

struct Hourly: Codable, Hashable, Sendable {
    var metric: String?
    var gains: [HourGain]?
    var peak: HourGain?
}

struct APIPost: Codable, Hashable, Identifiable, Sendable {
    var id: Int
    var contentId: Int?
    var linkSource: String?
    var platform: String
    var platformPostId: String?
    var url: String?
    var title: String?
    var type: String?
    var publishedAt: String?
    var firstSeenAt: String?
    var lastPolledAt: String?
    var tier: String?
    var updatedAt: String?
    var latest: Metrics?
    var durationS: Double?
    var estViewPct: Double?
    var gain24h: Double?
    var range: String?
    var series: [Metrics]?
    var hourly: Hourly?
    var serverTime: String?
    var hidden: Bool?

    var isHidden: Bool { hidden ?? false }
    var points: [Metrics] { series ?? [] }
    var publishedDate: Date? { ISODate.parse(publishedAt) }
    var displayTitle: String {
        let t = (title ?? "").split(whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: .whitespaces) }.first { !$0.isEmpty }
        return t ?? "(untitled)"
    }
}

struct ContentItem: Codable, Hashable, Identifiable, Sendable {
    var id: Int
    var title: String
    var slug: String?
    var kind: String?
    var notes: String?
    var createdAt: String?
    var updatedAt: String?
    var postsCount: Int?
    var deletedAt: String?
    var hidden: Bool?
    /// Where the item is planned to go (server update 20, `planned_platforms`); empty = the kind's usual set.
    var plannedPlatforms: [String]?

    var isHidden: Bool { hidden ?? false }
    var kindLabel: String { ContentKind.label(kind) }
    var planned: [String] { plannedPlatforms ?? [] }
}

/// What a content item is and where it should end up (upload plan, Dec 2026; same as the Android app's ContentKind):
/// shorts = YouTube + Instagram + mirrors Dailymotion, Pixelfed, Loops (+ Mastodon boost); long videos = YouTube + PeerTube +
/// Dailymotion (+ Mastodon); carousels = Instagram + Pixelfed (+ Mastodon); posts have no fixed set. "text" counts as post.
enum ContentKind {
    static let all = ["short", "long", "carousel", "post", "other"]

    static func of(_ k: String?) -> String {
        switch k {
        case "short", "long", "carousel": return k!
        case "post", "text": return "post"
        default: return "other"
        }
    }
    static func label(_ k: String?) -> String {
        switch of(k) {
        case "short": return "Short"
        case "long": return "Long"
        case "carousel": return "Carousel"
        case "post": return "Post"
        default: return "Other"
        }
    }
    static func symbol(_ k: String?) -> String {
        switch of(k) {
        case "short": return "iphone"
        case "long": return "play.tv"
        case "carousel": return "square.stack"
        case "post": return "photo"
        default: return "info.circle"
        }
    }
    /// Platforms the kind is expected on, in display order.
    static func expected(_ k: String?) -> [String] {
        switch of(k) {
        case "short": return ["youtube", "instagram", "dailymotion", "pixelfed", "loops", "mastodon"]
        case "long": return ["youtube", "peertube", "dailymotion", "mastodon"]
        case "carousel": return ["instagram", "pixelfed", "mastodon"]
        default: return []
        }
    }
    /// Fixed order of the greyed-out (expected but missing) platform icons.
    static var missingOrder: [String] { Platform.order }

    /// Where the item should be: its planned platforms if it has any (plus the Mastodon boost when the kind usually
    /// gets one and Pixelfed or PeerTube is planned), else the kind's usual set.
    static func expected(_ k: String?, planned: [String]) -> [String] {
        guard !planned.isEmpty else { return expected(k) }
        var out = planned
        if expected(k).contains("mastodon"), !out.contains("mastodon"),
           out.contains("pixelfed") || out.contains("peertube") {
            out.append("mastodon")
        }
        return out
    }

    /// Where the item is, in the caller's order (views, most first), then where it should be but isn't yet
    /// (false), in `missingOrder` (unknown keys last).
    static func platformsWithMissing(_ k: String?, present: [String], planned: [String] = []) -> [(key: String, present: Bool)] {
        let rank = { (key: String) in missingOrder.firstIndex(of: key) ?? missingOrder.count }
        let missing = expected(k, planned: planned).filter { !present.contains($0) }
            .enumerated()
            .sorted { (rank($0.element), $0.offset) < (rank($1.element), $1.offset) }
            .map(\.element)
        return present.map { (key: $0, present: true) } + missing.map { (key: $0, present: false) }
    }
}

struct Totals: Codable, Hashable, Sendable {
    var byPlatform: [String: [String: Double]]?
    var all: [String: Double]?
}

struct ContentDetail: Codable, Hashable, Identifiable, Sendable {
    var id: Int
    var title: String
    var slug: String?
    var kind: String?
    var notes: String?
    var createdAt: String?
    var updatedAt: String?
    var range: String?
    var posts: [APIPost]?
    var totals: Totals?
    var serverTime: String?
    var hidden: Bool?

    var allPosts: [APIPost] { posts ?? [] }
}

struct HideResult: Codable, Sendable {
    var updated: Int?
    var notFound: [JSONValue]?
}

struct Comment: Codable, Hashable, Identifiable, Sendable {
    var id: Int
    var platform: String
    var platformCommentId: String?
    var postId: Int?
    var postTitle: String?
    var postUrl: String?
    var parentPlatformCommentId: String?
    var authorName: String?
    var authorHandle: String?
    var authorIsMe: Bool?
    var text: String
    var createdAt: String?
    var likeCount: Int?
    var answered: Bool?
    var hiddenInApp: Bool?
    var fetchedAt: String?
    var updatedAt: String?
    var canLike: Bool?
    var myLike: Bool?
    var likeSync: String?
    var likeError: String?

    var isMine: Bool { authorIsMe ?? false }
    var isAnswered: Bool { answered ?? false }
    var isHidden: Bool { hiddenInApp ?? false }
    var liked: Bool { myLike ?? false }
    var isTopLevel: Bool { parentPlatformCommentId == nil }
    var createdDate: Date? { ISODate.parse(createdAt) }

    private static func bare(_ s: String) -> String {
        var t = s.trimmingCharacters(in: .whitespaces)
        if t.hasPrefix("@") { t.removeFirst() }
        return t
    }
    /// "@handle", or nil without a handle.
    var handleText: String? {
        guard let h = authorHandle, !Self.bare(h).isEmpty else { return nil }
        return "@" + Self.bare(h)
    }
    /// Instagram's API gives only the username, so name and handle are the same: then the handle is shown once.
    private var nameIsHandle: Bool {
        guard let n = authorName, let h = authorHandle else { return false }
        return Self.bare(n).caseInsensitiveCompare(Self.bare(h)) == .orderedSame
    }
    /// The main author line: the name, or "@handle" when that is all there is.
    var authorTitle: String {
        if nameIsHandle, let h = handleText { return h }
        if let n = authorName?.trimmingCharacters(in: .whitespaces), !n.isEmpty { return n }
        return handleText ?? "Unknown"
    }
    /// The handle under or beside the name, only when it adds something.
    var authorSubtitle: String? {
        guard !nameIsHandle, let n = authorName, !n.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
        return handleText
    }
}

struct OutboxComment: Codable, Hashable, Sendable {
    var platform: String?
    var platformCommentId: String?
    var parentPlatformCommentId: String?
    var text: String?
    var authorHandle: String?
    var postPlatformId: String?
    var postUrl: String?
}

struct OutboxItem: Codable, Hashable, Identifiable, Sendable {
    var id: Int
    var commentId: Int?
    var text: String
    var status: String          // queued | sending | sent | failed | cancelled
    var route: String?          // server | worker
    var createdAt: String?
    var updatedAt: String?
    var attempts: Int?
    var lastError: String?
    var sentPlatformCommentId: String?
    var sentAt: String?
    var comment: OutboxComment?

    var inFlight: Bool { status == "queued" || status == "sending" }
}

struct Changes: Codable, Hashable, Sendable {
    var followers: Double?
    var following: Double?
    var postsCount: Double?
    var totalViews: Double?
}

struct OverviewPlatform: Codable, Hashable, Identifiable, Sendable {
    var platform: String
    var ts: String?
    var followers: Double?
    var following: Double?
    var postsCount: Double?
    var totalViews: Double?
    var change24h: Changes?
    var change7d: Changes?
    var extra: [String: JSONValue]?
    var extraTs: String?
    var id: String { platform }
}

struct LastCron: Codable, Hashable, Sendable {
    var startedAt: String?
    var finishedAt: String?
    var ok: Bool?
}

struct YoutubeConnection: Codable, Hashable, Sendable {
    var state: String?
    var message: String?
    var channelTitle: String?
    var expired: Bool { state == "expired" }
}

struct Overview: Codable, Hashable, Sendable {
    var platforms: [OverviewPlatform]?
    var unansweredComments: Int?
    var outboxPending: Int?
    var pendingLikes: Int?
    var lastCron: LastCron?
    var youtubeConnection: YoutubeConnection?
    var serverTime: String?
}

struct Idea: Codable, Hashable, Identifiable, Sendable {
    var id: Int
    var title: String
    var body: String?
    var status: String?
    var tags: [String]?
    var niche: String?
    var source: String?
    var sourceUrl: String?
    var score: Double?
    var extra: JSONValue?
    var createdAt: String?
    var updatedAt: String?
    var deletedAt: String?
    var updatedBy: String?
    // from the Video ideas tool (update 6)
    var slug: String?
    var titleEn: String?
    var icon: String?
    var suggested: Bool?
    var addedAt: String?
    var sat: Int?
    var board: String?          // pinned | backlogged | discarded | none
    var pinOrder: Int?
    var boardAt: String?
    var research: JSONValue?
    var researchAt: String?

    static let statuses = ["inbox", "researching", "planned", "done", "dropped"]
    var boardState: String { board ?? "none" }
}

struct BoardResult: Codable, Sendable {
    var changed: JSONValue?
    var board: JSONValue?
}

struct Gig: Codable, Hashable, Identifiable, Sendable {
    var id: Int
    var uid: String?
    var date: String            // YYYY-MM-DD
    var startTime: String?
    var endDate: String?
    var endTime: String?
    var title: String
    var venue: String?
    var city: String?
    var address: String?
    var hotel: String?
    var hotelAddress: String?
    var organizer: String?
    var type: String?
    var status: String?         // requested | confirmed | cancelled
    var `public`: Bool?
    var link: String?
    var contact: String?
    var notes: String?
    var source: String?
    var external: JSONValue?
    var createdAt: String?
    var updatedAt: String?
    var updatedBy: String?
    var deletedAt: String?

    static let statuses = ["requested", "confirmed", "cancelled"]
    static let types = ["slam", "talk", "workshop", "moderation", "panel", "show", "other"]
    var isPublic: Bool { `public` ?? false }
    var day: Date? { ISODate.day(date) }
    var lastDay: Date? {
        guard let d = day else { return ISODate.day(endDate) }
        guard let e = ISODate.day(endDate) else { return d }
        return max(d, e)
    }
}

struct StudioFormat: Codable, Hashable, Identifiable, Sendable {
    var id: Int
    var fid: String?
    var name: String
    var kategorie: String?
    var prestige: String?
    var zulaessig: String?
    var was: String?
    var bewerbung: String?
    var deadline: String?
    var deadlineEstimated: Bool?
    var deadlineText: String?
    var eventText: String?
    var url: String?
    var addedOn: String?
    var researchState: String?
    var missing: Bool?
    var myStatus: String?
    var myNotes: String?
    var myUpdatedAt: String?
    var updatedAt: String?

    static let myStatuses = ["new", "interesting", "applying", "applied", "accepted", "rejected", "dismissed"]
    var status: String { myStatus ?? "new" }
    var deadlineDay: Date? { ISODate.day(deadline) }
}

