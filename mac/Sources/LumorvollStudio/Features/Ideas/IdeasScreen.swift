import SwiftUI
import UniformTypeIdentifiers

/// Ideas as a board: one column per stage (Inbox → Pinned → Backlog → Archive). Drag cards between columns,
/// use "Move to" in the context menu, ⌘← / ⌘→, or the stage buttons in the inspector.
struct IdeasScreen: View {
    @Environment(AppModel.self) private var model
    @State private var store = IdeasStore.shared
    @State private var editing: IdeasEditTarget?
    @State private var confirmDelete = false
    @Remembered("ideas.sort") private var sort: IdeasBoardSort = .newest
    @Remembered("ideas.archiveOpen") private var archiveOpen = false
    @Remembered("ideas.inspector") private var showInspector = true
    @FocusState private var boardFocused: Bool

    var body: some View {
        Group {
            if !store.hasKey && store.items.isEmpty {
                ConnectServerView()
            } else {
                board
            }
        }
        .navigationTitle("Ideas")
        .navigationSubtitle(subtitle)
        .searchable(text: $store.query, placement: .toolbar, prompt: "Search ideas")
        .toolbar { toolbarContent }
        .inspector(isPresented: inspectorBinding) {
            IdeasInspector(store: store, onEdit: { editing = IdeasEditTarget(idea: $0) }, onDelete: { confirmDelete = true })
                .inspectorColumnWidth(min: 340, ideal: 420, max: 620)
        }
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
            if let idea = target.idea {
                IdeasEditorSheet(idea: idea, store: store)
            } else {
                IdeasQuickAddSheet(store: store)
            }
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
        .onChange(of: store.items) { _, items in
            NewBadges.shared.markIdeasSeen(items)
            let ids = Set(items.map(\.id))
            if !store.selection.isSubset(of: ids) { store.selection = store.selection.intersection(ids) }
        }
    }

    private var subtitle: String {
        store.state == .loading && store.items.isEmpty ? "Loading…" : "\(store.items.count) ideas"
    }

    private var deleteTitle: String {
        store.selection.count > 1 ? "Delete \(store.selection.count) ideas?" : "Delete this idea?"
    }

    /// The inspector shows while something is selected (and the user hasn't closed it).
    private var inspectorBinding: Binding<Bool> {
        Binding(get: { showInspector && !store.selection.isEmpty },
                set: { open in
                    if !open { showInspector = false }
                })
    }

    // MARK: Board

    /// Columns share the width (at least 260 pt each; narrower windows scroll sideways).
    private func columnWidth(_ total: CGFloat) -> CGFloat {
        let open = archiveOpen ? 4 : 3
        let fixed: CGFloat = 32 + 14 * CGFloat(IdeaStage.allCases.count - 1) + (archiveOpen ? 0 : 48)
        return max(260, min(460, (total - fixed) / CGFloat(open)))
    }

    private var board: some View {
        GeometryReader { geo in
            boardScroll(columnWidth(geo.size.width))
        }
    }

    private func boardScroll(_ width: CGFloat) -> some View {
        ScrollView(.horizontal) {
            HStack(alignment: .top, spacing: 14) {
                ForEach(IdeaStage.allCases) { stage in
                    if stage == .archive && !archiveOpen {
                        IdeasCollapsedColumn(stage: stage, count: store.boardCount(stage)) {
                            withAnimation(.smooth) { archiveOpen = true }
                        } onDrop: { ids in store.move(ids: ids, to: stage) }
                    } else {
                        IdeasColumn(stage: stage, cards: store.cards(stage, sort: sort), store: store, width: width,
                                    loading: store.state == .loading && store.items.isEmpty,
                                    onSelect: select, onEdit: { editing = IdeasEditTarget(idea: $0) },
                                    onDelete: { ids in store.selection = Set(ids); confirmDelete = true },
                                    onCollapse: stage == .archive ? { withAnimation(.smooth) { archiveOpen = false } } : nil)
                    }
                }
            }
            .padding(16)
            .frame(maxHeight: .infinity, alignment: .top)
        }
        .scrollIndicators(.automatic)
        .scrollEdgeEffectStyle(.soft, for: .top)
        .background { AmbientBackground() }
        .contentShape(.rect)
        .onTapGesture { store.selection = [] }
        .focusable()
        .focused($boardFocused)
        .focusEffectDisabled()
        .onKeyPress(keys: [.leftArrow, .rightArrow], phases: .down) { press in
            guard press.modifiers.contains(.command), !store.selection.isEmpty else { return .ignored }
            moveSelection(press.key == .leftArrow ? -1 : 1)
            return .handled
        }
        .onKeyPress(.escape) {
            guard !store.selection.isEmpty else { return .ignored }
            store.selection = []
            return .handled
        }
        .onDeleteCommand { if !store.selection.isEmpty { confirmDelete = true } }
    }

    /// Click selects one card, ⌘-click adds or removes it.
    private func select(_ idea: Idea) {
        boardFocused = true
        showInspector = true
        if NSEvent.modifierFlags.contains(.command) {
            if store.selection.contains(idea.id) { store.selection.remove(idea.id) } else { store.selection.insert(idea.id) }
        } else {
            store.selection = [idea.id]
        }
    }

    /// ⌘← / ⌘→: every selected card one column left or right (cards at the edge stay).
    private func moveSelection(_ step: Int) {
        let groups = Dictionary(grouping: store.selectedIdeas, by: IdeaStage.of)
        var moved = false
        for (stage, ideas) in groups {
            guard let target = stage.neighbour(step) else { continue }
            if target == .archive && !archiveOpen { withAnimation(.smooth) { archiveOpen = true } }
            store.move(ids: ideas.map(\.id), to: target)
            moved = true
        }
        if !moved { NSSound.beep() }
    }

    // MARK: Toolbar

    @ToolbarContentBuilder private var toolbarContent: some ToolbarContent {
        ToolbarItemGroup(placement: .primaryAction) {
            Menu {
                Picker("Sort cards", selection: $sort) {
                    ForEach(IdeasBoardSort.allCases) { Text($0.label).tag($0) }
                }
                .pickerStyle(.inline)
                Divider()
                Toggle("Show archive", isOn: Binding(get: { archiveOpen }, set: { v in withAnimation(.smooth) { archiveOpen = v } }))
            } label: {
                Label("Sort", systemImage: "arrow.up.arrow.down")
            }
            .help("Sort the cards in each column")
            Button {
                showInspector.toggle()
            } label: {
                Label("Details", systemImage: "sidebar.right")
            }
            .help("Show or hide the details of the selected idea")
            .disabled(store.selection.isEmpty)
            Button { editing = IdeasEditTarget(idea: nil) } label: { Label("Add idea", systemImage: "plus") }
                .keyboardShortcut("n", modifiers: .command)
                .help("Add an idea (⌘N)")
        }
    }
}

// MARK: - Drag payload

/// Dragged cards travel as "12,15,40" (all selected cards when the dragged one is selected).
private enum IdeasDrag {
    static func payload(_ idea: Idea, selection: Set<Int>) -> String {
        let ids = selection.contains(idea.id) ? Array(selection).sorted() : [idea.id]
        return ids.map(String.init).joined(separator: ",")
    }

    static func ids(_ strings: [String]) -> [Int] {
        strings.flatMap { $0.split(separator: ",").compactMap { Int($0.trimmingCharacters(in: .whitespaces)) } }
    }
}

// MARK: - Column

private struct IdeasColumn: View {
    let stage: IdeaStage
    let cards: [Idea]
    let store: IdeasStore
    let width: CGFloat
    let loading: Bool
    let onSelect: (Idea) -> Void
    let onEdit: (Idea) -> Void
    let onDelete: ([Int]) -> Void
    let onCollapse: (() -> Void)?
    @State private var targeted = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            header
            ScrollView {
                LazyVStack(spacing: 10) {
                    if loading {
                        ForEach(0..<3, id: \.self) { _ in
                            RoundedRectangle(cornerRadius: 14).fill(.quaternary.opacity(0.5)).frame(height: 96)
                        }
                    } else if cards.isEmpty {
                        emptyZone
                    }
                    ForEach(cards) { idea in
                        IdeaBoardCard(idea: idea, isNew: store.isNew(idea), selected: store.selection.contains(idea.id))
                            .onTapGesture { onSelect(idea) }
                            .accessibilityAction { onSelect(idea) }
                            .accessibilityHint("Select to see details. Use Move to in the actions menu to change its stage.")
                            .draggable(IdeasDrag.payload(idea, selection: store.selection)) {
                                IdeasDragPreview(idea: idea, count: store.selection.contains(idea.id) ? store.selection.count : 1)
                            }
                            .contextMenu { menu(idea) }
                    }
                }
                .padding(.bottom, 24)
                .animation(.spring(duration: 0.35, bounce: 0.2), value: cards.map(\.id))
            }
            .scrollIndicators(.never)
        }
        .padding(12)
        .frame(width: width)
        .frame(maxHeight: .infinity, alignment: .top)
        .background(stage.tint.opacity(targeted ? 0.16 : 0.0), in: .rect(cornerRadius: 20))
        .background(.background.secondary.opacity(0.55), in: .rect(cornerRadius: 20))
        .overlay {
            RoundedRectangle(cornerRadius: 20)
                .strokeBorder(targeted ? stage.tint.opacity(0.9) : Color.primary.opacity(0.06), lineWidth: targeted ? 2 : 1)
        }
        .scaleEffect(targeted ? 1.01 : 1)
        .animation(.spring(duration: 0.25, bounce: 0.25), value: targeted)
        .dropDestination(for: String.self) { items, _ in
            let ids = IdeasDrag.ids(items)
            guard !ids.isEmpty else { return false }
            store.move(ids: ids, to: stage)
            return true
        } isTargeted: { targeted = $0 }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 8) {
                Image(systemName: stage.symbol).foregroundStyle(stage.tint)
                Text(stage.title).font(.system(.headline, design: .rounded))
                Text("\(store.boardCount(stage))")
                    .font(.caption.weight(.semibold)).monospacedDigit()
                    .padding(.horizontal, 7).padding(.vertical, 2)
                    .background(stage.tint.opacity(0.18), in: .capsule)
                Spacer(minLength: 0)
                if let onCollapse {
                    Button(action: onCollapse) { Image(systemName: "chevron.right.2") }
                        .buttonStyle(.borderless)
                        .help("Fold the archive away")
                }
            }
            Text(stage.explanation).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }
        .padding(.horizontal, 12).padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .glassEffect(.regular, in: .rect(cornerRadius: 14))
    }

    private var emptyZone: some View {
        VStack(spacing: 6) {
            Image(systemName: "arrow.down.circle.dotted").font(.title2)
            Text(store.query.isEmpty ? "Drop ideas here" : "No matches").font(.callout)
        }
        .foregroundStyle(.tertiary)
        .frame(maxWidth: .infinity, minHeight: 120)
        .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(style: StrokeStyle(lineWidth: 1, dash: [5, 4])).foregroundStyle(.quaternary))
    }

    @ViewBuilder private func menu(_ idea: Idea) -> some View {
        let ids: [Int] = store.selection.contains(idea.id) ? Array(store.selection) : [idea.id]
        Menu("Move to", systemImage: "arrow.right.circle") {
            ForEach(IdeaStage.allCases) { s in
                Button(s.title, systemImage: s.symbol) { store.move(ids: ids, to: s) }
                    .disabled(ids.count == 1 && IdeaStage.of(idea) == s)
            }
        }
        Divider()
        if ids.count == 1 {
            Button("Edit…", systemImage: "pencil") { onEdit(idea) }
        }
        Button("Delete", systemImage: "trash", role: .destructive) { onDelete(ids) }
    }
}

/// The archive folded into a slim strip; click to open, drop cards on it to archive them.
private struct IdeasCollapsedColumn: View {
    let stage: IdeaStage
    let count: Int
    let onOpen: () -> Void
    let onDrop: ([Int]) -> Void
    @State private var targeted = false

    var body: some View {
        Button(action: onOpen) {
            VStack(spacing: 10) {
                Image(systemName: "chevron.left.2").font(.caption)
                Image(systemName: stage.symbol).foregroundStyle(stage.tint)
                Text("\(count)").font(.caption.weight(.semibold)).monospacedDigit()
                Text(stage.title)
                    .font(.system(.headline, design: .rounded))
                    .fixedSize()
                    .rotationEffect(.degrees(-90))
                    .frame(width: 20, height: 80)
                Spacer(minLength: 0)
            }
            .padding(.vertical, 14)
            .frame(width: 48)
            .frame(maxHeight: .infinity)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .background(stage.tint.opacity(targeted ? 0.2 : 0), in: .rect(cornerRadius: 16))
        .glassEffect(.regular, in: .rect(cornerRadius: 16))
        .overlay { if targeted { RoundedRectangle(cornerRadius: 16).strokeBorder(stage.tint, lineWidth: 2) } }
        .animation(.spring(duration: 0.25), value: targeted)
        .help("Show the archive (\(count)). Drop ideas here to archive them.")
        .dropDestination(for: String.self) { items, _ in
            let ids = IdeasDrag.ids(items)
            guard !ids.isEmpty else { return false }
            onDrop(ids)
            return true
        } isTargeted: { targeted = $0 }
    }
}

// MARK: - Card

struct IdeaBoardCard: View {
    let idea: Idea
    let isNew: Bool
    let selected: Bool
    @State private var hover = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 10) {
                Text(idea.ideasEmoji).font(.system(size: 24)).frame(width: 30)
                VStack(alignment: .leading, spacing: 3) {
                    Text(idea.title).font(.callout.weight(.semibold)).lineLimit(3)
                        .fixedSize(horizontal: false, vertical: true)
                    if let s = summary {
                        Text(s).font(.caption).foregroundStyle(.secondary).lineLimit(2)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                Spacer(minLength: 0)
                if isNew {
                    Circle().fill(Color(red: 0.18, green: 0.44, blue: 0.93)).frame(width: 8, height: 8)
                        .padding(.top, 4)
                        .accessibilityLabel("New")
                        .help("New since your last visit")
                }
            }
            badges
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.background, in: .rect(cornerRadius: 14))
        .overlay {
            RoundedRectangle(cornerRadius: 14)
                .strokeBorder(selected ? Brand.teal : Color.primary.opacity(hover ? 0.18 : 0.08), lineWidth: selected ? 2 : 1)
        }
        .shadow(color: .black.opacity(hover ? 0.12 : 0.05), radius: hover ? 8 : 3, y: 2)
        .contentShape(.rect(cornerRadius: 14))
        .onHover { hover = $0 }
        .animation(.smooth(duration: 0.15), value: hover)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(selected ? [.isSelected, .isButton] : .isButton)
    }

    /// The pitch from the research run, else the English title, else your notes.
    private var summary: String? {
        if let p = idea.research?["pitch"]?.string?.trimmingCharacters(in: .whitespacesAndNewlines), !p.isEmpty { return p }
        if let s = idea.ideasSubtitle { return s }
        if let b = idea.body?.trimmingCharacters(in: .whitespacesAndNewlines), !b.isEmpty { return b }
        return nil
    }

    private var age: String? {
        guard let d = ISODate.parse(idea.addedAt ?? idea.createdAt) else { return nil }
        let days = Int(Date().timeIntervalSince(d) / 86_400)
        if days <= 0 { return "today" }
        if days < 30 { return "\(days) d" }
        if days < 365 { return "\(days / 30) mo" }
        return "\(days / 365) y"
    }

    @ViewBuilder private var badges: some View {
        let chips = chipTexts
        if !chips.isEmpty || idea.sat != nil || age != nil {
            HStack(spacing: 6) {
                ForEach(chips, id: \.self) { t in
                    Text(t).font(.caption2.weight(.medium)).lineLimit(1)
                        .padding(.horizontal, 7).padding(.vertical, 2)
                        .background(.quaternary.opacity(0.6), in: .capsule)
                }
                if let sat = idea.sat {
                    Text("YT \(sat)%").font(.caption2.weight(.medium)).monospacedDigit()
                        .padding(.horizontal, 7).padding(.vertical, 2)
                        .background((sat > 60 ? Color.red : Brand.teal).opacity(0.16), in: .capsule)
                        .foregroundStyle(sat > 60 ? Color.red : Brand.tealText)
                        .help("YouTube saturation: how much already exists (above 60 is crowded)")
                }
                Spacer(minLength: 0)
                if let age { Text(age).font(.caption2).foregroundStyle(.tertiary).monospacedDigit() }
            }
        }
    }

    private var chipTexts: [String] {
        var out: [String] = []
        if let s = idea.score { out.append(String(format: "★ %.1f", s)) }
        if let n = idea.niche, !n.isEmpty { out.append(n) }
        if out.count < 2, let t = idea.tags?.first { out.append("#" + t) }
        return out
    }
}

private struct IdeasDragPreview: View {
    let idea: Idea
    let count: Int
    var body: some View {
        HStack(spacing: 8) {
            Text(idea.ideasEmoji)
            Text(idea.title).font(.callout.weight(.semibold)).lineLimit(1)
            if count > 1 {
                Text("+\(count - 1)").font(.caption.weight(.bold))
                    .padding(.horizontal, 6).padding(.vertical, 2)
                    .background(Brand.teal.opacity(0.3), in: .capsule)
            }
        }
        .padding(.horizontal, 12).padding(.vertical, 8)
        .frame(maxWidth: 280)
        .background(.regularMaterial, in: .rect(cornerRadius: 12))
    }
}
