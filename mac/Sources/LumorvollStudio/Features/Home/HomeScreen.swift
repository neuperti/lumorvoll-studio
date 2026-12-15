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
    private var gigDays: Int? { gig.flatMap { FormatsText.daysUntil($0.date, today: today) } }
    private var gigSoon: Bool { (gigDays ?? 99) <= 7 }
    private var deadlines: [StudioFormat] { HomeLogic.deadlines(store.formats, today: today) }
    private var comments: HomeCommentSummary? {
        HomeLogic.commentSummary(store.comments, serverTotal: model.overview?.unansweredComments)
    }
    private var analyst: DashAnalyst? { dash?.analyst.first }
    private var top: [HomeTopItem] { HomeLogic.topContent(store.topRows, now: now) }
    private var pinned: [Idea] { HomeLogic.pinnedIdeas(store.ideas) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                hero
                grid
            }
            .padding(24)
            .frame(maxWidth: 1200)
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
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 340), spacing: 16, alignment: .top)], alignment: .leading, spacing: 16) {
                if !plan.isEmpty { PlanCard(items: plan, now: now) }
                if let g = gig, gigSoon { GigCard(gig: g, days: gigDays) }
                if !deadlines.isEmpty { DeadlinesCard(list: deadlines, today: today) }
                if let c = comments { CommentsCard(summary: c) }
                if let g = gig, !gigSoon { GigCard(gig: g, days: gigDays) }
                if let a = analyst { AnalystHomeCard(analyst: a) }
                if !top.isEmpty { TopCard(items: top) }
                if !pinned.isEmpty { IdeasCard(ideas: pinned) }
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
        VStack(alignment: .leading, spacing: 12) {
            header
            content
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .topLeading)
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
    let gig: Gig
    let days: Int?

    private var detail: String {
        var parts: [String] = [Fmt.day(gig.date)]
        if let t = gig.startTime, !t.isEmpty { parts.append(t) }
        if let c = gig.city, !c.isEmpty { parts.append(c) }
        return parts.joined(separator: " · ")
    }

    var body: some View {
        HomeCard(title: "Next gig", symbol: "music.mic", tint: Brand.pink,
                 trailing: days.map { FormatsText.countdown(max($0, 0)) }, destination: .gigs) {
            VStack(alignment: .leading, spacing: 4) {
                Text(gig.title).font(.system(.title3, design: .rounded, weight: .semibold)).lineLimit(2)
                homeMuted(detail)
            }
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
                    Text(comment.authorName ?? comment.authorHandle ?? "Someone")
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
        HomeCard(title: "Pinned ideas", symbol: "pin", tint: .orange, trailing: String(ideas.count), destination: .ideas) {
            if let first = ideas.first {
                HomeRowButton(destination: .ideas) {
                    Text(first.title).font(.system(.title3, design: .rounded, weight: .medium)).lineLimit(2)
                }
            }
            if ideas.count > 1 { homeMuted("+\(ideas.count - 1) more pinned") }
        }
    }
}
