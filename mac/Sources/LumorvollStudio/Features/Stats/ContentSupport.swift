import SwiftUI
import Charts

// Shared data helpers and charts of Stats > Content and Stats > History (port of ContentAgg.kt, TimeChart.kt, History.kt).

// MARK: - Series model

struct ContentPoint: Hashable {
    let t: Date
    let v: Double
}

struct ContentLine: Identifiable {
    let key: String
    let label: String
    let color: Color
    let metric: String
    let points: [ContentPoint]
    var id: String { key }

    /// Last known value at or before `d`.
    func point(at d: Date) -> ContentPoint? { points.last(where: { $0.t <= d }) }
}

struct ContentHourBar: Identifiable, Hashable {
    let start: Date
    let gain: Double
    var id: Date { start }
}

// MARK: - Aggregation

struct ContentPlatformAgg: Identifiable {
    let platform: String
    let posts: Int
    let views: Double
    let likes: Double
    let comments: Double
    var id: String { platform }
}

struct ContentAgg {
    var platforms: [ContentPlatformAgg]
    var views: Double
    var likes: Double
    var comments: Double
}

func contentAggregate(_ posts: [APIPost]) -> ContentAgg {
    let groups = Dictionary(grouping: posts, by: { $0.platform })
    var per: [ContentPlatformAgg] = []
    for (pf, ps) in groups {
        let v = ps.reduce(0.0) { $0 + ($1.latest?.views ?? 0) }
        let l = ps.reduce(0.0) { $0 + ($1.latest?.likes ?? 0) }
        let c = ps.reduce(0.0) { $0 + ($1.latest?.comments ?? 0) }
        per.append(ContentPlatformAgg(platform: pf, posts: ps.count, views: v, likes: l, comments: c))
    }
    per.sort { a, b in a.views != b.views ? a.views > b.views : a.platform < b.platform }
    return ContentAgg(platforms: per,
                      views: per.reduce(0) { $0 + $1.views },
                      likes: per.reduce(0) { $0 + $1.likes },
                      comments: per.reduce(0) { $0 + $1.comments })
}

private func contentWeighted(_ posts: [APIPost], _ f: (APIPost) -> Double?) -> Double? {
    var num = 0.0
    var den = 0.0
    var any = false
    for p in posts {
        guard let x = f(p) else { continue }
        let w = max(p.latest?.views ?? 1, 1)
        num += x * w
        den += w
        any = true
    }
    return any ? num / den : nil
}

struct ContentWatch {
    var minutes: Double?
    var pct: Double?
    var estimated: Bool
}

/// Total watch minutes and the views-weighted share watched (Instagram's estimate when there is no real number).
func contentWatch(_ posts: [APIPost]) -> ContentWatch {
    let mins = posts.compactMap { $0.latest?.watchMinutes }
    let minutes: Double? = mins.isEmpty ? nil : mins.reduce(0, +)
    if let real = contentWeighted(posts, { $0.latest?.avgViewPct }) {
        return ContentWatch(minutes: minutes, pct: real, estimated: false)
    }
    let est = contentWeighted(posts, { $0.estViewPct })
    return ContentWatch(minutes: minutes, pct: est, estimated: est != nil)
}

func contentPoints(_ p: APIPost, _ pick: (Metrics) -> Double?) -> [ContentPoint] {
    var out: [ContentPoint] = []
    for m in p.points {
        guard let d = m.date, let v = pick(m) else { continue }
        out.append(ContentPoint(t: d, v: v))
    }
    return out.sorted { $0.t < $1.t }
}

/// One line per platform: at every timestamp the sum of the posts' last known value (0 before a post's first reading).
func contentPlatformSeries(_ posts: [APIPost]) -> [ContentLine] {
    let groups = Dictionary(grouping: posts, by: { $0.platform })
    var lines: [ContentLine] = []
    for (pf, ps) in groups {
        let hasViews = ps.contains { p in p.points.contains { $0.views != nil } }
        let metric = hasViews ? "views" : "likes"
        let per: [[ContentPoint]] = ps.map { p in
            contentPoints(p, { m in hasViews ? m.views : m.likes })
        }.filter { !$0.isEmpty }
        var times = Set<Date>()
        for l in per { for pt in l { times.insert(pt.t) } }
        if times.isEmpty { continue }
        let sorted = times.sorted()
        var idx = [Int](repeating: 0, count: per.count)
        var last = [Double](repeating: 0, count: per.count)
        var pts: [ContentPoint] = []
        for t in sorted {
            var sum = 0.0
            for i in 0..<per.count {
                while idx[i] < per[i].count && per[i][idx[i]].t <= t {
                    last[i] = per[i][idx[i]].v
                    idx[i] += 1
                }
                sum += last[i]
            }
            pts.append(ContentPoint(t: t, v: sum))
        }
        let label = Platform.name(pf) + (hasViews ? "" : " (likes)")
        lines.append(ContentLine(key: pf, label: label, color: Platform.color(pf), metric: metric, points: pts))
    }
    return lines.sorted {
        let a = Platform.order.firstIndex(of: $0.key) ?? 99
        let b = Platform.order.firstIndex(of: $1.key) ?? 99
        return a != b ? a < b : $0.key < $1.key
    }
}

/// Chart window: the range back from the server time (or the newest point); "all" starts at the first point.
func contentWindow(_ points: [ContentPoint], range: String, serverTime: String?) -> (Date, Date)? {
    guard let first = points.map({ $0.t }).min(), let last = points.map({ $0.t }).max() else { return nil }
    let to = max(ISODate.parse(serverTime) ?? .distantPast, last)
    var from: Date
    switch range {
    case "48h": from = to.addingTimeInterval(-48 * 3600)
    case "7d": from = to.addingTimeInterval(-7 * 86400)
    case "30d": from = to.addingTimeInterval(-30 * 86400)
    default: from = first
    }
    if from >= to { from = to.addingTimeInterval(-3600) }
    return (from, to)
}

/// Gain per local clock hour; the increase between two readings is spread over the hours in between.
func contentHourlyGain(_ pts: [ContentPoint], from: Date, to: Date) -> [ContentHourBar] {
    let cal = Calendar.current
    let w = pts.filter { $0.t >= from && $0.t <= to }
    var sums: [Date: Double] = [:]
    if w.count >= 2 {
        for i in 1..<w.count {
            let a = w[i - 1], b = w[i]
            let dv = b.v - a.v
            if dv < 0 || b.t <= a.t { continue }
            var h = cal.dateInterval(of: .hour, for: a.t)?.start ?? a.t
            var guardCount = 0
            while h < b.t && guardCount < 2000 {
                let next = cal.date(byAdding: .hour, value: 1, to: h) ?? h.addingTimeInterval(3600)
                let overlap = min(next, b.t).timeIntervalSince(max(h, a.t))
                if overlap > 0 { sums[h, default: 0] += dv * overlap / b.t.timeIntervalSince(a.t) }
                h = next
                guardCount += 1
            }
        }
    }
    return sums.map { ContentHourBar(start: $0.key, gain: $0.value) }.sorted { $0.start < $1.start }
}

// MARK: - Formatting

enum ContentFmt {
    static let ranges = ["48h", "7d", "30d", "all"]

    static func rangeLabel(_ k: String) -> String {
        switch k {
        case "48h": return "48 h"
        case "7d": return "7 d"
        case "30d": return "30 d"
        default: return "All"
        }
    }

    /// +3.7K, +1.2, −30
    static func gain(_ v: Double?) -> String? {
        guard let v else { return nil }
        let r = abs(v) >= 10 ? v.rounded() : (v * 10).rounded() / 10
        return Fmt.delta(r)
    }

    static func capitalized(_ s: String?) -> String? {
        guard let s, !s.isEmpty else { return nil }
        return s.prefix(1).uppercased() + s.dropFirst()
    }

    static func postMeta(_ p: APIPost) -> String {
        var parts: [String] = [Platform.name(p.platform)]
        if let t = capitalized(p.type) { parts.append(t) }
        if p.publishedAt != nil { parts.append(Fmt.dateTime(p.publishedAt)) }
        if let v = p.latest?.views { parts.append(Fmt.compact(v) + " views") }
        return parts.joined(separator: " · ")
    }

    static func hourLabel(_ start: Date) -> String {
        let day = start.formatted(.dateTime.weekday(.abbreviated).day())
        let a = start.formatted(.dateTime.hour(.twoDigits(amPM: .omitted)).minute())
        let end = start.addingTimeInterval(3600).formatted(.dateTime.hour(.twoDigits(amPM: .omitted)).minute())
        return "\(day), \(a)–\(end)"
    }
}

// MARK: - Charts

private struct ContentCalloutRow: Identifiable {
    let id: String
    let color: Color
    let label: String
    let value: String
}

private struct ContentCallout: View {
    let title: String
    let rows: [ContentCalloutRow]
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.caption).foregroundStyle(.secondary)
            ForEach(rows) { r in
                HStack(spacing: 6) {
                    Circle().fill(r.color).frame(width: 8, height: 8)
                    Text(r.label).font(.caption)
                    Spacer(minLength: 8)
                    Text(r.value).font(.caption.weight(.semibold)).monospacedDigit()
                }
            }
        }
        .padding(.horizontal, 10).padding(.vertical, 7)
        .frame(minWidth: 120)
        .background(.regularMaterial, in: .rect(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(.separator.opacity(0.6), lineWidth: 0.5))
    }
}

/// Line chart on a real time axis with hover callout. One line per series.
struct ContentTimeChart: View {
    let lines: [ContentLine]
    let from: Date
    let to: Date
    var height: CGFloat = 230
    var area = false
    @State private var hover: Date?

    private func visible(_ l: ContentLine) -> [ContentPoint] {
        l.points.filter { $0.t >= from && $0.t <= to }
    }

    private var calloutRows: [ContentCalloutRow] {
        guard let h = hover else { return [] }
        return lines.compactMap { l in
            guard let p = l.point(at: h) else { return nil }
            return ContentCalloutRow(id: l.key, color: l.color, label: l.label, value: Fmt.grouped(p.v))
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            chart
            if lines.count > 1 { legend }
        }
    }

    private var chart: some View {
        Chart {
            ForEach(lines) { line in
                ForEach(visible(line), id: \.t) { p in
                    LineMark(x: .value("Time", p.t), y: .value("Value", p.v), series: .value("Series", line.key))
                        .foregroundStyle(line.color)
                        .interpolationMethod(.monotone)
                        .lineStyle(StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
                    if area {
                        AreaMark(x: .value("Time", p.t), y: .value("Value", p.v), series: .value("Series", line.key), stacking: .unstacked)
                            .foregroundStyle(LinearGradient(colors: [line.color.opacity(0.32), line.color.opacity(0.02)], startPoint: .top, endPoint: .bottom))
                            .interpolationMethod(.monotone)
                    }
                }
            }
            if let h = hover {
                RuleMark(x: .value("Selected", h))
                    .foregroundStyle(.secondary.opacity(0.45))
                    .lineStyle(StrokeStyle(lineWidth: 1, dash: [3, 3]))
                    .annotation(position: .top, spacing: 4, overflowResolution: .init(x: .fit(to: .chart), y: .disabled)) {
                        ContentCallout(title: h.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).hour().minute()),
                                       rows: calloutRows)
                    }
                ForEach(lines) { l in
                    if let p = l.point(at: h) {
                        PointMark(x: .value("Time", p.t), y: .value("Value", p.v))
                            .foregroundStyle(l.color)
                            .symbolSize(60)
                    }
                }
            }
        }
        .chartXScale(domain: from...to)
        .chartXSelection(value: $hover)
        .chartYAxis {
            AxisMarks(position: .leading) { v in
                AxisGridLine().foregroundStyle(.separator.opacity(0.5))
                AxisValueLabel {
                    if let d = v.as(Double.self) { Text(Fmt.compact(d)).monospacedDigit() }
                }
            }
        }
        .chartLegend(.hidden)
        .frame(height: height)
    }

    private var legend: some View {
        HStack(spacing: 14) {
            ForEach(lines) { l in
                HStack(spacing: 5) {
                    Circle().fill(l.color).frame(width: 8, height: 8)
                    Text(l.label).font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }
}

/// Bars of the gain per clock hour; the peak hour is drawn in full colour.
struct ContentHourBarsChart: View {
    let bars: [ContentHourBar]
    let peak: ContentHourBar?
    let color: Color
    var height: CGFloat = 170
    @State private var hover: Date?

    private var hovered: ContentHourBar? {
        guard let h = hover else { return nil }
        return bars.first { $0.start <= h && h < $0.start.addingTimeInterval(3600) }
    }

    var body: some View {
        Chart {
            ForEach(bars) { b in
                BarMark(x: .value("Hour", b.start, unit: .hour), y: .value("Gain", b.gain))
                    .foregroundStyle(b.start == peak?.start ? color : color.opacity(0.45))
                    .cornerRadius(2)
            }
            if let b = hovered {
                RuleMark(x: .value("Hour", b.start, unit: .hour))
                    .foregroundStyle(.secondary.opacity(0.35))
                    .annotation(position: .top, spacing: 4, overflowResolution: .init(x: .fit(to: .chart), y: .disabled)) {
                        ContentCallout(title: ContentFmt.hourLabel(b.start),
                                       rows: [ContentCalloutRow(id: "g", color: color, label: "Gained", value: (ContentFmt.gain(b.gain) ?? "–") + "/h")])
                    }
            }
        }
        .chartXSelection(value: $hover)
        .chartYAxis {
            AxisMarks(position: .leading) { v in
                AxisGridLine().foregroundStyle(.separator.opacity(0.5))
                AxisValueLabel {
                    if let d = v.as(Double.self) { Text(Fmt.compact(d)).monospacedDigit() }
                }
            }
        }
        .frame(height: height)
    }
}
