import SwiftUI
import UniformTypeIdentifiers

enum HomeWidgetGrid {
    static let gap: CGFloat = 16
    static let target: CGFloat = 170

    static func columns(for width: CGFloat) -> Int { max(2, Int((width + gap) / (target + gap))) }

    /// Lowest a cell gets before the board scrolls instead.
    static let minHeight: CGFloat = 120

    /// Width from the columns; height square-ish, but shrunk (down to `minHeight`) so `rows` fit into `available`.
    static func cell(width: CGFloat, columns: Int, rows: Int = 0, available: CGFloat? = nil) -> CGSize {
        let w = (width - gap * CGFloat(columns - 1)) / CGFloat(columns)
        var h = min(max(w, 160), 190)
        if let available, rows > 0 {
            let fit = (available - gap * CGFloat(rows - 1)) / CGFloat(rows)
            h = min(h, max(minHeight, fit.rounded(.down)))
        }
        return CGSize(width: w, height: h)
    }

    static func frame(_ size: HomeWidgetSize, cell: CGSize) -> CGSize {
        let s = size.span
        return CGSize(width: cell.width * CGFloat(s.w) + gap * CGFloat(s.w - 1),
                      height: cell.height * CGFloat(s.h) + gap * CGFloat(s.h - 1))
    }
}

/// The Home board: widgets on a grid, iPadOS style. Edit mode jiggles, removes, reorders by drag and resizes.
struct HomeWidgetBoard: View {
    let data: HomeWidgetData
    let width: CGFloat
    /// Height on screen for the board; the cells shrink to fit it (nil: natural size).
    var available: CGFloat? = nil
    @State private var layout = HomeLayoutStore.shared
    @AppStorage(HomeWidgetGlass.key) private var glass = false

    var body: some View {
        let cols = HomeWidgetGrid.columns(for: width)
        let packed = HomeWidgetPacking.pack(layout.items, columns: cols)
        let cell = HomeWidgetGrid.cell(width: width, columns: cols, rows: packed.rows, available: available)
        let height = CGFloat(packed.rows) * cell.height + HomeWidgetGrid.gap * CGFloat(max(packed.rows - 1, 0))

        ZStack(alignment: .topLeading) {
            ForEach(layout.items) { it in
                if let slot = packed.slots[it.id] {
                    let size = it.size.fitting(columns: cols)
                    let f = HomeWidgetGrid.frame(size, cell: cell)
                    HomeWidgetTile(item: it, size: size, data: data, layout: layout)
                        .frame(width: f.width, height: f.height)
                        .environment(\.homeWidgetLow, cell.height < 150)
                        .environment(\.homeWidgetGlass, glass)
                        .offset(x: CGFloat(slot.col) * (cell.width + HomeWidgetGrid.gap),
                                y: CGFloat(slot.row) * (cell.height + HomeWidgetGrid.gap))
                        .transition(.scale(scale: 0.85).combined(with: .opacity))
                }
            }
        }
        .frame(width: width, height: max(height, cell.height), alignment: .topLeading)
        .animation(.spring(response: 0.38, dampingFraction: 0.82), value: layout.items)
        .animation(.spring(response: 0.38, dampingFraction: 0.82), value: cols)
        .animation(.spring(response: 0.38, dampingFraction: 0.82), value: cell.height)
        .onDrop(of: [.text], delegate: BoardDrop(layout: layout, hit: { p in
            // The widget under the pointer, from the packed grid.
            let col = Int(p.x / (cell.width + HomeWidgetGrid.gap)), row = Int(p.y / (cell.height + HomeWidgetGrid.gap))
            return packed.slots.first { _, s in col >= s.col && col < s.col + s.w && row >= s.row && row < s.row + s.h }?.key
        }))
        .animation(.easeInOut(duration: 0.3), value: glass)
        .contextMenu {
            Button(layout.editing ? "Done Editing" : "Edit Home") { layout.editing.toggle() }
            Button("Add Widget…") { layout.showGallery = true }
            Toggle("Liquid Glass Widgets", isOn: $glass)
            Button("Background…") { layout.editing = true; layout.showBackground = true }
        }
    }
}

private struct HomeWidgetTile: View {
    let item: HomeWidgetItem
    let size: HomeWidgetSize
    let data: HomeWidgetData
    @Bindable var layout: HomeLayoutStore
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    /// Per widget, so the board doesn't sway in step (iPadOS style): a slightly different angle and pace.

    var body: some View {
        HomeWidgetView(item: item, size: size, data: data)
            .allowsHitTesting(!layout.editing)
            .overlay {
                if layout.editing {
                    RoundedRectangle(cornerRadius: 22)
                        .fill(Color.black.opacity(0.001))   // takes the drag in edit mode
                        .overlay {
                            if layout.dropTarget == item.id && layout.dragging != item.id {
                                RoundedRectangle(cornerRadius: 22).strokeBorder(Brand.teal, lineWidth: 2)
                            }
                        }
                }
            }
            .overlay(alignment: .topLeading) {
                if layout.editing {
                    Button { withAnimation { layout.remove(item.id) } } label: {
                        Image(systemName: "minus")
                            .font(.system(size: 11, weight: .heavy))
                            .foregroundStyle(.primary)
                            .frame(width: 24, height: 24)
                            .glassEffect(.regular, in: .circle)
                    }
                    .buttonStyle(.plain)
                    .offset(x: -8, y: -8)
                    .help("Remove widget")
                    .accessibilityLabel("Remove \(item.kind.title)")
                    .transition(.scale.combined(with: .opacity))
                }
            }
            .overlay(alignment: .topTrailing) {
                if layout.editing && item.kind.sizes.count > 1 {
                    Button { withAnimation { layout.cycleSize(item.id) } } label: {
                        Image(systemName: "arrow.up.left.and.arrow.down.right")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(.primary)
                            .frame(width: 24, height: 24)
                            .glassEffect(.regular, in: .circle)
                    }
                    .buttonStyle(.plain)
                    .offset(x: 8, y: -8)
                    .help("Next size (now \(item.size.title)); right-click for all sizes")
                    .accessibilityLabel("Change size of \(item.kind.title)")
                    .transition(.scale.combined(with: .opacity))
                }
            }
            // In edit mode a click on a widget itself does nothing (a click beside it ends editing).
            .gesture(TapGesture().onEnded { }, including: layout.editing ? .all : .subviews)
            .opacity(layout.dragging == item.id ? 0.4 : 1)
            // Wiggle from the clock, not from a repeating animation: the same pace with or without glass,
            // however often the widget is redrawn or the glass setting changes.
            .modifier(HomeWiggle(active: layout.editing && !reduceMotion, seed: item.id))
            .onDrag {
                layout.dragging = item.id
                if !layout.editing { layout.editing = true }
                return NSItemProvider(object: item.id.uuidString as NSString)
            }
            .contextMenu { menu }
            .accessibilityElement(children: .contain)
            .accessibilityLabel(layout.editing ? "\(item.kind.title), \(size.title)" : "")
            .accessibilityActions {
                if layout.editing {
                    Button("Remove") { layout.remove(item.id) }
                    ForEach(item.kind.sizes) { s in Button("Make \(s.title)") { layout.resize(item.id, to: s) } }
                }
            }
    }

    @ViewBuilder private var menu: some View {
        Picker("Size", selection: Binding(get: { item.size }, set: { layout.resize(item.id, to: $0) })) {
            ForEach(item.kind.sizes) { s in Text(s.title).tag(s) }
        }
        Divider()
        Button("Remove Widget", role: .destructive) { layout.remove(item.id) }
        Divider()
        Button(layout.editing ? "Done Editing" : "Edit Home") { layout.editing.toggle() }
        Button("Add Widget…") { layout.showGallery = true }
    }
}

/// Calm jiggle: angle = amplitude · sin(2π·t/period + phase). Every widget swings at nearly the same
/// slow pace (one full swing ≈ 1.2 s) with its own phase, so neighbours don't move in step.
/// The angle is chosen so a widget's far edge moves at most ~1.5 pt: a wide widget tilts less than a
/// small one, otherwise its ends swing so far that it seems to grow and shrink.
private struct HomeWiggle: ViewModifier {
    let active: Bool
    let seed: UUID

    func body(content: Content) -> some View {
        let b = seed.uuid
        let period = 1.15 + 0.1 * Double(b.1) / 255
        let phase = 2 * .pi * Double(b.2) / 255
        TimelineView(.animation(minimumInterval: nil, paused: !active)) { ctx in
            let s = active ? sin(2 * .pi * ctx.date.timeIntervalSinceReferenceDate / period + phase) : 0
            content
                .visualEffect { view, geo in
                    let half = max(geo.size.width, geo.size.height) / 2
                    let amplitude = min(0.5, atan(1.5 / max(half, 1)) * 180 / .pi)
                    return view.rotationEffect(.degrees(amplitude * s))
                }
                .transaction { $0.animation = nil }
        }
    }
}

/// Live reordering over the whole board: the widget under the pointer makes room for the dragged one;
/// dropping on empty space puts it last.
private struct BoardDrop: DropDelegate {
    let layout: HomeLayoutStore
    let hit: (CGPoint) -> UUID?

    func dropUpdated(info: DropInfo) -> DropProposal? {
        let t = hit(info.location)
        if layout.dropTarget != t { layout.dropTarget = t }
        if let id = layout.dragging, let t, t != id {
            withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) { layout.move(id, to: t) }
        }
        return DropProposal(operation: .move)
    }
    func dropExited(info: DropInfo) { layout.dropTarget = nil }
    func performDrop(info: DropInfo) -> Bool {
        if let id = layout.dragging {
            if let t = hit(info.location), t != id { withAnimation { layout.move(id, to: t) } }
            else if hit(info.location) == nil { withAnimation { layout.moveToEnd(id) } }
        }
        layout.dragging = nil
        layout.dropTarget = nil
        return true
    }
}

// MARK: - Gallery

/// Add widgets: sections like the sidebar on the left, each widget with a live preview per size.
struct HomeWidgetGallery: View {
    let data: HomeWidgetData
    @Bindable var layout: HomeLayoutStore
    @Environment(\.dismiss) private var dismiss
    @AppStorage(HomeWidgetGlass.key) private var glass = false
    @State private var section: Destination? = .overview
    @State private var query = ""

    private var sections: [Destination] {
        (Destination.stats + Destination.inbox + Destination.stage).filter { d in HomeWidgetKind.allCases.contains { $0.section == d } }
    }

    private var kinds: [HomeWidgetKind] {
        let q = query.trimmingCharacters(in: .whitespaces)
        if !q.isEmpty {
            return HomeWidgetKind.allCases.filter {
                $0.title.localizedCaseInsensitiveContains(q) || $0.blurb.localizedCaseInsensitiveContains(q)
                    || $0.section.title.localizedCaseInsensitiveContains(q)
            }
        }
        return HomeWidgetKind.allCases.filter { $0.section == section }
    }

    var body: some View {
        NavigationSplitView {
            // Same groups and order as the app's sidebar.
            List(selection: $section) {
                ForEach([("Stats", Destination.stats), ("Inbox", Destination.inbox), ("Stage", Destination.stage)], id: \.0) { group in
                    let items = group.1.filter(sections.contains)
                    if !items.isEmpty {
                        Section(group.0) {
                            ForEach(items) { d in
                                Label(d.title, systemImage: d.symbol).tag(d)
                            }
                        }
                    }
                }
            }
            .navigationSplitViewColumnWidth(190)
        } detail: {
            ScrollView {
                VStack(alignment: .leading, spacing: 28) {
                    ForEach(kinds) { k in entry(k) }
                    if kinds.isEmpty {
                        ContentUnavailableView.search(text: query)
                    }
                }
                .padding(24)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .navigationTitle(query.isEmpty ? (section?.title ?? "Widgets") : "Search")
        }
        .searchable(text: $query, placement: .toolbar, prompt: "Search widgets")
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button("Reset to Default") { layout.reset() }
                    .help("Put back the Home widgets the app started with")
            }
            ToolbarItem(placement: .confirmationAction) {
                Button("Done") { dismiss() }
            }
        }
        .frame(minWidth: 980, minHeight: 640)
    }

    private func entry(_ k: HomeWidgetKind) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Image(systemName: k.symbol).foregroundStyle(k.tint)
                Text(k.title).font(.title3.weight(.semibold))
                if !query.isEmpty { Text(k.section.title).font(.caption).foregroundStyle(.secondary) }
            }
            Text(k.blurb).foregroundStyle(.secondary)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .bottom, spacing: 20) {
                    ForEach(k.sizes) { s in preview(k, s) }
                }
                .padding(.vertical, 4)
            }
        }
    }

    private func preview(_ k: HomeWidgetKind, _ s: HomeWidgetSize) -> some View {
        let scale: CGFloat = 0.62
        let f = HomeWidgetGrid.frame(s, cell: CGSize(width: 170, height: 170))
        return VStack(spacing: 8) {
            HomeWidgetView(item: HomeWidgetItem(kind: k, size: s), size: s, data: data)
                .frame(width: f.width, height: f.height)
                .environment(\.homeWidgetGlass, glass)
                .allowsHitTesting(false)
                .scaleEffect(scale)
                .frame(width: f.width * scale, height: f.height * scale)
            HStack(spacing: 8) {
                Text(s.title).font(.caption).foregroundStyle(.secondary)
                Button("Add") {
                    withAnimation { layout.add(k, size: s) }
                    dismiss()
                }
                .buttonStyle(.glassProminent)
                .controlSize(.small)
                .accessibilityLabel("Add \(k.title), \(s.title)")
            }
        }
    }
}
