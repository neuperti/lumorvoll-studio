import SwiftUI

/// Bullet list collapsed to `limit` items with a "Show all" toggle.
struct DashBulletList: View {
    let items: [String]
    var limit = 3
    @State private var all = false

    var body: some View {
        let shown = (all || items.count <= limit) ? items : Array(items.prefix(limit))
        VStack(alignment: .leading, spacing: 6) {
            ForEach(Array(shown.enumerated()), id: \.offset) { _, t in
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text("•").foregroundStyle(Brand.tealText)
                    Text(t).textSelection(.enabled).fixedSize(horizontal: false, vertical: true)
                }
            }
            if items.count > limit {
                Button(all ? "Show less" : "Show all \(items.count)") { withAnimation(.smooth) { all.toggle() } }
                    .buttonStyle(.link)
                    .font(.callout)
            }
        }
    }
}

/// The Analyst's weekly takeaways: week chips (newest first), title, summary, what the numbers show, lessons, decisions.
struct DashAnalystCard: View {
    let analyst: [DashAnalyst]
    @State private var selected = ""
    @State private var reading: DashAnalyst?
    @Environment(AppModel.self) private var model

    private var current: DashAnalyst? {
        analyst.first { $0.week == selected } ?? analyst.first
    }

    var body: some View {
        if let a = current {
            Card {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(spacing: 8) {
                        Image(systemName: "sparkles").font(.title3).foregroundStyle(Brand.tealText)
                        Text("Analyst's takeaways").font(.title3.weight(.semibold))
                    }
                    if analyst.count > 1 {
                        GlassChips(options: analyst.map { $0.week }, selection: Binding(
                            get: { a.week }, set: { selected = $0 }
                        ), label: { dashWeekLabel($0) })
                        .padding(.vertical, 2)
                    }
                    if let t = a.title, !t.isEmpty { Text(t).font(.headline) }
                    if let s = a.summary, !s.isEmpty {
                        Text(s).textSelection(.enabled).fixedSize(horizontal: false, vertical: true)
                    }
                    section("What the numbers show", a.shows)
                    section("Lessons", a.lessons)
                    section("Decisions", a.decisions)
                    if model.analystWeeks?.isEmpty == false {
                        Button { reading = a } label: { Label("Read full summary", systemImage: "doc.text") }
                            .buttonStyle(.link)
                            .padding(.top, 2)
                    }
                }
            }
            .id(a.week)
            .sheet(item: $reading) { w in DashAnalystSheet(week: w) }
        }
    }

    @ViewBuilder
    private func section(_ head: String, _ items: [String]) -> some View {
        if !items.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                Text(head).font(.subheadline.weight(.semibold)).padding(.top, 4)
                DashBulletList(items: items)
            }
        }
    }
}

/// The week's whole Analyst file, from the server (/v1/analyst/{week}), rendered as simple markdown.
struct DashAnalystSheet: View {
    let week: DashAnalyst
    @State private var markdown: String?
    @State private var failed = false
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Image(systemName: "sparkles").foregroundStyle(Brand.tealText)
                Text("Analyst · " + dashWeekLabel(week.week)).font(.headline)
                Spacer()
                Button("Done") { dismiss() }.keyboardShortcut(.defaultAction)
            }
            .padding(16)
            Divider()
            ScrollView {
                Group {
                    if let markdown { DashMarkdown(text: markdown) }
                    else if failed { Text("The full summary isn't available from the server.").foregroundStyle(.secondary) }
                    else { ProgressView().frame(maxWidth: .infinity) }
                }
                .padding(24)
                .frame(maxWidth: 680, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
        }
        .frame(minWidth: 560, idealWidth: 720, minHeight: 480, idealHeight: 720)
        .task {
            if let m = week.markdown, !m.isEmpty { markdown = m; return }
            do {
                let w = try await model.api?.analystWeek(week.week)
                if let m = w?.markdown, !m.isEmpty { markdown = m } else { failed = true }
            } catch { failed = true }
        }
    }
}

/// Headings, bullets, numbered lines, quotes and paragraphs; inline markdown (bold, italics, links, code) inside.
struct DashMarkdown: View {
    let text: String

    private enum Block: Hashable { case heading(Int, String), bullet(String), numbered(String, String), quote(String), para(String), rule }

    private var blocks: [Block] {
        var out: [Block] = []
        var para: [String] = []
        func flush() { if !para.isEmpty { out.append(.para(para.joined(separator: " "))); para = [] } }
        for raw in text.components(separatedBy: .newlines) {
            let line = raw.trimmingCharacters(in: .whitespaces)
            if line.isEmpty { flush(); continue }
            if line.hasPrefix("---") && line.allSatisfy({ $0 == "-" }) { flush(); out.append(.rule); continue }
            if line.hasPrefix("#") {
                flush()
                let level = line.prefix { $0 == "#" }.count
                out.append(.heading(level, String(line.dropFirst(level)).trimmingCharacters(in: .whitespaces)))
            } else if line.hasPrefix("- ") || line.hasPrefix("* ") {
                flush(); out.append(.bullet(String(line.dropFirst(2))))
            } else if let dot = line.firstIndex(of: "."), line[..<dot].allSatisfy(\.isNumber), !line[..<dot].isEmpty,
                      line[line.index(after: dot)...].hasPrefix(" ") {
                flush(); out.append(.numbered(String(line[..<dot]), String(line[line.index(dot, offsetBy: 2)...])))
            } else if line.hasPrefix(">") {
                flush(); out.append(.quote(String(line.dropFirst()).trimmingCharacters(in: .whitespaces)))
            } else {
                para.append(line)
            }
        }
        flush()
        return out
    }

    private func inline(_ s: String) -> Text {
        let a = (try? AttributedString(markdown: s, options: .init(interpretedSyntax: .inlineOnlyPreservingWhitespace))) ?? AttributedString(s)
        return Text(a)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ForEach(Array(blocks.enumerated()), id: \.offset) { _, b in
                switch b {
                case .heading(let l, let t):
                    inline(t).font(l <= 1 ? .title2.bold() : l == 2 ? .title3.weight(.semibold) : .headline)
                        .padding(.top, l <= 2 ? 8 : 4)
                case .bullet(let t):
                    HStack(alignment: .firstTextBaseline, spacing: 8) { Text("•").foregroundStyle(Brand.tealText); inline(t) }
                case .numbered(let n, let t):
                    HStack(alignment: .firstTextBaseline, spacing: 8) { Text(n + ".").foregroundStyle(Brand.tealText).monospacedDigit(); inline(t) }
                case .quote(let t):
                    inline(t).foregroundStyle(.secondary).padding(.leading, 12)
                        .overlay(alignment: .leading) { Capsule().fill(Brand.teal.opacity(0.5)).frame(width: 3) }
                case .para(let t):
                    inline(t)
                case .rule:
                    Divider()
                }
            }
        }
        .textSelection(.enabled)
        .fixedSize(horizontal: false, vertical: true)
    }
}
