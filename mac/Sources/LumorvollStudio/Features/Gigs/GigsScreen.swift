import SwiftUI

private struct GigsEditTarget: Identifiable {
    let id = UUID()
    var gig: Gig?
}

struct GigsScreen: View {
    @Environment(AppModel.self) private var model
    @State private var store = GigsStore.shared
    @Remembered("gigs.selection") private var selection: Int? = nil
    @State private var editTarget: GigsEditTarget?
    @State private var confirmDelete = false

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
        .navigationTitle("Gigs")
        .navigationSubtitle(subtitle)
        .searchable(text: queryBinding, placement: .toolbar, prompt: "Search gigs")
        .toolbar { toolbarContent }
        .overlay(alignment: .top) {
            if let m = store.message {
                ErrorBanner(message: m) {
                    store.message = nil
                    Task { await store.load(api: model.api) }
                }
            }
        }
        .sheet(item: $editTarget) { target in
            if target.gig == nil {
                GigsQuickAddSheet(known: store.items) { draft in
                    let saved = await store.save(api: model.api, original: nil, draft: draft)
                    if let saved { selection = saved.id }
                    return saved != nil
                }
            } else {
                GigsEditor(gig: target.gig, saving: store.saving) { draft in
                    let saved = await store.save(api: model.api, original: target.gig, draft: draft)
                    if let saved { selection = saved.id }
                    return saved != nil
                }
            }
        }
        .confirmationDialog("Delete this gig?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { deleteSelected() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text(store.gig(id: selection)?.title ?? "")
        }
        .task(id: model.refreshTick) { await store.load(api: model.api) }
    }

    private var subtitle: String {
        let n = store.visible.count
        return n == 1 ? "1 gig" : "\(n) gigs"
    }

    private var queryBinding: Binding<String> {
        Binding(get: { store.query }, set: { store.query = $0 })
    }

    private var filterBinding: Binding<GigsFilter> {
        Binding(get: { store.filter }, set: { store.filter = $0 })
    }

    private var visibilityBinding: Binding<GigsVisibility> {
        Binding(get: { store.visibility }, set: { store.visibility = $0 })
    }

    // MARK: Toolbar

    @ToolbarContentBuilder private var toolbarContent: some ToolbarContent {
        ToolbarItemGroup(placement: .primaryAction) {
            Menu {
                Picker("Visibility", selection: visibilityBinding) {
                    ForEach(GigsVisibility.allCases, id: \.self) { Text($0.title).tag($0) }
                }
                .pickerStyle(.inline)
            } label: {
                Label("Visibility", systemImage: store.visibility == .all ? "eye" : "eye.fill")
            }
            .help("Show public and/or private gigs")

            Button { editTarget = GigsEditTarget(gig: store.gig(id: selection)) } label: {
                Label("Edit gig", systemImage: "pencil")
            }
            .disabled(store.gig(id: selection) == nil)
            .help("Edit this gig")

            Button { confirmDelete = true } label: {
                Label("Delete gig", systemImage: "trash")
            }
            .disabled(store.gig(id: selection) == nil)
            .help("Delete this gig")

            Button { editTarget = GigsEditTarget(gig: nil) } label: {
                Label("New gig", systemImage: "plus")
            }
            .keyboardShortcut("n", modifiers: .command)
            .help("New gig (⌘N)")
        }
    }

    private func deleteSelected() {
        guard let id = selection else { return }
        Task {
            let ok = await store.delete(api: model.api, id: id)
            if ok { selection = nil }
        }
    }

    // MARK: List

    private var listPane: some View {
        Group {
            if store.state == .loading && store.items.isEmpty {
                SkeletonList()
            } else if store.grouped.isEmpty {
                emptyState
            } else {
                gigList
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .pagerPage()
        .safeAreaInset(edge: .top) {
            GlassChips(options: GigsFilter.allCases, selection: filterBinding, symbol: { $0 == .all ? allChipSymbol : nil }) { f in
                "\(f.title) \(store.count(f))"
            }
            .padding(.horizontal, 10).padding(.vertical, 8)
            .frame(maxWidth: .infinity)
        }
        .swipeFilters(GigsFilter.allCases, selection: filterBinding)
    }

    private var gigList: some View {
        List(selection: $selection) {
            ForEach(store.grouped) { month in
                Section {
                    ForEach(month.gigs) { g in
                        GigsRow(gig: g, today: store.today)
                            .tag(g.id)
                            .contextMenu { rowMenu(g) }
                    }
                } header: {
                    HStack {
                        Text(month.title)
                        Spacer()
                        Text("\(month.gigs.count)").monospacedDigit()
                    }
                }
            }
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
        .rememberScroll("gigs", ready: !store.grouped.isEmpty)
        .onDeleteCommand { if selection != nil { confirmDelete = true } }
    }

    @ViewBuilder private func rowMenu(_ g: Gig) -> some View {
        Button("Edit…", systemImage: "pencil") {
            selection = g.id
            editTarget = GigsEditTarget(gig: g)
        }
        if let l = g.link, let u = URL(string: l) {
            Link(destination: u) { Label("Open link", systemImage: "link") }
        }
        Divider()
        Button("Delete…", systemImage: "trash", role: .destructive) {
            selection = g.id
            confirmDelete = true
        }
    }

    @ViewBuilder private var emptyState: some View {
        if !store.query.isEmpty {
            ContentUnavailableView.search(text: store.query)
        } else if store.items.isEmpty {
            ContentUnavailableView("No gigs yet", systemImage: "mic",
                                   description: Text("Gigs from your calendar, website and emails appear here. Press ⌘N to add one."))
        } else {
            ContentUnavailableView("No \(store.filter.title.lowercased()) gigs", systemImage: "calendar")
        }
    }

    // MARK: Detail

    @ViewBuilder private var detailPane: some View {
        if let g = store.gig(id: selection) {
            GigsDetail(gig: g, today: store.today, onEdit: { editTarget = GigsEditTarget(gig: g) })
                .id(g.id)
        } else {
            ZStack {
                AmbientBackground()
                ContentUnavailableView("Select a gig", systemImage: "mic.fill",
                                       description: Text("Pick a gig from the list to see its details."))
            }
        }
    }
}

// MARK: - Row

private struct GigsRow: View {
    let gig: Gig
    let today: String
    @State private var hovering = false

    var body: some View {
        HStack(spacing: 12) {
            tile
            VStack(alignment: .leading, spacing: 3) {
                Text(gig.title)
                    .font(.body.weight(.semibold))
                    .strikethrough(gig.gigsIsCancelled)
                    .lineLimit(2)
                if !place.isEmpty {
                    Text(place).font(.callout).foregroundStyle(.secondary).lineLimit(1)
                }
                HStack(spacing: 6) {
                    if let t = timeText { Text(t).font(.caption).foregroundStyle(.secondary).monospacedDigit() }
                    if let ty = gig.type, !ty.isEmpty { GigsTypePill(text: ty) }
                }
            }
            Spacer(minLength: 4)
            VStack(alignment: .trailing, spacing: 6) {
                HStack(spacing: 6) {
                    if let o = GigsOrganizer.of(gig) { GigsOrganizerLogo(organizer: o, size: 22) }
                    Image(systemName: gig.isPublic ? "globe" : "lock.fill")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .accessibilityLabel(gig.isPublic ? "Public" : "Private")
                }
                if gig.status != "confirmed" { GigsStatusPill(status: gig.status ?? "confirmed") }
            }
        }
        .padding(.vertical, 5)
        .opacity(gig.gigsIsCancelled ? 0.6 : 1)
        .background(hovering ? Color.primary.opacity(0.05) : Color.clear, in: .rect(cornerRadius: 10))
        .onHover { hovering = $0 }
        .animation(.smooth(duration: 0.15), value: hovering)
    }

    private var place: String {
        [gig.venue, gig.city].compactMap { s -> String? in
            guard let s, !s.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
            return s
        }.joined(separator: " · ")
    }

    private var timeText: String? {
        var parts: [String] = []
        if let s = gig.startTime, !s.isEmpty {
            if let e = gig.endTime, !e.isEmpty, (gig.endDate ?? "").isEmpty { parts.append("\(s)–\(e)") } else { parts.append(s) }
        }
        if let ed = ISODate.day(gig.endDate), ed != gig.day { parts.append("until " + GigsDates.dayMonth(ed)) }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    private var isToday: Bool { gig.date.prefix(10) == today }

    private var tile: some View {
        let org = GigsOrganizer.of(gig)
        let bg: Color = org?.color ?? (isToday ? Brand.teal : Color.secondary.opacity(0.18))
        let fg: Color = org?.onColor ?? (isToday ? Color.white : Color.primary)
        return VStack(spacing: 0) {
            Text(gig.day.map { GigsDates.dayNumber($0) } ?? "?")
                .font(.system(size: 22, weight: .bold, design: .rounded))
            Text(gig.day.map { GigsDates.weekday($0) } ?? "")
                .font(.system(size: 10, weight: .semibold))
        }
        .foregroundStyle(fg)
        .frame(width: 46, height: 50)
        .background(bg, in: .rect(cornerRadius: 12))
    }
}

// MARK: - Detail

private struct GigsInfoCard<Content: View>: View {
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

private struct GigsDetail: View {
    let gig: Gig
    let today: String
    let onEdit: () -> Void
    @Environment(\.openURL) private var openURL
    @State private var showMore = false

    var body: some View {
        ZStack {
            AmbientBackground()
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    hero
                    actions
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 260), spacing: 12, alignment: .top)],
                              alignment: .leading, spacing: 12) {
                        essentials
                    }
                    more
                }
                .padding(24)
                .frame(maxWidth: 900, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .scrollEdgeEffectStyle(.soft, for: .top)
        }
    }

    private var isPast: Bool { (gig.endDate ?? gig.date) < today }
    private var accent: Color { GigsOrganizer.of(gig)?.color ?? Brand.teal }

    private func nonEmpty(_ s: String?) -> String? {
        let t = (s ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? nil : t
    }

    // MARK: Hero: when, what, where

    private var hero: some View {
        HStack(alignment: .top, spacing: 20) {
            dateBlock
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    Text(whenLine)
                        .font(.system(.title3, design: .rounded, weight: .semibold))
                        .foregroundStyle(isPast ? Color.secondary : Color.primary)
                    if let r = relative {
                        Text(r)
                            .font(.callout.weight(.semibold))
                            .padding(.horizontal, 8).padding(.vertical, 2)
                            .background((isPast ? Color.gray : accent).opacity(isPast ? 0.18 : 0.3), in: .capsule)
                            .foregroundStyle(isPast ? Color.secondary : Color.primary)
                    }
                }
                Text(gig.title)
                    .font(.system(size: 30, weight: .bold, design: .rounded))
                    .strikethrough(gig.gigsIsCancelled)
                    .textSelection(.enabled)
                    .fixedSize(horizontal: false, vertical: true)
                if let p = placeLine {
                    Label(p, systemImage: "mappin.and.ellipse").font(.title3).foregroundStyle(.secondary)
                }
                HStack(spacing: 8) {
                    if let name = GigsOrganizer.name(of: gig) {
                        if let o = GigsOrganizer.of(gig) { GigsOrganizerLogo(organizer: o, size: 22) }
                        Text(name).foregroundStyle(.secondary)
                    }
                    if let ty = nonEmpty(gig.type) { GigsTypePill(text: ty) }
                    if gig.status != nil && gig.status != "confirmed" { GigsStatusPill(status: gig.status ?? "confirmed") }
                    Label(gig.isPublic ? "Public" : "Private", systemImage: gig.isPublic ? "globe" : "lock.fill")
                        .font(.caption).foregroundStyle(.secondary)
                        .help(gig.isPublic ? "Shown on your website, synced to calendar and Obsidian" : "Only visible here")
                }
                .padding(.top, 2)
            }
            Spacer(minLength: 0)
        }
        .opacity(isPast ? 0.7 : 1)
    }

    private var dateBlock: some View {
        let d = gig.day
        return VStack(spacing: 0) {
            Text(d.map { GigsDates.dayNumber($0) } ?? "?")
                .font(.system(size: 56, weight: .heavy, design: .rounded))
                .monospacedDigit()
            Text(d.map { GigsDates.weekday($0) } ?? "")
                .font(.system(size: 13, weight: .bold))
                .tracking(1.5)
        }
        .foregroundStyle(isPast ? Color.secondary : (GigsOrganizer.of(gig)?.onColor ?? Color.white))
        .frame(width: 100, height: 100)
        .background(isPast ? AnyShapeStyle(.quaternary) : AnyShapeStyle(accent.gradient), in: .rect(cornerRadius: 24))
        .shadow(color: isPast ? .clear : accent.opacity(0.35), radius: 12, y: 5)
    }

    /// "Tuesday, 17 December · 19:00 – 21:00"
    private var whenLine: String {
        guard let d = gig.day else { return gig.date }
        var s = GigsDates.long(d)
        if let last = gig.lastDay, last != d { s += " – " + GigsDates.long(last) }
        if let t = timeRange { s += " · " + t }
        return s
    }

    private var relative: String? {
        if isPast { return "Past" }
        guard let n = FormatsText.daysUntil(gig.date, today: today) else { return nil }
        return FormatsText.countdown(max(n, 0))
    }

    private var timeRange: String? {
        let s = nonEmpty(gig.startTime), e = nonEmpty(gig.endTime)
        if let s, let e { return "\(s) – \(e)" }
        if let s { return "from \(s)" }
        if let e { return "until \(e)" }
        return nil
    }

    private var placeLine: String? {
        let parts = [nonEmpty(gig.venue), nonEmpty(gig.city)].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: ", ")
    }

    // MARK: Actions

    private var mapQuery: String? { gigsMapQuery(address: gig.address, name: gig.venue, city: gig.city) }

    private var actions: some View {
        HStack(spacing: 10) {
            if let q = mapQuery {
                Button { openMaps(q) } label: { Label("Directions", systemImage: "arrow.triangle.turn.up.right.diamond") }
                    .help("Open the venue in Google Maps")
            }
            if let l = nonEmpty(gig.link), let u = URL(string: l) {
                Button { openURL(u) } label: { Label("Event page", systemImage: "safari") }
                    .help(l)
            }
            Button(action: onEdit) { Label("Edit", systemImage: "pencil") }
                .help("Edit this gig")
            Spacer(minLength: 0)
        }
        .buttonStyle(.glass)
        .controlSize(.large)
    }

    private func openMaps(_ q: String) {
        var c = URLComponents(string: "https://www.google.com/maps/search/")!
        c.queryItems = [URLQueryItem(name: "api", value: "1"), URLQueryItem(name: "query", value: q)]
        if let u = c.url { openURL(u) }
    }

    // MARK: Essentials: only what you need on the day, only when set

    @ViewBuilder private var essentials: some View {
        if let a = nonEmpty(gig.address) {
            GigsInfoCard(symbol: "mappin.and.ellipse", title: "Address") {
                if let v = nonEmpty(gig.venue) { Text(v).font(.headline) }
                Text(a).foregroundStyle(.secondary).textSelection(.enabled)
            }
        }
        if nonEmpty(gig.hotel) != nil || nonEmpty(gig.hotelAddress) != nil {
            GigsInfoCard(symbol: "bed.double", title: "Hotel") {
                Text(nonEmpty(gig.hotel) ?? "Hotel").font(.headline)
                if let a = nonEmpty(gig.hotelAddress) { Text(a).foregroundStyle(.secondary).textSelection(.enabled) }
                if let q = gigsMapQuery(address: gig.hotelAddress, name: gig.hotel, city: gig.city) {
                    GigsMapCard(query: q, title: nonEmpty(gig.hotel) ?? "Hotel").padding(.top, 2)
                }
            }
        }
        if let c = nonEmpty(gig.contact) {
            GigsInfoCard(symbol: "person.crop.circle", title: "Contact") {
                Text(gigsLinkified(c)).textSelection(.enabled)
            }
        }
    }

    // MARK: Everything else, tucked away

    private var moreFields: [(String, String)] {
        var out: [(String, String)] = []
        if let n = nonEmpty(gig.notes) { out.append(("Notes", n)) }
        if let l = nonEmpty(gig.link) { out.append(("Link", l)) }
        if let s = nonEmpty(gig.source) { out.append(("Source", s)) }
        if let u = nonEmpty(gig.uid) { out.append(("ID", u)) }
        if gig.updatedAt != nil { out.append(("Updated", Fmt.dateTime(gig.updatedAt) + (gig.updatedBy.map { " by \($0)" } ?? ""))) }
        if gig.createdAt != nil { out.append(("Created", Fmt.dateTime(gig.createdAt))) }
        return out
    }

    @ViewBuilder private var more: some View {
        let rows = moreFields
        if !rows.isEmpty {
            DisclosureGroup(isExpanded: $showMore) {
                VStack(alignment: .leading, spacing: 8) {
                    ForEach(rows, id: \.0) { row in
                        HStack(alignment: .firstTextBaseline, spacing: 10) {
                            Text(row.0).foregroundStyle(.tertiary).frame(width: 64, alignment: .leading)
                            Text(gigsLinkified(row.1))
                                .foregroundStyle(.secondary)
                                .textSelection(.enabled)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                    }
                }
                .font(.callout)
                .padding(.top, 8)
            } label: {
                HStack(spacing: 6) {
                    Text("More details").font(.callout.weight(.medium))
                    Text(rows.map(\.0).joined(separator: ", ")).font(.caption).foregroundStyle(.tertiary).lineLimit(1)
                }
                .foregroundStyle(.secondary)
            }
            .padding(14)
            .background(.background.secondary.opacity(0.5), in: .rect(cornerRadius: 16))
        }
    }
}
