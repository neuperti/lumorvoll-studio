import SwiftUI

struct CommentsScreen: View {
    @Environment(AppModel.self) private var model
    @State private var store = CommentsStore.shared
    /// Still loading after 12 s: offer Retry instead of skeleton rows forever.
    @State private var slow = false

    var body: some View {
        Group {
            if model.api == nil {
                ConnectServerView()
            } else {
                content
            }
        }
        .navigationTitle("Comments")
        .navigationSubtitle(subtitle)
        .task(id: model.refreshTick) { await store.load(api: model.api) }
        .task(id: store.state) {
            slow = false
            guard store.state == .loading || store.state == .idle, store.comments.isEmpty else { return }
            try? await Task.sleep(for: .seconds(12))
            if !Task.isCancelled, store.comments.isEmpty { slow = true }
        }
        .task(id: store.hasInFlight) {
            guard store.hasInFlight else { return }
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(30))
                if Task.isCancelled { break }
                await store.reloadOutbox()
            }
        }
    }

    private var subtitle: String { "\(store.visible.count) shown" }

    private var modeBinding: Binding<Bool> {
        Binding(get: { store.unansweredOnly }, set: { v in
            store.unansweredOnly = v
            Task { await store.load(api: model.api) }
        })
    }

    private var platformBinding: Binding<String> {
        Binding(get: { store.platform ?? "all" }, set: { store.platform = $0 == "all" ? nil : $0 })
    }

    private var content: some View {
        MasterDetail {
            listPane
        } detail: {
            detailPane
        }
        .background { AmbientBackground() }
        .overlay(alignment: .top) {
            if case .failed(let msg) = store.state {
                ErrorBanner(message: msg) { Task { await store.load(api: model.api) } }
            }
        }
        .overlay(alignment: .bottom) { toastView }
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button {
                    Task { await store.mark(store.selection, .answered, model: model) }
                } label: { Label("Mark answered", systemImage: "checkmark.circle") }
                .keyboardShortcut("a", modifiers: [.command, .shift])
                .disabled(store.selection.isEmpty)
                .help("Mark answered (Command-Shift-A)")
            }
            ToolbarItem(placement: .primaryAction) {
                Button { model.refresh() } label: { Label("Refresh", systemImage: "arrow.clockwise") }
            }
        }
    }

    // MARK: List

    private var filterBar: some View {
        VStack(alignment: .leading, spacing: 8) {
            GlassChips(options: [true, false], selection: modeBinding) { $0 ? "Unanswered" : "All" }
            if store.platformsPresent.count > 1 {
                platformChips
            }
        }
        .padding(.horizontal, 12).padding(.vertical, 8)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var platformChips: some View {
        GlassEffectContainer(spacing: 6) {
            FlowLayout(spacing: 6) {
                platformChip(key: "all")
                ForEach(store.platformsPresent, id: \.self) { platformChip(key: $0) }
            }
        }
    }

    private func platformChip(key: String) -> some View {
        let on = (store.platform ?? "all") == key
        return Button {
            withAnimation(.smooth(duration: 0.3)) { platformBinding.wrappedValue = key }
        } label: {
            Group {
                if key == "all" {
                    Label("All", systemImage: allChipSymbol).labelStyle(.titleAndIcon)
                        .font(.callout.weight(on ? .semibold : .regular))
                }
                else { PlatformGlyph(key: key, size: 15, tinted: !on) }
            }
            .padding(.horizontal, 12).padding(.vertical, 6)
        }
        .buttonStyle(.plain)
        .glassEffect(on ? .regular.tint(Brand.teal.opacity(0.55)) : .regular, in: .capsule)
        .accessibilityLabel(key == "all" ? "All platforms" : Platform.name(key))
    }

    private var listPane: some View {
        listStack.swipeFilters(["all"] + store.platformsPresent, selection: platformBinding)
    }

    private var listStack: some View {
        VStack(spacing: 0) {
            filterBar
            listBody.pagerPage()
        }
    }

    @ViewBuilder private var listBody: some View {
        if (store.state == .loading || store.state == .idle) && store.comments.isEmpty {
            VStack(spacing: 12) {
                if slow {
                    VStack(spacing: 8) {
                        Text("The server is taking longer than usual.").font(.callout).foregroundStyle(.secondary)
                        Button("Try again") { Task { await store.load(api: model.api) } }
                            .buttonStyle(.bordered)
                    }
                    .padding(.top, 16)
                }
                SkeletonList()
                Spacer(minLength: 0)
            }
        } else if store.visible.isEmpty {
            ContentUnavailableView(store.unansweredOnly ? "All caught up" : "No comments",
                                   systemImage: "bubble.left.and.bubble.right",
                                   description: Text(store.unansweredOnly ? "No unanswered comments." : "Nothing to show."))
        } else {
            commentList
        }
    }

    private var commentList: some View {
        List(selection: $store.selection) {
            ForEach(store.visible) { c in
                CommentsRow(comment: c, pill: store.outboxPill(for: c.id), showUnanswered: !store.unansweredOnly)
                    .tag(c.id)
                    .contextMenu { rowMenu(c) }
            }
        }
        .listStyle(.inset)
        .scrollContentBackground(.hidden)
        .scrollEdgeEffectStyle(.soft, for: .top)
        .rememberScroll("comments", ready: !store.visible.isEmpty)
        .animation(.smooth, value: store.visible.map { $0.id })
        .onDeleteCommand { Task { await store.mark(store.selection, .hidden, model: model) } }
        .overlay(alignment: .bottom) {
            if store.selection.count > 1 {
                SelectionBar(count: store.selection.count, onClose: { store.selection = [] }) {
                    BarAction(title: "Mark answered", symbol: "checkmark.circle") {
                        Task { await store.mark(store.selection, .answered, model: model) }
                    }
                    BarAction(title: "Hide", symbol: "eye.slash") {
                        Task { await store.mark(store.selection, .hidden, model: model) }
                    }
                    BarAction(title: "Like", symbol: "heart") {
                        Task { await store.likeAll(store.selection, model: model) }
                    }
                }
            }
        }
    }

    @ViewBuilder private func rowMenu(_ c: Comment) -> some View {
        let ids: Set<Int> = store.selection.contains(c.id) ? store.selection : [c.id]
        Button("Mark answered") { Task { await store.mark(ids, .answered, model: model) } }
        Button("Hide", role: .destructive) { Task { await store.mark(ids, .hidden, model: model) } }
        if c.canLike ?? false {
            Button(c.liked ? "Unlike" : "Like") { Task { await store.toggleLike(c.id, model: model) } }
        }
    }

    // MARK: Detail

    @ViewBuilder private var detailPane: some View {
        if store.selection.count == 1, let id = store.selection.first, let c = store.comment(id: id) {
            CommentsDetail(comment: c, store: store).id(c.id)
        } else if store.selection.count > 1 {
            ContentUnavailableView("\(store.selection.count) comments selected", systemImage: "checkmark.circle",
                                   description: Text("Use the bar below the list."))
        } else {
            ContentUnavailableView("Select a comment", systemImage: "bubble.left.and.bubble.right")
        }
    }

    @ViewBuilder private var toastView: some View {
        if let t = store.toast {
            Text(t)
                .font(.callout)
                .padding(.horizontal, 16).padding(.vertical, 10)
                .glassEffect(.regular.tint(.red.opacity(0.15)), in: .capsule)
                .padding(.bottom, 24)
                .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}
