import SwiftUI
import Charts

// MARK: - Shell

/// The frame every widget shares: header (icon, title, optional trailing text), content clipped to the frame,
/// solid card or Liquid Glass.
struct WidgetShell<Content: View>: View {
    let kind: HomeWidgetKind
    let size: HomeWidgetSize
    var title: String? = nil
    var trailing: String? = nil
    var trailingColor: Color? = nil
    var alert = false
    var glass = false
    @ViewBuilder var content: Content
    @Environment(AppModel.self) private var model

    private var small: Bool { size == .small }

    var body: some View {
        VStack(alignment: .leading, spacing: small ? 8 : 10) {
            header
            content
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .clipped()   // a list that is too long for a low cell is cut, never drawn over the edge
        }
        .padding(small ? 14 : 16)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .modifier(WidgetBackground(glass: glass, alert: alert))
    }

    private var header: some View {
        Button { model.destination = kind.section } label: {
            HStack(spacing: 8) {
                Image(systemName: alert ? "exclamationmark.triangle.fill" : kind.symbol)
                    .font(.system(size: small ? 11 : 13, weight: .semibold))
                    .foregroundStyle(alert ? Color.red : kind.tint)
                    .frame(width: small ? 22 : 28, height: small ? 22 : 28)
                    .background((alert ? Color.red : kind.tint).opacity(0.16), in: .circle)
                Text(title ?? kind.title)
                    .font(.system(small ? .caption : .subheadline, design: .rounded, weight: .semibold))
                    .lineLimit(1)
                Spacer(minLength: 4)
                if let trailing {
                    Text(trailing)
                        .font(.system(small ? .caption2 : .caption, design: .rounded, weight: .semibold))
                        .foregroundStyle(trailingColor ?? (alert ? Color.red : Brand.tealText))
                        .lineLimit(1)
                }
            }
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title ?? kind.title)
        .help("Open \(kind.section.title)")
    }
}

struct WidgetBackground: ViewModifier {
    let glass: Bool
    var alert = false
    func body(content: Content) -> some View {
        if glass {
            content
                .glassEffect(.regular, in: .rect(cornerRadius: 22))
                .overlay { if alert { RoundedRectangle(cornerRadius: 22).strokeBorder(Color.red.opacity(0.6), lineWidth: 1.5) } }
        } else {
            content
                .background(.background.secondary, in: .rect(cornerRadius: 22))
                .overlay {
                    if alert {
                        RoundedRectangle(cornerRadius: 22).fill(Color.red.opacity(0.08)).allowsHitTesting(false)
                        RoundedRectangle(cornerRadius: 22).strokeBorder(Color.red.opacity(0.6), lineWidth: 1.5)
                    } else {
                        RoundedRectangle(cornerRadius: 22).strokeBorder(.separator.opacity(0.5), lineWidth: 0.5)
                    }
                }
        }
    }
}

/// Loading, empty and not-connected states, centred in the widget's own frame.
struct WidgetPlaceholder: View {
    let symbol: String
    let text: String
    var loading = false
    var tint: Color = .secondary

    var body: some View {
        VStack(spacing: 6) {
            if loading { ProgressView().controlSize(.small) }
            else { Image(systemName: symbol).font(.title2).foregroundStyle(tint) }
            Text(loading ? "Loading…" : text)
                .font(.callout).foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .lineLimit(3)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

private func muted(_ s: String) -> some View {
    Text(s).font(.callout).foregroundStyle(.secondary).lineLimit(1)
}

private func bigNumber(_ s: String, size: CGFloat = 44) -> some View {
    Text(s)
        .font(.system(size: size, weight: .bold, design: .rounded))
        .monospacedDigit()
        .minimumScaleFactor(0.5)
        .lineLimit(1)
        .contentTransition(.numericText())
}

@ViewBuilder private func deltaIfAny(_ v: Double?, suffix: String = "") -> some View {
    if v != nil { deltaText(v, suffix: suffix) }
}

private func deltaText(_ v: Double?, suffix: String = "") -> some View {
    Text((Fmt.delta(v) ?? "–") + suffix)
        .font(.caption.weight(.semibold)).monospacedDigit()
        .foregroundStyle(DashStyle.deltaColor(v))
}

// MARK: - Dispatcher

extension EnvironmentValues {
    /// True when the board has shrunk its cells to fit the window: lists show fewer rows.
    @Entry var homeWidgetLow = false
    /// Liquid Glass instead of the solid card, for all widgets (the global setting).
    @Entry var homeWidgetGlass = false
}

struct HomeWidgetView: View {
    let item: HomeWidgetItem
    /// The size actually shown (extra large falls back to large on narrow boards).
    let size: HomeWidgetSize
    let data: HomeWidgetData
    @Environment(\.homeWidgetGlass) private var glass

    var body: some View {
        switch item.kind {
        case .todayPosts: TodayPostsWidget(size: size, glass: glass, d: data)
        case .comments: CommentsWidget(size: size, glass: glass, d: data)
        case .gigs: GigsWidget(size: size, glass: glass, d: data)
        case .applyNext: ApplyNextWidget(size: size, glass: glass, d: data)
        case .deadlines: DeadlinesWidget(size: size, glass: glass, d: data)
        case .analyst: AnalystWidget(size: size, glass: glass, d: data)
        case .topContent: TopContentWidget(size: size, glass: glass, d: data)
        case .pinnedIdeas: PinnedIdeasWidget(size: size, glass: glass, d: data)
        case .ideasBoard: IdeasBoardWidget(size: size, glass: glass, d: data)
        case .stats: StatsWidget(size: size, glass: glass, d: data)
        case .liveFollowers: LiveFollowersWidget(size: size, glass: glass, d: data)
        case .watchTime: WatchTimeWidget(size: size, glass: glass, d: data)
        case .nextPost: NextPostWidget(size: size, glass: glass, d: data)
        case .missingPosts: MissingPostsWidget(size: size, glass: glass, d: data)
        case .history: HistoryWidget(size: size, glass: glass, d: data)
        case .latestPosts: BestPostsWidget(size: size, glass: glass, d: data)
        case .newFormats: NewFormatsWidget(size: size, glass: glass, d: data)
        }
    }
}

// MARK: - Today's posts

private struct TodayPostsWidget: View {
    @Environment(\.homeWidgetLow) private var low
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    private var items: [HomePlanItem] { d.plan }
    private var next: HomePlanItem? { items.first { !$0.past && !($0.upcoming.time ?? "").isEmpty } }
    private var missing: Int { items.filter { $0.check == .missing }.count }
    private var posted: Int { items.filter(\.past).count }
    private var trailing: String? {
        if missing > 0 { return "\(missing) not found" }
        if let n = next, let at = n.at { return HomeLogic.untilText(at, now: d.now) }
        return items.isEmpty ? nil : (items.contains { !$0.past } ? nil : "all posted")
    }

    var body: some View {
        WidgetShell(kind: .todayPosts, size: size, trailing: size == .small ? nil : trailing, alert: missing > 0, glass: glass) {
            if items.isEmpty {
                WidgetPlaceholder(symbol: "calendar", text: "No posts planned today", loading: !d.loaded && d.dash == nil)
            } else {
                switch size {
                case .small: small
                case .medium: list(3)
                case .large:
                    VStack(alignment: .leading, spacing: 0) {
                        list(low ? 5 : 7)
                        Spacer(minLength: 0)
                        if items.count <= 5, let n = d.nextPosts.first {
                            Divider().padding(.vertical, 6)
                            HStack(spacing: 8) {
                                Text("Next").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                                PlatformGlyph(key: n.item.platform, size: 14)
                                Text(n.item.firstLine).font(.callout).lineLimit(1)
                                Spacer(minLength: 4)
                                Text(d.until(n.at)).font(.caption).foregroundStyle(Brand.tealText).lineLimit(1)
                            }
                            .padding(.horizontal, 8)
                        }
                    }
                case .extraLarge:
                    HStack(alignment: .top, spacing: 20) {
                        list(7).frame(maxWidth: .infinity)
                        Divider()
                        nextBlock.frame(width: 240, alignment: .topLeading)
                    }
                }
            }
        }
    }

    private var small: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                bigNumber("\(posted)", size: 38)
                Text("of \(items.count)").font(.callout).foregroundStyle(.secondary)
            }
            Text(missing > 0 ? "\(missing) not found" : "posted today").font(.caption)
                .foregroundStyle(missing > 0 ? Color.red : Color.secondary)
            Spacer(minLength: 0)
            if let n = next {
                HStack(spacing: 6) {
                    PlatformGlyph(key: n.upcoming.platform, size: 14)
                    Text(n.upcoming.time ?? "").font(.caption.weight(.semibold)).monospacedDigit()
                    if let at = n.at { Text(HomeLogic.untilText(at, now: d.now)).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
                }
            } else {
                Label("All posted", systemImage: "checkmark.circle.fill").font(.caption).foregroundStyle(Brand.tealText)
            }
        }
    }

    private var nextBlock: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Next").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
            if let n = d.nextPosts.first {
                if next == nil {
                    Label("Everything for today is out", systemImage: "checkmark.circle.fill").font(.callout).foregroundStyle(Brand.tealText)
                        .padding(.bottom, 6)
                }
                HStack(spacing: 8) {
                    PlatformGlyph(key: n.item.platform, size: 22)
                    Text(n.item.time ?? "").font(.system(.title2, design: .rounded, weight: .bold)).monospacedDigit()
                }
                Text(d.until(n.at)).foregroundStyle(Brand.tealText)
                Text(n.item.firstLine).font(.callout).lineLimit(3)
            } else {
                Label("Everything for today is out", systemImage: "checkmark.circle.fill").foregroundStyle(Brand.tealText)
            }
        }
    }

    private func list(_ n: Int) -> some View {
        let nextIdx = items.firstIndex { !$0.past } ?? items.count
        let start = max(0, min(nextIdx - 1, items.count - n))
        let shown = Array(items[start..<min(start + n, items.count)])
        return VStack(alignment: .leading, spacing: 0) {
            ForEach(shown) { it in
                HomeRowButton(destination: .upcoming) { row(it) }
            }
            if items.count > shown.count {
                muted("+\(items.count - shown.count) more").font(.caption).padding(.leading, 8)
            }
        }
    }

    private func dimmed(_ it: HomePlanItem) -> Bool {
        it.past && (it.check == .confirmed || it.check == .dismissed || (it.check == .unknown && it.upcoming.done))
    }

    private func row(_ it: HomePlanItem) -> some View {
        let u = it.upcoming
        return HStack(spacing: 8) {
            Text(u.time ?? "–")
                .font(.system(.callout, design: .rounded, weight: .semibold)).monospacedDigit()
                .frame(width: 42, alignment: .leading)
            PlatformGlyph(key: u.platform, size: 16).saturation(dimmed(it) ? 0 : 1)
            Text(u.firstLine).font(.callout).lineLimit(1)
            Spacer(minLength: 4)
            if it.past {
                switch it.check {
                case .confirmed: Image(systemName: "checkmark").foregroundStyle(.secondary)
                case .pending: Image(systemName: "clock").foregroundStyle(.secondary)
                case .missing: Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.red)
                case .dismissed: Image(systemName: "xmark").foregroundStyle(.secondary)
                case .unknown: if u.done { Image(systemName: "checkmark").foregroundStyle(.secondary) }
                }
            }
        }
        .font(.caption)
        .opacity(dimmed(it) ? 0.45 : 1)
    }
}

// MARK: - Comments

private struct CommentsWidget: View {
    @Environment(\.homeWidgetLow) private var low
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData
    @Environment(AppModel.self) private var model

    var body: some View {
        WidgetShell(kind: .comments, size: size, title: size == .small ? "Comments" : nil, glass: glass) {
            if d.commentTotal == 0 {
                if !d.loaded { WidgetPlaceholder(symbol: "", text: "", loading: true) }
                else { WidgetPlaceholder(symbol: "checkmark.circle.fill", text: "All answered", tint: Brand.tealText) }
            } else {
                switch size {
                case .small:
                    VStack(alignment: .leading, spacing: 6) {
                        bigNumber("\(d.commentTotal)", size: 46)
                        Text("unanswered").font(.caption).foregroundStyle(.secondary)
                        Spacer(minLength: 0)
                        platforms(glyph: 14)
                    }
                case .medium:
                    HStack(alignment: .top, spacing: 14) {
                        VStack(alignment: .leading, spacing: 4) {
                            bigNumber("\(d.commentTotal)", size: 44)
                            platforms(glyph: 14)
                        }
                        .frame(width: 96, alignment: .leading)
                        if let c = d.latestComments.first { commentButton(c) }
                    }
                case .large:
                    VStack(alignment: .leading, spacing: 4) {
                        countRow
                        ForEach(d.latestComments.prefix(low ? 2 : 3)) { c in commentButton(c) }
                    }
                case .extraLarge:
                    VStack(alignment: .leading, spacing: 4) {
                        countRow
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], alignment: .leading, spacing: 2) {
                            ForEach(d.latestComments.prefix(low ? 4 : 6)) { c in commentButton(c) }
                        }
                    }
                }
            }
        }
    }

    private var countRow: some View {
        HStack(alignment: .center, spacing: 14) {
            bigNumber("\(d.commentTotal)", size: 40)
            platforms(glyph: 18)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 4)
    }

    private func platforms(glyph: CGFloat) -> some View {
        HStack(spacing: 10) {
            ForEach(Array(d.commentPerPlatform.prefix(3).enumerated()), id: \.offset) { _, p in
                HStack(spacing: 4) {
                    PlatformGlyph(key: p.platform, size: glyph)
                    Text("\(p.count)").font(.system(glyph > 16 ? .callout : .caption, design: .rounded, weight: .semibold)).monospacedDigit()
                }
            }
        }
    }

    private func commentButton(_ c: Comment) -> some View {
        Button { open(c) } label: { HomeCommentRow(comment: c) }
            .buttonStyle(HomeRowStyle())
            .help("Open this comment to reply")
    }

    private func open(_ c: Comment) {
        let store = CommentsStore.shared
        store.platform = nil
        store.unansweredOnly = true
        store.selection = [c.id]
        store.focusReply = c.id
        model.destination = .comments
    }
}

// MARK: - Gigs

private struct GigsWidget: View {
    @Environment(\.homeWidgetLow) private var low
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData
    @Environment(AppModel.self) private var model

    private var days: Int? { d.gigs.first.flatMap { FormatsText.daysUntil($0.date, today: d.today) } }

    var body: some View {
        WidgetShell(kind: .gigs, size: size, title: size == .small ? "Next gig" : (d.gigs.count > 1 ? "Next gigs" : "Next gig"),
                    trailing: size == .small ? nil : days.map { FormatsText.countdown(max($0, 0)) }, glass: glass) {
            if d.gigs.isEmpty {
                WidgetPlaceholder(symbol: "music.mic", text: "No upcoming gigs", loading: !d.loaded)
            } else {
                switch size {
                case .small:
                    let g = d.gigs[0]
                    Button { open(g) } label: {
                        VStack(alignment: .leading, spacing: 6) {
                            dateTile(g, side: 44)
                            Text(g.title).font(.system(.callout, design: .rounded, weight: .semibold)).lineLimit(2)
                            if let n = days { Text(FormatsText.countdown(max(n, 0))).font(.caption).foregroundStyle(Brand.tealText) }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                case .medium:
                    VStack(alignment: .leading, spacing: 2) {
                        ForEach(d.gigs.prefix(2)) { g in rowButton(g, detail: false) }
                    }
                case .large:
                    VStack(alignment: .leading, spacing: 2) {
                        ForEach(d.gigs.prefix(low ? 2 : 4)) { g in rowButton(g, detail: false) }
                        Spacer(minLength: 0)
                        Button("Show all gigs") { model.destination = .gigs }
                            .buttonStyle(.borderless).font(.callout).padding(.leading, 8)
                    }
                case .extraLarge:
                    LazyVGrid(columns: [GridItem(.flexible(), spacing: 12, alignment: .topLeading), GridItem(.flexible(), spacing: 12, alignment: .topLeading)], alignment: .leading, spacing: 6) {
                        ForEach(d.gigs.prefix(4)) { g in rowButton(g, detail: true) }
                    }
                }
            }
        }
    }

    private func open(_ g: Gig) {
        ScreenMemory.shared.values["gigs.selection"] = Optional(g.id)
        model.destination = .gigs
    }

    private func dateTile(_ g: Gig, side: CGFloat) -> some View {
        let accent = GigsOrganizer.of(g)?.color ?? Brand.pink
        return VStack(spacing: 0) {
            Text(g.day.map { GigsDates.dayNumber($0) } ?? "?")
                .font(.system(size: side * 0.46, weight: .heavy, design: .rounded)).monospacedDigit()
            Text(g.day.map { GigsDates.weekday($0) } ?? "")
                .font(.system(size: max(8, side * 0.18), weight: .bold)).tracking(1)
        }
        .foregroundStyle(GigsOrganizer.of(g)?.onColor ?? Color.white)
        .frame(width: side, height: side)
        .background(accent.gradient, in: .rect(cornerRadius: side * 0.26))
    }

    private func rowButton(_ g: Gig, detail: Bool) -> some View {
        let place = [g.venue, g.city].compactMap { $0?.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.joined(separator: ", ")
        var when = Fmt.day(g.date)
        if let t = g.startTime, !t.isEmpty { when += " · " + t }
        if let n = FormatsText.daysUntil(g.date, today: d.today) { when += " · " + FormatsText.countdown(max(n, 0)) }
        return Button { open(g) } label: {
            HStack(alignment: .top, spacing: 12) {
                dateTile(g, side: 42)
                VStack(alignment: .leading, spacing: 2) {
                    Text(g.title).font(.system(.callout, design: .rounded, weight: .semibold)).lineLimit(1)
                    Text(when).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    if !place.isEmpty {
                        Label(place, systemImage: "mappin.and.ellipse").font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    }
                    if detail, let h = g.hotel, !h.isEmpty {
                        Label(h, systemImage: "bed.double").font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                Spacer(minLength: 0)
            }
        }
        .buttonStyle(HomeRowStyle())
    }
}

// MARK: - Apply next

private struct ApplyNextWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData
    @Environment(AppModel.self) private var model
    @Environment(\.openURL) private var openURL

    private var format: StudioFormat? { d.applyPick.flatMap { p in d.applyCandidates.first { $0.id == p.id } } }

    var body: some View {
        WidgetShell(kind: .applyNext, size: size, glass: glass) {
            if let f = format, let p = d.applyPick {
                VStack(alignment: .leading, spacing: 6) {
                    Text(f.name).font(.system(size == .small ? .callout : .title3, design: .rounded, weight: .semibold))
                        .lineLimit(size == .small ? 3 : 2)
                    if size != .small, let h = FormatsText.siteHost(f.url) { muted(h).font(.caption) }
                    deadline(f)
                    if size != .small {
                        HStack(alignment: .firstTextBaseline, spacing: 6) {
                            Image(systemName: p.byModel ? "apple.intelligence" : "calendar").font(.caption).foregroundStyle(.secondary)
                            Text(p.reason).font(.callout).foregroundStyle(.secondary)
                                .lineLimit(size == .medium ? 2 : 5)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        .help(p.byModel ? "Picked on this Mac by Apple Intelligence" : "Picked by deadline (Apple Intelligence is off)")
                    }
                    if size == .large {
                        Spacer(minLength: 0)
                        buttons(f)
                    }
                }
                .contentShape(.rect)
                .onTapGesture { view(f) }
            } else if d.applyCandidates.isEmpty {
                WidgetPlaceholder(symbol: "tray", text: "No open calls right now", loading: !d.loaded)
            } else {
                WidgetPlaceholder(symbol: "", text: "", loading: true)
            }
        }
    }

    private func view(_ f: StudioFormat) {
        ScreenMemory.shared.values["formats.selection"] = Set([f.id])
        model.destination = .formats
    }

    private func buttons(_ f: StudioFormat) -> some View {
        HStack(spacing: 8) {
            if let u = f.url, !u.isEmpty {
                Button { openURLString(u, with: openURL) } label: { Label("Open call page", systemImage: "arrow.up.right.square") }
                    .buttonStyle(.glass)
            }
            Button("View") { view(f) }.buttonStyle(.glass)
            Spacer()
            Button {
                Task { await ApplyNextModel.shared.another(d.applyCandidates, today: d.today) }
            } label: { Image(systemName: "arrow.clockwise") }
                .buttonStyle(.borderless)
                .disabled(ApplyNextModel.shared.busy || d.applyCandidates.count < 2)
                .help("Suggest another one")
        }
        .controlSize(.small)
    }

    @ViewBuilder private func deadline(_ f: StudioFormat) -> some View {
        if let dl = f.formatsDeadlineKey, let n = FormatsText.daysUntil(dl, today: d.today) {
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
}

// MARK: - Deadlines

private struct DeadlinesWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    var body: some View {
        WidgetShell(kind: .deadlines, size: size, trailing: size == .small || d.deadlines.isEmpty ? nil : "14 days", glass: glass) {
            if d.deadlines.isEmpty {
                WidgetPlaceholder(symbol: "checkmark.circle", text: "No deadlines in the next 14 days", loading: !d.loaded)
            } else if size == .small {
                let f = d.deadlines[0]
                let n = f.formatsDeadlineKey.flatMap { FormatsText.daysUntil($0, today: d.today) } ?? 99
                VStack(alignment: .leading, spacing: 4) {
                    bigNumber("\(d.deadlines.count)", size: 38)
                    Spacer(minLength: 0)
                    Text(f.name).font(.caption.weight(.semibold)).lineLimit(2)
                    Text(FormatsText.countdown(n)).font(.caption).foregroundStyle(n <= 3 ? Color.red : Color.secondary)
                }
            } else {
                let n = size == .medium ? 3 : 8
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(d.deadlines.prefix(n)) { f in HomeRowButton(destination: .formats) { row(f) } }
                    if d.deadlines.count > n { muted("+\(d.deadlines.count - n) more").font(.caption).padding(.leading, 8) }
                }
            }
        }
    }

    private func row(_ f: StudioFormat) -> some View {
        let key = f.formatsDeadlineKey ?? ""
        let n = FormatsText.daysUntil(key, today: d.today) ?? 99
        return HStack(spacing: 8) {
            Text(f.name).font(.callout).lineLimit(1)
            Spacer(minLength: 6)
            Text((f.formatsEstimated ? "≈ " : "") + FormatsText.countdown(n))
                .font(.caption).monospacedDigit()
                .foregroundStyle(n <= 3 ? Color.red : Color.secondary)
        }
    }
}

// MARK: - Analyst

private struct AnalystWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    var body: some View {
        WidgetShell(kind: .analyst, size: size, trailing: d.analyst.map { dashWeekLabel($0.week) }, glass: glass) {
            if let a = d.analyst {
                switch size {
                case .small, .medium:
                    Text(a.summary ?? a.decisions.first ?? "").font(.callout).lineLimit(5)
                case .large:
                    VStack(alignment: .leading, spacing: 8) {
                        Text(a.summary ?? "").font(.callout).lineLimit(6)
                        bullets("Decisions", a.decisions, 3)
                    }
                case .extraLarge:
                    HStack(alignment: .top, spacing: 20) {
                        Text(a.summary ?? "").font(.callout).lineLimit(12).frame(maxWidth: .infinity, alignment: .topLeading)
                        VStack(alignment: .leading, spacing: 10) {
                            bullets("Decisions", a.decisions, 3)
                            bullets("Lessons", a.lessons, 3)
                        }
                        .frame(maxWidth: .infinity, alignment: .topLeading)
                    }
                }
            } else {
                WidgetPlaceholder(symbol: "sparkles", text: "No Analyst summary yet", loading: d.dash == nil && !d.loaded)
            }
        }
    }

    @ViewBuilder private func bullets(_ title: String, _ list: [String], _ n: Int) -> some View {
        if !list.isEmpty {
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                ForEach(Array(list.prefix(n).enumerated()), id: \.offset) { _, t in
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text("•").foregroundStyle(Brand.tealText)
                        Text(t).font(.callout).lineLimit(2)
                    }
                }
            }
        }
    }
}

// MARK: - Top content

private struct TopContentWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    var body: some View {
        WidgetShell(kind: .topContent, size: size, title: size == .small ? "Top content" : "Top content, last 7 days", glass: glass) {
            if d.top.isEmpty {
                WidgetPlaceholder(symbol: "chart.bar", text: "Nothing posted in the last 7 days", loading: !d.loaded)
            } else if size == .small {
                let t = d.top[0]
                HomeRowButton(destination: .content) {
                    VStack(alignment: .leading, spacing: 4) {
                        bigNumber(Fmt.compact(t.views), size: 34)
                        Text("views").font(.caption).foregroundStyle(.secondary)
                        Spacer(minLength: 0)
                        Text(t.title).font(.caption.weight(.semibold)).lineLimit(2)
                    }
                }
            } else {
                let n = size == .medium ? 3 : 5
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(Array(d.top.prefix(n).enumerated()), id: \.element.id) { i, t in
                        HomeRowButton(destination: .content) { row(i, t, compact: size == .medium) }
                    }
                }
            }
        }
    }

    private func row(_ i: Int, _ t: HomeTopItem, compact: Bool) -> some View {
        HStack(spacing: 10) {
            Text("\(i + 1)")
                .font(.system(size: compact ? 16 : 20, weight: .bold, design: .rounded))
                .foregroundStyle(Brand.tealText)
                .frame(width: 20)
            VStack(alignment: .leading, spacing: 3) {
                Text(t.title).font(.callout).lineLimit(1)
                if !compact { PlatformRow(keys: Array(t.platforms.prefix(size == .extraLarge ? 8 : 6)), size: 13) }
            }
            Spacer(minLength: 6)
            Text(Fmt.compact(t.views) + (compact ? "" : " views"))
                .font(.system(.callout, design: .rounded, weight: .semibold)).monospacedDigit()
        }
    }
}

// MARK: - Ideas

private struct PinnedIdeasWidget: View {
    @Environment(\.homeWidgetLow) private var low
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    var body: some View {
        WidgetShell(kind: .pinnedIdeas, size: size, title: size == .small ? "Pinned" : nil,
                    trailing: d.pinned.isEmpty ? nil : String(d.pinned.count), glass: glass) {
            if d.pinned.isEmpty {
                WidgetPlaceholder(symbol: "pin.slash", text: "Nothing pinned", loading: !d.loaded)
            } else if size == .small {
                let i = d.pinned[0]
                HomeRowButton(destination: .ideas) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(i.ideasEmoji).font(.system(size: 30))
                        Text(i.title).font(.caption.weight(.semibold)).lineLimit(3)
                    }
                }
            } else {
                let n = size == .medium ? 3 : (low ? 6 : 8)
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(d.pinned.prefix(n)) { i in
                        HomeRowButton(destination: .ideas) {
                            HStack(alignment: .firstTextBaseline, spacing: 8) {
                                Text(i.ideasEmoji)
                                Text(i.title).font(.callout.weight(.medium)).lineLimit(1)
                            }
                        }
                    }
                    if d.pinned.count > n { muted("+\(d.pinned.count - n) more pinned").font(.caption).padding(.leading, 8) }
                }
            }
        }
    }
}

private struct IdeasBoardWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData
    @Environment(AppModel.self) private var model

    var body: some View {
        WidgetShell(kind: .ideasBoard, size: size, title: size == .small ? "Ideas" : nil, glass: glass) {
            if !d.loaded && d.ideaCounts.isEmpty {
                WidgetPlaceholder(symbol: "", text: "", loading: true)
            } else {
                let stages: [IdeaStage] = [.inbox, .pinned, .backlog, .archive]
                if size == .small {
                    Grid(horizontalSpacing: 10, verticalSpacing: 8) {
                        GridRow { cell(stages[0]); cell(stages[1]) }
                        GridRow { cell(stages[2]); cell(stages[3]) }
                    }
                } else {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 10) { ForEach(stages, id: \.self) { cell($0) } }
                        if d.newIdeas > 0 {
                            Label("\(d.newIdeas) new suggestion\(d.newIdeas == 1 ? "" : "s") in the inbox", systemImage: "circle.fill")
                                .font(.caption).foregroundStyle(NewBadges.color)
                        }
                    }
                }
            }
        }
    }

    private func cell(_ s: IdeaStage) -> some View {
        Button { ScreenMemory.shared.values.removeValue(forKey: "ideas.selection"); model.destination = .ideas } label: {
            VStack(alignment: .leading, spacing: 1) {
                HStack(spacing: 4) {
                    Image(systemName: s.symbol).font(.caption).foregroundStyle(s.tint)
                    Text("\(d.ideaCounts[s] ?? 0)").font(.system(size == .small ? .title3 : .title2, design: .rounded, weight: .bold)).monospacedDigit()
                }
                Text(s.title).font(.caption2).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.85)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .help("\(s.title): \(s.explanation)")
    }
}

// MARK: - Stats

private struct StatsWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    private var kpis: [(label: String, symbol: String, k: DashKpi?, suffix: String)] {
        [("Views", "eye", d.kpi(.views), ""),
         ("Followers", "person.2", d.kpi(.followers), ""),
         ("New followers", "person.badge.plus", d.newFollowers, ""),
         ("Interactions", "heart", d.kpi(.interactions), "")]
    }

    var body: some View {
        WidgetShell(kind: .stats, size: size, title: size == .small ? "This week" : "This week",
                    trailing: size == .small ? nil : d.dash?.latest.map(dashWeekLabel), glass: glass) {
            if d.dash == nil {
                WidgetPlaceholder(symbol: "chart.bar", text: "No stats yet", loading: !d.loaded)
            } else {
                switch size {
                case .small:
                    let v = d.kpi(.views)
                    VStack(alignment: .leading, spacing: 4) {
                        bigNumber(Fmt.compact(v?.total), size: 36)
                        Text("views").font(.caption).foregroundStyle(.secondary)
                        Spacer(minLength: 0)
                        deltaText(v?.change, suffix: " vs last week")
                    }
                case .medium:
                    HStack(spacing: 8) { ForEach(kpis, id: \.label) { tile($0, compact: true) } }
                case .large:
                    VStack(spacing: 10) {
                        Grid(horizontalSpacing: 8, verticalSpacing: 8) {
                            GridRow { tile(kpis[0], compact: true); tile(kpis[1], compact: true) }
                            GridRow { tile(kpis[2], compact: true); tile(kpis[3], compact: true) }
                        }
                        WidgetWeeklyChart(points: d.weeklyTotals(.views), axis: false)
                    }
                case .extraLarge:
                    VStack(spacing: 10) {
                        HStack(spacing: 8) { ForEach(kpis, id: \.label) { tile($0, compact: false) } }
                        WidgetWeeklyChart(points: d.weeklyTotals(.views), axis: true)
                    }
                }
            }
        }
    }

    private func tile(_ t: (label: String, symbol: String, k: DashKpi?, suffix: String), compact: Bool) -> some View {
        HomeRowButton(destination: .overview) {
            VStack(alignment: .leading, spacing: 2) {
                if size == .medium {
                    Text(t.label == "New followers" ? "New" : t.label).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                        .minimumScaleFactor(0.8).help(t.label)
                } else {
                    Label(t.label, systemImage: t.symbol).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                }
                Text(Fmt.compact(t.k?.total)).font(.system(compact ? .title3 : .title2, design: .rounded, weight: .bold))
                    .monospacedDigit().lineLimit(1).minimumScaleFactor(0.6)
                deltaText(t.k?.change)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

/// Weekly totals as a soft area chart.
struct WidgetWeeklyChart: View {
    let points: [(week: String, value: Double)]
    var axis = false
    var tint: Color = Brand.teal

    var body: some View {
        if points.count < 2 {
            WidgetPlaceholder(symbol: "chart.xyaxis.line", text: "Not enough weeks yet")
        } else {
            Chart(Array(points.enumerated()), id: \.offset) { _, p in
                AreaMark(x: .value("Week", dashWeekLabel(p.week)), y: .value("Value", p.value))
                    .foregroundStyle(LinearGradient(colors: [tint.opacity(0.35), tint.opacity(0.02)], startPoint: .top, endPoint: .bottom))
                    .interpolationMethod(.monotone)
                LineMark(x: .value("Week", dashWeekLabel(p.week)), y: .value("Value", p.value))
                    .foregroundStyle(tint)
                    .lineStyle(StrokeStyle(lineWidth: 2))
                    .interpolationMethod(.monotone)
            }
            .chartXAxis(axis ? .automatic : .hidden)
            .chartYAxis {
                if axis { AxisMarks(position: .leading) { v in AxisGridLine(); AxisValueLabel { if let d = v.as(Double.self) { Text(Fmt.compact(d)) } } } }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }
}

private struct HistoryWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    var body: some View {
        let pts = d.weeklyTotals(.views, weeks: size == .extraLarge ? 26 : 12)
        WidgetShell(kind: .history, size: size, title: "Weekly views", trailing: pts.last.map { Fmt.compact($0.value) + " this week" }, glass: glass) {
            if d.dash == nil {
                WidgetPlaceholder(symbol: "chart.xyaxis.line", text: "No stats yet", loading: !d.loaded)
            } else {
                WidgetWeeklyChart(points: pts, axis: size != .medium)
            }
        }
    }
}

private struct LiveFollowersWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    private var list: [OverviewPlatform] { d.live.sorted { Platform.before($0.platform, $1.platform) } }

    var body: some View {
        WidgetShell(kind: .liveFollowers, size: size, title: size == .small ? "Followers" : "Live followers", glass: glass) {
            if list.isEmpty {
                WidgetPlaceholder(symbol: "person.2", text: d.connected ? "No follower numbers yet" : "Not connected", loading: !d.loaded)
            } else {
                switch size {
                case .small:
                    let total = list.compactMap(\.followers).reduce(0, +)
                    let week = list.compactMap { $0.change7d?.followers }
                    VStack(alignment: .leading, spacing: 4) {
                        bigNumber(Fmt.compact(total), size: 34)
                        Text("followers in all").font(.caption).foregroundStyle(.secondary)
                        Spacer(minLength: 0)
                        deltaIfAny(week.isEmpty ? nil : week.reduce(0, +), suffix: " in 7 days")
                        PlatformRow(keys: list.map(\.platform), size: 11)
                    }
                case .medium:
                    HStack(spacing: 8) { ForEach(list.prefix(4)) { tile($0, compact: true) } }
                case .large:
                    LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                        ForEach(list.prefix(8)) { tile($0, compact: false) }
                    }
                case .extraLarge:
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 4), spacing: 8) {
                        ForEach(list.prefix(8)) { tile($0, compact: false) }
                    }
                }
            }
        }
    }

    private func tile(_ p: OverviewPlatform, compact: Bool) -> some View {
        HomeRowButton(destination: .overview) {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 5) {
                    PlatformGlyph(key: p.platform, size: 14)
                    if !compact { Text(Platform.name(p.platform)).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
                }
                Text(Fmt.compact(p.followers)).font(.system(.title3, design: .rounded, weight: .bold)).monospacedDigit().lineLimit(1)
                HStack(spacing: 6) {
                    if !compact { deltaIfAny(p.change24h?.followers, suffix: " 24 h") }
                    deltaIfAny(p.change7d?.followers, suffix: compact ? "" : " 7 d")
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

private struct WatchTimeWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    var body: some View {
        let k = d.kpi(.watch)
        WidgetShell(kind: .watchTime, size: size, glass: glass) {
            if d.dash == nil {
                WidgetPlaceholder(symbol: "play.circle", text: "No stats yet", loading: !d.loaded)
            } else {
                HStack(alignment: .top, spacing: 16) {
                    VStack(alignment: .leading, spacing: 4) {
                        bigNumber(Fmt.compact(k?.total) + " h", size: 32)
                        Text("this week").font(.caption).foregroundStyle(.secondary)
                        Spacer(minLength: 0)
                        deltaText(k?.change, suffix: size == .small ? "" : " vs last week")
                    }
                    if size == .medium {
                        let rows = Array(d.watchByPlatform.prefix(3))
                        let maxH = rows.map(\.hours).max() ?? 1
                        VStack(alignment: .leading, spacing: 8) {
                            ForEach(rows, id: \.platform) { r in
                                HStack(spacing: 6) {
                                    PlatformGlyph(key: r.platform, size: 12)
                                    Capsule().fill(Platform.color(r.platform).opacity(0.8))
                                        .frame(width: max(6, 90 * r.hours / maxH), height: 6)
                                    Text(Fmt.compact(r.hours)).font(.caption2).monospacedDigit().foregroundStyle(.secondary)
                                }
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
            }
        }
    }
}

// MARK: - Upcoming

private struct NextPostWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    var body: some View {
        let next = d.nextPosts
        WidgetShell(kind: .nextPost, size: size, glass: glass) {
            if let n = next.first {
                if size == .small {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 6) {
                            PlatformGlyph(key: n.item.platform, size: 16)
                            Text(Platform.name(n.item.platform)).font(.caption.weight(.semibold)).lineLimit(1)
                        }
                        Text(d.until(n.at))
                            .font(.system(.title3, design: .rounded, weight: .bold)).foregroundStyle(Brand.tealText).lineLimit(1).minimumScaleFactor(0.7)
                        Spacer(minLength: 0)
                        Text(n.item.firstLine).font(.caption).lineLimit(2)
                    }
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(Array(next.prefix(3).enumerated()), id: \.offset) { _, p in
                            HomeRowButton(destination: .upcoming) {
                                HStack(spacing: 8) {
                                    Text(dayLabel(p.at) + " " + (p.item.time ?? ""))
                                        .font(.caption.weight(.semibold)).monospacedDigit().frame(width: 74, alignment: .leading)
                                    PlatformGlyph(key: p.item.platform, size: 14)
                                    Text(p.item.firstLine).font(.callout).lineLimit(1)
                                    Spacer(minLength: 0)
                                }
                            }
                        }
                    }
                }
            } else {
                WidgetPlaceholder(symbol: "calendar", text: "Nothing planned", loading: !d.loaded && d.dash == nil)
            }
        }
    }

    private func dayLabel(_ at: Date) -> String {
        let cal = HomeLogic.calendar
        if cal.isDate(at, inSameDayAs: d.now) { return "Today" }
        if let t = cal.date(byAdding: .day, value: 1, to: d.now), cal.isDate(at, inSameDayAs: t) { return "Tmrw" }
        let f = DateFormatter(); f.timeZone = HomeLogic.berlin; f.dateFormat = "EEE"
        return f.string(from: at)
    }
}

private struct MissingPostsWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    var body: some View {
        let list = d.missing
        WidgetShell(kind: .missingPosts, size: size, title: size == .small ? "Missing" : nil, alert: !list.isEmpty, glass: glass) {
            if list.isEmpty {
                WidgetPlaceholder(symbol: "checkmark.circle.fill",
                                  text: d.plan.contains(where: \.past) ? "Every post so far went up" : "Nothing missing",
                                  loading: !d.loaded && d.dash == nil, tint: Brand.tealText)
            } else if size == .small {
                VStack(alignment: .leading, spacing: 4) {
                    bigNumber("\(list.count)", size: 38).foregroundStyle(.red)
                    Text("not found").font(.caption).foregroundStyle(.red)
                    Spacer(minLength: 0)
                    Text(list[0].upcoming.firstLine).font(.caption).lineLimit(2)
                }
            } else {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(list.prefix(3)) { it in
                        HomeRowButton(destination: .upcoming) {
                            HStack(spacing: 8) {
                                Text(it.upcoming.time ?? "").font(.caption.weight(.semibold)).monospacedDigit()
                                PlatformGlyph(key: it.upcoming.platform, size: 14)
                                Text(it.upcoming.firstLine).font(.callout).lineLimit(1)
                                Spacer(minLength: 0)
                            }
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Posts

private struct BestPostsWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    var body: some View {
        let list = d.bestPosts
        WidgetShell(kind: .latestPosts, size: size, title: size == .small ? "Best post" : nil, glass: glass) {
            if list.isEmpty {
                WidgetPlaceholder(symbol: "list.bullet.rectangle", text: "No posts this week", loading: !d.loaded && d.dash == nil)
            } else if size == .small {
                let p = list[0]
                VStack(alignment: .leading, spacing: 4) {
                    bigNumber(Fmt.compact(p.views), size: 34)
                    HStack(spacing: 4) { PlatformGlyph(key: p.platform, size: 12); Text("views").font(.caption).foregroundStyle(.secondary) }
                    Spacer(minLength: 0)
                    Text(p.title ?? "").font(.caption.weight(.semibold)).lineLimit(2)
                }
            } else {
                let n = size == .medium ? 3 : 7
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(list.prefix(n)) { p in
                        HomeRowButton(destination: .posts) {
                            HStack(spacing: 8) {
                                PlatformGlyph(key: p.platform, size: 14)
                                Text(p.title ?? "").font(.callout).lineLimit(1)
                                Spacer(minLength: 4)
                                Text(Fmt.compact(p.views)).font(.system(.callout, design: .rounded, weight: .semibold)).monospacedDigit()
                            }
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Formats

private struct NewFormatsWidget: View {
    let size: HomeWidgetSize; let glass: Bool; let d: HomeWidgetData

    var body: some View {
        let list = d.newFormats
        WidgetShell(kind: .newFormats, size: size, title: size == .small ? "New formats" : nil, glass: glass) {
            if list.isEmpty {
                WidgetPlaceholder(symbol: "checkmark.circle", text: "Nothing new", loading: !d.loaded)
            } else if size == .small {
                VStack(alignment: .leading, spacing: 4) {
                    bigNumber("\(list.count)", size: 38).foregroundStyle(NewBadges.color)
                    Text("not looked at").font(.caption).foregroundStyle(.secondary)
                    Spacer(minLength: 0)
                    Text(list[0].name).font(.caption.weight(.semibold)).lineLimit(2)
                }
            } else {
                HStack(alignment: .top, spacing: 14) {
                    bigNumber("\(list.count)", size: 40).foregroundStyle(NewBadges.color).frame(width: 56, alignment: .leading)
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(list.prefix(3)) { f in
                            HomeRowButton(destination: .formats) { Text(f.name).font(.callout).lineLimit(1) }
                        }
                    }
                }
            }
        }
    }
}
