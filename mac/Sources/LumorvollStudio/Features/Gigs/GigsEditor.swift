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
        self._custom = State(initialValue: !t.isEmpty && !options.contains { $0.value == t })
    }

    private var selection: Binding<String> {
        Binding(
            get: { custom ? "__custom" : text },
            set: { v in
                if v == "__custom" {
                    if options.contains(where: { $0.value == text }) { text = "" }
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
                whenSection
                whereSection
                aboutSection
                detailsSection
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

    private var whenSection: some View {
        Section(gig == nil ? "New gig" : "Edit gig") {
            TextField("Title", text: $draft.title)
            GigsDayField(title: "Date", value: $draft.date)
            GigsTimeField(title: "Start time", value: $draft.startTime)
            GigsTimeField(title: "End time", value: $draft.endTime)
            Toggle("Multi-day (ends on another date)", isOn: multiDayBinding)
            if multiDay {
                GigsDayField(title: "End date", value: $draft.endDate)
            }
        }
    }

    private var whereSection: some View {
        Section("Place") {
            TextField("Venue", text: $draft.venue)
            TextField("Venue address", text: $draft.address)
            TextField("City", text: $draft.city)
            TextField("Hotel", text: $draft.hotel)
            TextField("Hotel address", text: $draft.hotelAddress)
        }
    }

    private var aboutSection: some View {
        Section("About") {
            GigsChoiceField(title: "Organiser", options: organizerOptions, text: $draft.organizer)
            GigsChoiceField(title: "Type", options: typeOptions, text: $draft.type)
            Picker("Status", selection: $draft.status) {
                ForEach(Gig.statuses, id: \.self) { Text($0.capitalized).tag($0) }
            }
            .pickerStyle(.segmented)
            Toggle(isOn: $draft.isPublic) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Public")
                    Text("Public gigs are synced to the website, calendar and Obsidian")
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }

    private var detailsSection: some View {
        Section("Details") {
            TextField("Link", text: $draft.link)
            TextField("Contact", text: $draft.contact, axis: .vertical).lineLimit(1...3)
            TextField("Notes", text: $draft.notes, axis: .vertical).lineLimit(3...10)
        }
    }
}
