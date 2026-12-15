import SwiftUI

// MARK: - Shared bits

private func formatsStatusColor(_ s: String) -> Color {
    switch s {
    case "interesting": return Brand.pink
    case "applying": return .orange
    case "applied": return Brand.teal
    case "accepted": return Color(hex: 0x2E7D32)
    case "rejected": return .red
    default: return .secondary
    }
}

private struct FormatsStatusPill: View {
    let status: String
    var body: some View {
        let c = formatsStatusColor(status)
        Text(FormatsText.statusLabel(status))
            .font(.caption2.weight(.semibold))
            .foregroundStyle(status == "new" || status == "dismissed" ? Color.secondary : c)
            .padding(.horizontal, 7).padding(.vertical, 2)
            .background(c.opacity(0.16), in: Capsule())
    }
}

private struct FormatsFavicon: View {
    let url: String?
    let name: String
    var size: CGFloat = 36

    var body: some View {
        Group {
            if let u = FormatsText.faviconURL(url) {
                AsyncImage(url: u) { phase in
                    switch phase {
                    case .success(let image):
                        image.resizable().scaledToFit().padding(size / 6)
                            .frame(width: size, height: size).background(Color.white)
                    default:
                        fallback
                    }
                }
            } else {
                fallback
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
        .overlay(Circle().strokeBorder(.separator.opacity(0.6), lineWidth: 0.5))
    }

    private var fallback: some View {
        let sum = name.lowercased().unicodeScalars.reduce(0) { ($0 &* 31 &+ Int($1.value)) % 360 }
        let hue = Double(sum) / 360
        return ZStack {
            Color(hue: hue, saturation: 0.45, brightness: 0.55)
            Text(String(name.first(where: { $0.isLetter || $0.isNumber }) ?? "?").uppercased())
                .font(.system(size: size * 0.42, weight: .bold, design: .rounded))
                .foregroundStyle(.white)
        }
    }
}

/// "Deadline 12 Jan · in 28 days", "Deadline ≈15 Feb · in 63 days", "Deadline 31 Oct 2026 · passed".
private func formatsDeadlineText(_ f: StudioFormat, today: String) -> String {
    guard let key = f.formatsDeadlineKey, let d = ISODate.day(key), let n = FormatsText.daysUntil(key, today: today) else {
        if let t = f.deadlineText, !t.trimmingCharacters(in: .whitespaces).isEmpty { return "Deadline: " + t }
        return "No deadline known"
    }
    let thisYear = String(today.prefix(4)) == String(key.prefix(4))
    let date = thisYear ? GigsDates.dayMonth(d) : GigsDates.short(d)
    let end = key < today ? "passed" : FormatsText.countdown(n)
    return "Deadline " + (f.formatsEstimated ? "≈" : "") + date + " · " + end
}

private func formatsDeadlineColor(_ f: StudioFormat, today: String) -> Color {
    guard let key = f.formatsDeadlineKey else { return .secondary }
    if key < today { return .secondary }
    return f.formatsDeadlineSoon(today) ? .red : .primary
}

// MARK: - Screen

struct FormatsScreen: View {
    @Environment(AppModel.self) private var model
    @State private var store = FormatsStore.shared
    @Remembered("formats.selection") private var selection: Set<Int> = []

    var body: some View {
        if model.api == nil {
            ConnectServerView()
        } else {
            content
        }
    }

    private var content: some View {
        MasterDetail {
            listPane
        } detail: {
            detailPane
        }
        .navigationTitle("Formats")
        .navigationSubtitle("\(store.visible.count) shown")
        .searchable(text: queryBinding, placement: .toolbar, prompt: "Search formats")
        .overlay(alignment: .bottom) {
            if selection.count > 1 { selectionBar }
        }
        .animation(.smooth, value: selection.count > 1)
        .overlay(alignment: .top) {
            if let m = store.message {
                ErrorBanner(message: m) {
                    store.message = nil
                    Task { await store.load(api: model.api) }
                }
            }
        }
        .task(id: model.refreshTick) {
            NewBadges.shared.markFormatsSeen(store.items)
            await store.load(api: model.api)
            NewBadges.shared.markFormatsSeen(store.items)
        }
        .onChange(of: store.items) { _, items in NewBadges.shared.markFormatsSeen(items) }
    }

    private var queryBinding: Binding<String> {
        Binding(get: { store.query }, set: { store.query = $0 })
    }

    private var filterBinding: Binding<FormatsFilter> {
        Binding(get: { store.filter }, set: { store.filter = $0 })
    }

    private func apply(_ status: String) {
        let ids = Array(selection)
        selection = []
        Task { await store.setStatus(api: model.api, ids: ids, status: status) }
    }

    private var selectionBar: some View {
        SelectionBar(count: selection.count, onClose: { selection = [] }) {
            BarAction(title: "Pin", symbol: "pin") { apply("interesting") }
            BarAction(title: "Applied", symbol: "paperplane") { apply("applied") }
            BarAction(title: "Dismiss", symbol: "xmark.circle", role: .destructive) { apply("dismissed") }
        }
    }

    // MARK: List

    private var listPane: some View {
        Group {
            if store.state == .loading && store.items.isEmpty {
                SkeletonList()
            } else if store.visible.isEmpty {
                emptyState
            } else {
                formatList
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .pagerPage()
        .safeAreaInset(edge: .top) {
            GlassChips(options: FormatsFilter.allCases, selection: filterBinding, symbol: { $0 == .all ? allChipSymbol : nil }) { f in
                "\(f.title) \(store.count(f))"
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .swipeFilters(FormatsFilter.allCases, selection: filterBinding)
    }

    private var formatList: some View {
        let pinned = store.pinned
        let rest = store.unpinned
        return List(selection: $selection) {
            if !pinned.isEmpty {
                Section {
                    ForEach(pinned) { f in row(f) }
                } header: {
                    sectionHeader("Pinned", pinned.count)
                }
            }
            if !rest.isEmpty {
                Section {
                    ForEach(rest) { f in row(f) }
                } header: {
                    if pinned.isEmpty { sectionHeader("Formats", rest.count) } else { sectionHeader("Other formats", rest.count) }
                }
            }
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
        .rememberScroll("formats.\(store.filter)", ready: !(pinned.isEmpty && rest.isEmpty))
        .onExitCommand { selection = [] }
    }

    private func sectionHeader(_ title: String, _ n: Int) -> some View {
        HStack {
            Text(title)
            Spacer()
            Text("\(n)").monospacedDigit()
        }
    }

    private func row(_ f: StudioFormat) -> some View {
        FormatsRow(format: f, today: store.today)
            .tag(f.id)
            .contextMenu { rowMenu(f) }
    }

    @ViewBuilder private func rowMenu(_ f: StudioFormat) -> some View {
        let ids: [Int] = selection.contains(f.id) && selection.count > 1 ? Array(selection) : [f.id]
        Button(f.formatsIsPinned && ids.count == 1 ? "Unpin" : "Pin",
               systemImage: f.formatsIsPinned && ids.count == 1 ? "pin.slash" : "pin") {
            if ids.count == 1 {
                Task { await store.togglePin(api: model.api, f) }
            } else {
                Task { await store.setStatus(api: model.api, ids: ids, status: "interesting") }
            }
        }
        Menu("Set status", systemImage: "flag") {
            ForEach(StudioFormat.myStatuses, id: \.self) { st in
                Button(FormatsText.statusLabel(st)) {
                    Task { await store.setStatus(api: model.api, ids: ids, status: st) }
                }
            }
        }
        if let u = f.url, let url = URL(string: u) {
            Divider()
            Link(destination: url) { Label("Open call page", systemImage: "safari") }
        }
    }

    @ViewBuilder private var emptyState: some View {
        if !store.query.isEmpty {
            ContentUnavailableView.search(text: store.query)
        } else if store.items.isEmpty {
            ContentUnavailableView("No formats yet", systemImage: "megaphone",
                                   description: Text("The weekly research adds calls and formats you could apply to."))
        } else {
            ContentUnavailableView("No formats here", systemImage: "line.3.horizontal.decrease.circle")
        }
    }

    // MARK: Detail

    @ViewBuilder private var detailPane: some View {
        if selection.count == 1, let id = selection.first, let f = store.format(id: id) {
            FormatsDetail(format: f, today: store.today,
                          onStatus: { st in Task { await store.setStatus(api: model.api, ids: [id], status: st) } },
                          onPin: { Task { await store.togglePin(api: model.api, f) } },
                          onNotes: { text in await store.setNotes(api: model.api, id: id, notes: text) })
                .id(f.id)
        } else {
            ZStack {
                AmbientBackground()
                if selection.count > 1 {
                    ContentUnavailableView("\(selection.count) formats selected", systemImage: "checklist",
                                           description: Text("Use the bar below to pin, mark as applied or dismiss them."))
                } else {
                    ContentUnavailableView("Select a format", systemImage: "megaphone.fill",
                                           description: Text("Pick a call from the list to see how to apply."))
                }
            }
        }
    }
}

// MARK: - Row

private struct FormatsRow: View {
    let format: StudioFormat
    let today: String
    @State private var hovering = false

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            FormatsFavicon(url: format.url, name: format.name, size: 38)
            VStack(alignment: .leading, spacing: 3) {
                Text(format.name).font(.body.weight(.semibold)).lineLimit(2)
                if !meta.isEmpty {
                    HStack(spacing: 6) {
                        Text(meta).font(.callout).foregroundStyle(.secondary).lineLimit(1)
                        if format.zulaessig == "nein" {
                            Text("not eligible").font(.caption2).foregroundStyle(.red)
                        }
                    }
                }
                HStack(spacing: 6) {
                    Text(formatsDeadlineText(format, today: today))
                        .font(.caption.weight(format.formatsDeadlineSoon(today) ? .semibold : .regular))
                        .foregroundStyle(formatsDeadlineColor(format, today: today))
                        .lineLimit(1)
                    if format.status != "new" { FormatsStatusPill(status: format.status) }
                    if format.status == "new" && format.formatsIsNew(today) {
                        Text("new find")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 7).padding(.vertical, 2)
                            .background(Brand.teal, in: Capsule())
                    }
                }
            }
            Spacer(minLength: 4)
            if format.formatsIsPinned {
                Image(systemName: "pin.fill").foregroundStyle(Brand.pink).accessibilityLabel("Pinned")
            }
        }
        .padding(.vertical, 5)
        .opacity(format.status == "dismissed" ? 0.55 : 1)
        .background(hovering ? Color.primary.opacity(0.05) : Color.clear, in: .rect(cornerRadius: 10))
        .onHover { hovering = $0 }
        .animation(.smooth(duration: 0.15), value: hovering)
    }

    private var meta: String {
        var parts: [String] = []
        if let k = format.kategorie, !k.isEmpty { parts.append(k) }
        let p = FormatsText.prestige(format.prestige)
        if !p.isEmpty { parts.append(p) }
        return parts.joined(separator: " · ")
    }
}

// MARK: - Detail

private struct FormatsSection<Content: View>: View {
    let symbol: String
    let title: String
    @ViewBuilder var content: Content
    var body: some View {
        Card {
            VStack(alignment: .leading, spacing: 8) {
                Label(title, systemImage: symbol)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
                    .textCase(.uppercase)
                content
            }
        }
    }
}

private struct FormatsDetail: View {
    let format: StudioFormat
    let today: String
    let onStatus: (String) -> Void
    /// Pin (status "interesting") or unpin (back to "new").
    let onPin: () -> Void
    let onNotes: (String) async -> Void

    @Environment(\.openURL) private var openURL
    @State private var notes: String
    @State private var savedNotes: String

    init(format: StudioFormat, today: String, onStatus: @escaping (String) -> Void, onPin: @escaping () -> Void,
         onNotes: @escaping (String) async -> Void) {
        self.format = format
        self.today = today
        self.onStatus = onStatus
        self.onPin = onPin
        self.onNotes = onNotes
        self._notes = State(initialValue: format.myNotes ?? "")
        self._savedNotes = State(initialValue: (format.myNotes ?? "").trimmingCharacters(in: .whitespacesAndNewlines))
    }

    var body: some View {
        ZStack {
            AmbientBackground()
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    header
                    deadlineCard
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 320), spacing: 14, alignment: .top)], alignment: .leading, spacing: 14) {
                        textCards
                    }
                    statusCard
                    notesCard
                }
                .padding(24)
                .frame(maxWidth: 900, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .scrollEdgeEffectStyle(.soft, for: .top)
        }
        // Debounced autosave of the notes (one second after the last keystroke).
        .task(id: notes) {
            let trimmed = notes.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed == savedNotes { return }
            try? await Task.sleep(for: .seconds(1))
            if Task.isCancelled { return }
            await saveNotes()
        }
    }

    private func saveNotes() async {
        let trimmed = notes.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed == savedNotes { return }
        savedNotes = trimmed
        await onNotes(notes)
    }

    // MARK: Pieces

    private var header: some View {
        HStack(alignment: .top, spacing: 16) {
            FormatsFavicon(url: format.url, name: format.name, size: 56)
            VStack(alignment: .leading, spacing: 6) {
                Text(format.name)
                    .font(.system(size: 28, weight: .bold, design: .rounded))
                    .textSelection(.enabled)
                if let h = FormatsText.siteHost(format.url) {
                    Text(h).foregroundStyle(.secondary)
                }
                HStack(spacing: 6) {
                    if let k = format.kategorie, !k.isEmpty { GigsTypePill(text: k) }
                    let p = FormatsText.prestige(format.prestige)
                    if !p.isEmpty { GigsTypePill(text: p + " prestige") }
                    if format.status != "new" { FormatsStatusPill(status: format.status) }
                    if format.formatsMissing {
                        Label("missing", systemImage: "exclamationmark.triangle.fill")
                            .font(.caption2.weight(.semibold)).foregroundStyle(.orange)
                    }
                }
            }
            Spacer(minLength: 0)
            HStack(spacing: 8) {
                pinButton
                if let u = format.url, let url = URL(string: u) {
                    Link(destination: url) { Label("Open call page", systemImage: "arrow.up.right.square") }
                        .buttonStyle(.bordered)
                }
            }
        }
    }

    @ViewBuilder private var pinButton: some View {
        let pinned = format.formatsIsPinned
        Button(action: onPin) {
            Label(pinned ? "Pinned" : "Pin", systemImage: pinned ? "pin.fill" : "pin")
        }
        .buttonStyle(.bordered)
        .tint(pinned ? Brand.pink : nil)
        .help(pinned ? "Unpin: back to new" : "Pin this format (marks it interesting)")
    }

    @ViewBuilder private var deadlineCard: some View {
        let hasText = !(format.deadlineText ?? "").trimmingCharacters(in: .whitespaces).isEmpty
        if let key = format.formatsDeadlineKey, let d = ISODate.day(key), let n = FormatsText.daysUntil(key, today: today) {
            let tint = formatsDeadlineColor(format, today: today)
            Card {
                HStack(alignment: .top, spacing: 14) {
                    Image(systemName: "calendar.badge.clock").font(.system(size: 28)).foregroundStyle(tint)
                    VStack(alignment: .leading, spacing: 3) {
                        Text("Deadline").font(.caption.weight(.semibold)).foregroundStyle(.secondary).textCase(.uppercase)
                        Text(GigsDates.long(d)).font(.title2.weight(.semibold))
                        Text(deadlineSubline(key: key, n: n))
                            .font(.body.weight(tint == .red ? .semibold : .regular))
                            .foregroundStyle(tint)
                        if hasText, let t = format.deadlineText {
                            Text(gigsLinkified(t)).font(.callout).padding(.top, 2).textSelection(.enabled)
                        }
                    }
                }
            }
        } else if hasText, let t = format.deadlineText {
            FormatsSection(symbol: "calendar.badge.clock", title: "Deadline") {
                Text(gigsLinkified(t)).textSelection(.enabled)
            }
        }
    }

    private func deadlineSubline(key: String, n: Int) -> String {
        var parts: [String] = []
        parts.append(key < today ? "passed (\(FormatsText.countdown(n)))" : FormatsText.countdown(n))
        if format.formatsEstimated { parts.append("estimated") }
        let s = parts.joined(separator: " · ")
        return s.prefix(1).uppercased() + String(s.dropFirst())
    }

    private func has(_ s: String?) -> Bool { !(s ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

    @ViewBuilder private var textCards: some View {
        if has(format.was), let t = format.was {
            FormatsSection(symbol: "info.circle", title: "What it is") { Text(gigsLinkified(t)).textSelection(.enabled) }
        }
        if has(format.bewerbung), let t = format.bewerbung {
            FormatsSection(symbol: "square.and.pencil", title: "How to apply") { Text(gigsLinkified(t)).textSelection(.enabled) }
        }
        if has(format.zulaessig), let z = FormatsText.eligibility(format.zulaessig) {
            FormatsSection(symbol: format.zulaessig == "nein" ? "nosign" : (format.zulaessig == "ja" ? "checkmark.circle" : "questionmark.circle"),
                           title: "Eligibility") { Text(z) }
        }
        if has(format.eventText), let t = format.eventText {
            FormatsSection(symbol: "calendar", title: "Event") { Text(gigsLinkified(t)).textSelection(.enabled) }
        }
        if has(format.deadlineText), format.formatsDeadlineKey != nil, let t = format.deadlineText {
            FormatsSection(symbol: "text.alignleft", title: "Deadline note") { Text(gigsLinkified(t)).textSelection(.enabled) }
        }
        FormatsSection(symbol: "magnifyingglass", title: "Research") {
            Text(FormatsText.statusLabel(format.researchState ?? "active")).font(.body.weight(.medium))
            if format.formatsMissing {
                Label("Marked as missing in the last research", systemImage: "exclamationmark.triangle")
                    .font(.callout).foregroundStyle(.orange)
            }
            if let a = format.addedOn, a.count >= 10, let d = ISODate.day(a) {
                Text("Added " + GigsDates.short(d)).font(.callout).foregroundStyle(.secondary)
            }
        }
        if has(format.url), let u = format.url {
            FormatsSection(symbol: "link", title: "Link") {
                if let url = URL(string: u) {
                    Link(destination: url) { Text(u).lineLimit(2) }
                } else {
                    Text(u).textSelection(.enabled)
                }
            }
        }
    }

    private var statusCard: some View {
        FormatsSection(symbol: "flag", title: "My status") {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 100), spacing: 8)], alignment: .leading, spacing: 8) {
                ForEach(StudioFormat.myStatuses, id: \.self) { st in
                    statusChip(st)
                }
            }
        }
    }

    private func statusChip(_ st: String) -> some View {
        let on = format.status == st
        let c = formatsStatusColor(st)
        return Button {
            if !on { onStatus(st) }
        } label: {
            Text(FormatsText.statusLabel(st))
                .font(.callout.weight(on ? .semibold : .regular))
                .foregroundStyle(on ? Color.white : Color.primary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 6)
                .background(on ? c : Color.secondary.opacity(0.12), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Set status \(st)")
    }

    private var notesCard: some View {
        FormatsSection(symbol: "note.text", title: "My notes") {
            TextEditor(text: $notes)
                .font(.body)
                .scrollContentBackground(.hidden)
                .padding(8)
                .frame(minHeight: 120)
                .background(Color.primary.opacity(0.05), in: .rect(cornerRadius: 10))
            HStack {
                Text(notes.trimmingCharacters(in: .whitespacesAndNewlines) == savedNotes ? "Saved" : "Saving…")
                    .font(.caption).foregroundStyle(.secondary)
                Spacer()
                Button("Save notes") { Task { await saveNotes() } }
                    .buttonStyle(.bordered)
                    .disabled(notes.trimmingCharacters(in: .whitespacesAndNewlines) == savedNotes)
            }
        }
    }
}
