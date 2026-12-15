import SwiftUI

private let gigsBerlin = TimeZone(identifier: "Europe/Berlin") ?? .current

private struct GigsOption: Identifiable {
    let value: String
    let label: String
    var id: String { value }
}

/// A picker of known values plus "Other…" with a free text field.
private struct GigsChoiceField: View {
    let title: String
    let options: [GigsOption]
    @Binding var text: String
    @State private var custom: Bool

    init(title: String, options: [GigsOption], text: Binding<String>) {
        self.title = title
        self.options = options
        self._text = text
        let t = text.wrappedValue
        self._custom = State(initialValue: !t.isEmpty && !options.contains { $0.value == t || Self.same($0.label, t) })
    }

    /// A value stored as the option's label ("Science & Stories") counts as that option; the text is kept as is.
    private static func same(_ a: String, _ b: String) -> Bool {
        a.trimmingCharacters(in: .whitespaces).caseInsensitiveCompare(b.trimmingCharacters(in: .whitespaces)) == .orderedSame
    }

    private var selection: Binding<String> {
        Binding(
            get: { custom ? "__custom" : (options.first { Self.same($0.label, text) }?.value ?? text) },
            set: { v in
                if v == "__custom" {
                    if options.contains(where: { $0.value == text || Self.same($0.label, text) }) { text = "" }
                    custom = true
                } else {
                    custom = false
                    text = v
                }
            })
    }

    var body: some View {
        Picker(title, selection: selection) {
            Text("None").tag("")
            ForEach(options) { o in Text(o.label).tag(o.value) }
            Text("Other…").tag("__custom")
        }
        if custom {
            TextField("\(title) (free text)", text: $text)
        }
    }
}

/// Optional "HH:MM" time: a toggle plus a time picker.
private struct GigsTimeField: View {
    let title: String
    @Binding var value: String

    private var enabled: Binding<Bool> {
        Binding(get: { !value.isEmpty },
                set: { on in value = on ? (value.isEmpty ? "19:00" : value) : "" })
    }

    private var time: Binding<Date> {
        Binding(get: { GigsDates.time(from: value) ?? Date() },
                set: { value = GigsDates.timeString($0) })
    }

    var body: some View {
        HStack {
            Toggle(title, isOn: enabled)
            Spacer()
            if !value.isEmpty {
                DatePicker(title, selection: time, displayedComponents: .hourAndMinute)
                    .labelsHidden()
            }
        }
    }
}

/// A "YYYY-MM-DD" date as a DatePicker (Berlin calendar days).
private struct GigsDayField: View {
    let title: String
    @Binding var value: String

    private var date: Binding<Date> {
        Binding(get: { ISODate.day(value) ?? Date() },
                set: { value = ISODate.dayString($0) })
    }

    var body: some View {
        DatePicker(title, selection: date, displayedComponents: .date)
    }
}

/// New gig (gig == nil) or edit. `onSave` returns true when the server took it; then the sheet closes.
struct GigsEditor: View {
    let gig: Gig?
    let saving: Bool
    let onSave: (GigsDraft) async -> Bool

    @Environment(\.dismiss) private var dismiss
    @State private var draft: GigsDraft
    @State private var multiDay: Bool
    @State private var busy = false

    init(gig: Gig?, saving: Bool, onSave: @escaping (GigsDraft) async -> Bool) {
        self.gig = gig
        self.saving = saving
        self.onSave = onSave
        let d = gig.map { GigsDraft(gig: $0) } ?? GigsDraft()
        self._draft = State(initialValue: d)
        self._multiDay = State(initialValue: !d.endDate.isEmpty)
    }

    private var organizerOptions: [GigsOption] {
        GigsOrganizer.allCases.map { GigsOption(value: $0.rawValue, label: $0.label) }
    }
    private var typeOptions: [GigsOption] {
        Gig.types.map { GigsOption(value: $0, label: $0.capitalized) }
    }

    private var endBeforeStart: Bool { multiDay && !draft.endDate.isEmpty && draft.endDate < draft.date }

    private var multiDayBinding: Binding<Bool> {
        Binding(get: { multiDay },
                set: { on in
                    multiDay = on
                    draft.endDate = on ? (draft.endDate.isEmpty ? draft.date : draft.endDate) : ""
                })
    }

    var body: some View {
        VStack(spacing: 0) {
            Form {
                essentials
                more("Times & dates", "clock", [draft.endTime, draft.endDate]) {
                    GigsTimeField(title: "End time", value: $draft.endTime)
                    Toggle("Multi-day (ends on another date)", isOn: multiDayBinding)
                    if multiDay { GigsDayField(title: "End date", value: $draft.endDate) }
                }
                more("Address & hotel", "bed.double", [draft.address, draft.hotel, draft.hotelAddress]) {
                    TextField("Venue address", text: $draft.address)
                    TextField("Hotel", text: $draft.hotel)
                    TextField("Hotel address", text: $draft.hotelAddress)
                }
                more("Status & type", "tag", [draft.status == "confirmed" ? "" : draft.status.capitalized, draft.type.capitalized]) {
                    Picker("Status", selection: $draft.status) {
                        ForEach(Gig.statuses, id: \.self) { Text($0.capitalized).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    GigsChoiceField(title: "Type", options: typeOptions, text: $draft.type)
                }
                more("Link, contact & notes", "link", [draft.link, draft.contact, draft.notes]) {
                    TextField("Event link", text: $draft.link)
                    TextField("Contact (name, email, phone)", text: $draft.contact, axis: .vertical).lineLimit(1...3)
                    TextField("Notes", text: $draft.notes, axis: .vertical).lineLimit(3...10)
                }
            }
            .formStyle(.grouped)
            .environment(\.timeZone, gigsBerlin)
            Divider()
            HStack {
                if endBeforeStart {
                    Label("Ends before it starts", systemImage: "exclamationmark.triangle.fill")
                        .font(.callout).foregroundStyle(.orange)
                }
                Spacer()
                Button("Cancel", role: .cancel) { dismiss() }
                    .keyboardShortcut(.cancelAction)
                Button { save() } label: {
                    if busy { ProgressView().controlSize(.small) } else { Text("Save") }
                }
                .buttonStyle(.glassProminent)
                .keyboardShortcut(.defaultAction)
                .disabled(!draft.isValid || busy)
            }
            .padding(14)
        }
        .frame(minWidth: 520, idealWidth: 560, minHeight: 560, idealHeight: 700)
        .navigationTitle(gig == nil ? "New gig" : "Edit gig")
    }

    private func save() {
        busy = true
        Task {
            let ok = await onSave(draft)
            busy = false
            if ok { dismiss() }
        }
    }

    /// What matters most, always open.
    private var essentials: some View {
        Section {
            TextField("Title", text: $draft.title)
                .font(.title3.weight(.semibold))
            GigsDayField(title: "Date", value: $draft.date)
            GigsTimeField(title: "Start time", value: $draft.startTime)
            TextField("Venue", text: $draft.venue)
            TextField("City", text: $draft.city)
            GigsChoiceField(title: "Organiser", options: organizerOptions, text: $draft.organizer)
            Toggle(isOn: $draft.isPublic) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Public")
                    Text("Shown on your website and synced to calendar and Obsidian")
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }

    /// A folded group; its label shows what is filled in, so nothing hides unnoticed.
    private func more<C: View>(_ title: String, _ symbol: String, _ values: [String],
                               @ViewBuilder content: @escaping () -> C) -> some View {
        let filled = values.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
        return Section {
            DisclosureGroup {
                content()
            } label: {
                HStack(spacing: 8) {
                    Label(title, systemImage: symbol)
                    if !filled.isEmpty {
                        Text(filled.map { $0.replacingOccurrences(of: "\n", with: " ") }.joined(separator: " · "))
                            .font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
            }
        }
    }
}

// MARK: - Quick add

/// The "New gig" card: the essentials in one calm card, everything else under "Add details".
/// Pasting a link into the title puts it into the event link instead.
struct GigsQuickAddSheet: View {
    let known: [Gig]
    let onSave: (GigsDraft) async -> Bool

    @Environment(\.dismiss) private var dismiss
    @State private var draft = GigsDraft()
    @State private var place = ""
    @State private var organizerOther = false
    @State private var showDetails = false
    @State private var linkNote = false
    @State private var busy = false
    @FocusState private var focus: Field?

    private enum Field { case title, place, organizer }

    private static let berlin: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = gigsBerlin
        c.firstWeekday = 2
        return c
    }()

    private var canSave: Bool { draft.isValid && !busy }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            titleField
            whenRow
            placeField
            organizerRow
            HStack {
                Image(systemName: draft.isPublic ? "globe" : "lock").foregroundStyle(.secondary).frame(width: 20)
                VStack(alignment: .leading, spacing: 1) {
                    Text("Public")
                    Text("Shown on your website and synced to calendar and Obsidian")
                        .font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Toggle("Public", isOn: $draft.isPublic)
                    .toggleStyle(.switch)
                    .labelsHidden()
            }
            DisclosureGroup(isExpanded: $showDetails) {
                details.padding(.top, 8)
            } label: {
                Text("Add details").font(.callout.weight(.medium))
                    .foregroundStyle(.secondary)
                    .contentShape(.rect)
                    .onTapGesture { withAnimation(.smooth) { showDetails.toggle() } }
            }
            HStack {
                Spacer()
                Button("Cancel", role: .cancel) { dismiss() }
                    .keyboardShortcut(.cancelAction)
                Button(busy ? "Adding…" : "Add gig", action: save)
                    .buttonStyle(.glassProminent)
                    .keyboardShortcut(.defaultAction)
                    .disabled(!canSave)
            }
            .controlSize(.large)
        }
        .padding(24)
        .frame(width: 580)
        .environment(\.timeZone, gigsBerlin)
        .onAppear { focus = .title }
    }

    // MARK: Fields

    private var titleField: some View {
        VStack(alignment: .leading, spacing: 4) {
            TextField("What's the gig?", text: $draft.title)
                .textFieldStyle(.plain)
                .font(.system(size: 22, weight: .semibold, design: .rounded))
                .focused($focus, equals: .title)
                .onSubmit(save)
                .onChange(of: draft.title) { _, t in smartPaste(t) }
            if linkNote {
                Label("Link added to the event link (under Add details)", systemImage: "link")
                    .font(.caption).foregroundStyle(.secondary)
                    .transition(.opacity)
            }
        }
    }

    private var whenRow: some View {
        HStack(spacing: 10) {
            Image(systemName: "calendar").foregroundStyle(.secondary).frame(width: 20)
            DatePicker("Date", selection: dayBinding, displayedComponents: .date)
                .labelsHidden()
                .datePickerStyle(.compact)
            ForEach(quickDays, id: \.label) { q in
                Button(q.label) { draft.date = q.day }
                    .buttonStyle(.glass)
                    .controlSize(.small)
                    .help(GigsDates.long(ISODate.day(q.day) ?? Date()))
            }
            Spacer(minLength: 8)
            Image(systemName: "clock").foregroundStyle(.secondary)
            if draft.startTime.isEmpty {
                Button("Add time") { draft.startTime = "19:00" }
                    .buttonStyle(.borderless)
            } else {
                DatePicker("Start", selection: timeBinding, displayedComponents: .hourAndMinute)
                    .labelsHidden()
                Button { draft.startTime = "" } label: { Image(systemName: "xmark.circle.fill") }
                    .buttonStyle(.borderless).foregroundStyle(.tertiary)
                    .help("No start time")
            }
        }
    }

    private var placeField: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 10) {
                Image(systemName: "mappin.and.ellipse").foregroundStyle(.secondary).frame(width: 20)
                TextField("Venue, City", text: $place)
                    .textFieldStyle(.roundedBorder)
                    .focused($focus, equals: .place)
                    .onSubmit(save)
            }
            let s = placeSuggestions
            if !s.isEmpty {
                HStack(spacing: 6) {
                    ForEach(s, id: \.self) { p in
                        Button(p) { pickPlace(p) }
                            .buttonStyle(.glass)
                            .controlSize(.small)
                            .lineLimit(1)
                    }
                }
                .padding(.leading, 30)
            }
        }
    }

    private var organizerRow: some View {
        HStack(spacing: 8) {
            Image(systemName: "person.2").foregroundStyle(.secondary).frame(width: 20)
            ForEach(GigsOrganizer.allCases) { o in
                let on = draft.organizer == o.rawValue
                Button {
                    organizerOther = false
                    draft.organizer = on ? "" : o.rawValue
                } label: {
                    HStack(spacing: 6) {
                        GigsOrganizerLogo(organizer: o, size: 20)
                        Text(o.label)
                    }
                    .padding(.horizontal, 10).padding(.vertical, 5)
                    .background(on ? o.color.opacity(0.28) : Color.primary.opacity(0.05), in: .capsule)
                    .overlay(Capsule().strokeBorder(on ? o.color : .clear, lineWidth: 1.5))
                    .contentShape(.capsule)
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(on ? .isSelected : [])
            }
            if organizerOther {
                TextField("Organiser", text: $draft.organizer)
                    .textFieldStyle(.roundedBorder)
                    .focused($focus, equals: .organizer)
                    .frame(maxWidth: 180)
            } else {
                Button("Other…") {
                    organizerOther = true
                    if GigsOrganizer(rawValue: draft.organizer) != nil { draft.organizer = "" }
                    focus = .organizer
                }
                .buttonStyle(.borderless)
            }
            Spacer(minLength: 0)
        }
    }

    private var details: some View {
        Form {
            TextField("Event link", text: $draft.link)
            TextField("Venue address", text: $draft.address)
            TextField("Hotel", text: $draft.hotel)
            TextField("Hotel address", text: $draft.hotelAddress)
            TextField("Contact (name, email, phone)", text: $draft.contact, axis: .vertical).lineLimit(1...3)
            GigsTimeField(title: "End time", value: $draft.endTime)
            Picker("Type", selection: $draft.type) {
                Text("None").tag("")
                ForEach(Gig.types, id: \.self) { Text($0.capitalized).tag($0) }
            }
            Picker("Status", selection: $draft.status) {
                ForEach(Gig.statuses, id: \.self) { Text($0.capitalized).tag($0) }
            }
            .pickerStyle(.segmented)
            TextField("Notes", text: $draft.notes, axis: .vertical).lineLimit(2...6)
        }
        .formStyle(.grouped)
        .scrollDisabled(true)
        .frame(minHeight: 430)
        .padding(.horizontal, -20)
    }

    // MARK: Logic

    private var dayBinding: Binding<Date> {
        Binding(get: { ISODate.day(draft.date) ?? Date() }, set: { draft.date = ISODate.dayString($0) })
    }

    private var timeBinding: Binding<Date> {
        Binding(get: { GigsDates.time(from: draft.startTime) ?? Date() }, set: { draft.startTime = GigsDates.timeString($0) })
    }

    /// Next Friday, next Saturday (from today) and one week after the chosen date.
    private var quickDays: [(label: String, day: String)] {
        let cal = Self.berlin
        let today = cal.startOfDay(for: Date())
        func next(_ weekday: Int) -> Date {
            cal.nextDate(after: today.addingTimeInterval(-1), matching: DateComponents(weekday: weekday), matchingPolicy: .nextTime) ?? today
        }
        let base = ISODate.day(draft.date) ?? today
        let week = cal.date(byAdding: .day, value: 7, to: base) ?? base
        return [("Fri", ISODate.dayString(next(6))), ("Sat", ISODate.dayString(next(7))), ("+1 week", ISODate.dayString(week))]
    }

    /// "Venue, City" from earlier gigs that match what is typed (at most 4, most recent first).
    private var placeSuggestions: [String] {
        let q = place.trimmingCharacters(in: .whitespaces).lowercased()
        guard q.count >= 2 else { return [] }
        var seen = Set<String>(); var out: [String] = []
        for g in known.sorted(by: { $0.date > $1.date }) {
            let p = [g.venue, g.city].compactMap { $0?.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
                .joined(separator: ", ")
            guard !p.isEmpty, p.lowercased() != q, p.lowercased().contains(q), seen.insert(p.lowercased()).inserted else { continue }
            out.append(p)
            if out.count == 4 { break }
        }
        return out
    }

    /// Takes the place and, from the earlier gig there, its address when none is set yet.
    private func pickPlace(_ p: String) {
        place = p
        if draft.address.isEmpty,
           let g = known.first(where: { [$0.venue, $0.city].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: ", ") == p }),
           let a = g.address, !a.isEmpty {
            draft.address = a
        }
    }

    /// A pasted link in the title goes into the event link.
    private func smartPaste(_ t: String) {
        let s = t.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !s.contains(" "), s.hasPrefix("http://") || s.hasPrefix("https://"), URL(string: s) != nil else { return }
        draft.link = s
        draft.title = ""
        withAnimation(.smooth) { linkNote = true }
    }

    private func save() {
        guard canSave else { return }
        // "Venue, City": the part after the last comma is the city.
        let p = place.trimmingCharacters(in: .whitespacesAndNewlines)
        if let r = p.range(of: ",", options: .backwards) {
            draft.venue = p[..<r.lowerBound].trimmingCharacters(in: .whitespaces)
            draft.city = p[r.upperBound...].trimmingCharacters(in: .whitespaces)
        } else {
            draft.venue = p
            draft.city = ""
        }
        busy = true
        let d = draft
        Task {
            let ok = await onSave(d)
            busy = false
            if ok { dismiss() }
        }
    }
}
