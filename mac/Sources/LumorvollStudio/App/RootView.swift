import SwiftUI

/// Sidebar (Liquid Glass, provided by NavigationSplitView on macOS 26) plus the selected screen.
struct RootView: View {
    @Environment(AppModel.self) private var model
    private let badges = NewBadges.shared

    var body: some View {
        @Bindable var model = model
        NavigationSplitView {
            List(selection: $model.destination) {
                ForEach(Destination.main) { row($0) }
                Section("Stats") {
                    ForEach(Destination.stats) { row($0) }
                }
                Section("Inbox") {
                    ForEach(Destination.inbox) { row($0) }
                }
                Section("Stage") {
                    ForEach(Destination.stage) { row($0) }
                }
            }
            .listStyle(.sidebar)
            .navigationSplitViewColumnWidth(min: 190, ideal: 220, max: 280)
            .safeAreaInset(edge: .bottom) { ServerStatus().padding(10) }
        } detail: {
            NavigationStack {
                screen(for: model.destination ?? .home)
                    .id(model.destination)
            }
        }
        .task(id: model.refreshTick) {
            await model.loadOverview()
            await model.loadAnalyst()
            await refreshBadges()
            // Load comments in the background so the Comments screen opens with them already there.
            await CommentsStore.shared.load(api: model.api)
        }
        .task {
            // Keep the sidebar badges fresh.
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(300))
                await model.loadOverview()
                await model.loadAnalyst()
                await refreshBadges()
                await CommentsStore.shared.load(api: model.api)
            }
        }
        .onChange(of: model.destination) { _, _ in markOnScreen() }
        // Desktop widgets link here: lumorvoll-studio://<section>[/<id>].
        .onOpenURL { url in openLink(url) }
    }

    private func openLink(_ url: URL) {
        guard url.scheme == "lumorvoll-studio", let host = url.host(), let d = Destination(rawValue: host) else { return }
        let id = Int(url.lastPathComponent)
        switch d {
        case .gigs: if let id { ScreenMemory.shared.values["gigs.selection"] = Optional(id) }
        case .formats: if let id { ScreenMemory.shared.values["formats.selection"] = Set([id]) }
        case .comments:
            if let id {
                let s = CommentsStore.shared
                s.platform = nil; s.unansweredOnly = true; s.selection = [id]; s.focusReply = id
            }
        default: break
        }
        model.destination = d
    }

    private func refreshBadges() async {
        await badges.refresh(api: model.api)
        markOnScreen()
    }

    /// What is on screen counts as seen, also when new items arrive while it is open.
    private func markOnScreen() {
        switch model.destination {
        case .ideas: badges.markIdeasSeen()
        case .formats: badges.markFormatsSeen()
        default: break
        }
    }

    /// Blue count of new, not yet looked-at items (ideas, formats); comments keep the system badge.
    private func newCount(_ d: Destination) -> Int {
        switch d {
        case .ideas: return badges.newIdeas
        case .formats: return badges.newFormats
        default: return 0
        }
    }

    private func row(_ d: Destination) -> some View {
        let n = newCount(d)
        return HStack {
            Label(d.title, systemImage: d.symbol)
            if n > 0 {
                Spacer(minLength: 4)
                BlueCountBadge(count: n)
            }
        }
        // The badge must sit inside the tag: a .badge added after .tag hid the tag from the
        // List, so clicking the Comments row did not select it.
        .badge(d == .comments ? model.unanswered : 0)
        .tag(d)
    }

    @ViewBuilder
    private func screen(for d: Destination) -> some View {
        switch d {
        case .home: HomeScreen()
        case .content: ContentScreen()
        case .overview: OverviewScreen()
        case .upcoming: UpcomingScreen()
        case .history: HistoryScreen()
        case .posts: PostsScreen()
        case .comments: CommentsScreen()
        case .ideas: IdeasScreen()
        case .gigs: GigsScreen()
        case .formats: FormatsScreen()
        }
    }
}

/// Small server status line at the bottom of the sidebar.
struct ServerStatus: View {
    @Environment(AppModel.self) private var model
    @Environment(\.openSettings) private var openSettings

    var body: some View {
        Button { openSettings() } label: {
            HStack(spacing: 8) {
                Circle().fill(color).frame(width: 8, height: 8)
                VStack(alignment: .leading, spacing: 1) {
                    Text(title).font(.caption.weight(.semibold))
                    Text(subtitle).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 10).padding(.vertical, 7)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .glassEffect(.regular, in: .rect(cornerRadius: 12))
        .help("Server settings")
    }

    private var color: Color {
        if !model.hasKey { return .gray }
        if model.overviewError != nil { return .orange }
        if model.overview?.youtubeConnection?.expired == true { return .yellow }
        return .green
    }
    private var title: String {
        if !model.hasKey { return "Not connected" }
        if model.overviewError != nil { return "Server unreachable" }
        if model.overview?.youtubeConnection?.expired == true { return "YouTube needs reconnect" }
        return "Connected"
    }
    private var subtitle: String {
        if let c = model.overview?.lastCron?.finishedAt { return "Collected " + Fmt.relative(c) }
        return URL(string: model.server)?.host() ?? model.server
    }
}
