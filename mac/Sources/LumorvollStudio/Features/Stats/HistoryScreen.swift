import SwiftUI

private struct HistoryDetailKey: Hashable {
    let id: Int?
    let range: String
    let tick: Int
}

struct HistoryScreen: View {
    @Environment(AppModel.self) private var model
    @State private var store = HistoryStore.shared
    @Remembered("history.query") private var query = ""

    var body: some View {
        Group {
            if model.api == nil {
                ConnectServerView()
            } else {
                main
            }
        }
        .navigationTitle("History")
        .navigationSubtitle("Server readings per post")
        .task(id: model.refreshTick) { await store.load(api: model.api) }
    }

    private var main: some View {
        MasterDetail {
            picker
        } detail: {
            detailPane
        }
        .background { AmbientBackground() }
        .searchable(text: $query, placement: .toolbar, prompt: "Search title or platform")
        .overlay(alignment: .top) {
            if case .failed(let m) = store.state {
                ErrorBanner(message: m) { Task { await store.load(api: model.api) } }
            }
        }
    }

    // MARK: Picker

    private var picker: some View {
        List(store.filtered(query), selection: $store.selectedID) { p in
            HistoryPickRow(post: p)
        }
        .listStyle(.inset)
        .scrollContentBackground(.hidden)
        .scrollEdgeEffectStyle(.soft, for: .top)
        .rememberScroll("history", ready: !store.filtered(query).isEmpty)
        .overlay {
            if store.filtered(query).isEmpty {
                if store.state == .loading || store.state == .idle {
                    SkeletonList(rows: 6)
                } else if store.posts.isEmpty {
                    ContentUnavailableView("No posts yet", systemImage: "chart.xyaxis.line",
                                           description: Text("Posts show up here once the server has collected them."))
                } else {
                    ContentUnavailableView.search(text: query)
                }
            }
        }
    }

    // MARK: Detail

    @ViewBuilder
    private var detailPane: some View {
        if let id = store.selectedID {
            HistoryDetailView(store: store, postID: id)
        } else {
            ContentUnavailableView("Pick a post", systemImage: "chart.xyaxis.line",
                                   description: Text("See how its numbers grew over time."))
        }
    }
}

private struct HistoryPickRow: View {
    let post: APIPost
    var body: some View {
        HStack(spacing: 10) {
            PlatformGlyph(key: post.platform, size: 20)
            VStack(alignment: .leading, spacing: 2) {
                Text(post.displayTitle).font(.body.weight(.medium)).lineLimit(2)
                Text(ContentFmt.postMeta(post)).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
        }
        .padding(.vertical, 4)
        .tag(post.id)
    }
}

// MARK: - Detail

private struct HistoryDetailView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.openURL) private var openURL
    let store: HistoryStore
    let postID: Int

    private var listed: APIPost? { store.posts.first { $0.id == postID } }
    private var post: APIPost? {
        if let d = store.detail, d.id == postID { return d }
        return nil
    }

    var body: some View {
        @Bindable var store = store
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                header(post ?? listed)
                if let p = post {
                    content(for: p)
                } else if let e = store.detailError {
                    ErrorBanner(message: e) { Task { await load() } }
                } else {
                    SkeletonList(rows: 3)
                }
            }
            .padding(20)
            .frame(maxWidth: 920, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
        .safeAreaInset(edge: .top) {
            HStack {
                GlassChips(options: ContentFmt.ranges, selection: $store.range, label: { ContentFmt.rangeLabel($0) })
                Spacer()
            }
            .padding(.horizontal, 20).padding(.vertical, 8)
        }
        .task(id: HistoryDetailKey(id: postID, range: store.range, tick: model.refreshTick)) { await load() }
    }

    private func load() async {
        await store.loadDetail(api: model.api, id: postID, range: store.range)
    }

    // Header

    @ViewBuilder
    private func header(_ p: APIPost?) -> some View {
        if let p {
            HStack(alignment: .top, spacing: 14) {
                PlatformGlyph(key: p.platform, size: 34)
                VStack(alignment: .leading, spacing: 4) {
                    Text(p.displayTitle)
                        .font(.system(size: 26, weight: .bold, design: .rounded))
                        .fixedSize(horizontal: false, vertical: true)
                    Text(ContentFmt.postMeta(p)).font(.callout).foregroundStyle(.secondary)
                }
                Spacer(minLength: 8)
                if p.url != nil {
                    Button { openURLString(p.url, with: openURL) } label: { Label("Open post", systemImage: "arrow.up.right.square") }
                        .buttonStyle(.glass)
                }
            }
        }
    }

    // Body

    @ViewBuilder
    private func content(for p: APIPost) -> some View {
        let metrics = p.historyMetrics
        if metrics.isEmpty {
            ContentUnavailableView("No readings in this range", systemImage: "chart.xyaxis.line",
                                   description: Text("The server has not stored a reading for this post yet."))
        } else {
            let metric = metrics.contains(store.metric) ? store.metric : metrics[0]
            let pts = p.historyPoints(metric)
            let win = contentWindow(pts, range: store.range, serverTime: p.serverTime)
                ?? (Date().addingTimeInterval(-3600), Date())
            if metrics.count > 1 { metricChips(metrics, selected: metric) }
            chartCard(p, metric: metric, pts: pts, window: win)
            barsCard(p, metric: metric, pts: pts, window: win)
            if let last = pts.last {
                Text("Last reading: " + last.t.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).hour().minute()))
                    .font(.caption).foregroundStyle(.secondary)
            }
        }
    }

    private func metricChips(_ metrics: [HistoryMetric], selected: HistoryMetric) -> some View {
        GlassChips(options: metrics, selection: Binding(get: { selected }, set: { store.metric = $0 }), label: { $0.label })
            .padding(.vertical, 2)
    }

    private func rangeText() -> String {
        store.range == "all" ? "all time" : "last " + ContentFmt.rangeLabel(store.range)
    }

    private func chartCard(_ p: APIPost, metric: HistoryMetric, pts: [ContentPoint], window: (Date, Date)) -> some View {
        let inWin = pts.filter { $0.t >= window.0 && $0.t <= window.1 }
        var gain: Double? = nil
        if inWin.count >= 2, let a = inWin.first, let b = inWin.last { gain = b.v - a.v }
        let color = Platform.color(p.platform)
        let line = ContentLine(key: metric.rawValue, label: metric.label, color: color, metric: metric.rawValue, points: pts)
        return Card {
            VStack(alignment: .leading, spacing: 10) {
                Text("\(metric.label) · total, \(rangeText())").font(.headline)
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(Fmt.compact(inWin.last?.v ?? pts.last?.v))
                        .font(.system(size: 34, weight: .bold, design: .rounded))
                        .monospacedDigit()
                        .contentTransition(.numericText())
                    if let g = ContentFmt.gain(gain) {
                        Text(g + (store.range == "all" ? " overall" : " in " + ContentFmt.rangeLabel(store.range)))
                            .font(.callout.weight(.medium))
                            .foregroundStyle((gain ?? 0) >= 0 ? Brand.tealText : Color.red)
                    }
                }
                ContentTimeChart(lines: [line], from: window.0, to: window.1, height: 260, area: true)
            }
        }
    }

    private func barsCard(_ p: APIPost, metric: HistoryMetric, pts: [ContentPoint], window: (Date, Date)) -> some View {
        let barFrom = max(window.0, window.1.addingTimeInterval(-7 * 86400))
        let hb = historyHourBars(p, metric: metric, points: pts, from: barFrom, to: window.1)
        let color = Platform.color(p.platform)
        return Card {
            VStack(alignment: .leading, spacing: 10) {
                Text("\(metric.label) gained per hour" + (barFrom > window.0 ? " (last 7 d)" : "")).font(.headline)
                if hb.bars.isEmpty {
                    Text("Not enough readings in this period.").font(.callout).foregroundStyle(.secondary)
                } else {
                    ContentHourBarsChart(bars: hb.bars, peak: hb.peak, color: color)
                    if let peak = hb.peak {
                        Label("Picked up: " + ContentFmt.hourLabel(peak.start) + " (" + (ContentFmt.gain(peak.gain) ?? "–") + "/h)",
                              systemImage: "flame")
                            .font(.callout.weight(.semibold))
                            .foregroundStyle(color)
                    } else {
                        Text("No gain in this period.").font(.callout).foregroundStyle(.secondary)
                    }
                }
            }
        }
    }
}
