import SwiftUI

struct PostsScreen: View {
    @State private var filter = "all"
    @State private var sort = DashPostSort.views
    @State private var query = ""

    var body: some View {
        DashScaffold(title: "Posts") { d in
            PostsContent(d: d, filter: $filter, sort: $sort, query: query)
        }
        .searchable(text: $query, placement: .toolbar, prompt: "Search posts")
    }
}

private struct PostsContent: View {
    let d: DashDashboard
    @Binding var filter: String
    @Binding var sort: DashPostSort
    let query: String
    @Environment(\.openURL) private var openURL

    private var all: [DashPost] { d.latestPosts }

    private var keys: [String] {
        let present = Set(all.map { $0.platform })
        let ordered = Platform.order.filter { present.contains($0) }
        let rest = present.subtracting(ordered).sorted()
        return ["all"] + ordered + rest
    }

    private var posts: [DashPost] {
        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
        let base = all.filter { p in
            (filter == "all" || p.platform == filter)
                && (q.isEmpty || (p.title ?? "").lowercased().contains(q) || (p.type ?? "").lowercased().contains(q))
        }
        return base.dashSorted(sort)
    }

    var body: some View {
        VStack(spacing: 0) {
            controls
            ScrollView {
                LazyVStack(spacing: 8) {
                    if posts.isEmpty {
                        ContentUnavailableView("No posts", systemImage: "list.bullet.rectangle",
                                               description: Text("Posts show up here after the next sync."))
                            .padding(.top, 60)
                    }
                    ForEach(posts) { p in
                        PostRow(d: d, p: p) { open(p) }
                    }
                }
                .padding(.horizontal, 20).padding(.bottom, 20).padding(.top, 4)
                .frame(maxWidth: 980).frame(maxWidth: .infinity)
            }
            .scrollEdgeEffectStyle(.soft, for: .top)
            .pagerPage()
        }
        .swipeFilters(keys, selection: $filter)
    }

    private var controls: some View {
        HStack(spacing: 14) {
            ScrollView(.horizontal, showsIndicators: false) {
                GlassChips(options: keys, selection: $filter, symbol: { $0 == "all" ? allChipSymbol : nil }) { $0 == "all" ? "All" : d.platformName($0) }
                    .padding(.vertical, 2)
            }
            .frame(maxWidth: 560)
            Spacer(minLength: 8)
            Picker("Sort", selection: $sort) {
                ForEach(DashPostSort.allCases, id: \.self) { Text($0.rawValue).tag($0) }
            }
            .pickerStyle(.segmented)
            .frame(width: 230)
            .labelsHidden()
            .help("Sort posts")
        }
        .padding(.horizontal, 20).padding(.vertical, 10)
    }

    private func open(_ p: DashPost) {
        openURLString(p.nonBlankURL, with: openURL)
    }
}

private struct PostRow: View {
    let d: DashDashboard
    let p: DashPost
    let open: () -> Void

    private var meta: String {
        var parts: [String] = []
        if let t = DashStyle.pretty(p.type) { parts.append(t) }
        if let pub = p.published, !pub.isEmpty { parts.append(Fmt.day(pub)) }
        return parts.joined(separator: " · ")
    }

    private var viewsWord: String {
        d.platforms.first(where: { $0.key == p.platform })?.viewsMeans == "impressions" ? "impr." : "views"
    }

    var body: some View {
        Button(action: open) {
            HStack(alignment: .top, spacing: 12) {
                PlatformGlyph(key: p.platform, size: 22).padding(.top, 2)
                VStack(alignment: .leading, spacing: 4) {
                    Text(p.firstLine).font(.body.weight(.medium)).lineLimit(2).multilineTextAlignment(.leading)
                    if !meta.isEmpty { Text(meta).font(.caption).foregroundStyle(.secondary) }
                    numbers
                }
                Spacer(minLength: 8)
                if p.nonBlankURL != nil {
                    Image(systemName: "arrow.up.right").font(.caption).foregroundStyle(.tertiary)
                }
            }
            .dashRow()
        }
        .buttonStyle(.plain)
        .disabled(p.nonBlankURL == nil)
        .contextMenu {
            if let u = p.nonBlankURL {
                Button("Open in browser") { open() }
                Button("Copy link") {
                    NSPasteboard.general.clearContents()
                    NSPasteboard.general.setString(u, forType: .string)
                }
            }
        }
    }

    private var numbers: some View {
        HStack(spacing: 14) {
            stat(Fmt.compact(p.views), viewsWord)
            stat(Fmt.compact(p.likes), "likes")
            stat(Fmt.compact(p.comments), "comments")
            if p.shares != nil { stat(Fmt.compact(p.shares), "shares") }
            if p.saves != nil { stat(Fmt.compact(p.saves), "saves") }
            if let r = p.reachText, !r.isEmpty { stat(r, "reach") }
            if let a = p.avgWatch, !a.isEmpty { stat(a, "avg watch") }
        }
    }

    private func stat(_ value: String, _ label: String) -> some View {
        HStack(spacing: 4) {
            Text(value).font(.system(.callout, design: .rounded, weight: .semibold)).monospacedDigit()
            Text(label).font(.caption).foregroundStyle(.secondary)
        }
    }
}
