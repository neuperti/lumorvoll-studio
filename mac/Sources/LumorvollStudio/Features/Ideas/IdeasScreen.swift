import SwiftUI

struct IdeasScreen: View {
    @Environment(AppModel.self) private var model
    @State private var store = IdeasStore.shared
    @State private var editing: IdeasEditTarget?
    @State private var confirmDelete = false

    var body: some View {
        Group {
            if !store.hasKey && store.items.isEmpty {
                ConnectServerView()
            } else {
                MasterDetail { listPane } detail: { detailPane }
            }
        }
        .navigationTitle("Ideas")
        .navigationSubtitle(subtitle)
        .searchable(text: $store.query, placement: .toolbar, prompt: "Search ideas")
        .toolbar { toolbarContent }
        .overlay(alignment: .top) {
            if let m = store.message {
                ErrorBanner(message: m) {
                    store.message = nil
                    Task { await store.load(api: model.api) }
                }
                .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
        .sheet(item: $editing) { target in
            IdeasEditorSheet(idea: target.idea, store: store)
        }
        .confirmationDialog(deleteTitle, isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { store.delete(ids: store.selectedIdeas.map(\.id)) }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("This cannot be undone.")
        }
        .task(id: model.refreshTick) {
            store.onVisit()
            NewBadges.shared.markIdeasSeen(store.items)
            await store.load(api: model.api)
            NewBadges.shared.markIdeasSeen(store.items)
        }
        .onChange(of: store.items) { _, items in NewBadges.shared.markIdeasSeen(items) }
        .onChange(of: store.section) { _, _ in
            let ids = Set(store.visible.map(\.id))
            store.selection = store.selection.intersection(ids)
        }
    }

    private var subtitle: String {
        store.state == .loading ? "Loading…" : "\(store.items.count) ideas"
    }

    private var deleteTitle: String {
        store.selection.count > 1 ? "Delete \(store.selection.count) ideas?" : "Delete this idea?"
    }

    // MARK: List

    private var listPane: some View {
        VStack(spacing: 0) {
            GlassChips(options: IdeasSection.allCases, selection: $store.section, symbol: { $0 == .all ? allChipSymbol : nil }) { s in
                "\(s.title) \(store.count(s))"
            }
            .padding(.horizontal, 10).padding(.vertical, 8)
            listContent.pagerPage()
        }
        .swipeFilters(IdeasSection.allCases, selection: $store.section)
        .background { AmbientBackground() }
        .overlay(alignment: .bottom) {
            if store.selection.count > 1 {
                SelectionBar(count: store.selection.count, onClose: { store.selection = [] }) { barActions }
            }
        }
        .animation(.smooth, value: store.selection.count > 1)
    }

    @ViewBuilder private var listContent: some View {
        let rows = store.visible
        if rows.isEmpty {
            if store.state == .loading {
                SkeletonList(rows: 6)
                Spacer(minLength: 0)
            } else {
                emptyView
            }
        } else {
            List(selection: $store.selection) {
                ForEach(rows) { idea in
                    IdeasRow(idea: idea, section: store.section == .all ? store.section(of: idea) : store.section)
                        .tag(idea.id)
                        .contextMenu { rowMenu(for: idea) }
                }
            }
            .listStyle(.inset)
            .scrollContentBackground(.hidden)
            .scrollEdgeEffectStyle(.soft, for: .top)
            .rememberScroll("ideas.\(store.section)", ready: !rows.isEmpty)
            .onDeleteCommand { if !store.selection.isEmpty { confirmDelete = true } }
            .safeAreaPadding(.bottom, store.selection.count > 1 ? 60 : 0)
        }
    }

    @ViewBuilder private var emptyView: some View {
        if store.items.isEmpty {
            ContentUnavailableView("No ideas yet", systemImage: "lightbulb",
                                   description: Text("Ideas from your Video ideas tool appear here after its next run. Press ⌘N to add your own."))
        } else if !store.query.isEmpty {
            ContentUnavailableView.search(text: store.query)
        } else {
            ContentUnavailableView("Nothing here", systemImage: "tray", description: Text("Pick another list above."))
        }
    }

    @ViewBuilder private var barActions: some View {
        if store.section == .archive {
            BarAction(title: "Restore", symbol: "arrow.uturn.backward") { store.board(ids: Array(store.selection), action: "restore") }
        } else {
            if store.section != .pinned {
                BarAction(title: "Pin", symbol: "pin") { store.board(ids: Array(store.selection), action: "pin") }
            }
            if store.section != .backlog {
                BarAction(title: "Backlog", symbol: "tray.full") { store.board(ids: Array(store.selection), action: "backlog") }
            }
            BarAction(title: "Discard", symbol: "xmark.bin", role: .destructive) { store.board(ids: Array(store.selection), action: "discard") }
        }
    }

    @ViewBuilder private func rowMenu(for idea: Idea) -> some View {
        let ids: [Int] = store.selection.contains(idea.id) ? Array(store.selection) : [idea.id]
        let sec = store.section(of: idea)
        if sec == .archive {
            Button("Restore", systemImage: "arrow.uturn.backward") { store.board(ids: ids, action: "restore") }
        } else {
            if sec == .pinned {
                Button("Unpin", systemImage: "pin.slash") { store.board(ids: ids, action: "unpin") }
            } else {
                Button("Pin", systemImage: "pin") { store.board(ids: ids, action: "pin") }
            }
            if sec != .backlog {
                Button("Backlog", systemImage: "tray.full") { store.board(ids: ids, action: "backlog") }
            }
            Button("Discard", systemImage: "xmark.bin", role: .destructive) { store.board(ids: ids, action: "discard") }
        }
        Divider()
        if ids.count == 1 {
            Button("Edit…", systemImage: "pencil") { editing = IdeasEditTarget(idea: idea) }
        }
        Button("Delete", systemImage: "trash", role: .destructive) {
            store.selection = Set(ids)
            confirmDelete = true
        }
    }

    // MARK: Detail

    @ViewBuilder private var detailPane: some View {
        if let idea = store.singleSelected {
            IdeasDetailView(idea: idea, section: store.section(of: idea))
                .id(idea.id)
        } else if store.selection.count > 1 {
            ContentUnavailableView("\(store.selection.count) ideas selected", systemImage: "checkmark.circle",
                                   description: Text("Use the bar below to pin, move or discard them."))
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background { AmbientBackground() }
        } else {
            ContentUnavailableView("Select an idea", systemImage: "lightbulb",
                                   description: Text("Its research and notes show up here."))
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background { AmbientBackground() }
        }
    }

    // MARK: Toolbar

    @ToolbarContentBuilder private var toolbarContent: some ToolbarContent {
        ToolbarItemGroup(placement: .primaryAction) {
            if let idea = store.singleSelected {
                let sec = store.section(of: idea)
                if sec == .archive {
                    Button { store.board(ids: [idea.id], action: "restore") } label: { Label("Restore", systemImage: "arrow.uturn.backward") }
                        .help("Restore from archive")
                } else {
                    if sec == .pinned {
                        Button { store.board(ids: [idea.id], action: "unpin") } label: { Label("Unpin", systemImage: "pin.slash") }
                            .help("Unpin")
                    } else {
                        Button { store.board(ids: [idea.id], action: "pin") } label: { Label("Pin", systemImage: "pin") }
                            .help("Pin")
                    }
                    if idea.boardState == "none" {
                        Button { store.board(ids: [idea.id], action: "backlog") } label: { Label("Backlog", systemImage: "tray.full") }
                            .help("Move to backlog")
                    }
                    Button { store.board(ids: [idea.id], action: "discard") } label: { Label("Discard", systemImage: "xmark.bin") }
                        .help("Discard")
                }
                Button { editing = IdeasEditTarget(idea: idea) } label: { Label("Edit", systemImage: "pencil") }
                    .help("Edit idea")
                Button { confirmDelete = true } label: { Label("Delete", systemImage: "trash") }
                    .help("Delete idea")
            }
            Button { editing = IdeasEditTarget(idea: nil) } label: { Label("New idea", systemImage: "plus") }
                .keyboardShortcut("n", modifiers: .command)
                .help("New idea (⌘N)")
        }
    }
}
