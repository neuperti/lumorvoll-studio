import SwiftUI

/// The first tab: what matters right now (port of the Android 2.23 Home screen).
struct HomeScreen: View {
    @Environment(AppModel.self) private var model
    @State private var store = HomeStore()
    private let dash = DashShared.store

    private var taskID: String { "\(model.refreshTick)|\(model.shareLink)|\(model.hasKey)" }

    var body: some View {
        let data = dash.data
        TimelineView(.everyMinute) { ctx in
            HomeContent(now: ctx.date, store: store, dash: data)
                // Today's posts are checked against the server's posts every minute.
                .task(id: "\(Int(ctx.date.timeIntervalSince1970 / 60))|\(model.refreshTick)") {
                    await PostsIndex.shared.refreshIfStale(api: model.api, tick: model.refreshTick)
                }
        }
        .background { AmbientBackground() }
        .navigationTitle("Home")
        .task(id: taskID) {
            async let a: Void = dash.refresh(shareLink: model.shareLink, tick: model.refreshTick)
            async let b: Void = store.load(api: model.api)
            await a
            await b
        }
    }
}

private struct HomeContent: View {
    let now: Date
    let store: HomeStore
    let dash: DashDashboard?
    @Environment(AppModel.self) private var model

    private var today: String { ISODate.dayString(now) }
    private var plan: [HomePlanItem] {
        _ = DismissedWarningsStore.shared.version  // redraw after a dismiss
        let index = PostsIndex.shared
        return dash.map { HomeLogic.todayPlan($0.upcoming, now: now, posts: index.lastLoad == nil ? nil : index.posts) } ?? []
    }
    private var gig: Gig? { HomeLogic.nextGig(store.gigs, today: today) }
    private var nextGigs: [Gig] {
        Array(store.gigs.filter { $0.gigsIsUpcoming(today) }
            .sorted { ($0.date, $0.startTime ?? "") < ($1.date, $1.startTime ?? "") }
            .prefix(2))
    }
    private var applyCandidates: [StudioFormat] { ApplySuggester.candidates(store.formats, today: today) }
    private var gigDays: Int? { gig.flatMap { FormatsText.daysUntil($0.date, today: today) } }
    private var gigSoon: Bool { (gigDays ?? 99) <= 7 }
    private var deadlines: [StudioFormat] { HomeLogic.deadlines(store.formats, today: today) }
    private var comments: HomeCommentSummary? {
        HomeLogic.commentSummary(store.comments, serverTotal: model.overview?.unansweredComments)
    }
    private var analyst: DashAnalyst? { dash?.analyst.first }
    private var top: [HomeTopItem] { HomeLogic.topContent(store.topRows, now: now) }
    private var pinned: [Idea] { HomeLogic.pinnedIdeas(store.ideas) }
    @State private var width: CGFloat = 1000

    /// Columns for the card grid: as many 320 pt columns as fit, at most 3.
    private var columns: Int { max(1, min(3, Int((width + 16) / (320 + 16)))) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                hero
                grid
            }
            .padding(24)
            .frame(maxWidth: 1200)
            .onGeometryChange(for: CGFloat.self) { $0.size.width - 48 } action: { width = $0 }
            .frame(maxWidth: .infinity)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
    }

    // MARK: Hero

    private var hero: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(HomeLogic.greeting(now))
                .font(.system(size: 36, weight: .bold, design: .rounded))
            Text(HomeLogic.longDate(now))
                .font(.system(size: 20, weight: .medium, design: .rounded))
                .foregroundStyle(Brand.tealText)
            Text("What matters right now").foregroundStyle(.secondary)
        }
        .padding(.top, 8)
    }

    // MARK: Cards

    private var anyCard: Bool {
        !plan.isEmpty || gig != nil || !deadlines.isEmpty || comments != nil || analyst != nil || !top.isEmpty || !pinned.isEmpty
    }

    @ViewBuilder
    private var grid: some View {
        if anyCard {
            // Rows of equal height: every card in a row stretches to the tallest one.
            let all = cards
            let n = columns
            Grid(alignment: .topLeading, horizontalSpacing: 16, verticalSpacing: 16) {
                ForEach(Array(stride(from: 0, to: all.count, by: n)), id: \.self) { start in
                    let row = Array(all[start..<min(start + n, all.count)])
                    GridRow(alignment: .top) {
                        ForEach(row) { c in
                            c.view.frame(minHeight: 236, maxHeight: .infinity, alignment: .top)
                        }
                        ForEach(0..<(n - row.count), id: \.self) { _ in
                            Color.clear.frame(maxWidth: .infinity, maxHeight: 0)
                        }
                    }
                }
            }
        } else if !store.loaded && dash == nil {
            ProgressView().controlSize(.large).frame(maxWidth: .infinity).padding(.top, 60)
        } else if model.api == nil && dash == nil {
            ConnectServerView().padding(.top, 40)
        } else {
            ContentUnavailableView("Nothing needs you right now", systemImage: "sun.max",
                                   description: Text("Gigs, deadlines, comments and the posting plan show up here when there is something to do."))
                .padding(.top, 40)
        }
    }
}

private struct HomeCardItem: Identifiable {
    let id: String
    let view: AnyView
}

extension HomeContent {
    /// The cards in their order of importance.
    fileprivate var cards: [HomeCardItem] {
        var out: [HomeCardItem] = []
        func add(_ id: String, _ v: some View) { out.append(HomeCardItem(id: id, view: AnyView(v))) }
        if !plan.isEmpty { add("plan", PlanCard(items: plan, now: now)) }
        if gig != nil, gigSoon { add("gig", GigCard(gigs: nextGigs, today: today)) }
        if !deadlines.isEmpty { add("deadlines", DeadlinesCard(list: deadlines, today: today)) }
        if let c = comments { add("comments", CommentsCard(summary: c)) }
        if gig != nil, !gigSoon { add("gig", GigCard(gigs: nextGigs, today: today)) }
        if let a = analyst { add("analyst", AnalystHomeCard(analyst: a)) }
        if !top.isEmpty { add("top", TopCard(items: top)) }
        if !pinned.isEmpty { add("ideas", IdeasCard(ideas: pinned)) }
        if !applyCandidates.isEmpty { add("apply", ApplyNextCard(candidates: applyCandidates, today: today)) }
        return out
    }
}

// MARK: - Card frame

private struct HomeCard<Content: View>: View {
    let title: String
    let symbol: String
    var tint: Color = Brand.teal
    var trailing: String? = nil
    var destination: Destination? = nil
    /// Red card: something went wrong (e.g. a post didn't go up).
    var alert = false
    @ViewBuilder var content: Content
    @Environment(AppModel.self) private var model
    @State private var hover = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            header
            content
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(.background.secondary, in: .rect(cornerRadius: 22))
        .overlay {
            if alert {
                RoundedRectangle(cornerRadius: 22).fill(Color.red.opacity(0.10)).allowsHitTesting(false)
                RoundedRectangle(cornerRadius: 22).strokeBorder(Color.red.opacity(0.6), lineWidth: 1.5)
            } else {
                RoundedRectangle(cornerRadius: 22).strokeBorder(.separator.opacity(hover ? 0.9 : 0.5), lineWidth: 0.5)
            }
        }
        .shadow(color: .black.opacity(hover ? 0.10 : 0.03), radius: hover ? 12 : 4, y: 3)
        .onHover { hover = $0 }
        .animation(.smooth(duration: 0.2), value: hover)
    }

    private var header: some View {
        Button {
            if let destination { model.destination = destination }
        } label: {
            HStack(spacing: 10) {
                Image(systemName: symbol)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(tint)
                    .frame(width: 32, height: 32)
                    .background(tint.opacity(0.16), in: .circle)
                Text(title).font(.system(.headline, design: .rounded))
                Spacer(minLength: 6)
                if let trailing {
                    Text(trailing)
                        .font(.system(.callout, design: .rounded, weight: .semibold))
                        .foregroundStyle(alert ? Color.red : Brand.tealText)
                }
                Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(.tertiary)
            }
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .disabled(destination == nil)
        .accessibilityLabel(title)
    }
}

/// A tappable row inside a card.
private struct HomeRowButton<Label: View>: View {
    let destination: Destination
    @ViewBuilder var label: Label
    @Environment(AppModel.self) private var model
    @State private var hover = false

    var body: some View {
        Button { model.destination = destination } label: {
            label
                .padding(.horizontal, 8).padding(.vertical, 6)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(hover ? AnyShapeStyle(.background.tertiary) : AnyShapeStyle(Color.clear), in: .rect(cornerRadius: 10))
                .contentShape(.rect(cornerRadius: 10))
        }
        .buttonStyle(.plain)
        .onHover { hover = $0 }
    }
}

private func homeMuted(_ s: String) -> some View {
    Text(s).font(.callout).foregroundStyle(.secondary)
}

// MARK: - Cards

private struct PlanCard: View {
    let items: [HomePlanItem]
    let now: Date

    private var next: HomePlanItem? { items.first { !$0.past && !($0.upcoming.time ?? "").isEmpty } }
    private var missing: Int { items.filter { $0.check == .missing }.count }
    private var trailing: String? {
        if missing > 0 { return "\(missing) not found" }
        if let n = next, let at = n.at { return HomeLogic.untilText(at, now: now) }
        return items.contains { !$0.past } ? nil : "all posted"
    }

    var body: some View {
        let shown = Array(items.prefix(6))
        HomeCard(title: "Today's posts", symbol: missing > 0 ? "exclamationmark.triangle.fill" : "clock",
                 tint: missing > 0 ? .red : Brand.teal, trailing: trailing, destination: .upcoming, alert: missing > 0) {
            VStack(alignment: .leading, spacing: 2) {
                ForEach(shown) { it in
                    HomeRowButton(destination: .upcoming) { row(it) }
                }
            }
            if items.count > shown.count { homeMuted("+\(items.count - shown.count) more") }
        }
    }

    private func dimmed(_ it: HomePlanItem) -> Bool {
        it.past && (it.check == .confirmed || it.check == .dismissed || (it.check == .unknown && it.upcoming.done))
    }

    private func row(_ it: HomePlanItem) -> some View {
        let u = it.upcoming
        return HStack(spacing: 10) {
            Text(u.time ?? "–")
                .font(.system(.body, design: .rounded, weight: .semibold)).monospacedDigit()
                .frame(width: 48, alignment: .leading)
            PlatformGlyph(key: u.platform, size: 20).saturation(dimmed(it) ? 0 : 1)
            Text(u.firstLine).lineLimit(1)
            Spacer(minLength: 4)
            if it.past {
                switch it.check {
                case .confirmed:
                    Image(systemName: "checkmark").foregroundStyle(.secondary).accessibilityLabel("Posted")
                case .pending:
                    Image(systemName: "clock").foregroundStyle(.secondary).accessibilityLabel("Checking")
                case .missing:
                    Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.red).accessibilityLabel("Not found")
                case .dismissed:
                    Image(systemName: "xmark").foregroundStyle(.secondary).accessibilityLabel("Dismissed")
                case .unknown:
                    if u.done { Image(systemName: "checkmark").foregroundStyle(.secondary).accessibilityLabel("Done") }
                }
            }
        }
        .opacity(dimmed(it) ? 0.45 : 1)
    }
}

private struct GigCard: View {
    let gigs: [Gig]
    let today: String
    @Environment(AppModel.self) private var model
    @Environment(\.openURL) private var openURL

    private var days: Int? { gigs.first.flatMap { FormatsText.daysUntil($0.date, today: today) } }

    var body: some View {
        HomeCard(title: gigs.count > 1 ? "Next gigs" : "Next gig", symbol: "music.mic", tint: Brand.pink,
                 trailing: days.map { FormatsText.countdown(max($0, 0)) }, destination: .gigs) {
            VStack(alignment: .leading, spacing: 6) {
                ForEach(Array(gigs.enumerated()), id: \.element.id) { i, g in
                    if i > 0 { Divider().opacity(0.5).padding(.horizontal, 8) }
                    Button { open(g) } label: { row(g, first: i == 0) }
                        .buttonStyle(HomeRowStyle())
                }
            }
            HStack(spacing: 8) {
                if let g = gigs.first, let q = gigsMapQuery(address: g.address, name: g.venue, city: g.city) {
                    Button {
                        var c = URLComponents(string: "https://www.google.com/maps/search/")!
                        c.queryItems = [URLQueryItem(name: "api", value: "1"), URLQueryItem(name: "query", value: q)]
                        if let u = c.url { openURL(u) }
                    } label: { Label("Directions", systemImage: "arrow.triangle.turn.up.right.diamond") }
                        .buttonStyle(.glass)
                }
                Button("Show all") { model.destination = .gigs }.buttonStyle(.borderless)
            }
            .controlSize(.small)
            .padding(.leading, 8)
        }
    }

    private func open(_ g: Gig) {
        ScreenMemory.shared.values["gigs.selection"] = Optional(g.id)
        model.destination = .gigs
    }

    private func row(_ g: Gig, first: Bool) -> some View {
        let accent = GigsOrganizer.of(g)?.color ?? Brand.pink
        let place = [g.venue, g.city].compactMap { $0?.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.joined(separator: ", ")
        let n = FormatsText.daysUntil(g.date, today: today)
        var when = Fmt.day(g.date)
        if let t = g.startTime, !t.isEmpty { when += " · " + t }
        if !first, let n { when += " · " + FormatsText.countdown(max(n, 0)) }
        return HStack(alignment: .top, spacing: 12) {
            VStack(spacing: 0) {
                Text(g.day.map { GigsDates.dayNumber($0) } ?? "?")
                    .font(.system(size: first ? 24 : 20, weight: .heavy, design: .rounded)).monospacedDigit()
                Text(g.day.map { GigsDates.weekday($0) } ?? "")
                    .font(.system(size: 9, weight: .bold)).tracking(1)
            }
            .foregroundStyle(GigsOrganizer.of(g)?.onColor ?? Color.white)
            .frame(width: first ? 50 : 44, height: first ? 50 : 44)
            .background(accent.gradient, in: .rect(cornerRadius: 12))
            VStack(alignment: .leading, spacing: 2) {
                Text(g.title).font(.system(first ? .headline : .callout, design: .rounded, weight: .semibold)).lineLimit(1)
                homeMuted(when)
                if !place.isEmpty {
                    Label(place, systemImage: "mappin.and.ellipse").font(.caption).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            Spacer(minLength: 0)
        }
    }
}

/// One open call to apply to next, picked on the device (Apple Intelligence) or by deadline.
private struct ApplyNextCard: View {
    let candidates: [StudioFormat]
    let today: String
    @Environment(AppModel.self) private var model
    @Environment(\.openURL) private var openURL
    @State private var pick: ApplySuggester.Pick?
    @State private var busy = false

    private var format: StudioFormat? { pick.flatMap { p in candidates.first { $0.id == p.id } } }

    var body: some View {
        HomeCard(title: "Apply next", symbol: "paperplane", tint: .purple, destination: .formats) {
            if let f = format, let p = pick {
                VStack(alignment: .leading, spacing: 6) {
                    Text(f.name).font(.system(.title3, design: .rounded, weight: .semibold)).lineLimit(2)
                    HStack(spacing: 8) {
                        if let h = FormatsText.siteHost(f.url) { homeMuted(h).lineLimit(1) }
                        deadline(f)
                    }
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Image(systemName: p.byModel ? "apple.intelligence" : "calendar")
                            .foregroundStyle(.secondary).font(.caption)
                        Text(p.reason).font(.callout).foregroundStyle(.secondary)
                            .fixedSize(horizontal: false, vertical: true).lineLimit(3)
                    }
                    .help(p.byModel ? "Picked on this Mac by Apple Intelligence" : "Picked by deadline (Apple Intelligence is off)")
                }
                .padding(.horizontal, 8)
                HStack(spacing: 8) {
                    if let u = f.url, !u.isEmpty {
                        Button { openURLString(u, with: openURL) } label: { Label("Open call page", systemImage: "arrow.up.right.square") }
                            .buttonStyle(.glass)
                    }
                    Button("View") {
                        ScreenMemory.shared.values["formats.selection"] = Set([f.id])
                        model.destination = .formats
                    }
                    .buttonStyle(.glass)
                    Spacer()
                    Button { Task { await refresh(another: true) } } label: {
                        Image(systemName: "arrow.clockwise")
                    }
                    .buttonStyle(.borderless)
                    .disabled(busy || candidates.count < 2)
                    .help("Suggest another one")
                }
                .controlSize(.small)
                .padding(.horizontal, 8)
            } else {
                HStack(spacing: 8) {
                    ProgressView().controlSize(.small)
                    homeMuted("Finding the best open call…")
                }
                .padding(.horizontal, 8)
            }
        }
        .task(id: candidates.map(\.id)) { await refresh(another: false) }
    }

    @ViewBuilder private func deadline(_ f: StudioFormat) -> some View {
        if let d = f.formatsDeadlineKey, let n = FormatsText.daysUntil(d, today: today) {
            Text((f.formatsEstimated ? "≈ " : "") + "Deadline " + FormatsText.countdown(n))
                .font(.caption.weight(.semibold))
                .foregroundStyle(n < 7 ? Color.red : Color.secondary)
                .padding(.horizontal, 7).padding(.vertical, 2)
                .background((n < 7 ? Color.red : Color.secondary).opacity(0.12), in: .capsule)
        } else {
            Text("Rolling").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                .padding(.horizontal, 7).padding(.vertical, 2)
                .background(Color.secondary.opacity(0.12), in: .capsule)
        }
    }

    private func refresh(another: Bool) async {
        if !another, let c = ApplySuggester.cached(candidates, today: today) { pick = c; return }
        busy = true
        defer { busy = false }
        if let p = await ApplySuggester.suggest(candidates, today: today, another: another) {
            withAnimation(.smooth) { pick = p }
        }
    }
}

private struct DeadlinesCard: View {
    let list: [StudioFormat]
    let today: String

    var body: some View {
        let shown = Array(list.prefix(4))
        HomeCard(title: "Deadlines in 14 days", symbol: "alarm", tint: .orange,
                 trailing: list.count > 1 ? String(list.count) : nil, destination: .formats) {
            VStack(alignment: .leading, spacing: 2) {
                ForEach(shown) { f in
                    HomeRowButton(destination: .formats) { row(f) }
                }
            }
            if list.count > shown.count { homeMuted("+\(list.count - shown.count) more") }
        }
    }

    private func row(_ f: StudioFormat) -> some View {
        let key = f.formatsDeadlineKey ?? ""
        let n = FormatsText.daysUntil(key, today: today) ?? 99
        return HStack(spacing: 10) {
            Text(f.name).lineLimit(1)
            Spacer(minLength: 6)
            Text((f.formatsEstimated ? "≈ " : "") + Fmt.day(key) + " · " + FormatsText.countdown(n))
                .font(.callout)
                .foregroundStyle(n <= 3 ? Color.red : Color.secondary)
        }
    }
}

private struct CommentsCard: View {
    let summary: HomeCommentSummary
    @State private var store = CommentsStore.shared
    @Environment(AppModel.self) private var model

    /// The three newest unanswered comments by others (from the comments loaded at start and polled).
    private var latest: [Comment] {
        Array(store.comments
            .filter { !$0.isAnswered && !$0.isHidden && !$0.isMine }
            .sorted { ($0.createdAt ?? "") > ($1.createdAt ?? "") }
            .prefix(3))
    }

    var body: some View {
        HomeCard(title: "Unanswered comments", symbol: "bubble.left.and.text.bubble.right", tint: Brand.teal, destination: .comments) {
            HomeRowButton(destination: .comments) {
                HStack(alignment: .center, spacing: 18) {
                    Text("\(summary.total)")
                        .font(.system(size: 52, weight: .bold, design: .rounded))
                        .monospacedDigit()
                        .contentTransition(.numericText())
                    HStack(spacing: 14) {
                        ForEach(Array(summary.perPlatform.enumerated()), id: \.offset) { _, p in
                            HStack(spacing: 5) {
                                PlatformGlyph(key: p.platform, size: 20)
                                Text("\(p.count)").font(.system(.title3, design: .rounded, weight: .semibold)).monospacedDigit()
                            }
                        }
                    }
                    Spacer(minLength: 0)
                }
            }
            let items = latest
            if items.isEmpty {
                if summary.total == 0 {
                    Label("All answered", systemImage: "checkmark.circle.fill")
                        .font(.callout).foregroundStyle(Brand.tealText)
                        .padding(.horizontal, 8)
                }
            } else {
                VStack(spacing: 2) {
                    ForEach(items) { c in
                        Button { open(c) } label: { HomeCommentRow(comment: c) }
                            .buttonStyle(HomeRowStyle())
                            .help("Open this comment to reply")
                    }
                }
                Button("Show all") { model.destination = .comments }
                    .buttonStyle(.borderless)
                    .font(.callout)
                    .padding(.horizontal, 8)
            }
        }
    }

    /// Opens Comments with this comment selected, its reply box ready.
    private func open(_ c: Comment) {
        store.platform = nil
        store.unansweredOnly = true
        store.selection = [c.id]
        store.focusReply = c.id
        model.destination = .comments
    }
}

private struct HomeCommentRow: View {
    let comment: Comment

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            PlatformGlyph(key: comment.platform, size: 18).padding(.top, 2)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(comment.authorTitle)
                        .font(.callout.weight(.semibold)).lineLimit(1)
                    Spacer(minLength: 4)
                    Text(Fmt.relative(comment.createdAt))
                        .font(.caption).foregroundStyle(.secondary).monospacedDigit()
                }
                Text(comment.text).font(.callout).lineLimit(2)
                    .fixedSize(horizontal: false, vertical: true)
                if let t = comment.postTitle, !t.isEmpty {
                    Text(t).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

/// Plain row with a soft hover background, like HomeRowButton.
private struct HomeRowStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        HoverRow(pressed: configuration.isPressed) { configuration.label }
    }

    private struct HoverRow<L: View>: View {
        let pressed: Bool
        @ViewBuilder var label: L
        @State private var hover = false
        var body: some View {
            label
                .padding(.horizontal, 8).padding(.vertical, 6)
                .background(hover || pressed ? AnyShapeStyle(.background.tertiary) : AnyShapeStyle(Color.clear),
                            in: .rect(cornerRadius: 10))
                .contentShape(.rect(cornerRadius: 10))
                .onHover { hover = $0 }
        }
    }
}

private struct AnalystHomeCard: View {
    let analyst: DashAnalyst

    var body: some View {
        HomeCard(title: "Analyst's takeaway", symbol: "sparkles",
                 trailing: analyst.week.isEmpty ? nil : dashWeekLabel(analyst.week), destination: .overview) {
            if let s = analyst.summary, !s.isEmpty {
                Text(s).lineLimit(5).fixedSize(horizontal: false, vertical: true)
            }
            let decisions = Array(analyst.decisions.prefix(2))
            if !decisions.isEmpty {
                Text("Decisions").font(.subheadline.weight(.semibold))
                ForEach(Array(decisions.enumerated()), id: \.offset) { _, t in
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text("•").foregroundStyle(Brand.tealText)
                        Text(t).lineLimit(3).fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
        }
    }
}

private struct TopCard: View {
    let items: [HomeTopItem]

    var body: some View {
        HomeCard(title: "Top content, last 7 days", symbol: "chart.line.uptrend.xyaxis", destination: .content) {
            VStack(alignment: .leading, spacing: 2) {
                ForEach(Array(items.enumerated()), id: \.element.id) { i, t in
                    HomeRowButton(destination: .content) { row(i, t) }
                }
            }
        }
    }

    private func row(_ i: Int, _ t: HomeTopItem) -> some View {
        HStack(spacing: 12) {
            Text("\(i + 1)")
                .font(.system(size: 22, weight: .bold, design: .rounded))
                .foregroundStyle(Brand.tealText)
                .frame(width: 22)
            VStack(alignment: .leading, spacing: 4) {
                Text(t.title).lineLimit(1)
                PlatformRow(keys: Array(t.platforms.prefix(6)), size: 14)
            }
            Spacer(minLength: 6)
            Text(Fmt.compact(t.views) + " views")
                .font(.system(.callout, design: .rounded, weight: .semibold)).monospacedDigit()
        }
    }
}

private struct IdeasCard: View {
    let ideas: [Idea]

    var body: some View {
        let shown = Array(ideas.prefix(4))
        HomeCard(title: "Pinned ideas", symbol: "pin", tint: .orange, trailing: String(ideas.count), destination: .ideas) {
            VStack(alignment: .leading, spacing: 2) {
                ForEach(shown) { i in
                    HomeRowButton(destination: .ideas) {
                        HStack(alignment: .firstTextBaseline, spacing: 10) {
                            Text(i.ideasEmoji)
                            Text(i.title).font(.callout.weight(.medium)).lineLimit(2)
                        }
                    }
                }
            }
            if ideas.count > shown.count { homeMuted("+\(ideas.count - shown.count) more pinned").padding(.leading, 8) }
        }
    }
}
