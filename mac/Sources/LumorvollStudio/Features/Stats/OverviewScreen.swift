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
                    DashLiveStrip(platforms: live.sorted { Platform.before($0.platform, $1.platform) })
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(weekTitle).font(.system(size: 26, weight: .bold, design: .rounded))
                    Text("Totals across platforms, change vs previous week").font(.callout).foregroundStyle(.secondary)
                }
                kpiGrid
                let analyst = model.analyst(fallback: d.analyst)
                if !analyst.isEmpty { DashAnalystCard(analyst: analyst) }
                DashChartCard(d: d, metric: $metric, log: $log)
                Text("Platforms").font(.title2.weight(.semibold)).padding(.top, 4)
                ForEach(d.platformKeys, id: \.self) { k in
                    DashPlatformCard(d: d, key: k)
                }
            }
            .padding(24)
            .frame(maxWidth: 1100)
            .onGeometryChange(for: CGFloat.self) { $0.size.width - 48 } action: { contentWidth = $0 }
            .frame(maxWidth: .infinity)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
    }

    @State private var contentWidth: CGFloat = 1000
    private var kpiColumns: Int { contentWidth >= 5 * 170 ? 5 : 3 }

    private var kpiGrid: some View {
        VStack(alignment: .leading, spacing: 10) {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 14), count: kpiColumns), spacing: 14) {
                tile(.views)
                tile(.followers)
                newFollowersTile
                tile(.interactions)
                tile(.watch)
            }
            Text("Followers: total now, and the net change since last week. New followers: follows the platforms report for this week. Instagram also counts people who unfollowed again, so it can be far above the net change.")
                .font(.caption).foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func tile(_ m: DashMetric) -> some View {
        let k = d.kpi(m)
        return StatTile(label: m.label,
                        value: m == .watch ? Fmt.compact(k.total) + " h" : Fmt.compact(k.total),
                        detail: Fmt.delta(k.change).map { $0 + " vs prev. week" },
                        symbol: symbol(m))
    }

    /// Follows the platforms report for the latest week (sum of followers_gained).
    private var newFollowersTile: some View {
        func sum(_ w: String?) -> Double? {
            let v = d.weekly.filter { $0.week == w }.compactMap(\.followersGained)
            return v.isEmpty ? nil : v.reduce(0, +)
        }
        let now = sum(d.latest), prev = sum(d.previousWeek)
        let change: Double? = (now != nil && prev != nil) ? now! - prev! : nil
        return StatTile(label: "New followers", value: Fmt.compact(now),
                        detail: Fmt.delta(change).map { $0 + " vs prev. week" },
                        symbol: "person.badge.plus")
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
                Text("Live followers").font(.headline)
                Text("from the server, change in the last 24 h and 7 days").font(.caption).foregroundStyle(.secondary)
            }
            // Equal tiles across the full width; they wrap instead of running off the edge.
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 10)], spacing: 10) {
                ForEach(platforms) { p in tile(p) }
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
            VStack(alignment: .leading, spacing: 0) {
                Text(Fmt.compact(p.followers))
                    .font(.system(size: 24, weight: .semibold, design: .rounded)).monospacedDigit()
                Label("followers", systemImage: "person.2")
                    .font(.caption2).foregroundStyle(.secondary)
                    .labelStyle(.titleAndIcon)
            }
            .accessibilityElement(children: .combine)
            HStack(spacing: 10) {
                change("24 h", p.change24h?.followers)
                change("7 d", p.change7d?.followers)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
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
    @Environment(AppModel.self) private var model
    @AppStorage("overviewBucket") private var bucketRaw = OverviewBucket.weekly.rawValue
    @AppStorage("overviewRange") private var rangeRaw = OverviewRange.all.rawValue
    @State private var hidden: Set<String> = []
    @State private var selected: String?
    @State private var server: OverviewSeries?
    @State private var loadError: String?
    @State private var loading = false

    private var bucket: OverviewBucket { OverviewBucket(rawValue: bucketRaw) ?? .weekly }
    private var range: OverviewRange { OverviewRange(rawValue: rangeRaw) ?? .all }
    /// ISO weeks overlapping the range (all of them for All).
    private var weeks: [String] {
        let all = d.chartWeeks
        guard let secs = range.seconds else { return all }
        let from = Date().addingTimeInterval(-secs)
        let kept = all.filter { w in ISOWeek.interval(w).map { $0.end > from } ?? true }
        return kept.isEmpty ? Array(all.suffix(1)) : kept
    }
    /// Days asked of the server: the range, or for All the weeks shown × 7; 7…120 (48 h: 2).
    private var days: Int {
        // Days are whole Berlin days, so 48 h of hours needs 3 (trimmed to the last 48 buckets).
        if range == .h48 && bucket == .hourly { return 3 }
        if let n = range.days { return min(n, 120) }
        return min(max(d.chartWeeks.count * 7, 7), 120)
    }

    // MARK: Data

    /// x labels and one series per platform for the current mode and metric.
    private var chartData: (labels: [String], series: [DashSeries]) {
        if bucket == .weekly { return (weeks.map { dashWeekLabel($0) }, weeklySeries) }
        guard let srv = server else { return ([], []) }
        // Drop leading buckets where no platform has any reading yet (server readings start 14 Dec);
        // 48 h hourly keeps only the last 48 hours.
        let n = srv.buckets.count
        var first = (range == .h48 && bucket == .hourly) ? max(0, n - 48) : 0
        while first < n && !srv.series.contains(where: { s in
            [DashMetric.views, .interactions, .watch, .followers].contains { m in
                let v = s.values(m)
                return v.map { first < $0.count && $0[first] != nil } ?? false
            }
        }) { first += 1 }
        let labels = srv.buckets[first...].map(OverviewSeriesFmt.label)
        let series: [DashSeries] = srv.series.compactMap { ps in
            guard let vals = ps.values(metric) else { return nil }
            var pts: [DashPoint] = []
            var last: Double?
            for i in first..<min(n, vals.count) {
                var v = vals[i]
                if metric == .followers {
                    if v == nil { v = last } else { last = v }
                }
                if let v { pts.append(DashPoint(platform: ps.platform, week: OverviewSeriesFmt.label(srv.buckets[i]), value: v)) }
            }
            return pts.isEmpty ? nil : DashSeries(key: ps.platform, name: d.platformName(ps.platform), points: pts)
        }
        return (labels, series.sorted { Platform.before($0.key, $1.key) })
    }

    private var weeklySeries: [DashSeries] {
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

    /// In Daily/Hourly a metric without any data in the answer is greyed out.
    private func metricDisabled(_ m: DashMetric) -> Bool {
        guard bucket != .weekly, let srv = server else { return false }
        return !srv.series.contains { ($0.values(m) ?? []).contains { $0 != nil } }
    }

    private struct LoadKey: Hashable { let bucket: OverviewBucket; let days: Int; let tick: Int }

    private var rangeBinding: Binding<OverviewRange> {
        Binding(get: { range }, set: { r in
            if r.days != range.days { server = nil }
            selected = nil
            rangeRaw = r.rawValue
        })
    }

    private func load(force: Bool) async {
        guard bucket != .weekly else { return }
        guard let api = model.api else { loadError = "Daily and hourly numbers need the server key (Settings)."; return }
        loading = server == nil
        defer { loading = false }
        do {
            server = try await OverviewSeriesCache.shared.get(api: api, bucket: bucket, days: days, force: force)
            loadError = nil
        } catch {
            if Task.isCancelled { return }
            loadError = error.localizedDescription
        }
    }

    private func scaled(_ v: Double) -> Double { log ? log10(max(v, 0) + 1) : v }

    // MARK: View

    var body: some View {
        let data = chartData
        let visible = data.series.filter { !hidden.contains($0.key) }
        Card {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .center, spacing: 14) {
                    Picker("Period", selection: Binding(get: { bucket }, set: { b in
                        server = nil
                        selected = nil
                        bucketRaw = b.rawValue
                    })) {
                        ForEach(OverviewBucket.allCases) { Text($0.title).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    .fixedSize()
                    GlassChips(options: OverviewRange.allCases, selection: rangeBinding) { $0.label }
                }
                HStack(alignment: .top) {
                    GlassChips(options: DashMetric.allCases, selection: $metric, disabled: metricDisabled) { $0.label }
                    Spacer()
                    Toggle("Log scale", isOn: $log.animation(.smooth)).toggleStyle(.switch).controlSize(.small)
                }
                if bucket != .weekly && server == nil && loadError == nil {
                    ProgressView().frame(maxWidth: .infinity, minHeight: 320)
                } else if let e = loadError, bucket != .weekly {
                    ErrorBanner(message: e) { Task { await load(force: true) } }
                } else if data.series.isEmpty {
                    Text("No readable \(metric.label.lowercased()) data yet.")
                        .foregroundStyle(.secondary).frame(maxWidth: .infinity, minHeight: 200)
                } else {
                    chart(visible, labels: data.labels)
                    legend(data.series)
                    if bucket != .weekly, let first = data.labels.first {
                        Text(note(first)).font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
        }
        .task(id: LoadKey(bucket: bucket, days: days, tick: model.refreshTick)) { await load(force: false) }
        .onChange(of: server?.buckets.count) { _, _ in
            if metricDisabled(metric), let m = DashMetric.allCases.first(where: { !metricDisabled($0) }) { metric = m }
        }
    }

    private func note(_ first: String) -> String {
        let per = bucket == .hourly ? "hour" : "day"
        let lead = metric == .followers ? "Followers per \(per)" : "Gained per \(per)"
        return "\(lead) · from the server's own readings, which start \(first)"
    }

    /// At most `maxLabels` evenly spaced labels on the x axis.
    private func axisLabels(_ labels: [String]) -> [String] {
        guard bucket != .weekly, labels.count > bucket.maxLabels else { return labels }
        let step = max(Int((Double(labels.count) / Double(bucket.maxLabels)).rounded(.up)), 1)
        // Start half a step in, so the first and last labels are not cut off at the chart's edges.
        return stride(from: step / 2, to: labels.count, by: step).map { labels[$0] }
    }

    private func chart(_ visible: [DashSeries], labels: [String]) -> some View {
        let rawMax = visible.flatMap { $0.points }.map { $0.value }.max() ?? 0
        let decades = max(1, Int(ceil(log10(rawMax + 1))))
        let top: Double = log ? Double(decades) : dashNiceMax(rawMax)
        let ticks: [Double] = log ? (0...decades).map { Double($0) } : (0...4).map { top * Double($0) / 4 }
        let markers = labels.count <= 40
        let smooth: InterpolationMethod = bucket == .weekly ? .catmullRom : .monotone
        return Chart {
            ForEach(visible) { s in
                ForEach(s.points) { p in
                    AreaMark(x: .value("Period", p.week), y: .value("Value", scaled(p.value)),
                             series: .value("Platform", s.key), stacking: .unstacked)
                        .foregroundStyle(LinearGradient(colors: [Platform.color(s.key).opacity(0.22), Platform.color(s.key).opacity(0.0)],
                                                        startPoint: .top, endPoint: .bottom))
                        .interpolationMethod(smooth)
                    LineMark(x: .value("Period", p.week), y: .value("Value", scaled(p.value)),
                             series: .value("Platform", s.key))
                        .foregroundStyle(Platform.color(s.key))
                        .lineStyle(StrokeStyle(lineWidth: bucket == .hourly ? 1.8 : 2.5, lineCap: .round, lineJoin: .round))
                        .interpolationMethod(smooth)
                    if markers {
                        PointMark(x: .value("Period", p.week), y: .value("Value", scaled(p.value)))
                            .foregroundStyle(Platform.color(s.key))
                            .symbolSize(40)
                    }
                }
            }
            if let sel = selected {
                RuleMark(x: .value("Period", sel))
                    .foregroundStyle(.secondary.opacity(0.4))
                    .annotation(position: .top, spacing: 4, overflowResolution: .init(x: .fit(to: .chart), y: .disabled)) {
                        callout(sel, visible)
                    }
            }
        }
        .chartXScale(domain: labels)
        .chartYScale(domain: 0...top)
        .chartXSelection(value: $selected)
        .chartXAxis {
            AxisMarks(values: axisLabels(labels)) { _ in
                AxisGridLine()
                AxisValueLabel()
            }
        }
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

    private func callout(_ x: String, _ visible: [DashSeries]) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(bucket == .weekly ? "W" + x.replacingOccurrences(of: "W", with: "") : x).font(.caption.weight(.semibold))
            ForEach(visible) { s in
                if let p = s.points.first(where: { $0.week == x }) {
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
