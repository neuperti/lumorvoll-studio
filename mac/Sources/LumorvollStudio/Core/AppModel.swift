import SwiftUI
import OSLog
import Observation

/// Sidebar destinations.
enum Destination: String, Hashable, CaseIterable, Identifiable {
    case home
    case content, overview, upcoming, history, posts
    case comments, ideas
    case gigs, formats

    var id: String { rawValue }

    var title: String {
        switch self {
        case .home: return "Home"
        case .content: return "Content"
        case .overview: return "Overview"
        case .upcoming: return "Upcoming"
        case .history: return "History"
        case .posts: return "Posts"
        case .comments: return "Comments"
        case .ideas: return "Ideas"
        case .gigs: return "Gigs"
        case .formats: return "Formats"
        }
    }

    var symbol: String {
        switch self {
        case .home: return "house"
        case .content: return "square.grid.2x2"
        case .overview: return "gauge.with.dots.needle.67percent"
        case .upcoming: return "calendar.badge.clock"
        case .history: return "chart.xyaxis.line"
        case .posts: return "list.bullet.rectangle"
        case .comments: return "bubble.left.and.text.bubble.right"
        case .ideas: return "lightbulb"
        case .gigs: return "music.mic"
        case .formats: return "sparkles.rectangle.stack"
        }
    }

    static let main: [Destination] = [.home]
    static let stats: [Destination] = [.content, .overview, .upcoming, .history, .posts]
    static let inbox: [Destination] = [.comments, .ideas]
    static let stage: [Destination] = [.gigs, .formats]
}

/// App-wide state: server settings, the key, the overview counters and a refresh signal.
@MainActor
@Observable
final class AppModel {
    static let defaultServer = "https://lumorvoll-studio.luca.science"
    static let defaultShare = "https://nx27839.your-storageshare.de/s/w8xsiYfnbcaycoe"

    var destination: Destination? = .home
    /// A content item another screen asked to show ("Show in Content"); Content selects it and clears this.
    var pendingContentID: Int?

    func showContent(_ id: Int) {
        pendingContentID = id
        destination = .content
    }

    var server: String { didSet { UserDefaults.standard.set(server, forKey: "server") } }
    var shareLink: String { didSet { UserDefaults.standard.set(shareLink, forKey: "shareLink") } }
    var historyLink: String { didSet { UserDefaults.standard.set(historyLink, forKey: "historyLink") } }
    private(set) var apiKey: String

    var overview: Overview?
    var overviewError: String?
    /// The Analyst weeks from the server (update 30). nil: not loaded or the server doesn't offer them yet;
    /// then stats.json's "analyst" field is used.
    var analystWeeks: [DashAnalyst]?
    /// Bumped by ⌘R; screens reload when it changes (`.task(id: model.refreshTick)`).
    var refreshTick = 0

    init() {
        let d = UserDefaults.standard
        server = d.string(forKey: "server") ?? Self.defaultServer
        shareLink = d.string(forKey: "shareLink") ?? Self.defaultShare
        historyLink = d.string(forKey: "historyLink") ?? ""
        apiKey = Keychain.read("app-key") ?? ""
    }

    var hasKey: Bool { !apiKey.isEmpty }

    /// The API client, or nil when no key is set.
    var api: APIClient? { hasKey ? APIClient(server: server, key: apiKey) : nil }

    func setKey(_ key: String) {
        let k = key.trimmingCharacters(in: .whitespacesAndNewlines)
        Keychain.write("app-key", k)
        apiKey = k
        refresh()
    }

    func refresh() { refreshTick += 1 }

    var unanswered: Int { overview?.unansweredComments ?? 0 }

    /// Server Analyst weeks when there are any, else the ones from stats.json.
    func analyst(fallback: [DashAnalyst]) -> [DashAnalyst] {
        if let a = analystWeeks, !a.isEmpty { return a }
        return fallback
    }

    func loadAnalyst() async {
        guard let api else { analystWeeks = nil; return }
        let log = Logger(subsystem: "science.luca.lumorvoll-studio", category: "analyst")
        do {
            analystWeeks = try await api.analyst(limit: 8)
            log.notice("analyst: \(self.analystWeeks?.count ?? 0, privacy: .public) weeks from the server")
        } catch let e as APIError where e.status == 404 {
            analystWeeks = nil   // server without update 30
            log.notice("analyst: not on this server yet (404)")
        } catch {
            log.notice("analyst: load failed: \(error.localizedDescription, privacy: .public)")   // keep what we have
        }
    }

    func loadOverview() async {
        guard let api else { overview = nil; return }
        do { overview = try await api.overview(); overviewError = nil }
        catch { overviewError = error.localizedDescription }
    }
}
