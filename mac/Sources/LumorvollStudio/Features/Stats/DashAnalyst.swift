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
                        ScrollView(.horizontal, showsIndicators: false) {
                            GlassChips(options: analyst.map { $0.week }, selection: Binding(
                                get: { a.week }, set: { selected = $0 }
                            ), label: { dashWeekLabel($0) })
                            .padding(.vertical, 2)
                        }
                    }
                    if let t = a.title, !t.isEmpty { Text(t).font(.headline) }
                    if let s = a.summary, !s.isEmpty {
                        Text(s).textSelection(.enabled).fixedSize(horizontal: false, vertical: true)
                    }
                    section("What the numbers show", a.shows)
                    section("Lessons", a.lessons)
                    section("Decisions", a.decisions)
                }
            }
            .id(a.week)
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
