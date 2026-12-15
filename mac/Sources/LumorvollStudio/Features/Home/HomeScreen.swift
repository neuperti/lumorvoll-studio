import SwiftUI

/// The first tab: what matters right now, as a board of widgets the user arranges (iPadOS style).
struct HomeScreen: View {
    @Environment(AppModel.self) private var model
    @State private var store = HomeStore()
    @AppStorage(HomeWidgetGlass.key) private var glass = false
    @State private var layout = HomeLayoutStore.shared
    private let dash = DashShared.store

    private var taskID: String { "\(model.refreshTick)|\(model.shareLink)|\(model.hasKey)" }

    var body: some View {
        let data = dash.data
        TimelineView(.everyMinute) { ctx in
            HomeContent(now: ctx.date, store: store, dash: data)
                // Today's posts are checked against the server's posts every minute.
                .task(id: "\(Int(ctx.date.timeIntervalSince1970 / 60))|\(model.refreshTick)") {
                    await PostsIndex.shared.refreshIfStale(api: model.api, tick: model.refreshTick)
                }
        }
        .background { HomeBackgroundView() }
        .navigationTitle("Home")
        .toolbar {
            if layout.editing {
                ToolbarItem {
                    Button { layout.showBackground.toggle() } label: { Label("Background", systemImage: "photo.on.rectangle.angled") }
                        .help("Choose the Home background")
                        .popover(isPresented: $layout.showBackground, arrowEdge: .bottom) {
                            HomeBackgroundPicker().padding(16).frame(width: 330)
                        }
                }
                ToolbarItem {
                    Toggle(isOn: $glass) { Label("Liquid Glass Widgets", systemImage: "drop.halffull") }
                        .toggleStyle(.button)
                        .help(glass ? "Liquid Glass widgets: on" : "Liquid Glass widgets: off")
                }
                ToolbarItem {
                    Button { layout.showGallery = true } label: { Label("Add Widget", systemImage: "plus") }
                        .help("Add a widget")
                }
                ToolbarItem {
                    Button("Done") { withAnimation { layout.editing = false } }
                        .buttonStyle(.glassProminent)
                        .keyboardShortcut(.return, modifiers: [])
                }
            } else {
                ToolbarItem {
                    Button { withAnimation { layout.editing = true } } label: { Label("Edit Home", systemImage: "square.grid.2x2") }
                        .help("Arrange, resize, add and remove widgets")
                }
            }
        }
        .onExitCommand { if layout.editing { withAnimation { layout.editing = false } } }
        .onDisappear { layout.editing = false }
        .task(id: taskID) {
            async let a: Void = dash.refresh(shareLink: model.shareLink, tick: model.refreshTick)
            async let b: Void = store.load(api: model.api)
            await a
            await b
        }
    }
}

private struct HomeContent: View {
    let now: Date
    let store: HomeStore
    let dash: DashDashboard?
    @Environment(AppModel.self) private var model
    @State private var layout = HomeLayoutStore.shared
    @State private var width: CGFloat = 1000
    /// Visible height of the Home area; the board's cells shrink so the whole layout fits without scrolling.
    @State private var viewport: CGFloat = 0
    @State private var heroHeight: CGFloat = 0
    private static let pad: CGFloat = 20
    private static let spacing: CGFloat = 14

    private var boardHeight: CGFloat? {
        guard viewport > 0 else { return nil }
        return viewport - Self.pad * 2 - heroHeight - Self.spacing
    }
    private let apply = ApplyNextModel.shared

    private var today: String { ISODate.dayString(now) }

    private var data: HomeWidgetData {
        _ = DismissedWarningsStore.shared.version  // redraw after a dismiss
        let index = PostsIndex.shared
        var d = HomeWidgetData(now: now, today: today, loaded: store.loaded, connected: model.api != nil)
        d.dash = dash
        d.plan = dash.map { HomeLogic.todayPlan($0.upcoming, now: now, posts: index.lastLoad == nil ? nil : index.posts) } ?? []
        d.upcoming = dash?.upcoming ?? []
        let comments = CommentsStore.shared.comments.isEmpty ? store.comments : CommentsStore.shared.comments
        if let c = HomeLogic.commentSummary(comments, serverTotal: model.overview?.unansweredComments) {
            d.commentTotal = c.total
            d.commentPerPlatform = c.perPlatform
        }
        d.latestComments = Array(comments.filter { !$0.isAnswered && !$0.isHidden && !$0.isMine }
            .sorted { ($0.createdAt ?? "") > ($1.createdAt ?? "") }.prefix(6))
        d.gigs = Array(store.gigs.filter { $0.gigsIsUpcoming(today) }
            .sorted { ($0.date, $0.startTime ?? "") < ($1.date, $1.startTime ?? "") }.prefix(4))
        d.applyCandidates = ApplySuggester.candidates(store.formats, today: today)
        d.applyPick = apply.pick
        d.deadlines = HomeLogic.deadlines(store.formats, today: today)
        d.analyst = model.analyst(fallback: dash?.analyst ?? []).first
        d.top = HomeLogic.topContent(store.topRows, now: now, n: 5)
        d.pinned = HomeLogic.pinnedIdeas(store.ideas)
        d.ideaCounts = Dictionary(grouping: store.ideas, by: IdeaStage.of).mapValues(\.count)
        d.newIdeas = NewBadges.shared.newIdeas
        d.live = model.overview?.platforms ?? []
        d.newFormats = NewBadges.shared.newFormatList
        return d
    }

    var body: some View {
        let data = self.data
        ScrollView {
            VStack(alignment: .leading, spacing: Self.spacing) {
                hero
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { heroHeight = $0 }
                if model.api == nil && dash == nil {
                    ConnectServerView().padding(.top, 40)
                } else {
                    HomeWidgetBoard(data: data, width: width, available: boardHeight)
                }
            }
            .padding(Self.pad)
            .frame(maxWidth: 1280)
            .onGeometryChange(for: CGFloat.self) { $0.size.width - Self.pad * 2 } action: { width = max($0, 200) }
            .frame(maxWidth: .infinity)
        }
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { viewport = $0 }
        // Edit mode ends with a click anywhere off the widgets (gaps, below the grid, the header), like Done.
        .contentShape(.rect)
        .onTapGesture {
            guard layout.editing, layout.dragging == nil else { return }
            withAnimation(.easeOut(duration: 0.2)) { layout.editing = false }
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
        .task(id: data.applyCandidates.map(\.id)) { await apply.update(data.applyCandidates, today: today) }
        // Desktop widgets: refreshed with the data (written only when something changed).
        .task(id: "\(Int(now.timeIntervalSince1970 / 60))|\(store.loaded)|\(apply.pick?.id ?? 0)|\(data.commentTotal)|\(model.overview?.platforms?.count ?? 0)") {
            DesktopWidgetExport.export(data)
        }
        .task(id: store.loaded) { await HomeWidgetSnapshots.runIfAsked(data: { self.data }, loaded: store.loaded, model: model) }
        .sheet(isPresented: $layout.showGallery) {
            HomeWidgetGallery(data: data, layout: layout).environment(model)
        }
    }

    // MARK: Hero

    /// Compact, so the widgets get the room: greeting and date on one line, the hint below.
    private var hero: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .firstTextBaseline, spacing: 12) {
                Text(HomeLogic.greeting(now))
                    .font(.system(size: 30, weight: .bold, design: .rounded))
                Text(HomeLogic.longDate(now))
                    .font(.system(size: 18, weight: .medium, design: .rounded))
                    .foregroundStyle(Brand.tealText)
                Spacer()
            }
            Text(layout.editing ? "Drag to rearrange · right-click to resize · − to remove" : "What matters right now")
                .foregroundStyle(.secondary)
                .contentTransition(.opacity)
        }
    }
}

// MARK: - Shared rows

/// A tappable row inside a card.
struct HomeRowButton<Label: View>: View {
    let destination: Destination
    @ViewBuilder var label: Label
    @Environment(AppModel.self) private var model
    @State private var hover = false

    var body: some View {
        Button { model.destination = destination } label: {
            label
                .padding(.horizontal, 8).padding(.vertical, 6)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(hover ? AnyShapeStyle(.background.tertiary) : AnyShapeStyle(Color.clear), in: .rect(cornerRadius: 10))
                .contentShape(.rect(cornerRadius: 10))
        }
        .buttonStyle(.plain)
        .onHover { hover = $0 }
    }
}

func homeMuted(_ s: String) -> some View {
    Text(s).font(.callout).foregroundStyle(.secondary)
}

struct HomeCommentRow: View {
    let comment: Comment

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            PlatformGlyph(key: comment.platform, size: 18).padding(.top, 2)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(comment.authorTitle)
                        .font(.callout.weight(.semibold)).lineLimit(1)
                    Spacer(minLength: 4)
                    Text(Fmt.relative(comment.createdAt))
                        .font(.caption).foregroundStyle(.secondary).monospacedDigit()
                }
                Text(comment.text).font(.callout).lineLimit(2)
                    .fixedSize(horizontal: false, vertical: true)
                if let t = comment.postTitle, !t.isEmpty {
                    Text(t).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

/// Plain row with a soft hover background, like HomeRowButton.
struct HomeRowStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        HoverRow(pressed: configuration.isPressed) { configuration.label }
    }

    private struct HoverRow<L: View>: View {
        let pressed: Bool
        @ViewBuilder var label: L
        @State private var hover = false
        var body: some View {
            label
                .padding(.horizontal, 8).padding(.vertical, 6)
                .background(hover || pressed ? AnyShapeStyle(.background.tertiary) : AnyShapeStyle(Color.clear),
                            in: .rect(cornerRadius: 10))
                .contentShape(.rect(cornerRadius: 10))
                .onHover { hover = $0 }
        }
    }
}
