import SwiftUI

// MARK: - Helpers

extension Idea {
    var ideasEmoji: String {
        if let i = icon, !i.trimmingCharacters(in: .whitespaces).isEmpty { return i }
        return "💡"
    }
    /// English title when it adds something.
    var ideasSubtitle: String? {
        guard let t = titleEn?.trimmingCharacters(in: .whitespaces), !t.isEmpty, t != title else { return nil }
        return t
    }
}

/// How crowded a topic already is on YouTube, as three simple levels (from the research run's 0–100).
enum IdeasCompetition: Int {
    case open = 1, some = 2, crowded = 3

    init(sat: Int) { self = sat <= 30 ? .open : sat <= 60 ? .some : .crowded }

    var title: String {
        switch self { case .open: "Open field"; case .some: "Some competition"; case .crowded: "Crowded" }
    }
    var short: String {
        switch self { case .open: "Open"; case .some: "Some"; case .crowded: "Crowded" }
    }
    var color: Color {
        switch self {
        case .open: Color(light: Color(hex: 0x2E9D5B), dark: Color(hex: 0x4CC27E))
        case .some: Color(light: Color(hex: 0xC98A12), dark: Color(hex: 0xF0B43C))
        case .crowded: Brand.pink
        }
    }
    static let explanation = "How many YouTube videos already cover this topic"

    static func tooltip(sat: Int, label: String?) -> String {
        var t = "\(explanation): \(sat) of 100 (from the research run)."
        if let l = label, !l.isEmpty { t += "\n" + l }
        return t
    }
}

/// Three short bars, filled up to the level, in the level colour.
struct IdeasCompetitionBars: View {
    let level: IdeasCompetition
    var height: CGFloat = 8
    var body: some View {
        HStack(spacing: height * 0.3) {
            ForEach(1...3, id: \.self) { i in
                Capsule()
                    .fill(i <= level.rawValue ? AnyShapeStyle(level.color) : AnyShapeStyle(.quaternary))
                    .frame(width: height * 1.7, height: height * 0.55)
            }
        }
    }
}

/// Card chip: tiny YouTube glyph, the bars and a short word. No numbers.
struct IdeasCompetitionChip: View {
    let sat: Int
    var label: String? = nil
    var body: some View {
        let level = IdeasCompetition(sat: sat)
        HStack(spacing: 5) {
            PlatformGlyph(key: "youtube", size: 10)
            IdeasCompetitionBars(level: level, height: 8)
            Text(level.short).font(.caption2.weight(.semibold)).foregroundStyle(level.color)
        }
        .padding(.horizontal, 7).padding(.vertical, 3)
        .background(level.color.opacity(0.12), in: .capsule)
        .help(IdeasCompetition.tooltip(sat: sat, label: label))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("YouTube: \(level.title)")
    }
}

/// Details panel: the same signal, larger, with one line of explanation.
struct IdeasSatMeter: View {
    let sat: Int
    var label: String? = nil
    var body: some View {
        let level = IdeasCompetition(sat: sat)
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 10) {
                PlatformGlyph(key: "youtube", size: 16)
                IdeasCompetitionBars(level: level, height: 14)
                Text(level.title).font(.callout.weight(.semibold)).foregroundStyle(level.color)
            }
            Text(IdeasCompetition.explanation).font(.caption).foregroundStyle(.secondary)
        }
        .help(IdeasCompetition.tooltip(sat: sat, label: label))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("YouTube: \(level.title). \(IdeasCompetition.explanation).")
    }
}

private func ideasStr(_ v: JSONValue?, _ key: String) -> String? {
    guard let s = v?[key]?.string?.trimmingCharacters(in: .whitespacesAndNewlines), !s.isEmpty else { return nil }
    return s
}

private func ideasStrings(_ v: JSONValue?, _ key: String) -> [String] {
    guard let a = v?[key]?.array else { return [] }
    return a.compactMap { $0.string }.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
}

/// Positional tuples such as videos [title, channel, confirmed, month, views, url, angle] or hook [text, url].
private func ideasTuples(_ v: JSONValue?, _ key: String) -> [[String]] {
    guard let a = v?[key]?.array else { return [] }
    var out: [[String]] = []
    for e in a {
        if let inner = e.array { out.append(inner.map { $0.string ?? "" }) }
        else if let s = e.string { out.append([s]) }
    }
    return out
}

// MARK: - Inspector

/// The right-hand panel of the board: the selected idea with stage buttons, notes, research and details.
/// With several cards selected it offers to move them together.
struct IdeasInspector: View {
    let store: IdeasStore
    let onEdit: (Idea) -> Void
    let onDelete: () -> Void

    var body: some View {
        Group {
            if let idea = store.singleSelected {
                IdeasInspectorDetail(idea: idea, store: store, onEdit: onEdit, onDelete: onDelete)
                    .id(idea.id)
            } else if store.selection.count > 1 {
                multi
            } else {
                ContentUnavailableView("Select an idea", systemImage: "lightbulb",
                                       description: Text("Click a card to see its research and notes."))
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var multi: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("\(store.selection.count) ideas selected").font(.title3.weight(.semibold))
            Text("Move them together, or drag any of them to a column.").foregroundStyle(.secondary)
            IdeasStageButtons(current: nil) { stage in store.move(ids: Array(store.selection), to: stage) }
            Button("Delete…", systemImage: "trash", role: .destructive, action: onDelete)
                .buttonStyle(.bordered)
            Spacer()
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Four buttons, one per column; the current one is filled.
struct IdeasStageButtons: View {
    let current: IdeaStage?
    let onMove: (IdeaStage) -> Void

    var body: some View {
        HStack(spacing: 6) {
            ForEach(IdeaStage.allCases) { s in
                let here = s == current
                Button { onMove(s) } label: {
                    VStack(spacing: 3) {
                        Image(systemName: here ? s.symbol + ".fill" : s.symbol)
                        Text(s.title).font(.caption.weight(.semibold))
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
                    .foregroundStyle(here ? Color.white : s.tint)
                    .background(here ? s.tint : s.tint.opacity(0.12), in: .rect(cornerRadius: 10))
                    .contentShape(.rect(cornerRadius: 10))
                }
                .buttonStyle(.plain)
                .disabled(here)
                .help(here ? "It is in \(s.title)" : "Move to \(s.title): \(s.explanation)")
                .accessibilityLabel(here ? "\(s.title), current stage" : "Move to \(s.title)")
            }
        }
    }
}

private struct IdeasInspectorDetail: View {
    let idea: Idea
    let store: IdeasStore
    let onEdit: (Idea) -> Void
    let onDelete: () -> Void

    @State private var notes: String
    @State private var savedNotes: String

    init(idea: Idea, store: IdeasStore, onEdit: @escaping (Idea) -> Void, onDelete: @escaping () -> Void) {
        self.idea = idea
        self.store = store
        self.onEdit = onEdit
        self.onDelete = onDelete
        _notes = State(initialValue: idea.body ?? "")
        _savedNotes = State(initialValue: (idea.body ?? "").trimmingCharacters(in: .whitespacesAndNewlines))
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                hero
                IdeasStageButtons(current: IdeaStage.of(idea)) { s in store.move(ids: [idea.id], to: s) }
                notesCard
                if let r = idea.research, !r.isNull, r.object != nil {
                    IdeasResearchView(research: r, sat: idea.sat)
                } else {
                    Text("No research yet. The Video ideas tool researches your own ideas on its next run.")
                        .font(.callout).foregroundStyle(.secondary)
                }
                details
            }
            .padding(18)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
        // Notes save one second after the last keystroke.
        .task(id: notes) {
            let trimmed = notes.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed == savedNotes { return }
            try? await Task.sleep(for: .seconds(1))
            if Task.isCancelled { return }
            savedNotes = trimmed
            var d = IdeasDraft(idea)
            d.body = notes
            _ = await store.save(id: idea.id, draft: d)
        }
    }

    private var hero: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 12) {
                Text(idea.ideasEmoji).font(.system(size: 40))
                VStack(alignment: .leading, spacing: 4) {
                    Text(idea.title).font(.system(size: 22, weight: .bold, design: .rounded)).textSelection(.enabled)
                    if let sub = idea.ideasSubtitle { Text(sub).font(.callout).foregroundStyle(.secondary) }
                    Text(meta).font(.caption).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
            }
            HStack(spacing: 8) {
                Button("Edit…", systemImage: "pencil") { onEdit(idea) }
                if let u = idea.sourceUrl, let url = URL(string: u), !u.isEmpty {
                    Link(destination: url) { Label("Source", systemImage: "arrow.up.right.square") }
                }
                Spacer()
                Button(role: .destructive, action: onDelete) { Image(systemName: "trash") }
                    .help("Delete this idea")
            }
            .buttonStyle(.bordered)
            .controlSize(.small)
        }
    }

    private var meta: String {
        var p: [String] = [idea.suggested == true ? "Suggestion" : "Your idea"]
        if let n = idea.niche, !n.isEmpty { p.append(n) }
        if let s = idea.score { p.append(String(format: "score %.1f", s)) }
        if let a = idea.research?["added"]?.string, !a.isEmpty { p.append("added \(a)") }
        return p.joined(separator: " · ")
    }

    private var notesCard: some View {
        IdeasBlock(title: "Your notes") {
            TextField("Write down thoughts, angles, links…", text: $notes, axis: .vertical)
                .textFieldStyle(.plain)
                .lineLimit(3...12)
        }
    }

    private var details: some View {
        DisclosureGroup("Details") {
            VStack(alignment: .leading, spacing: 4) {
                if let s = idea.status, !s.isEmpty { row("Status", s.capitalized) }
                if let tags = idea.tags, !tags.isEmpty { row("Tags", tags.map { "#" + $0 }.joined(separator: " ")) }
                if let s = idea.source, !s.isEmpty { row("Source", s) }
                if idea.createdAt != nil { row("Created", Fmt.dateTime(idea.createdAt)) }
                if idea.updatedAt != nil { row("Updated", Fmt.dateTime(idea.updatedAt) + (idea.updatedBy.map { " by \($0)" } ?? "")) }
                if idea.researchAt != nil { row("Research", Fmt.dateTime(idea.researchAt)) }
            }
            .font(.caption)
            .padding(.top, 6)
        }
        .font(.callout)
        .foregroundStyle(.secondary)
    }

    private func row(_ k: String, _ v: String) -> some View {
        HStack(alignment: .firstTextBaseline) {
            Text(k).foregroundStyle(.tertiary).frame(width: 70, alignment: .leading)
            Text(v).foregroundStyle(.secondary).textSelection(.enabled)
        }
    }
}

/// A titled card, the building block of the detail page.
struct IdeasBlock<Content: View>: View {
    let title: String
    @ViewBuilder var content: Content
    var body: some View {
        Card {
            VStack(alignment: .leading, spacing: 8) {
                Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(Brand.tealText)
                content
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

// MARK: - Research

struct IdeasResearchView: View {
    let research: JSONValue
    let sat: Int?

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            if let sat {
                IdeasBlock(title: "Competition on YouTube") {
                    IdeasSatMeter(sat: sat, label: ideasStr(research, "satLabel"))
                }
            }
            text("pitch", "Why now")
            hooks
            text("fit", "Fit")
            text("format", "Format")
            text("verdict", "What exists")
            bullets("gaps", "Gaps (nobody has done)")
            bullets("covered", "Already covered")
            videos
            links("older", "Older works", subIndex: 1, urlIndex: 2)
            links("facts", "Sources", subIndex: nil, urlIndex: 1)
            bullets("writing", "Writing on the topic")
            text("todo", "Next step")
            more
        }
    }

    @ViewBuilder private func text(_ key: String, _ title: String) -> some View {
        if let s = ideasStr(research, key) {
            IdeasBlock(title: title) { Text(s).textSelection(.enabled) }
        }
    }

    @ViewBuilder private func bullets(_ key: String, _ title: String) -> some View {
        let list = ideasStrings(research, key)
        if !list.isEmpty {
            IdeasBlock(title: title) {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(Array(list.enumerated()), id: \.offset) { _, s in
                        HStack(alignment: .firstTextBaseline, spacing: 8) {
                            Text("•").foregroundStyle(Brand.tealText)
                            Text(s).textSelection(.enabled)
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder private var hooks: some View {
        let list = ideasTuples(research, "hook")
        if !list.isEmpty {
            IdeasBlock(title: "Trigger") {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(Array(list.enumerated()), id: \.offset) { _, h in
                        IdeasLinkLine(title: h.first ?? "", sub: nil, url: h.count > 1 ? h[1] : nil)
                    }
                }
            }
        }
    }

    @ViewBuilder private var videos: some View {
        let list = ideasTuples(research, "videos")
        if !list.isEmpty {
            IdeasBlock(title: "Videos (\(list.count))") {
                VStack(alignment: .leading, spacing: 8) {
                    ForEach(Array(list.enumerated()), id: \.offset) { _, v in
                        IdeasLinkLine(title: v.first ?? "", sub: videoSub(v), url: v.count > 5 ? v[5] : nil)
                    }
                }
            }
        }
    }

    private func videoSub(_ v: [String]) -> String? {
        var meta: [String] = []
        for idx in [1, 3, 4] where idx < v.count {
            let s = v[idx].trimmingCharacters(in: .whitespaces)
            if !s.isEmpty && s != "unverified" { meta.append(s) }
        }
        var lines: [String] = []
        if !meta.isEmpty { lines.append(meta.joined(separator: " · ")) }
        if v.count > 6, !v[6].isEmpty { lines.append(v[6]) }
        return lines.isEmpty ? nil : lines.joined(separator: "\n")
    }

    @ViewBuilder private func links(_ key: String, _ title: String, subIndex: Int?, urlIndex: Int) -> some View {
        let list = ideasTuples(research, key)
        if !list.isEmpty {
            IdeasBlock(title: title) {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(Array(list.enumerated()), id: \.offset) { _, x in
                        IdeasLinkLine(title: x.first ?? "",
                                      sub: subIndex.flatMap { $0 < x.count ? x[$0] : nil },
                                      url: urlIndex < x.count ? x[urlIndex] : nil)
                    }
                }
            }
        }
    }

    /// Any other plain text fields the research run wrote.
    @ViewBuilder private var more: some View {
        let rows = extraRows
        if !rows.isEmpty {
            IdeasBlock(title: "More") {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(rows, id: \.0) { row in
                        HStack(alignment: .firstTextBaseline) {
                            Text(row.0).foregroundStyle(.secondary).frame(width: 100, alignment: .leading)
                            Text(row.1).textSelection(.enabled)
                        }
                        .font(.callout)
                    }
                }
            }
        }
    }

    private var extraRows: [(String, String)] {
        let known: Set<String> = ["id", "de", "title", "icon", "sat", "satLabel", "added", "addedAt", "checked", "suggested", "pitch", "hook",
                                  "fit", "format", "verdict", "gaps", "covered", "videos", "older", "facts", "writing", "todo"]
        guard let o = research.object else { return [] }
        var out: [(String, String)] = []
        for k in o.keys.sorted() where !known.contains(k) {
            if let s = o[k]?.string, !s.isEmpty { out.append((k, s)) }
        }
        return out
    }
}

private struct IdeasLinkLine: View {
    let title: String
    let sub: String?
    let url: String?

    var body: some View {
        if let u = url, !u.isEmpty, let link = URL(string: u) {
            Link(destination: link) { content(linked: true) }
                .buttonStyle(.plain)
                .help(u)
        } else {
            content(linked: false)
        }
    }

    private func content(linked: Bool) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            HStack(spacing: 4) {
                Text(title).foregroundStyle(linked ? Brand.tealText : Color.primary)
                if linked { Image(systemName: "arrow.up.right").font(.caption2).foregroundStyle(Brand.tealText) }
            }
            if let s = sub, !s.isEmpty {
                Text(s).font(.caption).foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// MARK: - Editor

struct IdeasEditTarget: Identifiable {
    let id = UUID()
    let idea: Idea?
}

struct IdeasEditorSheet: View {
    let idea: Idea?
    let store: IdeasStore
    @Environment(\.dismiss) private var dismiss
    @State private var draft: IdeasDraft
    @State private var tried = false
    @State private var iconManual: Bool

    init(idea: Idea?, store: IdeasStore) {
        self.idea = idea
        self.store = store
        let d = idea.map { IdeasDraft($0) } ?? IdeasDraft()
        _draft = State(initialValue: d)
        _iconManual = State(initialValue: !d.icon.isEmpty)
    }

    var body: some View {
        VStack(spacing: 0) {
            Form {
                Section {
                    HStack(spacing: 10) {
                        IdeasEmojiButton(title: draft.title, icon: $draft.icon, manual: $iconManual, size: 36)
                        TextField("Title", text: $draft.title)
                    }
                    if tried && draft.title.trimmingCharacters(in: .whitespaces).isEmpty {
                        Text("Title is required").font(.caption).foregroundStyle(.red)
                    }
                    TextField("Notes", text: $draft.body, axis: .vertical).lineLimit(4...10)
                }
                Section {
                    Picker("Status", selection: $draft.status) {
                        ForEach(Idea.statuses, id: \.self) { Text($0.capitalized).tag($0) }
                    }
                    TextField("Tags (comma-separated)", text: $draft.tags)
                    TextField("Niche", text: $draft.niche)
                }
                Section {
                    TextField("Source", text: $draft.source)
                    TextField("Source URL", text: $draft.sourceUrl)
                }
            }
            .formStyle(.grouped)
            HStack {
                Spacer()
                Button("Cancel", role: .cancel) { dismiss() }.keyboardShortcut(.cancelAction)
                Button(store.saving ? "Saving…" : "Save") { save() }
                    .buttonStyle(.glassProminent)
                    .keyboardShortcut(.defaultAction)
                    .disabled(store.saving)
            }
            .padding(16)
        }
        .frame(minWidth: 480, minHeight: 520)
        .navigationTitle(idea == nil ? "New idea" : "Edit idea")
    }

    private func save() {
        tried = true
        if draft.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return }
        let id = idea?.id
        Task {
            let ok = await store.save(id: id, draft: draft)
            if ok { dismiss() }
        }
    }
}

// MARK: - Quick capture

/// The "Add idea" sheet: a title, an optional line of notes, an emoji and the column it goes into.
/// Everything else is edited later from the details panel.
struct IdeasQuickAddSheet: View {
    let store: IdeasStore
    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @State private var notes = ""
    @State private var icon = ""
    @State private var iconManual = false
    @State private var stage: IdeaStage = .pinned
    @State private var busy = false
    @FocusState private var titleFocused: Bool

    private var canAdd: Bool { !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !busy }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(alignment: .center, spacing: 14) {
                IdeasEmojiButton(title: title, icon: $icon, manual: $iconManual)
                TextField("What's the idea?", text: $title)
                    .textFieldStyle(.plain)
                    .font(.system(size: 22, weight: .semibold, design: .rounded))
                    .focused($titleFocused)
                    .onSubmit(add)
            }
            TextField("A line or two: hook, angle, why now", text: $notes, axis: .vertical)
                .textFieldStyle(.plain)
                .font(.body)
                .lineLimit(2...8)
                .padding(12)
                .background(.background.secondary.opacity(0.6), in: .rect(cornerRadius: 12))
            HStack(spacing: 12) {
                Text("Put it in").foregroundStyle(.secondary)
                Picker("Put it in", selection: $stage) {
                    ForEach([IdeaStage.inbox, .pinned, .backlog]) { s in
                        Label(s.title, systemImage: s.symbol).tag(s)
                    }
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .fixedSize()
                Spacer(minLength: 8)
                Button("Cancel", role: .cancel) { dismiss() }
                    .keyboardShortcut(.cancelAction)
                Button(busy ? "Adding…" : "Add idea", action: add)
                    .buttonStyle(.glassProminent)
                    .keyboardShortcut(.defaultAction)
                    .disabled(!canAdd)
            }
            .controlSize(.large)
        }
        .padding(24)
        .frame(width: 560)
        .onAppear { titleFocused = true }
    }

    private func add() {
        guard canAdd else { return }
        busy = true
        Task {
            let ok = await store.quickAdd(title: title.trimmingCharacters(in: .whitespacesAndNewlines),
                                          notes: notes, icon: icon, stage: stage)
            busy = false
            if ok { dismiss() }
        }
    }
}

/// A small grid of emojis that suit video ideas, plus a field for any other one.
private struct IdeasEmojiPicker: View {
    let selection: String
    let onPick: (String) -> Void
    @State private var custom = ""

    private static let emojis = [
        "💡", "🎤", "🎬", "📱", "🤖", "🧠", "🔬", "🧪", "📊", "📈", "🗳️", "⚖️",
        "🏛️", "🇪🇺", "🌍", "🔥", "⚡", "☢️", "💰", "🪙", "🛡️", "🔒", "👀", "🕵️",
        "📰", "📚", "✍️", "🎭", "😂", "🤔", "❤️", "🚀", "🏗️", "🚗", "🌱", "🐱",
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            LazyVGrid(columns: Array(repeating: GridItem(.fixed(34), spacing: 4), count: 9), spacing: 4) {
                ForEach(Self.emojis, id: \.self) { e in
                    Button { onPick(e) } label: {
                        Text(e).font(.system(size: 22)).frame(width: 34, height: 34)
                            .background(selection == e ? Color.accentColor.opacity(0.25) : .clear, in: .rect(cornerRadius: 8))
                            .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                }
            }
            HStack {
                TextField("Or type one", text: $custom)
                    .textFieldStyle(.roundedBorder)
                    .frame(width: 120)
                    .onSubmit {
                        if let first = custom.trimmingCharacters(in: .whitespaces).first { onPick(String(first)) }
                    }
                Spacer()
                if !selection.isEmpty {
                    Button("No emoji") { onPick("") }.buttonStyle(.borderless)
                }
            }
        }
        .padding(12)
    }
}

/// The emoji button of the idea sheets. While you type the title it suggests an emoji (sparkle badge),
/// on the device only; once you pick one yourself the suggestion stops, and "auto" brings it back.
struct IdeasEmojiButton: View {
    let title: String
    @Binding var icon: String
    @Binding var manual: Bool
    var size: CGFloat = 54
    @State private var suggestion: EmojiSuggester.Suggestion?
    @State private var picking = false

    private var shown: String { icon.isEmpty ? "💡" : icon }
    private var isAuto: Bool { !manual && suggestion != nil && !icon.isEmpty }

    var body: some View {
        VStack(spacing: 3) {
            Button { picking = true } label: {
                Text(shown)
                    .font(.system(size: size * 0.56))
                    .frame(width: size, height: size)
                    .opacity(icon.isEmpty ? 0.5 : 1)
                    .contentShape(.circle)
                    .contentTransition(.opacity)
                    .animation(.smooth(duration: 0.2), value: shown)
            }
            .buttonStyle(.plain)
            .glassEffect(.regular.interactive(), in: .circle)
            .overlay(alignment: .topTrailing) {
                if isAuto {
                    Image(systemName: "sparkles")
                        .font(.system(size: 9, weight: .bold))
                        .foregroundStyle(Brand.teal)
                        .padding(3)
                        .background(.regularMaterial, in: .circle)
                        .offset(x: 2, y: -2)
                        .transition(.scale.combined(with: .opacity))
                }
            }
            .help(helpText)
            .accessibilityLabel(icon.isEmpty ? "Pick an emoji" : "Emoji \(icon)\(isAuto ? ", suggested" : ""), change")
            .popover(isPresented: $picking, arrowEdge: .bottom) {
                IdeasEmojiPicker(selection: icon) { pick in
                    icon = pick
                    manual = true
                    picking = false
                }
            }
            if manual, let s = suggestion, s.emoji != icon {
                Button {
                    manual = false
                    icon = s.emoji
                } label: {
                    Label("auto", systemImage: "arrow.counterclockwise").font(.caption2)
                }
                .buttonStyle(.borderless)
                .foregroundStyle(.secondary)
                .help("Use the suggestion from the title again (\(s.emoji))")
            }
        }
        .animation(.smooth(duration: 0.2), value: isAuto)
        .task(id: title) {
            try? await Task.sleep(for: .milliseconds(400))
            if Task.isCancelled { return }
            let t = title.trimmingCharacters(in: .whitespacesAndNewlines)
            let s: EmojiSuggester.Suggestion? = t.count < 3 ? nil : await EmojiSuggester.suggest(t)
            if Task.isCancelled { return }
            suggestion = s
            if !manual { icon = s?.emoji ?? "" }
        }
    }

    private var helpText: String {
        if isAuto, let s = suggestion { return "Suggested from the title (\(s.engine.rawValue)). Click to choose your own." }
        return "Pick an emoji for the card"
    }
}
