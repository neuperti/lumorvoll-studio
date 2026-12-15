import SwiftUI
import Observation

/// A metric of a post that History can chart.
enum HistoryMetric: String, CaseIterable, Hashable {
    case views, likes, comments, reach, shares, saves, watchMinutes

    var label: String {
        switch self {
        case .views: return "Views"
        case .likes: return "Likes"
        case .comments: return "Comments"
        case .reach: return "Reach"
        case .shares: return "Shares"
        case .saves: return "Saves"
        case .watchMinutes: return "Watch time"
        }
    }

    /// Key the server uses in `hourly.metric`.
    var serverKey: String { rawValue }

    func pick(_ m: Metrics) -> Double? {
        switch self {
        case .views: return m.views
        case .likes: return m.likes
        case .comments: return m.comments
        case .reach: return m.reach
        case .shares: return m.shares
        case .saves: return m.saves
        case .watchMinutes: return m.watchMinutes
        }
    }
}

extension APIPost {
    func historyPoints(_ m: HistoryMetric) -> [ContentPoint] { contentPoints(self, { m.pick($0) }) }

    /// Metrics with at least one reading, in chip order.
    var historyMetrics: [HistoryMetric] {
        HistoryMetric.allCases.filter { m in points.contains { m.pick($0) != nil } }
    }

    var historySortTime: String { publishedAt ?? firstSeenAt ?? "" }
}

struct HistoryBars {
    var bars: [ContentHourBar]
    var peak: ContentHourBar?
}

/// Gain per hour: the server's own hourly gains where it computed them for this metric, otherwise derived from the series.
func historyHourBars(_ post: APIPost, metric: HistoryMetric, points: [ContentPoint], from: Date, to: Date) -> HistoryBars {
    if let h = post.hourly, h.metric == metric.serverKey, let gains = h.gains, !gains.isEmpty {
        var bars: [ContentHourBar] = []
        for g in gains {
            guard let d = ISODate.parse(g.hour), let ph = g.perHour, d >= from, d <= to else { continue }
            bars.append(ContentHourBar(start: d, gain: ph))
        }
        bars.sort { $0.start < $1.start }
        var peak: ContentHourBar? = nil
        if let p = h.peak, let ph = p.perHour, ph > 0, let d = ISODate.parse(p.hour), d >= from, d <= to {
            peak = ContentHourBar(start: d, gain: ph)
        }
        if peak == nil { peak = bars.max { $0.gain < $1.gain } }
        if let p = peak, p.gain <= 0 { peak = nil }
        return HistoryBars(bars: bars, peak: peak)
    }
    let bars = contentHourlyGain(points, from: from, to: to)
    var peak = bars.max { $0.gain < $1.gain }
    if let p = peak, p.gain <= 0 { peak = nil }
    return HistoryBars(bars: bars, peak: peak)
}

@MainActor
@Observable
final class HistoryStore {
    var posts: [APIPost] = []
    var state: LoadState = .idle
    var selectedID: Int?
    var range = "7d"
    var metric: HistoryMetric = .views
    var detail: APIPost?
    var detailLoading = false
    var detailError: String?

    func load(api: APIClient?) async {
        guard let api else { return }
        if posts.isEmpty { state = .loading }
        do {
            let r = try await api.posts()
            if Task.isCancelled { return }
            posts = r.items.filter { !$0.isHidden }.sorted { $0.historySortTime > $1.historySortTime }
            if selectedID == nil || !posts.contains(where: { $0.id == selectedID }) { selectedID = posts.first?.id }
            state = .loaded
        } catch {
            if Task.isCancelled { return }
            state = .failed(error.localizedDescription)
        }
    }

    func loadDetail(api: APIClient?, id: Int, range: String) async {
        guard let api else { return }
        detailLoading = true
        detailError = nil
        do {
            let p = try await api.post(id: id, range: range)
            if Task.isCancelled { return }
            detail = p
        } catch {
            if Task.isCancelled { return }
            detailError = error.localizedDescription
        }
        detailLoading = false
    }

    func filtered(_ query: String) -> [APIPost] {
        let q = query.trimmingCharacters(in: .whitespaces)
        if q.isEmpty { return posts }
        return posts.filter {
            ($0.title ?? "").localizedCaseInsensitiveContains(q)
                || $0.platform.localizedCaseInsensitiveContains(q)
                || Platform.name($0.platform).localizedCaseInsensitiveContains(q)
                || ($0.type ?? "").localizedCaseInsensitiveContains(q)
        }
    }
}
