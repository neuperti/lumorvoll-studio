import SwiftUI

struct PostsScreen: View {
    @Remembered("posts.filter") private var filter = "all"
    @Remembered("posts.sort") private var sort = DashPostSort.views
    @Remembered("posts.query") private var query = ""
    @Remembered("posts.selection") private var selection = Set<String>()

    var body: some View {
        DashScaffold(title: "Posts") { d in
            PostsContent(d: d, filter: $filter, sort: $sort, query: query, selection: $selection)
        }
        .searchable(text: $query, placement: .toolbar, prompt: "Search posts")
    }
}

private struct PostsContent: View {
    let d: DashDashboard
    @Binding var filter: String
    @Binding var sort: DashPostSort
    let query: String
    @Binding var selection: Set<String>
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
        MasterDetail {
            listColumn
        } detail: {
            detail
        }
    }

    private var listColumn: some View {
        VStack(spacing: 0) {
            controls
            List(posts, selection: $selection) { p in
                PostRow(d: d, p: p) { open(p) }
                    .listRowSeparator(.hidden)
                    .listRowInsets(EdgeInsets(top: 4, leading: 12, bottom: 4, trailing: 12))
            }
            .listStyle(.plain)
            .scrollContentBackground(.hidden)
            .scrollEdgeEffectStyle(.soft, for: .top)
            .rememberScroll("posts.\(filter)", ready: !posts.isEmpty)
            .overlay {
                if posts.isEmpty {
                    ContentUnavailableView("No posts", systemImage: "list.bullet.rectangle",
                                           description: Text("Posts show up here after the next sync."))
                }
            }
            .pagerPage()
        }
        .swipeFilters(keys, selection: $filter)
    }

    @ViewBuilder
    private var detail: some View {
        if selection.count == 1, let id = selection.first, let p = all.first(where: { $0.id == id }) {
            PostDetailView(source: .dash(p)).id(id)
        } else if selection.count > 1 {
            ContentUnavailableView("\(selection.count) posts selected", systemImage: "checkmark.circle",
                                   description: Text("Pick one to see its details."))
        } else {
            ContentUnavailableView("Pick a post", systemImage: "list.bullet.rectangle",
                                   description: Text("Its numbers and how they grew over time."))
        }
    }

    private var controls: some View {
        VStack(alignment: .leading, spacing: 8) {
            GlassChips(options: keys, selection: $filter, symbol: { $0 == "all" ? allChipSymbol : nil }) { $0 == "all" ? "All" : d.platformName($0) }
                .padding(.vertical, 2)
            Picker("Sort", selection: $sort) {
                ForEach(DashPostSort.allCases, id: \.self) { Text($0.rawValue).tag($0) }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .help("Sort posts")
        }
        .padding(.horizontal, 12).padding(.vertical, 8)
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
        HStack(alignment: .top, spacing: 12) {
            PlatformGlyph(key: p.platform, size: 22).padding(.top, 2)
            VStack(alignment: .leading, spacing: 4) {
                Text(p.firstLine).font(.body.weight(.medium)).lineLimit(2).multilineTextAlignment(.leading)
                if !meta.isEmpty { Text(meta).font(.caption).foregroundStyle(.secondary) }
                numbers
            }
            Spacer(minLength: 8)
            if p.nonBlankURL != nil {
                Button(action: open) {
                    Image(systemName: "arrow.up.right.square").font(.body)
                }
                .buttonStyle(.borderless)
                .help("Open on \(d.platformName(p.platform))")
                .accessibilityLabel("Open on \(d.platformName(p.platform))")
            }
        }
        .padding(.vertical, 6)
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
        ViewThatFits(in: .horizontal) {
            allNumbers
            HStack(spacing: 14) {
                if Platform.countsViews(PostMatch.platform(p.platform)) { stat(Fmt.compact(p.views), viewsWord) }
                stat(Fmt.compact(p.likes), "likes")
                stat(Fmt.compact(p.comments), "comments")
            }
        }
    }

    private var allNumbers: some View {
        HStack(spacing: 14) {
            if Platform.countsViews(PostMatch.platform(p.platform)) { stat(Fmt.compact(p.views), viewsWord) }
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
