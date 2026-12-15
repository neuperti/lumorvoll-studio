import SwiftUI
import Observation

/// Widget sizes on the Home board, in grid cells (like iPadOS: small 1×1 … extra large 4×2).
enum HomeWidgetSize: String, Codable, CaseIterable, Identifiable, Sendable {
    case small, medium, large, extraLarge
    var id: String { rawValue }

    var span: (w: Int, h: Int) {
        switch self {
        case .small: (1, 1)
        case .medium: (2, 1)
        case .large: (2, 2)
        case .extraLarge: (4, 2)
        }
    }

    var title: String {
        switch self {
        case .small: "Small"
        case .medium: "Medium"
        case .large: "Large"
        case .extraLarge: "Extra large"
        }
    }

    /// Extra large needs four columns; narrower boards show it as large.
    func fitting(columns: Int) -> HomeWidgetSize {
        self == .extraLarge && columns < 4 ? .large : self
    }
}

/// Every kind of widget, grouped by the sidebar section it belongs to.
enum HomeWidgetKind: String, Codable, CaseIterable, Identifiable, Sendable {
    // Stats
    case topContent, stats, liveFollowers, watchTime, analyst, todayPosts, nextPost, missingPosts, history, latestPosts
    // Inbox
    case comments, pinnedIdeas, ideasBoard
    // Stage
    case gigs, applyNext, deadlines, newFormats

    var id: String { rawValue }

    var title: String {
        switch self {
        case .topContent: "Top content"
        case .stats: "Stats overview"
        case .liveFollowers: "Live followers"
        case .watchTime: "Watch time"
        case .analyst: "Analyst's takeaway"
        case .todayPosts: "Today's posts"
        case .nextPost: "Next post"
        case .missingPosts: "Missing posts"
        case .history: "Views over time"
        case .latestPosts: "Best posts, 7 days"
        case .comments: "Unanswered comments"
        case .pinnedIdeas: "Pinned ideas"
        case .ideasBoard: "Ideas board"
        case .gigs: "Next gigs"
        case .applyNext: "Apply next"
        case .deadlines: "Deadlines"
        case .newFormats: "New formats"
        }
    }

    var blurb: String {
        switch self {
        case .topContent: "Your content with the most views in the last 7 days."
        case .stats: "This week's views, followers, new followers and interactions, with the change since last week."
        case .liveFollowers: "Followers per platform, live from the server, with the change in 24 h and 7 days."
        case .watchTime: "Hours watched this week, per platform."
        case .analyst: "The weekly Analyst's summary and decisions."
        case .todayPosts: "Today's posting plan, checked against what actually went up."
        case .nextPost: "A countdown to the next planned post."
        case .missingPosts: "Warns when a planned post wasn't found on its platform."
        case .history: "Weekly views across all platforms as a chart."
        case .latestPosts: "Posts published in the last 7 days with the most views."
        case .comments: "How many comments wait for an answer, and the newest ones."
        case .pinnedIdeas: "Your shortlist of ideas to make next."
        case .ideasBoard: "How many ideas sit in each column."
        case .gigs: "Your next gigs with date, place and hotel."
        case .applyNext: "One open call to apply to, picked by Apple Intelligence."
        case .deadlines: "Application deadlines in the next 14 days."
        case .newFormats: "Formats the research found that you haven't looked at yet."
        }
    }

    var symbol: String {
        switch self {
        case .topContent: "chart.line.uptrend.xyaxis"
        case .stats: "gauge.with.dots.needle.67percent"
        case .liveFollowers: "person.2"
        case .watchTime: "play.circle"
        case .analyst: "sparkles"
        case .todayPosts: "clock"
        case .nextPost: "timer"
        case .missingPosts: "exclamationmark.triangle"
        case .history: "chart.xyaxis.line"
        case .latestPosts: "list.bullet.rectangle"
        case .comments: "bubble.left.and.text.bubble.right"
        case .pinnedIdeas: "pin"
        case .ideasBoard: "rectangle.split.3x1"
        case .gigs: "music.mic"
        case .applyNext: "paperplane"
        case .deadlines: "alarm"
        case .newFormats: "sparkles.rectangle.stack"
        }
    }

    var tint: Color {
        switch self {
        case .gigs: Brand.pink
        case .pinnedIdeas, .deadlines, .ideasBoard: .orange
        case .applyNext: .purple
        case .newFormats: Color(hex: 0x2F6FED)
        case .missingPosts: .red
        case .watchTime: Platform.color("youtube")
        default: Brand.teal
        }
    }

    /// The sidebar section this widget belongs to (gallery grouping, and where a click goes).
    var section: Destination {
        switch self {
        case .topContent: .content
        case .stats, .liveFollowers, .watchTime, .analyst: .overview
        case .todayPosts, .nextPost, .missingPosts: .upcoming
        case .history: .history
        case .latestPosts: .posts
        case .comments: .comments
        case .pinnedIdeas, .ideasBoard: .ideas
        case .gigs: .gigs
        case .applyNext, .deadlines, .newFormats: .formats
        }
    }

    var sizes: [HomeWidgetSize] {
        switch self {
        case .todayPosts, .comments, .gigs, .topContent, .stats, .liveFollowers: [.small, .medium, .large, .extraLarge]
        case .applyNext, .deadlines, .pinnedIdeas, .latestPosts: [.small, .medium, .large]
        case .analyst, .history: [.medium, .large, .extraLarge]
        case .ideasBoard, .nextPost, .missingPosts, .watchTime, .newFormats: [.small, .medium]
        }
    }

    var defaultSize: HomeWidgetSize { sizes.contains(.large) ? .large : sizes.contains(.medium) ? .medium : sizes[0] }
}

struct HomeWidgetItem: Codable, Identifiable, Hashable, Sendable {
    var id = UUID()
    var kind: HomeWidgetKind
    var size: HomeWidgetSize
    // Older layouts stored a per-widget "glass" flag; decoding ignores it. Glass is one setting for all widgets now.
}

/// Liquid Glass for every Home widget at once (Settings › General and the Home toolbar while editing).
enum HomeWidgetGlass {
    static let key = "home.widgets.glass"
}

/// Places widgets on a grid: first fit, in order, filling gaps like iPadOS.
enum HomeWidgetPacking {
    struct Slot: Equatable { let col: Int; let row: Int; let w: Int; let h: Int }

    static func pack(_ items: [HomeWidgetItem], columns: Int) -> (slots: [UUID: Slot], rows: Int) {
        var used: [[Bool]] = []
        var out: [UUID: Slot] = [:]
        func free(_ c: Int, _ r: Int, _ w: Int, _ h: Int) -> Bool {
            for y in r..<(r + h) {
                guard y < used.count else { continue }
                for x in c..<(c + w) where used[y][x] { return false }
            }
            return true
        }
        for it in items {
            let s = it.size.fitting(columns: columns).span
            let w = min(s.w, columns), h = s.h
            var r = 0
            placing: while true {
                for c in 0...(columns - w) where free(c, r, w, h) {
                    while used.count < r + h { used.append(Array(repeating: false, count: columns)) }
                    for y in r..<(r + h) { for x in c..<(c + w) { used[y][x] = true } }
                    out[it.id] = Slot(col: c, row: r, w: w, h: h)
                    break placing
                }
                r += 1
            }
        }
        return (out, used.count)
    }
}

/// The Home board's widgets, kept as JSON in the user defaults.
@MainActor
@Observable
final class HomeLayoutStore {
    static let shared = HomeLayoutStore()
    private static let key = "home.widgets.v1"

    var items: [HomeWidgetItem] { didSet { save() } }
    var editing = false
    var showBackground = false
    var showGallery = false
    /// The widget being dragged in edit mode.
    var dragging: UUID?
    /// The widget under the pointer while dragging (drop indicator).
    var dropTarget: UUID?

    static let defaultLayout: [HomeWidgetItem] = [
        HomeWidgetItem(kind: .todayPosts, size: .large),
        HomeWidgetItem(kind: .comments, size: .large),
        HomeWidgetItem(kind: .gigs, size: .large),
        HomeWidgetItem(kind: .topContent, size: .large),
        HomeWidgetItem(kind: .pinnedIdeas, size: .large),
        HomeWidgetItem(kind: .applyNext, size: .large),
    ]

    private init() {
        if let d = UserDefaults.standard.data(forKey: Self.key),
           let list = try? JSONDecoder().decode([HomeWidgetItem].self, from: d) {
            items = list
        } else {
            items = Self.defaultLayout
        }
    }

    private func save() {
        if let d = try? JSONEncoder().encode(items) { UserDefaults.standard.set(d, forKey: Self.key) }
    }

    func add(_ kind: HomeWidgetKind, size: HomeWidgetSize) {
        items.append(HomeWidgetItem(kind: kind, size: size))
    }

    func remove(_ id: UUID) { items.removeAll { $0.id == id } }

    func resize(_ id: UUID, to size: HomeWidgetSize) {
        guard let i = items.firstIndex(where: { $0.id == id }), items[i].kind.sizes.contains(size) else { return }
        items[i].size = size
    }

    /// The next size the widget supports (small → medium → large → extra large → small).
    func cycleSize(_ id: UUID) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        let sizes = items[i].kind.sizes
        let at = sizes.firstIndex(of: items[i].size) ?? 0
        items[i].size = sizes[(at + 1) % sizes.count]
    }

    /// Moves `id` to where `target` is (live reordering while dragging).
    func move(_ id: UUID, to target: UUID) {
        guard id != target, let from = items.firstIndex(where: { $0.id == id }),
              let to = items.firstIndex(where: { $0.id == target }) else { return }
        let it = items.remove(at: from)
        items.insert(it, at: to)
    }

    func moveToEnd(_ id: UUID) {
        guard let from = items.firstIndex(where: { $0.id == id }), from != items.count - 1 else { return }
        let it = items.remove(at: from)
        items.append(it)
    }

    func reset() { items = Self.defaultLayout }
}
