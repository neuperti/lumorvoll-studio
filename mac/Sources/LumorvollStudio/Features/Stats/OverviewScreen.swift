import SwiftUI
import Charts

struct OverviewScreen: View {
    var body: some View {
        DashScaffold(title: "Overview") { d in
            OverviewContent(d: d)
        }
    }
}

private struct OverviewContent: View {
    let d: DashDashboard
    @Environment(AppModel.self) private var model
    @State private var metric = DashMetric.views
    @State private var log = false

    private var weekTitle: String {
        guard let l = d.latest else { return "Latest week" }
        let w = dashWeekLabel(l).replacingOccurrences(of: "W", with: "")
        let year = l.split(separator: "-").first.map(String.init) ?? ""
        return "Week \(w) · \(year)"
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                if let live = model.overview?.platforms, !live.isEmpty {
                    DashLiveStrip(platforms: live)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(weekTitle).font(.system(size: 26, weight: .bold, design: .rounded))
                    Text("Totals across platforms, change vs previous week").font(.callout).foregroundStyle(.secondary)
                }
                kpiGrid
                if !d.analyst.isEmpty { DashAnalystCard(analyst: d.analyst) }
                DashChartCard(d: d, metric: $metric, log: $log)
                Text("Platforms").font(.title2.weight(.semibold)).padding(.top, 4)
                ForEach(d.platformKeys, id: \.self) { k in
                    DashPlatformCard(d: d, key: k)
                }
            }
            .padding(24)
            .frame(maxWidth: 1100)
            .frame(maxWidth: .infinity)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
    }

    private var kpiGrid: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 200), spacing: 14)], spacing: 14) {
            ForEach(DashMetric.allCases) { m in
                let k = d.kpi(m)
                StatTile(label: m.label,
                         value: m == .watch ? Fmt.compact(k.total) + " h" : Fmt.compact(k.total),
                         detail: Fmt.delta(k.change).map { $0 + " vs prev. week" },
                         symbol: symbol(m))
            }
        }
    }

    private func symbol(_ m: DashMetric) -> String {
        switch m {
        case .views: return "eye"
        case .followers: return "person.2"
        case .interactions: return "heart"
        case .watch: return "clock"
        }
    }
}

// MARK: - Live strip

private struct DashLiveStrip: View {
    let platforms: [OverviewPlatform]

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Circle().fill(Brand.teal).frame(width: 8, height: 8)
                Text("Live").font(.headline)
                Text("from the server").font(.caption).foregroundStyle(.secondary)
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(platforms) { p in tile(p) }
                }
            }
        }
    }

    private func change(_ label: String, _ v: Double?) -> some View {
        HStack(spacing: 3) {
            Text(label).foregroundStyle(.secondary)
            Text(Fmt.delta(v) ?? "–").foregroundStyle(DashStyle.deltaColor(v)).monospacedDigit()
        }
        .font(.caption)
    }

    private func tile(_ p: OverviewPlatform) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                PlatformGlyph(key: p.platform, size: 18)
                Text(Platform.name(p.platform)).font(.callout).foregroundStyle(.secondary)
            }
            Text(Fmt.compact(p.followers))
                .font(.system(size: 24, weight: .semibold, design: .rounded)).monospacedDigit()
            HStack(spacing: 10) {
                change("24 h", p.change24h?.followers)
                change("7 d", p.change7d?.followers)
            }
        }
        .padding(14)
        .frame(minWidth: 170, alignment: .leading)
        .background(.background.secondary, in: .rect(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(Platform.color(p.platform).opacity(0.35), lineWidth: 1))
    }
}

// MARK: - Chart

private struct DashPoint: Identifiable {
    let platform: String
    let week: String
    let value: Double
    var id: String { platform + "|" + week }
}

private struct DashSeries: Identifiable {
    let key: String
    let name: String
    let points: [DashPoint]
    var id: String { key }
}

private struct DashChartCard: View {
    let d: DashDashboard
    @Binding var metric: DashMetric
    @Binding var log: Bool
    @State private var hidden: Set<String> = []
    @State private var selected: String?

    private var weeks: [String] { d.chartWeeks }

    private var series: [DashSeries] {
        d.platformKeys.compactMap { k in
            var pts: [DashPoint] = []
            for w in weeks {
                if let v = d.row(w, k).flatMap({ metric.value($0) }) {
                    pts.append(DashPoint(platform: k, week: dashWeekLabel(w), value: v))
                }
            }
            return pts.isEmpty ? nil : DashSeries(key: k, name: d.platformName(k), points: pts)
        }
    }

    private func scaled(_ v: Double) -> Double { log ? log10(max(v, 0) + 1) : v }

    var body: some View {
        let all = series
        let visible = all.filter { !hidden.contains($0.key) }
        Card {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    GlassChips(options: DashMetric.allCases, selection: $metric) { $0.label }
                    Spacer()
                    Toggle("Log scale", isOn: $log.animation(.smooth)).toggleStyle(.switch).controlSize(.small)
                }
                if all.isEmpty {
                    Text("No readable \(metric.label.lowercased()) data yet.")
                        .foregroundStyle(.secondary).frame(maxWidth: .infinity, minHeight: 200)
                } else {
                    chart(visible)
                    legend(all)
                }
            }
        }
    }

    private func chart(_ visible: [DashSeries]) -> some View {
        let labels = weeks.map { dashWeekLabel($0) }
        let rawMax = visible.flatMap { $0.points }.map { $0.value }.max() ?? 0
        let decades = max(1, Int(ceil(log10(rawMax + 1))))
        let top: Double = log ? Double(decades) : dashNiceMax(rawMax)
        let ticks: [Double] = log ? (0...decades).map { Double($0) } : (0...4).map { top * Double($0) / 4 }
        return Chart {
            ForEach(visible) { s in
                ForEach(s.points) { p in
                    AreaMark(x: .value("Week", p.week), y: .value("Value", scaled(p.value)),
                             series: .value("Platform", s.key), stacking: .unstacked)
                        .foregroundStyle(LinearGradient(colors: [Platform.color(s.key).opacity(0.22), Platform.color(s.key).opacity(0.0)],
                                                        startPoint: .top, endPoint: .bottom))
                        .interpolationMethod(.catmullRom)
                    LineMark(x: .value("Week", p.week), y: .value("Value", scaled(p.value)),
                             series: .value("Platform", s.key))
                        .foregroundStyle(Platform.color(s.key))
                        .lineStyle(StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
                        .interpolationMethod(.catmullRom)
                    PointMark(x: .value("Week", p.week), y: .value("Value", scaled(p.value)))
                        .foregroundStyle(Platform.color(s.key))
                        .symbolSize(40)
                }
            }
            if let sel = selected {
                RuleMark(x: .value("Week", sel))
                    .foregroundStyle(.secondary.opacity(0.4))
                    .annotation(position: .top, spacing: 4, overflowResolution: .init(x: .fit(to: .chart), y: .disabled)) {
                        callout(sel, visible)
                    }
            }
        }
        .chartXScale(domain: labels)
        .chartYScale(domain: 0...top)
        .chartXSelection(value: $selected)
        .chartYAxis {
            AxisMarks(values: ticks) { value in
                AxisGridLine()
                AxisValueLabel {
                    if let t = value.as(Double.self) {
                        Text(log ? (t == 0 ? "0" : Fmt.compact(pow(10, t))) : Fmt.compact(t))
                    }
                }
            }
        }
        .frame(height: 320)
    }

    private func callout(_ week: String, _ visible: [DashSeries]) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text("W" + week.replacingOccurrences(of: "W", with: "")).font(.caption.weight(.semibold))
            ForEach(visible) { s in
                if let p = s.points.first(where: { $0.week == week }) {
                    HStack(spacing: 6) {
                        Circle().fill(Platform.color(s.key)).frame(width: 7, height: 7)
                        Text(s.name).font(.caption)
                        Text(metric == .watch ? Fmt.compact(p.value) + " h" : Fmt.compact(p.value))
                            .font(.caption.weight(.semibold)).monospacedDigit()
                    }
                }
            }
        }
        .padding(8)
        .background(.regularMaterial, in: .rect(cornerRadius: 10))
    }

    private func legend(_ all: [DashSeries]) -> some View {
        HStack(spacing: 8) {
            ForEach(all) { s in
                let off = hidden.contains(s.key)
                Button {
                    withAnimation(.smooth) {
                        if off { hidden.remove(s.key) } else { hidden.insert(s.key) }
                    }
                } label: {
                    HStack(spacing: 6) {
                        PlatformGlyph(key: s.key, size: 16)
                        Text(s.name).font(.callout).strikethrough(off)
                    }
                    .padding(.horizontal, 10).padding(.vertical, 5)
                    .background(.quaternary.opacity(0.5), in: .capsule)
                    .opacity(off ? 0.4 : 1)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(off ? "\(s.name), hidden" : s.name)
            }
            Spacer()
            Text("Click a platform to hide it").font(.caption).foregroundStyle(.secondary)
        }
    }
}

// MARK: - Platform card

private struct DashPlatformCard: View {
    let d: DashDashboard
    let key: String
    @Environment(\.openURL) private var openURL

    private var p: DashPlatform { d.platforms.first(where: { $0.key == key }) ?? DashPlatform(key: key) }
    private var cur: DashWeekly? { d.row(d.latest, key) }
    private var prev: DashWeekly? { d.row(d.previousWeek, key) }

    private var studioURL: String? {
        if let s = p.studio, !s.isEmpty { return s }
        return Platform.studioURL(key)?.absoluteString
    }

    private var noteLine: String? {
        var parts: [String] = []
        if let n = cur?.note, !n.isEmpty { parts.append(n) }
        if cur?.partial == true {
            var s = "Week in progress"
            if let a = cur?.asOf, !a.isEmpty { s += ", as of \(a)" }
            parts.append(s)
        }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    var body: some View {
        Card {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 10) {
                    PlatformGlyph(key: key, size: 26)
                    Text(d.platformName(key)).font(.headline)
                    if let r = p.role, !r.isEmpty {
                        Text(r).font(.callout).foregroundStyle(.secondary).lineLimit(1)
                    }
                    Spacer()
                    Button("Studio") { openURLString(studioURL, with: openURL) }
                        .disabled(studioURL == nil)
                    Button("Profile") { openURLString(p.profile, with: openURL) }
                        .disabled((p.profile ?? "").isEmpty)
                }
                .buttonStyle(.bordered)
                HStack(alignment: .top, spacing: 12) {
                    stat(d.viewsLabel(key), \.views)
                    stat("Followers", \.followers)
                    stat("Interactions", \.interactions)
                    stat("Watch h", \.watchH)
                }
                if let n = noteLine {
                    Label(n, systemImage: cur?.partial == true ? "hourglass" : "info.circle")
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }

    private func stat(_ label: String, _ f: KeyPath<DashWeekly, Double?>) -> some View {
        let v: Double? = cur?[keyPath: f]
        var dv: Double?
        if let v, let o = prev?[keyPath: f] { dv = v - o }
        return VStack(alignment: .leading, spacing: 2) {
            Text(Fmt.compact(v)).font(.system(size: 22, weight: .semibold, design: .rounded)).monospacedDigit()
            Text(Fmt.delta(dv) ?? " ").font(.caption).foregroundStyle(DashStyle.deltaColor(dv))
            Text(label).font(.caption).foregroundStyle(.secondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private func dashNiceMax(_ v: Double) -> Double {
    if v <= 0 { return 1 }
    let p = pow(10, floor(log10(v)))
    let f = v / p
    let n: Double = f <= 1 ? 1 : (f <= 2 ? 2 : (f <= 2.5 ? 2.5 : (f <= 5 ? 5 : 10)))
    return n * p
}
