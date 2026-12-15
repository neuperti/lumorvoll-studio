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
            GigsEditor(gig: target.gig, saving: store.saving) { draft in
                let saved = await store.save(api: model.api, original: target.gig, draft: draft)
                if let saved { selection = saved.id }
                return saved != nil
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
            GigsDetail(gig: g, today: store.today)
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
    @Environment(\.openURL) private var openURL

    var body: some View {
        ZStack {
            AmbientBackground()
            ScrollView {
                VStack(alignment: .leading, spacing: 22) {
                    hero
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 300), spacing: 14, alignment: .top)], alignment: .leading, spacing: 14) {
                        cards
                    }
                }
                .padding(24)
                .frame(maxWidth: 1000, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .scrollEdgeEffectStyle(.soft, for: .top)
        }
    }

    // MARK: Hero

    private var accent: Color { GigsOrganizer.of(gig)?.color ?? Brand.teal }

    private var hero: some View {
        HStack(alignment: .top, spacing: 22) {
            dateBlock
            VStack(alignment: .leading, spacing: 8) {
                Text(gig.title)
                    .font(.system(size: 32, weight: .bold, design: .rounded))
                    .strikethrough(gig.gigsIsCancelled)
                    .textSelection(.enabled)
                Text(dateLine).font(.title3).foregroundStyle(.secondary)
                if let name = GigsOrganizer.name(of: gig) {
                    HStack(spacing: 8) {
                        if let o = GigsOrganizer.of(gig) { GigsOrganizerLogo(organizer: o, size: 26) }
                        Text("by \(name)").foregroundStyle(.secondary)
                    }
                }
                HStack(spacing: 6) {
                    if let ty = gig.type, !ty.isEmpty { GigsTypePill(text: ty) }
                    GigsStatusPill(status: gig.status ?? "confirmed")
                    Image(systemName: gig.isPublic ? "globe" : "lock.fill").foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 0)
        }
    }

    private var dateBlock: some View {
        let d = gig.day
        return VStack(spacing: 0) {
            Text(d.map { GigsDates.dayNumber($0) } ?? "?")
                .font(.system(size: 64, weight: .heavy, design: .rounded))
                .monospacedDigit()
            Text(d.map { GigsDates.weekday($0) } ?? "")
                .font(.system(size: 14, weight: .bold))
                .tracking(1.5)
        }
        .foregroundStyle(GigsOrganizer.of(gig)?.onColor ?? Color.white)
        .frame(width: 112, height: 112)
        .background(accent.gradient, in: .rect(cornerRadius: 28))
        .shadow(color: accent.opacity(0.35), radius: 14, y: 6)
    }

    private var dateLine: String {
        guard let d = gig.day else { return gig.date }
        var days = GigsDates.long(d)
        if let last = gig.lastDay, last != d { days += " – " + GigsDates.long(last) }
        return days
    }

    // MARK: Cards

    private func nonEmpty(_ s: String?) -> String? {
        let t = (s ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? nil : t
    }

    private var timeRange: String? {
        let s = nonEmpty(gig.startTime), e = nonEmpty(gig.endTime)
        if let s, let e { return "\(s) – \(e)" }
        if let s { return "from \(s)" }
        if let e { return "until \(e)" }
        return nil
    }

    @ViewBuilder private var cards: some View {
        GigsInfoCard(symbol: "clock", title: "Time") {
            Text(timeRange ?? "All day / no time set").font(.title3.weight(.medium)).monospacedDigit()
            if let ed = ISODate.day(gig.endDate), ed != gig.day {
                Text("Until " + GigsDates.short(ed)).foregroundStyle(.secondary)
            }
        }
        venueCard
        hotelCard
        if let name = GigsOrganizer.name(of: gig) {
            GigsInfoCard(symbol: "person.2", title: "Organiser") {
                HStack(spacing: 8) {
                    if let o = GigsOrganizer.of(gig) { GigsOrganizerLogo(organizer: o, size: 28) }
                    Text(name).font(.title3.weight(.medium))
                }
            }
        }
        if let ty = nonEmpty(gig.type) {
            GigsInfoCard(symbol: "tag", title: "Type") { Text(ty.capitalized).font(.title3.weight(.medium)) }
        }
        GigsInfoCard(symbol: "checkmark.seal", title: "Status") {
            GigsStatusPill(status: gig.status ?? "confirmed")
        }
        GigsInfoCard(symbol: gig.isPublic ? "globe" : "lock", title: "Visibility") {
            Text(gig.isPublic ? "Public" : "Private").font(.title3.weight(.medium))
            Text(gig.isPublic ? "Shown on your website, synced to calendar and Obsidian" : "Only visible here")
                .font(.callout).foregroundStyle(.secondary)
        }
        if let l = nonEmpty(gig.link) {
            GigsInfoCard(symbol: "link", title: "Link") {
                if let u = URL(string: l) {
                    Link(destination: u) { Text(shortLink(l)).lineLimit(2) }
                } else {
                    Text(l).textSelection(.enabled)
                }
            }
        }
        if let c = nonEmpty(gig.contact) {
            GigsInfoCard(symbol: "person.crop.circle", title: "Contact") {
                Text(gigsLinkified(c)).textSelection(.enabled)
            }
        }
        if let n = nonEmpty(gig.notes) {
            GigsInfoCard(symbol: "note.text", title: "Notes") {
                Text(gigsLinkified(n)).textSelection(.enabled)
            }
        }
        if let s = nonEmpty(gig.source) {
            GigsInfoCard(symbol: "tray.and.arrow.down", title: "Source") { Text(s) }
        }
        if let u = nonEmpty(gig.uid) {
            GigsInfoCard(symbol: "number", title: "UID") {
                Text(u).font(.system(.callout, design: .monospaced)).textSelection(.enabled)
            }
        }
    }

    @ViewBuilder private var venueCard: some View {
        let q = gigsMapQuery(address: gig.address, name: gig.venue, city: gig.city)
        let name = nonEmpty(gig.venue)
        let address = nonEmpty(gig.address)
        let city = nonEmpty(gig.city)
        if name != nil || address != nil || city != nil {
            GigsInfoCard(symbol: "mappin.and.ellipse", title: "Venue") {
                if let name { Text(name).font(.title3.weight(.medium)) }
                if let address { Text(address).foregroundStyle(.secondary).textSelection(.enabled) }
                if let city, !(address ?? "").localizedCaseInsensitiveContains(city) {
                    Text(city).foregroundStyle(.secondary)
                }
                if let q { GigsMapCard(query: q, title: name ?? "Venue").padding(.top, 4) }
            }
        }
    }

    @ViewBuilder private var hotelCard: some View {
        let hotel = nonEmpty(gig.hotel)
        let address = nonEmpty(gig.hotelAddress)
        if hotel != nil || address != nil {
            let q = gigsMapQuery(address: gig.hotelAddress, name: gig.hotel, city: gig.city)
            GigsInfoCard(symbol: "bed.double", title: "Hotel") {
                Text(hotel ?? "Hotel").font(.title3.weight(.medium))
                if let address { Text(address).foregroundStyle(.secondary).textSelection(.enabled) }
                if let q { GigsMapCard(query: q, title: hotel ?? "Hotel").padding(.top, 4) }
            }
        }
    }

    private func shortLink(_ l: String) -> String {
        var s = l
        for p in ["https://", "http://", "www."] where s.hasPrefix(p) { s.removeFirst(p.count) }
        while s.hasSuffix("/") { s.removeLast() }
        return s
    }
}
