import Foundation

/// What the desktop widgets show: written by the app after each refresh into the shared app-group folder,
/// read by the widget extension. Display-ready values only; no keys, nothing secret.
public struct StudioWidgetSnapshot: Codable, Sendable, Equatable {
    public struct Slot: Codable, Sendable, Equatable {
        public var time: String
        public var platform: String
        public var title: String
        /// "done", "missing", "checking", "dismissed" or "upcoming".
        public var state: String
        public init(time: String, platform: String, title: String, state: String) {
            self.time = time; self.platform = platform; self.title = title; self.state = state
        }
    }
    public struct NextPost: Codable, Sendable, Equatable {
        public var at: Date
        public var platform: String
        public var title: String
        public init(at: Date, platform: String, title: String) { self.at = at; self.platform = platform; self.title = title }
    }
    public struct Count: Codable, Sendable, Equatable {
        public var platform: String
        public var count: Int
        public init(platform: String, count: Int) { self.platform = platform; self.count = count }
    }
    public struct CommentLine: Codable, Sendable, Equatable {
        public var id: Int
        public var platform: String
        public var author: String
        public var text: String
        public var post: String?
        public var at: Date?
        public init(id: Int, platform: String, author: String, text: String, post: String?, at: Date?) {
            self.id = id; self.platform = platform; self.author = author; self.text = text; self.post = post; self.at = at
        }
    }
    public struct GigLine: Codable, Sendable, Equatable {
        public var id: Int
        public var date: String
        public var dayNumber: String
        public var weekday: String
        public var when: String
        public var title: String
        public var place: String?
        public var hotel: String?
        public var color: UInt32
        public var onColor: UInt32
        public init(id: Int, date: String, dayNumber: String, weekday: String, when: String, title: String,
                    place: String?, hotel: String?, color: UInt32, onColor: UInt32) {
            self.id = id; self.date = date; self.dayNumber = dayNumber; self.weekday = weekday; self.when = when
            self.title = title; self.place = place; self.hotel = hotel; self.color = color; self.onColor = onColor
        }
    }
    public struct Apply: Codable, Sendable, Equatable {
        public var id: Int
        public var name: String
        public var host: String?
        public var deadlineDays: Int?
        public var estimated: Bool
        public var reason: String
        public var byModel: Bool
        public init(id: Int, name: String, host: String?, deadlineDays: Int?, estimated: Bool, reason: String, byModel: Bool) {
            self.id = id; self.name = name; self.host = host; self.deadlineDays = deadlineDays
            self.estimated = estimated; self.reason = reason; self.byModel = byModel
        }
    }
    public struct Kpi: Codable, Sendable, Equatable {
        public var label: String
        public var symbol: String
        public var value: Double?
        public var change: Double?
        public init(label: String, symbol: String, value: Double?, change: Double?) {
            self.label = label; self.symbol = symbol; self.value = value; self.change = change
        }
    }
    public struct Point: Codable, Sendable, Equatable {
        public var week: String
        public var value: Double
        public init(week: String, value: Double) { self.week = week; self.value = value }
    }
    public struct Follower: Codable, Sendable, Equatable {
        public var platform: String
        public var followers: Double?
        public var change7d: Double?
        public init(platform: String, followers: Double?, change7d: Double?) {
            self.platform = platform; self.followers = followers; self.change7d = change7d
        }
    }
    public struct Top: Codable, Sendable, Equatable {
        public var title: String
        public var views: Double
        public var platforms: [String]
        public init(title: String, views: Double, platforms: [String]) { self.title = title; self.views = views; self.platforms = platforms }
    }
    public struct IdeaLine: Codable, Sendable, Equatable {
        public var emoji: String
        public var title: String
        public init(emoji: String, title: String) { self.emoji = emoji; self.title = title }
    }
    public struct Deadline: Codable, Sendable, Equatable {
        public var name: String
        public var days: Int
        public var estimated: Bool
        public init(name: String, days: Int, estimated: Bool) { self.name = name; self.days = days; self.estimated = estimated }
    }

    public var generated: Date
    public var week: String?
    public var todayPosts: [Slot] = []
    public var nextPosts: [NextPost] = []
    public var commentTotal = 0
    public var commentPlatforms: [Count] = []
    public var comments: [CommentLine] = []
    public var gigs: [GigLine] = []
    public var apply: Apply?
    public var kpis: [Kpi] = []
    public var weekly: [Point] = []
    public var live: [Follower] = []
    public var top: [Top] = []
    public var pinned: [IdeaLine] = []
    public var pinnedCount = 0
    /// Inbox, pinned, backlog, archive.
    public var ideaCounts: [Int] = [0, 0, 0, 0]
    public var newIdeas = 0
    public var deadlines: [Deadline] = []
    public var newFormats: [String] = []
    public var watch: Kpi?

    public init(generated: Date) { self.generated = generated }

    /// Made-up values for the widget gallery preview (no real data leaves the Mac this way).
    public static var preview: StudioWidgetSnapshot {
        var s = StudioWidgetSnapshot(generated: .now)
        s.week = "W51"
        s.todayPosts = [Slot(time: "10:30", platform: "linkedin", title: "Why hashtags exist", state: "done"),
                        Slot(time: "17:40", platform: "youtube", title: "Why hashtags exist", state: "done"),
                        Slot(time: "18:05", platform: "instagram", title: "Why hashtags exist", state: "upcoming")]
        s.nextPosts = [NextPost(at: .now.addingTimeInterval(5400), platform: "instagram", title: "Why hashtags exist")]
        s.commentTotal = 12
        s.commentPlatforms = [Count(platform: "instagram", count: 9), Count(platform: "youtube", count: 3)]
        s.comments = [CommentLine(id: 1, platform: "instagram", author: "@someone", text: "Great explanation, thanks!", post: "Why hashtags exist", at: .now.addingTimeInterval(-3600))]
        s.gigs = [GigLine(id: 1, date: "2027-01-14", dayNumber: "14", weekday: "THU", when: "Thu 14 Jan · 19:00", title: "Science Slam", place: "Heidelberg", hotel: nil, color: 0xFFD60A, onColor: 0x1C1C1E)]
        s.apply = Apply(id: 1, name: "Open call", host: "example.org", deadlineDays: 21, estimated: false, reason: "Fits your talks on technology and society.", byModel: true)
        s.kpis = [Kpi(label: "Views", symbol: "eye", value: 22_400, change: 1_200), Kpi(label: "Followers", symbol: "person.2", value: 1_800, change: 12),
                  Kpi(label: "New followers", symbol: "person.badge.plus", value: 40, change: 8), Kpi(label: "Interactions", symbol: "heart", value: 720, change: -30)]
        s.weekly = [Point(week: "W48", value: 9_000), Point(week: "W49", value: 12_000), Point(week: "W50", value: 18_000), Point(week: "W51", value: 22_400)]
        s.live = [Follower(platform: "instagram", followers: 675, change7d: 4), Follower(platform: "youtube", followers: 175, change7d: 2)]
        s.top = [Top(title: "Why hashtags exist", views: 12_000, platforms: ["instagram", "youtube"])]
        s.pinned = [IdeaLine(emoji: "💡", title: "A new idea")]
        s.pinnedCount = 1
        s.ideaCounts = [4, 1, 2, 0]
        s.deadlines = [Deadline(name: "Open call", days: 9, estimated: false)]
        s.newFormats = ["A new format"]
        s.watch = Kpi(label: "Watch hours", symbol: "play.circle", value: 10.7, change: 0.4)
        return s
    }
}

/// Reads and writes the snapshot in the app group container (both the app and the widget extension are in the group).
public enum StudioWidgetStore {
    public static let group = "QHS43VX8T3.science.luca.lumorvoll-studio"
    public static let fileName = "widgets.json"

    public static var url: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group)?.appendingPathComponent(fileName)
    }

    public static func read() -> StudioWidgetSnapshot? {
        guard let url, let d = try? Data(contentsOf: url) else { return nil }
        let dec = JSONDecoder()
        dec.dateDecodingStrategy = .iso8601
        return try? dec.decode(StudioWidgetSnapshot.self, from: d)
    }

    /// Writes when something changed; true when it did.
    @discardableResult
    public static func write(_ s: StudioWidgetSnapshot) -> Bool {
        guard let url else { return false }
        if let old = read(), old.sameContent(as: s) { return false }
        let enc = JSONEncoder()
        enc.dateEncodingStrategy = .iso8601
        guard let d = try? enc.encode(s) else { return false }
        try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        return (try? d.write(to: url, options: .atomic)) != nil
    }
}

extension StudioWidgetSnapshot {
    /// Equal apart from the time it was made.
    func sameContent(as o: StudioWidgetSnapshot) -> Bool {
        var a = self, b = o
        a.generated = .distantPast; b.generated = .distantPast
        return a == b
    }
}

/// Links from a widget into the app: lumorvoll-studio://<section>[/<id>].
public enum StudioWidgetLink {
    public static let scheme = "lumorvoll-studio"
    public static func url(_ section: String, id: Int? = nil) -> URL {
        URL(string: "\(scheme)://\(section)" + (id.map { "/\($0)" } ?? ""))!
    }
}
