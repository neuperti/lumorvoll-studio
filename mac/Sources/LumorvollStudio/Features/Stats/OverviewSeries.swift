import SwiftUI

/// GET /v1/overview/series: per platform, gains per bucket (views, interactions, watch hours; nil = no data)
/// and the follower reading in each bucket (nil = none read). Buckets are Berlin days "yyyy-MM-dd" or hours
/// "yyyy-MM-ddTHH", oldest first.
struct OverviewSeries: Codable, Sendable {
    var bucket: String?
    var days: Int?
    var buckets: [String]
    var series: [PlatformSeries]

    struct PlatformSeries: Codable, Sendable {
        var platform: String
        var views: [Double?]?
        var interactions: [Double?]?
        var watchHours: [Double?]?
        var followers: [Double?]?

        func values(_ m: DashMetric) -> [Double?]? {
            switch m {
            case .views: return views
            case .interactions: return interactions
            case .watch: return watchHours
            case .followers: return followers
            }
        }
    }
}

/// Weekly (stats.json) or the server's daily / hourly readings.
enum OverviewBucket: String, CaseIterable, Identifiable {
    case weekly, daily, hourly
    var id: String { rawValue }
    var title: String {
        switch self {
        case .weekly: return "Weekly"
        case .daily: return "Daily"
        case .hourly: return "Hourly"
        }
    }
    var apiBucket: String { self == .hourly ? "hour" : "day" }
    var maxLabels: Int { self == .hourly ? 4 : 6 }
}

/// Five-minute cache per (bucket, days).
@MainActor
final class OverviewSeriesCache {
    static let shared = OverviewSeriesCache()
    private var store: [String: (at: Date, value: OverviewSeries)] = [:]

    func get(api: APIClient, bucket: OverviewBucket, days: Int, force: Bool = false) async throws -> OverviewSeries {
        let key = "\(bucket.apiBucket)|\(days)"
        if !force, let hit = store[key], Date().timeIntervalSince(hit.at) < 300 { return hit.value }
        let v = try await api.overviewSeries(bucket: bucket.apiBucket, days: days)
        store[key] = (Date(), v)
        return v
    }
}

enum OverviewSeriesFmt {
    private static let parseDay: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()
    private static let dayLabel: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_GB")
        f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = "d MMM"
        return f
    }()

    /// "2026-12-15" → "15 Dec"; "2026-12-15T09" → "15 Dec 09h".
    static func label(_ bucket: String) -> String {
        let day = String(bucket.prefix(10))
        let base = parseDay.date(from: day).map { dayLabel.string(from: $0) } ?? day
        if bucket.count >= 13, let t = bucket.firstIndex(of: "T") {
            return base + " " + String(bucket[bucket.index(after: t)...].prefix(2)) + "h"
        }
        return base
    }
}
