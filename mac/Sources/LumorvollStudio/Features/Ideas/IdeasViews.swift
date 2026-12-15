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

/// Saturation of YouTube (0-100) as a thin bar, red above 60.
struct IdeasSatMeter: View {
    let sat: Int
    var label: String? = nil
    var body: some View {
        let hot = sat > 60
        let c: Color = hot ? .red : Brand.teal
        let frac = CGFloat(min(max(sat, 0), 100)) / 100
        HStack(spacing: 8) {
            Capsule().fill(.quaternary).frame(width: 64, height: 5)
                .overlay(alignment: .leading) { Capsule().fill(c).frame(width: 64 * frac, height: 5) }
            Text(satText(hot)).font(.caption2).foregroundStyle(hot ? Color.red : Color.secondary)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("YouTube saturation \(sat) percent")
    }
    private func satText(_ hot: Bool) -> String {
        var parts: [String] = []
        if let l = label, !l.isEmpty { parts.append(l) }
        if hot { parts.append("hot") }
        return parts.isEmpty ? "\(sat)" : parts.joined(separator: " · ")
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

// MARK: - Row

struct IdeasRow: View {
    let idea: Idea
    let section: IdeasSection

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Text(idea.ideasEmoji).font(.system(size: 26)).frame(width: 34)
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text(idea.title).font(.body.weight(.semibold)).lineLimit(2)
                    if section == .new {
                        Text("NEW").font(.system(size: 9, weight: .bold, design: .rounded))
                            .padding(.horizontal, 5).padding(.vertical, 1)
                            .background(Brand.pink.opacity(0.35), in: .capsule)
                    }
                }
                if let sub = idea.ideasSubtitle {
                    Text(sub).font(.callout).foregroundStyle(.secondary).lineLimit(1)
                }
                metaLine
                if let sat = idea.sat {
                    IdeasSatMeter(sat: sat, label: ideasStr(idea.research, "satLabel"))
                }
            }
            Spacer(minLength: 0)
            if idea.board == "pinned" {
                Image(systemName: "pin.fill").font(.caption).foregroundStyle(Brand.tealText)
            }
        }
        .padding(.vertical, 4)
        .contentShape(Rectangle())
    }

    @ViewBuilder private var metaLine: some View {
        let parts = metaParts
        if !parts.isEmpty {
            Text(parts.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary).lineLimit(1)
        } else if idea.research == nil || idea.research?.isNull == true {
            Text(idea.slug == nil ? "Your idea · research after the next run" : "Your idea")
                .font(.caption2).foregroundStyle(.tertiary)
        }
    }

    private var metaParts: [String] {
        var p: [String] = []
        if let n = idea.niche, !n.isEmpty { p.append(n) }
        if let s = idea.score { p.append(String(format: "score %.1f", s)) }
        for t in (idea.tags ?? []).prefix(3) { p.append("#" + t) }
        return p
    }
}

// MARK: - Detail

struct IdeasDetailView: View {
    let idea: Idea
    let section: IdeasSection

    @Environment(\.openURL) private var openURL

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                hero
                if let b = idea.body, !b.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    IdeasBlock(title: "Notes") { Text(b).textSelection(.enabled) }
                }
                researchSection
                infoBlock
            }
            .padding(24)
            .frame(maxWidth: 820, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
        .background { AmbientBackground() }
    }

    private var hero: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 14) {
                Text(idea.ideasEmoji).font(.system(size: 52))
                VStack(alignment: .leading, spacing: 6) {
                    Text(idea.title)
                        .font(.system(size: 30, weight: .bold, design: .rounded))
                        .textSelection(.enabled)
                    if let sub = idea.ideasSubtitle {
                        Text(sub).font(.title3).foregroundStyle(.secondary)
                    }
                    Text(heroMeta).font(.caption).foregroundStyle(.secondary)
                }
            }
            tagRow
        }
        .padding(.top, 8)
    }

    private var heroMeta: String {
        var p: [String] = [idea.suggested == true ? "Suggestion" : "Your idea"]
        if let a = ideasStr(idea.research, "added") { p.append("added \(a)") }
        if let c = ideasStr(idea.research, "checked") { p.append("YouTube checked \(c)") }
        p.append(section.title)
        return p.joined(separator: " · ")
    }

    @ViewBuilder private var tagRow: some View {
        let chips = capsuleTexts
        if !chips.isEmpty {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 60), spacing: 6, alignment: .leading)], alignment: .leading, spacing: 6) {
                ForEach(chips, id: \.self) { t in
                    Text(t).font(.callout)
                        .padding(.horizontal, 10).padding(.vertical, 3)
                        .background(Brand.teal.opacity(0.14), in: .capsule)
                        .foregroundStyle(Brand.tealText)
                }
            }
        }
    }

    private var capsuleTexts: [String] {
        var out: [String] = []
        if let s = idea.status, !s.isEmpty { out.append(s.capitalized) }
        if let n = idea.niche, !n.isEmpty { out.append(n) }
        for t in idea.tags ?? [] { out.append("#" + t) }
        return out
    }

    // Research

    @ViewBuilder private var researchSection: some View {
        if let r = idea.research, !r.isNull, r.object != nil {
            IdeasResearchView(research: r, sat: idea.sat)
        } else {
            Text("No research yet. The Video ideas tool researches your own ideas on its next run.")
                .foregroundStyle(.secondary)
        }
    }

    // Info

    private var infoBlock: some View {
        IdeasBlock(title: "Details") {
            VStack(alignment: .leading, spacing: 6) {
                if let s = idea.source, !s.isEmpty { infoRow("Source", s) }
                if let u = idea.sourceUrl, let url = URL(string: u), !u.isEmpty {
                    HStack(alignment: .firstTextBaseline) {
                        Text("Link").foregroundStyle(.secondary).frame(width: 80, alignment: .leading)
                        Link(u, destination: url).lineLimit(1).truncationMode(.middle)
                    }
                }
                if let s = idea.score { infoRow("Score", String(format: "%.1f", s)) }
                if idea.createdAt != nil { infoRow("Created", Fmt.dateTime(idea.createdAt)) }
                if idea.updatedAt != nil {
                    infoRow("Updated", Fmt.dateTime(idea.updatedAt) + (idea.updatedBy.map { " by \($0)" } ?? ""))
                }
                if idea.researchAt != nil { infoRow("Research", Fmt.dateTime(idea.researchAt)) }
            }
            .font(.callout)
        }
    }

    private func infoRow(_ k: String, _ v: String) -> some View {
        HStack(alignment: .firstTextBaseline) {
            Text(k).foregroundStyle(.secondary).frame(width: 80, alignment: .leading)
            Text(v).textSelection(.enabled)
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
                IdeasBlock(title: "YouTube saturation") {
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

    init(idea: Idea?, store: IdeasStore) {
        self.idea = idea
        self.store = store
        _draft = State(initialValue: idea.map { IdeasDraft($0) } ?? IdeasDraft())
    }

    var body: some View {
        VStack(spacing: 0) {
            Form {
                Section {
                    TextField("Title", text: $draft.title)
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
