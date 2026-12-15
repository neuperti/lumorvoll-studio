import SwiftUI
import AppKit

// MARK: - Screen

struct ContentScreen: View {
    @Environment(AppModel.self) private var model
    /// Item to scroll to once it is in the list ("Show in Content").
    @State private var scrollTarget: Int?
    @State private var store = ContentStore.shared
    @Remembered("content.query") private var query = ""
    @Remembered("content.sort") private var sort: ContentSort = .newest
    @Remembered("content.single") private var singlePlatform = false
    @Remembered("content.kind") private var kind: String? = nil
    @Remembered("content.selection") private var selection = Set<Int>()
    @State private var showHidden = false

    var body: some View {
        Group {
            if model.api == nil {
                ConnectServerView()
            } else {
                main
            }
        }
        .navigationTitle("Content")
        .navigationSubtitle(subtitle)
        .task(id: model.refreshTick) { await store.load(api: model.api) }
        .onAppear { takePending() }
        .onChange(of: model.pendingContentID) { _, _ in takePending() }
    }

    /// Selects the item another screen asked for ("Show in Content").
    private func takePending() {
        guard let id = model.pendingContentID else { return }
        model.pendingContentID = nil
        kind = nil
        query = ""
        singlePlatform = false
        selection = [id]
        scrollTarget = id
    }

    private var subtitle: String {
        store.rows.isEmpty ? "" : "\(store.rows.count) items"
    }

    private var visibleRows: [ContentRow] {
        contentFilterSort(store.rows, query: query, sort: sort, singlePlatform: singlePlatform, kind: kind)
    }

    private var main: some View {
        VStack(spacing: 0) {
            if model.overview?.youtubeConnection?.expired == true {
                ContentExpiredBanner()
            }
            MasterDetail {
                listPane
            } detail: {
                detailPane
            }
        }
        .background { AmbientBackground() }
        .searchable(text: $query, placement: .toolbar, prompt: "Search titles")
        .toolbar { toolbarItems }
        .sheet(isPresented: $showHidden) { ContentHiddenSheet(store: store) }
        .overlay(alignment: .top) {
            if let m = store.message {
                ErrorBanner(message: m) { store.message = nil }
            } else if case .failed(let m) = store.state {
                ErrorBanner(message: m) { Task { await store.load(api: model.api) } }
            }
        }
        .overlay(alignment: .bottom) { undoToast }
    }

    @ToolbarContentBuilder
    private var toolbarItems: some ToolbarContent {
        ToolbarItem(placement: .primaryAction) {
            Menu {
                Picker("Sort", selection: $sort) {
                    ForEach(ContentSort.allCases, id: \.self) { Text($0.label).tag($0) }
                }
                .pickerStyle(.inline)
                Divider()
                Toggle("Single platform only", isOn: $singlePlatform)
            } label: {
                Label("Sort and filter", systemImage: "line.3.horizontal.decrease")
            }
            .help("Sort and filter")
        }
        ToolbarItem(placement: .primaryAction) {
            Button { showHidden = true } label: { Label("Hidden items", systemImage: "eye.slash") }
                .help("Hidden items")
        }
    }

    // MARK: List

    private var listPane: some View {
        ScrollViewReader { proxy in
            list
                .onChange(of: ScrollKey(target: scrollTarget, rows: visibleRows.count)) { _, k in
                    guard let id = k.target, visibleRows.contains(where: { $0.id == id }) else { return }
                    withAnimation(.smooth) { proxy.scrollTo(id, anchor: .center) }
                    scrollTarget = nil
                }
        }
    }

    private struct ScrollKey: Equatable { let target: Int?; let rows: Int }

    private var list: some View {
        List(visibleRows, selection: $selection) { row in
            ContentRowView(row: row)
        }
        .listStyle(.inset)
        .scrollContentBackground(.hidden)
        .scrollEdgeEffectStyle(.soft, for: .top)
        .rememberScroll("content.\(kind ?? "all")", ready: !visibleRows.isEmpty)
        .pagerPage()
        .contextMenu(forSelectionType: Int.self) { ids in
            if !ids.isEmpty {
                Button("Hide", systemImage: "eye.slash") { hide(ids) }
            }
        }
        .onDeleteCommand { hide(selection) }
        .safeAreaInset(edge: .top) { filterChips }
        .swipeFilters(kindOptions, selection: $kind)
        .overlay { listPlaceholder }
        .overlay(alignment: .bottom) {
            if selection.count > 1 {
                SelectionBar(count: selection.count, onClose: { withAnimation(.smooth) { selection = [] } }) {
                    BarAction(title: "Hide", symbol: "eye.slash") { hide(selection) }
                    BarAction(title: "Select all", symbol: "checkmark.circle") {
                        selection = Set(visibleRows.map { $0.id })
                    }
                }
            }
        }
        .animation(.smooth, value: selection.count > 1)
    }

    private var kindCounts: [String: Int] {
        Dictionary(grouping: store.rows, by: { ContentKind.of($0.item.kind) }).mapValues(\.count)
    }

    /// Swipe order of the kind filter: all kinds first, then each kind present.
    private var kindOptions: [String?] {
        let counts = kindCounts
        return [nil] + ContentKind.all.filter { (counts[$0] ?? 0) > 0 || kind == $0 }.map { Optional($0) }
    }

    /// Kind filter (tap again to show all) plus the single-platform chip, floating in Liquid Glass above the list.
    private var filterChips: some View {
        let counts = kindCounts
        let kinds = ContentKind.all.filter { (counts[$0] ?? 0) > 0 || kind == $0 }
        return GlassEffectContainer(spacing: 6) {
                FlowLayout(spacing: 6) {
                    let allOn = kind == nil
                    Button {
                        withAnimation(.smooth(duration: 0.3)) { kind = nil }
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: allChipSymbol)
                            Text("All").font(.callout.weight(allOn ? .semibold : .regular))
                            Text("\(store.rows.count)").font(.caption.weight(.semibold)).monospacedDigit().foregroundStyle(.secondary)
                        }
                        .padding(.horizontal, 11).padding(.vertical, 6)
                    }
                    .buttonStyle(.plain)
                    .glassEffect(allOn ? .regular.tint(Brand.teal.opacity(0.55)) : .regular, in: .capsule)
                    .help("All kinds")
                    ForEach(kinds, id: \.self) { k in
                        let on = kind == k
                        Button {
                            withAnimation(.smooth(duration: 0.3)) { kind = on ? nil : k }
                        } label: {
                            HStack(spacing: 5) {
                                Image(systemName: ContentKind.symbol(k)).foregroundStyle(on ? Color.primary : ContentKind.color(k))
                                Text(ContentKind.label(k)).font(.callout.weight(on ? .semibold : .regular))
                                Text("\(counts[k] ?? 0)").font(.caption.weight(.semibold)).monospacedDigit().foregroundStyle(.secondary)
                            }
                            .padding(.horizontal, 11).padding(.vertical, 6)
                        }
                        .buttonStyle(.plain)
                        .glassEffect(on ? .regular.tint(ContentKind.color(k).opacity(0.45)) : .regular, in: .capsule)
                        .help(on ? "Show all kinds" : "Only \(ContentKind.label(k).lowercased())s")
                    }
                    if singlePlatform {
                        Button {
                            withAnimation(.smooth) { singlePlatform = false }
                        } label: {
                            Label("Single platform", systemImage: "xmark")
                                .font(.callout.weight(.medium))
                                .padding(.horizontal, 12).padding(.vertical, 6)
                        }
                        .buttonStyle(.plain)
                        .glassEffect(.regular.tint(Brand.teal.opacity(0.5)), in: .capsule)
                        .help("Items whose posts all sit on one platform: candidates for merging")
                    }
                }
                .padding(.horizontal, 12).padding(.vertical, 6)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private var listPlaceholder: some View {
        if visibleRows.isEmpty {
            if store.state == .loading || store.state == .idle {
                SkeletonList(rows: 6)
            } else if store.rows.isEmpty {
                ContentUnavailableView("No content yet", systemImage: "square.grid.2x2",
                                       description: Text("Posts show up here once the server has collected them."))
            } else if singlePlatform && query.isEmpty && kind == nil {
                ContentUnavailableView("Nothing on a single platform", systemImage: "square.on.square",
                                       description: Text("Every content item has posts on more than one platform."))
            } else if query.isEmpty {
                ContentUnavailableView("Nothing here", systemImage: "line.3.horizontal.decrease",
                                       description: Text("No \(kind.map { ContentKind.label($0).lowercased() } ?? "content") matches these filters."))
            } else {
                ContentUnavailableView.search(text: query)
            }
        }
    }

    private func hide(_ ids: Set<Int>) {
        guard !ids.isEmpty else { return }
        withAnimation(.smooth) {
            store.hideContent(Array(ids), api: model.api)
            selection.subtract(ids)
        }
    }

    // MARK: Detail

    @ViewBuilder
    private var detailPane: some View {
        if selection.count == 1, let id = selection.first, let item = store.item(id) {
            ContentDetailView(store: store, item: item).id(item.id)
                .id(id)
        } else if selection.count > 1 {
            ContentUnavailableView("\(selection.count) items selected", systemImage: "checkmark.circle",
                                   description: Text("Hide them with the bar below, or pick one to see its details."))
        } else {
            ContentUnavailableView("Pick a content item", systemImage: "square.grid.2x2",
                                   description: Text("Views, likes and watch time across all platforms."))
        }
    }

    // MARK: Undo toast

    @ViewBuilder
    private var undoToast: some View {
        if let u = store.undo {
            HStack(spacing: 12) {
                Text(u.text).font(.callout)
                Button("Undo") { withAnimation(.smooth) { store.performUndo(api: model.api) } }
                    .buttonStyle(.glassProminent)
            }
            .padding(.leading, 18).padding(.trailing, 8).padding(.vertical, 8)
            .glassEffect(.regular, in: .capsule)
            .padding(.bottom, 22)
            .transition(.move(edge: .bottom).combined(with: .opacity))
            .task(id: u.seq) {
                try? await Task.sleep(for: .seconds(7))
                if store.undo?.seq == u.seq { withAnimation(.smooth) { store.undo = nil } }
            }
        }
    }
}

struct ContentExpiredBanner: View {
    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
            Text("YouTube connection expired, reconnect on setup.php").font(.callout)
            Spacer()
        }
        .padding(.horizontal, 16).padding(.vertical, 8)
        .background(.orange.opacity(0.14))
    }
}

// MARK: - Row

private struct ContentRowView: View {
    let row: ContentRow

    var body: some View {
        let k = row.item.kind
        HStack(spacing: 12) {
            ContentKindTile(kind: k)
            VStack(alignment: .leading, spacing: 4) {
                Text(ContentKind.label(k).uppercased())
                    .font(.caption2.weight(.bold))
                    .tracking(0.8)
                    .foregroundStyle(ContentKind.color(k))
                Text(row.item.title)
                    .font(.body.weight(.semibold))
                    .lineLimit(2)
                HStack(spacing: 6) {
                    ForEach(ContentKind.platformsWithMissing(k, present: row.platforms, planned: row.item.planned), id: \.key) { p in
                        if p.present {
                            PlatformGlyph(key: p.key, size: 13)
                        } else {
                            PlatformGlyph(key: p.key, size: 13, tinted: false)
                                .opacity(0.25)
                                .accessibilityLabel("\(Platform.name(p.key)): not yet")
                                .help("Not on \(Platform.name(p.key)) yet")
                        }
                    }
                }
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 0) {
                Text(Fmt.compact(row.views))
                    .font(.system(size: 22, weight: .bold, design: .rounded))
                    .monospacedDigit()
                Text("views").font(.caption2).foregroundStyle(.secondary)
            }
        }
        .padding(.vertical, 6)
        .contentShape(Rectangle())
    }
}

/// Rounded tile in the kind's colour with its symbol.
struct ContentKindTile: View {
    let kind: String?
    var size: CGFloat = 40
    var body: some View {
        let c = ContentKind.color(kind)
        RoundedRectangle(cornerRadius: size * 0.28, style: .continuous)
            .fill(c.opacity(0.16))
            .frame(width: size, height: size)
            .overlay {
                Image(systemName: ContentKind.symbol(kind))
                    .font(.system(size: size * 0.45, weight: .medium))
                    .foregroundStyle(c)
            }
            .accessibilityLabel(ContentKind.label(kind))
    }
}

// MARK: - Detail

private struct ContentDetailKey: Hashable {
    let id: Int
    let range: String
    let tick: Int
}

private struct ContentMetricItem: Identifiable {
    let value: String
    let label: String
    var id: String { label }
}

struct ContentDetailView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.openURL) private var openURL
    let store: ContentStore
    let item: ContentItem
    @State private var range = "7d"
    @State private var editing = false
    @State private var moving: APIPost?
    /// A post opened from a platform card: its detail replaces the content detail until "back".
    @State private var openPost: Int?
    /// Which tile drives the per-platform bars (Android 2.30).
    @State private var tileMetric: ContentTileMetric = .views

    private var data: ContentDetail? {
        if let d = store.detail, d.id == item.id { return d }
        return nil
    }

    var body: some View {
        if let id = openPost {
            PostDetailView(source: .server(id), backTitle: data?.title ?? item.title,
                           onBack: { withAnimation(.smooth(duration: 0.25)) { openPost = nil } },
                           showContentLink: false)
            .transition(.move(edge: .trailing).combined(with: .opacity))
        } else {
            contentDetail
        }
    }

    private var contentDetail: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                if let d = data {
                    hero(d)
                    tiles(d)
                    ContentMatchesSection(detail: d, store: store, range: range)
                    chartCard(d)
                    ContentWatchCards(rows: contentWatchRows(d.allPosts))
                    platformSections(d)
                } else if let e = store.detailError {
                    ErrorBanner(message: e) { Task { await reload() } }
                } else {
                    hero(nil)
                    SkeletonList(rows: 4)
                }
            }
            .padding(20)
            .frame(maxWidth: 920, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
        .safeAreaInset(edge: .top) {
            HStack {
                GlassChips(options: ContentFmt.ranges, selection: $range, label: { ContentFmt.rangeLabel($0) })
                Spacer()
            }
            .padding(.horizontal, 20).padding(.vertical, 8)
        }
        .task(id: ContentDetailKey(id: item.id, range: range, tick: model.refreshTick)) { await reload() }
        .sheet(isPresented: $editing) { ContentEditSheet(store: store, item: item) }
        .sheet(item: $moving) { p in
            ContentMoveSheet(store: store, post: p, currentID: item.id) { target in
                Task { await store.movePost(p, to: target, api: model.api, reloadDetail: item.id, range: range) }
            }
        }
    }

    private func reload() async {
        await store.loadDetail(api: model.api, id: item.id, range: range)
    }

    // Hero

    private func hero(_ d: ContentDetail?) -> some View {
        let posts = d?.allPosts ?? []
        let platforms = contentAggregate(posts).platforms.map { $0.platform }
        let first = posts.compactMap { $0.publishedDate }.min()
        return VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 12) {
                Text(d?.title ?? item.title)
                    .font(.system(size: 32, weight: .bold, design: .rounded))
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 8)
                Button { editing = true } label: { Label("Edit", systemImage: "pencil") }
                    .buttonStyle(.glass)
                    .help("Rename, change kind, notes")
            }
            HStack(spacing: 14) {
                Label(item.kindLabel, systemImage: ContentKind.symbol(d?.kind ?? item.kind))
                    .font(.callout.weight(.medium))
                    .padding(.horizontal, 10).padding(.vertical, 4)
                    .background(Brand.teal.opacity(0.16), in: .capsule)
                if let first {
                    Label("First published " + first.formatted(.dateTime.day().month(.abbreviated).year()), systemImage: "calendar")
                        .font(.callout).foregroundStyle(.secondary)
                }
                if d != nil {
                    Label("\(platforms.count) platform\(platforms.count == 1 ? "" : "s")", systemImage: "square.stack")
                        .font(.callout).foregroundStyle(.secondary)
                }
                PlatformRow(keys: platforms, size: 16)
            }
            if let n = d?.notes ?? item.notes, !n.isEmpty {
                Text(n).font(.callout).foregroundStyle(.secondary).textSelection(.enabled)
            }
        }
    }

    // Tiles

    private func tiles(_ d: ContentDetail) -> some View {
        let agg = contentAggregate(d.allPosts)
        let w = contentWatch(d.allPosts)
        var watchDetail: String? = nil
        if let p = w.pct { watchDetail = (w.estimated ? "≈ " : "") + Fmt.percent(p) + " watched" }
        return VStack(alignment: .leading, spacing: 14) {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 170), spacing: 12)], spacing: 12) {
                ForEach(ContentTileMetric.allCases) { m in
                    let on = tileMetric == m
                    Button {
                        withAnimation(.smooth(duration: 0.25)) { tileMetric = m }
                    } label: {
                        StatTile(label: m.label, value: Fmt.compact(m.total(agg)), symbol: m.symbol, tint: m.tint)
                            .background(on ? m.tint.opacity(0.12) : .clear, in: .rect(cornerRadius: 18))
                            .overlay {
                                if on { RoundedRectangle(cornerRadius: 18).strokeBorder(m.tint, lineWidth: 2) }
                            }
                            .contentShape(.rect(cornerRadius: 18))
                    }
                    .buttonStyle(.plain)
                    .help("\(m.label) per platform")
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
                StatTile(label: "Watch time", value: Fmt.watchTime(minutes: w.minutes), detail: watchDetail, symbol: "clock", tint: .indigo)
            }
            ContentPerPlatformCard(platforms: agg.platforms, metric: tileMetric)
        }
    }

    // Chart

    private func chartCard(_ d: ContentDetail) -> some View {
        let lines = contentPlatformSeries(d.allPosts)
        let all = lines.flatMap { $0.points }
        let win = contentWindow(all, range: range, serverTime: d.serverTime)
        return Card {
            VStack(alignment: .leading, spacing: 12) {
                Text("Over time").font(.headline)
                if let win {
                    ContentTimeChart(lines: lines, from: win.0, to: win.1, height: 240, area: lines.count == 1)
                } else {
                    Text("No readings in this range.").foregroundStyle(.secondary)
                }
            }
        }
    }

    // Platforms

    private func platformSections(_ d: ContentDetail) -> some View {
        let posts = d.allPosts
        let agg = contentAggregate(posts)
        return VStack(alignment: .leading, spacing: 14) {
            if posts.isEmpty {
                Text("No posts linked to this content.").foregroundStyle(.secondary)
            }
            ForEach(tileMetric.sorted(agg.platforms)) { pa in
                let ps = posts.filter { $0.platform == pa.platform }.sorted { ($0.publishedAt ?? "") > ($1.publishedAt ?? "") }
                platformCard(pa, ps)
            }
        }
    }

    private func platformCard(_ pa: ContentPlatformAgg, _ ps: [APIPost]) -> some View {
        Card(padding: 0) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 10) {
                    PlatformGlyph(key: pa.platform, size: 24)
                    VStack(alignment: .leading, spacing: 0) {
                        Text(Platform.name(pa.platform)).font(.headline)
                        Text("\(pa.posts) post\(pa.posts == 1 ? "" : "s")").font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    let m = tileMetric.countable(pa.platform) ? tileMetric : .likes
                    VStack(alignment: .trailing, spacing: 0) {
                        Text(Fmt.compact(m.value(pa)))
                            .font(.system(size: 24, weight: .bold, design: .rounded)).monospacedDigit()
                        Text(m.label.lowercased()).font(.caption).foregroundStyle(.secondary)
                    }
                }
                .padding(16)
                ForEach(ps) { p in
                    Divider().padding(.top, 12)
                    ContentPostRow(post: p, onDetail: { withAnimation(.smooth(duration: 0.25)) { openPost = p.id } },
                                   onOpen: { openURLString(p.url, with: openURL) },
                                   onHide: { withAnimation(.smooth) { store.hidePost(p, api: model.api) } },
                                   onMove: { moving = p },
                                   onSplit: {
                                       Task { await store.movePost(p, to: nil, api: model.api, reloadDetail: item.id, range: range) }
                                   })
                }
                Spacer().frame(height: 4)
            }
        }
    }
}

// MARK: - Per-platform bars

/// The content tiles that choose the per-platform bars.
enum ContentTileMetric: String, CaseIterable, Identifiable {
    case views, likes, comments
    var id: String { rawValue }
    var label: String {
        switch self {
        case .views: return "Views"
        case .likes: return "Likes"
        case .comments: return "Comments"
        }
    }
    var symbol: String {
        switch self {
        case .views: return "eye"
        case .likes: return "heart"
        case .comments: return "bubble.left"
        }
    }
    var tint: Color {
        switch self {
        case .views: return Brand.teal
        case .likes: return Brand.pink
        case .comments: return .orange
        }
    }
    func value(_ p: ContentPlatformAgg) -> Double {
        switch self {
        case .views: return p.views
        case .likes: return p.likes
        case .comments: return p.comments
        }
    }
    func total(_ a: ContentAgg) -> Double {
        switch self {
        case .views: return a.views
        case .likes: return a.likes
        case .comments: return a.comments
        }
    }
    /// Mastodon and Pixelfed count no views.
    func countable(_ platform: String) -> Bool { self != .views || Platform.countsViews(platform) }
    /// Highest first; platforms that don't count this metric last.
    func sorted(_ ps: [ContentPlatformAgg]) -> [ContentPlatformAgg] {
        ps.sorted { a, b in
            let ca = countable(a.platform), cb = countable(b.platform)
            if ca != cb { return ca }
            let va = value(a), vb = value(b)
            return va != vb ? va > vb : Platform.before(a.platform, b.platform)
        }
    }
}

/// "<Metric> per platform": one bar per platform, sorted by the metric chosen in the tiles.
private struct ContentPerPlatformCard: View {
    let platforms: [ContentPlatformAgg]
    let metric: ContentTileMetric

    var body: some View {
        let rows = metric.sorted(platforms)
        let maxV = rows.filter { metric.countable($0.platform) }.map { metric.value($0) }.max() ?? 0
        let anyUncounted = rows.contains { !metric.countable($0.platform) }
        if !rows.isEmpty {
            Card {
                VStack(alignment: .leading, spacing: 10) {
                    Text("\(metric.label) per platform").font(.headline)
                    ForEach(rows) { r in
                        let counted = metric.countable(r.platform)
                        HStack(spacing: 10) {
                            PlatformGlyph(key: r.platform, size: 18, tinted: counted, color: counted ? nil : .secondary)
                            Text(Platform.name(r.platform)).frame(width: 96, alignment: .leading)
                                .foregroundStyle(counted ? .primary : .secondary)
                            GeometryReader { g in
                                ZStack(alignment: .leading) {
                                    Capsule().fill(.quaternary)
                                    if counted && maxV > 0 {
                                        Capsule().fill(Platform.color(r.platform))
                                            .frame(width: max(6, g.size.width * CGFloat(metric.value(r) / maxV)))
                                    }
                                }
                            }
                            .frame(height: 8)
                            Text(counted ? Fmt.compact(metric.value(r)) : "no views")
                                .font(counted ? .callout.weight(.semibold) : .callout)
                                .foregroundStyle(counted ? .primary : .secondary)
                                .monospacedDigit()
                                .frame(minWidth: 72, alignment: .trailing)
                        }
                    }
                    if anyUncounted {
                        Text(Platform.noViewsNote).font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .animation(.smooth(duration: 0.3), value: metric)
        }
    }
}

// MARK: - Post row

private struct ContentPostRow: View {
    let post: APIPost
    let onDetail: () -> Void
    let onOpen: () -> Void
    let onHide: () -> Void
    let onMove: () -> Void
    let onSplit: () -> Void
    @State private var hovering = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                PlatformGlyph(key: post.platform, size: 16)
                Text(ContentFmt.capitalized(post.type) ?? "Post").font(.subheadline.weight(.semibold))
                if let d = post.durationS, d > 0 {
                    Text(Fmt.duration(seconds: d)).font(.caption).foregroundStyle(.secondary)
                }
                if post.linkSource == "manual" {
                    Text("linked by hand").font(.caption2).foregroundStyle(.secondary)
                        .padding(.horizontal, 6).padding(.vertical, 2).background(.quaternary, in: .capsule)
                }
                Spacer()
                if post.url != nil {
                    Button(action: onOpen) { Label("Open", systemImage: "arrow.up.right.square") }
                        .buttonStyle(.borderless)
                        .help("Open the post")
                }
                actionsMenu
            }
            if post.publishedAt != nil {
                Text("Published " + Fmt.dateTime(post.publishedAt) + "  ·  " + Fmt.relative(post.publishedAt))
                    .font(.caption).foregroundStyle(.secondary)
            }
            if post.latest == nil {
                Text("No numbers yet").font(.caption).foregroundStyle(.secondary)
            } else {
                grid(mainMetrics)
                if !watchMetrics.isEmpty { grid(watchMetrics) }
            }
        }
        .padding(.horizontal, 16).padding(.top, 12).padding(.bottom, 4)
        .background(hovering ? Color.primary.opacity(0.04) : Color.clear)
        .contentShape(.rect)
        .onTapGesture(perform: onDetail)
        .onHover { hovering = $0 }
        .help("Show this post's details")
        .contextMenu { menuItems }
    }

    private var actionsMenu: some View {
        Menu { menuItems } label: { Image(systemName: "ellipsis.circle") }
            .menuStyle(.borderlessButton)
            .fixedSize()
            .accessibilityLabel("Post actions")
    }

    @ViewBuilder
    private var menuItems: some View {
        Button("Details", systemImage: "chart.xyaxis.line", action: onDetail)
        Button("Open", systemImage: "arrow.up.right.square", action: onOpen).disabled(post.url == nil)
        Button("Copy link", systemImage: "link") {
            if let u = post.url {
                NSPasteboard.general.clearContents()
                NSPasteboard.general.setString(u, forType: .string)
            }
        }
        .disabled(post.url == nil)
        Divider()
        Button("Move to another content item…", systemImage: "arrow.right.square", action: onMove)
        Button("Split into own item", systemImage: "rectangle.split.2x1", action: onSplit)
        Divider()
        Button("Hide post", systemImage: "eye.slash", role: .destructive, action: onHide)
    }

    private func grid(_ items: [ContentMetricItem]) -> some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 92), alignment: .leading)], alignment: .leading, spacing: 8) {
            ForEach(items) { m in
                VStack(alignment: .leading, spacing: 0) {
                    Text(m.value).font(.system(.body, design: .rounded).weight(.semibold)).monospacedDigit()
                    Text(m.label).font(.caption2).foregroundStyle(.secondary)
                }
            }
        }
    }

    private var mainMetrics: [ContentMetricItem] {
        guard let l = post.latest else { return [] }
        var out: [ContentMetricItem] = []
        let pairs: [(String, Double?)] = [("views", l.views), ("likes", l.likes), ("comments", l.comments),
                                          ("shares", l.shares), ("saves", l.saves), ("reach", l.reach)]
        for (k, v) in pairs {
            if k == "views" && !Platform.countsViews(post.platform) { continue }
            if let v { out.append(ContentMetricItem(value: Fmt.compact(v), label: k)) }
        }
        return out
    }

    private var watchMetrics: [ContentMetricItem] {
        guard let l = post.latest else { return [] }
        var out: [ContentMetricItem] = []
        if let m = l.watchMinutes { out.append(ContentMetricItem(value: Fmt.watchTime(minutes: m), label: "watched")) }
        if let s = l.avgViewDurationS ?? l.avgWatchMs.map({ $0 / 1000 }) {
            out.append(ContentMetricItem(value: Fmt.duration(seconds: s), label: "avg view"))
        }
        if let p = l.avgViewPct {
            out.append(ContentMetricItem(value: Fmt.percent(p), label: "viewed"))
        } else if let e = post.estViewPct {
            out.append(ContentMetricItem(value: "≈ " + Fmt.percent(e), label: "viewed (est.)"))
        }
        if l.subsGained != nil || l.subsLost != nil {
            out.append(ContentMetricItem(value: "+\(Int(l.subsGained ?? 0)) / −\(Int(l.subsLost ?? 0))", label: "subs"))
        }
        // The server sends the skip rate as a fraction or already as a percent.
        if let s = l.skipRate { out.append(ContentMetricItem(value: Fmt.percent(skipPercent(s)), label: "skipped")) }
        return out
    }
}

// MARK: - Edit sheet

struct ContentEditSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let store: ContentStore
    let item: ContentItem
    @State private var title = ""
    @State private var kind = "other"
    @State private var notes = ""
    @State private var saving = false
    @State private var error: String?

    var body: some View {
        VStack(spacing: 0) {
            Form {
                Section("Content item") {
                    TextField("Title", text: $title)
                    Picker("Kind", selection: $kind) {
                        ForEach(ContentKind.all, id: \.self) { k in
                            Label(ContentKind.label(k), systemImage: ContentKind.symbol(k)).tag(k)
                        }
                    }
                }
                Section("Notes") {
                    TextEditor(text: $notes).frame(minHeight: 90)
                }
                if let error { Text(error).foregroundStyle(.red) }
            }
            .formStyle(.grouped)
            HStack {
                Spacer()
                Button("Cancel") { dismiss() }.keyboardShortcut(.cancelAction)
                Button("Save") { save() }
                    .buttonStyle(.glassProminent)
                    .keyboardShortcut(.defaultAction)
                    .disabled(saving || title.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            .padding(16)
        }
        .frame(width: 460, height: 420)
        .onAppear {
            title = item.title
            kind = item.kind ?? "other"
            notes = item.notes ?? ""
        }
    }

    private func save() {
        saving = true
        Task {
            let e = await store.saveItem(id: item.id, title: title.trimmingCharacters(in: .whitespaces), kind: kind, notes: notes, api: model.api)
            saving = false
            if let e { error = e } else { dismiss() }
        }
    }
}

// MARK: - Move sheet

struct ContentMoveSheet: View {
    @Environment(\.dismiss) private var dismiss
    let store: ContentStore
    let post: APIPost
    let currentID: Int
    let onPick: (Int) -> Void
    @State private var query = ""

    private var items: [ContentItem] {
        let q = query.trimmingCharacters(in: .whitespaces)
        return store.content
            .filter { $0.id != currentID && (q.isEmpty || $0.title.localizedCaseInsensitiveContains(q)) }
            .sorted { ($0.updatedAt ?? "") > ($1.updatedAt ?? "") }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Move post to…").font(.title3.weight(.semibold))
            HStack(spacing: 6) {
                PlatformGlyph(key: post.platform, size: 14)
                Text(post.displayTitle).font(.callout).foregroundStyle(.secondary).lineLimit(1)
            }
            TextField("Search content items", text: $query)
                .textFieldStyle(.roundedBorder)
            List(items) { c in
                Button {
                    onPick(c.id)
                    dismiss()
                } label: {
                    HStack {
                        Label(c.title, systemImage: ContentKind.symbol(c.kind)).lineLimit(1)
                        Spacer()
                        Text(c.kindLabel).font(.caption).foregroundStyle(.secondary)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            .overlay { if items.isEmpty { ContentUnavailableView("No items", systemImage: "magnifyingglass") } }
            HStack {
                Spacer()
                Button("Cancel") { dismiss() }.keyboardShortcut(.cancelAction)
            }
        }
        .padding(18)
        .frame(width: 440, height: 480)
    }
}

// MARK: - Hidden items

struct ContentHiddenSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let store: ContentStore
    @State private var selection = Set<String>()

    private var allKeys: [String] {
        store.hiddenContent.map { "c:\($0.id)" } + store.hiddenPosts.map { "p:\($0.id)" }
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("Hidden items").font(.title3.weight(.semibold))
                Spacer()
                Button("Done") { dismiss() }.keyboardShortcut(.cancelAction)
            }
            .padding(16)
            List(selection: $selection) {
                if !store.hiddenContent.isEmpty {
                    Section("Content") {
                        ForEach(store.hiddenContent) { c in
                            Label(c.title, systemImage: ContentKind.symbol(c.kind)).lineLimit(1).tag("c:\(c.id)")
                        }
                    }
                }
                if !store.hiddenPosts.isEmpty {
                    Section("Posts") {
                        ForEach(store.hiddenPosts) { p in
                            HStack(spacing: 8) {
                                PlatformGlyph(key: p.platform, size: 16)
                                VStack(alignment: .leading, spacing: 0) {
                                    Text(p.displayTitle).lineLimit(1)
                                    Text(ContentFmt.postMeta(p)).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                }
                            }
                            .tag("p:\(p.id)")
                        }
                    }
                }
            }
            .overlay {
                if store.hiddenLoading && allKeys.isEmpty {
                    ProgressView()
                } else if allKeys.isEmpty {
                    ContentUnavailableView("Nothing hidden", systemImage: "eye", description: Text(store.hiddenError ?? "Hidden content and posts show up here."))
                }
            }
            HStack(spacing: 10) {
                Button("Select all") { selection = Set(allKeys) }.disabled(allKeys.isEmpty)
                Spacer()
                Text("\(selection.count) selected").foregroundStyle(.secondary).monospacedDigit()
                Button("Unhide") {
                    let keys = selection
                    selection = []
                    Task { await store.unhide(keys: keys, api: model.api) }
                }
                .buttonStyle(.glassProminent)
                .disabled(selection.isEmpty)
            }
            .padding(16)
        }
        .frame(width: 520, height: 520)
        .task { await store.loadHidden(api: model.api) }
    }
}
