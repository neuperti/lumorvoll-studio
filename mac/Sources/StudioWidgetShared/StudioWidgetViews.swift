import SwiftUI
import WidgetKit

// MARK: - Kinds

/// The widgets offered on the desktop and in Notification Centre, named after the app's sections.
public enum StudioWidgetKind: String, CaseIterable, Sendable {
    case todayPosts, nextPost, comments, gigs, applyNext, deadlines, stats, liveFollowers, topContent, watchTime, pinnedIdeas, ideasBoard

    public var displayName: String {
        switch self {
        case .todayPosts: "Upcoming · Today's posts"
        case .nextPost: "Upcoming · Next post"
        case .comments: "Comments · Unanswered"
        case .gigs: "Gigs · Next gigs"
        case .applyNext: "Formats · Apply next"
        case .deadlines: "Formats · Deadlines"
        case .stats: "Overview · This week"
        case .liveFollowers: "Overview · Live followers"
        case .topContent: "Content · Top content"
        case .watchTime: "Overview · Watch time"
        case .pinnedIdeas: "Ideas · Pinned ideas"
        case .ideasBoard: "Ideas · Board"
        }
    }

    public var summary: String {
        switch self {
        case .todayPosts: "Today's posting plan, checked against what went up."
        case .nextPost: "Countdown to the next planned post."
        case .comments: "Comments waiting for an answer, newest first."
        case .gigs: "Your next gigs with date and place."
        case .applyNext: "One open call to apply to, picked by Apple Intelligence."
        case .deadlines: "Application deadlines in the next 14 days."
        case .stats: "This week's views, followers and interactions."
        case .liveFollowers: "Followers per platform with the change in 7 days."
        case .topContent: "Content with the most views in the last 7 days."
        case .watchTime: "Hours watched this week."
        case .pinnedIdeas: "Your shortlist of ideas."
        case .ideasBoard: "Ideas per column of the board."
        }
    }

    public var families: [WidgetFamily] {
        switch self {
        case .todayPosts, .gigs, .applyNext, .liveFollowers, .pinnedIdeas: [.systemSmall, .systemMedium, .systemLarge]
        case .comments, .stats: [.systemSmall, .systemMedium, .systemLarge, .systemExtraLarge]
        case .topContent: [.systemMedium, .systemLarge]
        case .nextPost, .deadlines, .ideasBoard: [.systemSmall, .systemMedium]
        case .watchTime: [.systemSmall]
        }
    }

    var title: String {
        switch self {
        case .todayPosts: "Today's posts"
        case .nextPost: "Next post"
        case .comments: "Comments"
        case .gigs: "Next gigs"
        case .applyNext: "Apply next"
        case .deadlines: "Deadlines"
        case .stats: "This week"
        case .liveFollowers: "Followers"
        case .topContent: "Top content"
        case .watchTime: "Watch time"
        case .pinnedIdeas: "Pinned ideas"
        case .ideasBoard: "Ideas"
        }
    }

    var symbol: String {
        switch self {
        case .todayPosts: "clock"
        case .nextPost: "timer"
        case .comments: "bubble.left.and.text.bubble.right"
        case .gigs: "music.mic"
        case .applyNext: "paperplane"
        case .deadlines: "alarm"
        case .stats: "gauge.with.dots.needle.67percent"
        case .liveFollowers: "person.2"
        case .topContent: "chart.line.uptrend.xyaxis"
        case .watchTime: "play.circle"
        case .pinnedIdeas: "pin"
        case .ideasBoard: "rectangle.split.3x1"
        }
    }

    var tint: Color {
        switch self {
        case .gigs: SW.pink
        case .pinnedIdeas, .deadlines, .ideasBoard: .orange
        case .applyNext: .purple
        case .watchTime: SW.platformColor("youtube")
        default: SW.teal
        }
    }

    /// The app section a click opens.
    public var section: String {
        switch self {
        case .todayPosts, .nextPost: "upcoming"
        case .comments: "comments"
        case .gigs: "gigs"
        case .applyNext, .deadlines: "formats"
        case .stats, .liveFollowers, .watchTime: "overview"
        case .topContent: "content"
        case .pinnedIdeas, .ideasBoard: "ideas"
        }
    }
}

// MARK: - Style

enum SW {
    static let teal = Color(swHex: 0x00C0B4)
    static let pink = Color(swHex: 0xFA7CE8)
    static let tealText = Color(light: Color(swHex: 0x00756E), dark: Color(swHex: 0x3DDCD1))
    static let order = ["instagram", "youtube", "linkedin", "mastodon", "dailymotion", "peertube", "pixelfed", "loops"]

    static func platformName(_ k: String) -> String {
        switch k {
        case "youtube": "YouTube"; case "instagram": "Instagram"; case "linkedin": "LinkedIn"
        case "dailymotion": "Dailymotion"; case "peertube": "PeerTube"; case "pixelfed": "Pixelfed"
        case "mastodon": "Mastodon"; case "loops": "Loops"
        default: k.prefix(1).uppercased() + k.dropFirst()
        }
    }

    static func platformColor(_ k: String) -> Color {
        switch k {
        case "youtube": Color(light: Color(swHex: 0xE53935), dark: Color(swHex: 0xFF5F57))
        case "instagram": Color(light: Color(swHex: 0xC13584), dark: Color(swHex: 0xE465B0))
        case "linkedin": Color(light: Color(swHex: 0x0A66C2), dark: Color(swHex: 0x4EA1F0))
        case "dailymotion": Color(light: Color(swHex: 0x00A6A6), dark: Color(swHex: 0x2FCACA))
        case "peertube": Color(light: Color(swHex: 0xF1680D), dark: Color(swHex: 0xFF8A3D))
        case "loops": Color(light: Color(swHex: 0x7E57C2), dark: Color(swHex: 0xA98BE6))
        case "pixelfed": Color(light: Color(swHex: 0x2E7D32), dark: Color(swHex: 0x5CC062))
        case "mastodon": Color(light: Color(swHex: 0x6364FF), dark: Color(swHex: 0x8F90FF))
        default: .gray
        }
    }

    static func compact(_ v: Double?) -> String {
        guard let v else { return "–" }
        let a = abs(v)
        if a >= 1_000_000 { return String(format: "%.1fM", v / 1_000_000) }
        if a >= 10_000 { return String(format: "%.0fK", v / 1_000) }
        if a >= 1_000 { return String(format: "%.1fK", v / 1_000) }
        if a < 100, v.rounded() != v { return String(format: "%.1f", v) }
        return String(Int(v.rounded()))
    }

    static func delta(_ v: Double?) -> String? {
        guard let v else { return nil }
        if v == 0 { return "±0" }
        return (v > 0 ? "+" : "−") + compact(abs(v))
    }

    static func deltaColor(_ v: Double?) -> Color {
        guard let v, v != 0 else { return .secondary }
        return v > 0 ? Color(light: Color(swHex: 0x2E7D32), dark: Color(swHex: 0x81C784)) : Color(light: Color(swHex: 0xC62828), dark: Color(swHex: 0xEF9A9A))
    }

    static func countdown(_ n: Int) -> String {
        switch n {
        case ..<0: "passed"
        case 0: "today"
        case 1: "tomorrow"
        default: "in \(n) days"
        }
    }
}

extension Color {
    init(swHex hex: UInt32) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
    init(light: Color, dark: Color) {
        self.init(nsColor: NSColor(name: nil) { a in a.bestMatch(from: [.darkAqua, .vibrantDark]) != nil ? NSColor(dark) : NSColor(light) })
    }
}

/// Brand glyph from the bundle's asset catalog, tinted; a dashed circle when there is none.
struct SWGlyph: View {
    let key: String
    var size: CGFloat = 14
    var body: some View {
        Group {
            if NSImage(named: "glyph-\(key)") != nil {
                Image("glyph-\(key)").resizable().renderingMode(.template).scaledToFit()
            } else {
                Image(systemName: "circle.dashed").resizable().scaledToFit()
            }
        }
        .frame(width: size, height: size)
        .foregroundStyle(SW.platformColor(key))
        .accessibilityLabel(SW.platformName(key))
    }
}

/// The brand background in full colour; the system replaces it with glass in the accented and clear styles.
public struct StudioWidgetBackground: View {
    public init() {}
    public var body: some View {
        ZStack {
            Color(light: Color(swHex: 0xF4F8F7), dark: Color(swHex: 0x172122))
            LinearGradient(colors: [SW.teal.opacity(0.14), .clear, SW.pink.opacity(0.10)], startPoint: .topLeading, endPoint: .bottomTrailing)
        }
    }
}

// MARK: - Content

/// The body of one desktop widget. Used by the widget extension and, for tests, rendered by the app.
public struct StudioWidgetContent: View {
    let kind: StudioWidgetKind
    let family: WidgetFamily
    let s: StudioWidgetSnapshot?
    let now: Date
    /// Off only for the app's test renders (ImageRenderer can't draw links).
    let links: Bool
    @Environment(\.widgetRenderingMode) private var mode

    public init(kind: StudioWidgetKind, family: WidgetFamily, snapshot: StudioWidgetSnapshot?, now: Date, links: Bool = true) {
        self.kind = kind; self.family = family; self.s = snapshot; self.now = now; self.links = links
    }

    @ViewBuilder private func linked<V: View>(_ url: URL, @ViewBuilder _ v: () -> V) -> some View {
        if links { Link(destination: url) { v() } } else { v() }
    }

    private var small: Bool { family == .systemSmall }
    /// Accented and clear (glass) styles: no colour fills; key elements carry the accent.
    private var fullColor: Bool { mode == .fullColor }

    public var body: some View {
        VStack(alignment: .leading, spacing: small ? 6 : 8) {
            header
            if let s {
                content(s).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            } else {
                empty("chart.bar.doc.horizontal", "Open Lumorvoll Studio once to fill this widget")
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .widgetURL(mainURL)
    }

    /// One link per widget (WidgetKit takes only one): the item a small widget shows, else the section.
    private var mainURL: URL {
        switch kind {
        case .gigs where small: if let g = s?.gigs.first { return StudioWidgetLink.url("gigs", id: g.id) }
        case .applyNext: if let a = s?.apply { return StudioWidgetLink.url("formats", id: a.id) }
        default: break
        }
        return StudioWidgetLink.url(kind.section)
    }

    private var header: some View {
        HStack(spacing: 6) {
            Image(systemName: kind.symbol)
                .font(.system(size: small ? 10 : 11, weight: .semibold))
                .foregroundStyle(fullColor ? kind.tint : .primary)
                .frame(width: small ? 20 : 22, height: small ? 20 : 22)
                .background(fullColor ? AnyShapeStyle(kind.tint.opacity(0.16)) : AnyShapeStyle(.fill.tertiary), in: .circle)
                .widgetAccentable()
            Text(kind.title).font(.system(small ? .caption : .subheadline, design: .rounded, weight: .semibold)).lineLimit(1)
            Spacer(minLength: 2)
            if !small, let t = trailing { Text(t).font(.caption2.weight(.semibold)).foregroundStyle(fullColor ? SW.tealText : .secondary).lineLimit(1) }
        }
    }

    private var trailing: String? {
        guard let s else { return nil }
        switch kind {
        case .stats: return s.week
        case .comments: return s.commentTotal > 0 ? "\(s.commentTotal) open" : nil
        case .pinnedIdeas: return s.pinnedCount > 0 ? "\(s.pinnedCount)" : nil
        default: return nil
        }
    }

    private func empty(_ symbol: String, _ text: String) -> some View {
        VStack(spacing: 4) {
            Image(systemName: symbol).font(.title3).foregroundStyle(.secondary)
            Text(text).font(.caption).foregroundStyle(.secondary).multilineTextAlignment(.center).lineLimit(3)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func big(_ t: String, _ size: CGFloat = 36) -> some View {
        Text(t).font(.system(size: size, weight: .bold, design: .rounded)).monospacedDigit()
            .minimumScaleFactor(0.5).lineLimit(1).widgetAccentable()
    }

    @ViewBuilder private func delta(_ v: Double?, _ suffix: String = "") -> some View {
        if let d = SW.delta(v) {
            Text(d + suffix).font(.caption2.weight(.semibold)).monospacedDigit()
                .foregroundStyle(fullColor ? SW.deltaColor(v) : .secondary)
        }
    }

    @ViewBuilder private func content(_ s: StudioWidgetSnapshot) -> some View {
        switch kind {
        case .todayPosts: todayPosts(s)
        case .nextPost: nextPost(s)
        case .comments: comments(s)
        case .gigs: gigs(s)
        case .applyNext: apply(s)
        case .deadlines: deadlines(s)
        case .stats: stats(s)
        case .liveFollowers: followers(s)
        case .topContent: top(s)
        case .watchTime: watch(s)
        case .pinnedIdeas: pinned(s)
        case .ideasBoard: board(s)
        }
    }

    // MARK: Upcoming

    @ViewBuilder private func todayPosts(_ s: StudioWidgetSnapshot) -> some View {
        if s.todayPosts.isEmpty {
            empty("calendar", "No posts planned today")
        } else if small {
            let done = s.todayPosts.filter { $0.state != "upcoming" }.count
            let missing = s.todayPosts.filter { $0.state == "missing" }.count
            VStack(alignment: .leading, spacing: 2) {
                HStack(alignment: .firstTextBaseline, spacing: 3) { big("\(done)", 34); Text("of \(s.todayPosts.count)").font(.caption).foregroundStyle(.secondary) }
                Text(missing > 0 ? "\(missing) not found" : "posted today").font(.caption2).foregroundStyle(missing > 0 ? .red : .secondary)
                Spacer(minLength: 0)
                if let n = s.nextPosts.first { nextLine(n, compact: true) }
            }
        } else {
            let n = family == .systemMedium ? 3 : 8
            let next = s.todayPosts.firstIndex { $0.state == "upcoming" } ?? s.todayPosts.count
            let start = max(0, min(next - 1, s.todayPosts.count - n))
            VStack(alignment: .leading, spacing: 5) {
                ForEach(Array(s.todayPosts[start..<min(start + n, s.todayPosts.count)].enumerated()), id: \.offset) { _, p in
                    HStack(spacing: 6) {
                        Text(p.time).font(.caption.weight(.semibold)).monospacedDigit().frame(width: 38, alignment: .leading)
                        SWGlyph(key: p.platform, size: 13)
                        Text(p.title).font(.caption).lineLimit(1)
                        Spacer(minLength: 2)
                        stateIcon(p.state)
                    }
                    .opacity(p.state == "done" || p.state == "dismissed" ? 0.5 : 1)
                }
                if family == .systemLarge, let nx = s.nextPosts.first {
                    Spacer(minLength: 0)
                    Divider()
                    nextLine(nx, compact: false)
                }
            }
        }
    }

    @ViewBuilder private func stateIcon(_ st: String) -> some View {
        switch st {
        case "done": Image(systemName: "checkmark").font(.caption2).foregroundStyle(.secondary)
        case "missing": Image(systemName: "exclamationmark.triangle.fill").font(.caption2).foregroundStyle(.red).widgetAccentable()
        case "checking": Image(systemName: "clock").font(.caption2).foregroundStyle(.secondary)
        default: EmptyView()
        }
    }

    private func nextLine(_ n: StudioWidgetSnapshot.NextPost, compact: Bool) -> some View {
        HStack(spacing: 5) {
            SWGlyph(key: n.platform, size: 12)
            if !compact { Text(n.title).font(.caption).lineLimit(1); Spacer(minLength: 2) }
            Text(n.at, style: .relative).font(.caption2.weight(.semibold)).foregroundStyle(fullColor ? SW.tealText : .primary).lineLimit(1)
        }
    }

    @ViewBuilder private func nextPost(_ s: StudioWidgetSnapshot) -> some View {
        let list = s.nextPosts.filter { $0.at > now }
        if let n = list.first {
            if small {
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 5) { SWGlyph(key: n.platform, size: 14); Text(SW.platformName(n.platform)).font(.caption.weight(.semibold)) }
                    Text(n.at, style: .relative).font(.system(.title3, design: .rounded, weight: .bold))
                        .foregroundStyle(fullColor ? SW.tealText : .primary).lineLimit(1).minimumScaleFactor(0.6).widgetAccentable()
                    Text(n.at, format: .dateTime.weekday(.abbreviated).hour().minute()).font(.caption2).foregroundStyle(.secondary)
                    Spacer(minLength: 0)
                    Text(n.title).font(.caption).lineLimit(2)
                }
            } else {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(Array(list.prefix(3).enumerated()), id: \.offset) { _, p in
                        HStack(spacing: 6) {
                            Text(p.at, format: .dateTime.weekday(.abbreviated).hour().minute())
                                .font(.caption.weight(.semibold)).monospacedDigit().frame(width: 76, alignment: .leading)
                            SWGlyph(key: p.platform, size: 13)
                            Text(p.title).font(.caption).lineLimit(1)
                        }
                    }
                }
            }
        } else {
            empty("calendar", "Nothing planned")
        }
    }

    // MARK: Comments

    @ViewBuilder private func comments(_ s: StudioWidgetSnapshot) -> some View {
        if s.commentTotal == 0 {
            empty("checkmark.circle", "All answered")
        } else if small {
            VStack(alignment: .leading, spacing: 2) {
                big("\(s.commentTotal)", 40)
                Text("unanswered").font(.caption2).foregroundStyle(.secondary)
                Spacer(minLength: 0)
                platformCounts(s)
            }
        } else if family == .systemMedium {
            HStack(alignment: .top, spacing: 12) {
                VStack(alignment: .leading, spacing: 4) { big("\(s.commentTotal)", 38); platformCounts(s) }.frame(width: 84, alignment: .leading)
                if let c = s.comments.first { commentRow(c, lines: 3) }
            }
        } else {
            let n = family == .systemLarge ? 4 : 8
            let cols = family == .systemExtraLarge ? 2 : 1
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 10) { big("\(s.commentTotal)", 30); platformCounts(s) }
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12, alignment: .topLeading), count: cols), alignment: .leading, spacing: 8) {
                    ForEach(Array(s.comments.prefix(n).enumerated()), id: \.offset) { _, c in commentRow(c, lines: 2) }
                }
            }
        }
    }

    private func platformCounts(_ s: StudioWidgetSnapshot) -> some View {
        HStack(spacing: 8) {
            ForEach(Array(s.commentPlatforms.prefix(3).enumerated()), id: \.offset) { _, p in
                HStack(spacing: 3) { SWGlyph(key: p.platform, size: 12); Text("\(p.count)").font(.caption.weight(.semibold)).monospacedDigit() }
            }
        }
    }

    private func commentRow(_ c: StudioWidgetSnapshot.CommentLine, lines: Int) -> some View {
        linked(StudioWidgetLink.url("comments", id: c.id)) {
            HStack(alignment: .top, spacing: 6) {
                SWGlyph(key: c.platform, size: 13).padding(.top, 1)
                VStack(alignment: .leading, spacing: 1) {
                    HStack {
                        Text(c.author).font(.caption.weight(.semibold)).lineLimit(1)
                        Spacer(minLength: 2)
                        if let at = c.at { Text(at, style: .relative).font(.caption2).foregroundStyle(.secondary).lineLimit(1) }
                    }
                    Text(c.text).font(.caption).lineLimit(lines)
                }
            }
        }
    }

    // MARK: Gigs

    @ViewBuilder private func gigs(_ s: StudioWidgetSnapshot) -> some View {
        if s.gigs.isEmpty {
            empty("music.mic", "No upcoming gigs")
        } else if small {
            let g = s.gigs[0]
            VStack(alignment: .leading, spacing: 5) {
                dateTile(g, side: 40)
                Text(g.title).font(.system(.callout, design: .rounded, weight: .semibold)).lineLimit(2)
                Text(g.when).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
            }
        } else {
            let n = family == .systemMedium ? 2 : 4
            VStack(alignment: .leading, spacing: 8) {
                ForEach(Array(s.gigs.prefix(n).enumerated()), id: \.offset) { _, g in
                    linked(StudioWidgetLink.url("gigs", id: g.id)) {
                        HStack(alignment: .top, spacing: 10) {
                            dateTile(g, side: 38)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(g.title).font(.system(.callout, design: .rounded, weight: .semibold)).lineLimit(1)
                                Text(g.when).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                                if let p = g.place { Text(p).font(.caption2).foregroundStyle(.secondary).lineLimit(1) }
                                if family == .systemLarge, let h = g.hotel { Label(h, systemImage: "bed.double").font(.caption2).foregroundStyle(.secondary).lineLimit(1) }
                            }
                        }
                    }
                }
            }
        }
    }

    private func dateTile(_ g: StudioWidgetSnapshot.GigLine, side: CGFloat) -> some View {
        VStack(spacing: 0) {
            Text(g.dayNumber).font(.system(size: side * 0.46, weight: .heavy, design: .rounded)).monospacedDigit()
            Text(g.weekday).font(.system(size: max(8, side * 0.18), weight: .bold)).tracking(1)
        }
        .foregroundStyle(fullColor ? Color(swHex: g.onColor) : .primary)
        .frame(width: side, height: side)
        .background(fullColor ? AnyShapeStyle(Color(swHex: g.color).gradient) : AnyShapeStyle(.fill.secondary), in: .rect(cornerRadius: side * 0.26))
        .widgetAccentable()
    }

    // MARK: Formats

    @ViewBuilder private func apply(_ s: StudioWidgetSnapshot) -> some View {
        if let a = s.apply {
            VStack(alignment: .leading, spacing: 4) {
                Text(a.name).font(.system(small ? .callout : .title3, design: .rounded, weight: .semibold)).lineLimit(small ? 3 : 2)
                if !small, let h = a.host { Text(h).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
                deadlineChip(a.deadlineDays, estimated: a.estimated)
                if !small {
                    Text(a.reason).font(family == .systemLarge ? .callout : .caption).foregroundStyle(.secondary).lineLimit(family == .systemLarge ? 10 : 2)
                }
                if family == .systemLarge {
                    Spacer(minLength: 0)
                    Label(a.byModel ? "Picked by Apple Intelligence" : "Nearest deadline first", systemImage: a.byModel ? "apple.intelligence" : "calendar")
                        .font(.caption2).foregroundStyle(.secondary)
                }
            }
        } else {
            empty("tray", "No open calls right now")
        }
    }

    private func deadlineChip(_ days: Int?, estimated: Bool) -> some View {
        let urgent = (days ?? 99) < 7
        return Text(days.map { (estimated ? "≈ " : "") + "Deadline " + SW.countdown($0) } ?? "Rolling")
            .font(.caption2.weight(.semibold))
            .foregroundStyle(urgent && fullColor ? .red : .secondary)
            .padding(.horizontal, 6).padding(.vertical, 2)
            .background((urgent && fullColor ? Color.red : Color.secondary).opacity(0.14), in: .capsule)
    }

    @ViewBuilder private func deadlines(_ s: StudioWidgetSnapshot) -> some View {
        if s.deadlines.isEmpty {
            empty("checkmark.circle", "No deadlines in the next 14 days")
        } else if small {
            VStack(alignment: .leading, spacing: 2) {
                big("\(s.deadlines.count)", 34)
                Text("in 14 days").font(.caption2).foregroundStyle(.secondary)
                Spacer(minLength: 0)
                Text(s.deadlines[0].name).font(.caption.weight(.semibold)).lineLimit(2)
                Text(SW.countdown(s.deadlines[0].days)).font(.caption2).foregroundStyle(s.deadlines[0].days <= 3 && fullColor ? .red : .secondary)
            }
        } else {
            VStack(alignment: .leading, spacing: 6) {
                ForEach(Array(s.deadlines.prefix(4).enumerated()), id: \.offset) { _, d in
                    HStack {
                        Text(d.name).font(.caption).lineLimit(1)
                        Spacer(minLength: 4)
                        Text((d.estimated ? "≈ " : "") + SW.countdown(d.days)).font(.caption2).monospacedDigit()
                            .foregroundStyle(d.days <= 3 && fullColor ? .red : .secondary)
                    }
                }
            }
        }
    }

    // MARK: Stats

    @ViewBuilder private func stats(_ s: StudioWidgetSnapshot) -> some View {
        if s.kpis.isEmpty {
            empty("chart.bar", "No stats yet")
        } else if small {
            let v = s.kpis[0]
            VStack(alignment: .leading, spacing: 2) {
                big(SW.compact(v.value), 32)
                Text("views this week").font(.caption2).foregroundStyle(.secondary)
                Spacer(minLength: 0)
                delta(v.change, " vs last week")
            }
        } else if family == .systemMedium {
            HStack(spacing: 8) { ForEach(Array(s.kpis.prefix(4).enumerated()), id: \.offset) { _, k in kpi(k, short: true) } }
        } else {
            VStack(spacing: 10) {
                if family == .systemLarge {
                    Grid(horizontalSpacing: 8, verticalSpacing: 8) {
                        GridRow { kpi(s.kpis[0], short: false); if s.kpis.count > 1 { kpi(s.kpis[1], short: false) } }
                        if s.kpis.count > 3 { GridRow { kpi(s.kpis[2], short: false); kpi(s.kpis[3], short: false) } }
                    }
                } else {
                    HStack(spacing: 8) { ForEach(Array(s.kpis.prefix(4).enumerated()), id: \.offset) { _, k in kpi(k, short: false) } }
                }
                SWSparkline(points: s.weekly.map(\.value), labels: s.weekly.map(\.week), tint: fullColor ? SW.teal : .primary)
            }
        }
    }

    private func kpi(_ k: StudioWidgetSnapshot.Kpi, short: Bool) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(short && k.label == "New followers" ? "New" : k.label).font(.caption2).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.8)
            Text(SW.compact(k.value)).font(.system(.title3, design: .rounded, weight: .bold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.6).widgetAccentable()
            delta(k.change)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder private func followers(_ s: StudioWidgetSnapshot) -> some View {
        let list = s.live.sorted { (SW.order.firstIndex(of: $0.platform) ?? 99) < (SW.order.firstIndex(of: $1.platform) ?? 99) }
        if list.isEmpty {
            empty("person.2", "No follower numbers yet")
        } else if small {
            let total = list.compactMap(\.followers).reduce(0, +)
            let week = list.compactMap(\.change7d)
            VStack(alignment: .leading, spacing: 2) {
                big(SW.compact(total), 32)
                Text("followers in all").font(.caption2).foregroundStyle(.secondary)
                Spacer(minLength: 0)
                delta(week.isEmpty ? nil : week.reduce(0, +), " in 7 days")
                HStack(spacing: 3) { ForEach(list.prefix(8), id: \.platform) { SWGlyph(key: $0.platform, size: 10) } }
            }
        } else {
            let cols = family == .systemMedium ? 4 : 2
            let n = family == .systemMedium ? 4 : 8
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8, alignment: .topLeading), count: cols), alignment: .leading, spacing: 10) {
                ForEach(list.prefix(n), id: \.platform) { p in
                    VStack(alignment: .leading, spacing: 1) {
                        HStack(spacing: 4) {
                            SWGlyph(key: p.platform, size: 12)
                            if cols == 2 { Text(SW.platformName(p.platform)).font(.caption2).foregroundStyle(.secondary) }
                        }
                        Text(SW.compact(p.followers)).font(.system(.headline, design: .rounded, weight: .bold)).monospacedDigit().widgetAccentable()
                        delta(p.change7d, cols == 2 ? " 7 d" : "")
                    }
                }
            }
        }
    }

    @ViewBuilder private func top(_ s: StudioWidgetSnapshot) -> some View {
        if s.top.isEmpty {
            empty("chart.bar", "Nothing posted in the last 7 days")
        } else {
            let n = family == .systemMedium ? 3 : 6
            VStack(alignment: .leading, spacing: family == .systemMedium ? 6 : 9) {
                ForEach(Array(s.top.prefix(n).enumerated()), id: \.offset) { i, t in
                    HStack(spacing: 8) {
                        Text("\(i + 1)").font(.system(.callout, design: .rounded, weight: .bold)).foregroundStyle(fullColor ? SW.tealText : .secondary).frame(width: 14).widgetAccentable()
                        VStack(alignment: .leading, spacing: 2) {
                            Text(t.title).font(.caption).lineLimit(1)
                            if family == .systemLarge { HStack(spacing: 3) { ForEach(t.platforms.prefix(7), id: \.self) { SWGlyph(key: $0, size: 10) } } }
                        }
                        Spacer(minLength: 4)
                        Text(SW.compact(t.views)).font(.caption.weight(.semibold)).monospacedDigit()
                    }
                }
            }
        }
    }

    @ViewBuilder private func watch(_ s: StudioWidgetSnapshot) -> some View {
        if let w = s.watch {
            VStack(alignment: .leading, spacing: 2) {
                big(SW.compact(w.value) + " h", 32)
                Text("this week").font(.caption2).foregroundStyle(.secondary)
                Spacer(minLength: 0)
                delta(w.change, " vs last week")
            }
        } else {
            empty("play.circle", "No stats yet")
        }
    }

    // MARK: Ideas

    @ViewBuilder private func pinned(_ s: StudioWidgetSnapshot) -> some View {
        if s.pinned.isEmpty {
            empty("pin.slash", "Nothing pinned")
        } else if small {
            VStack(alignment: .leading, spacing: 4) {
                Text(s.pinned[0].emoji).font(.system(size: 28))
                Text(s.pinned[0].title).font(.caption.weight(.semibold)).lineLimit(3)
                Spacer(minLength: 0)
                if s.pinnedCount > 1 { Text("+\(s.pinnedCount - 1) more").font(.caption2).foregroundStyle(.secondary) }
            }
        } else {
            let n = family == .systemMedium ? 4 : 10
            VStack(alignment: .leading, spacing: 5) {
                ForEach(Array(s.pinned.prefix(n).enumerated()), id: \.offset) { _, i in
                    HStack(spacing: 6) { Text(i.emoji).font(.caption); Text(i.title).font(.caption).lineLimit(1) }
                }
            }
        }
    }

    private func board(_ s: StudioWidgetSnapshot) -> some View {
        let names = ["Inbox", "Pinned", "Backlog", "Archive"]
        let symbols = ["tray", "pin", "archivebox", "archivebox.fill"]
        let cell = { (i: Int) -> AnyView in
            AnyView(VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 3) {
                    Image(systemName: symbols[i]).font(.caption2).foregroundStyle(.secondary)
                    Text("\(s.ideaCounts.count > i ? s.ideaCounts[i] : 0)").font(.system(.title3, design: .rounded, weight: .bold)).monospacedDigit().widgetAccentable()
                }
                Text(names[i]).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
            }.frame(maxWidth: .infinity, alignment: .leading))
        }
        return Group {
            if small {
                Grid(horizontalSpacing: 8, verticalSpacing: 8) {
                    GridRow { cell(0); cell(1) }
                    GridRow { cell(2); cell(3) }
                }
            } else {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 8) { ForEach(0..<4, id: \.self) { cell($0) } }
                    if s.newIdeas > 0 { Text("\(s.newIdeas) new suggestion\(s.newIdeas == 1 ? "" : "s") in the inbox").font(.caption).foregroundStyle(.secondary) }
                }
            }
        }
    }
}

/// A small area chart of weekly values.
struct SWSparkline: View {
    let points: [Double]
    let labels: [String]
    let tint: Color

    var body: some View {
        GeometryReader { geo in
            let maxV = max(points.max() ?? 1, 1)
            let w = geo.size.width, h = geo.size.height - 14
            let step = points.count > 1 ? w / CGFloat(points.count - 1) : w
            let pts = points.enumerated().map { CGPoint(x: CGFloat($0.offset) * step, y: h - h * CGFloat($0.element / maxV)) }
            ZStack(alignment: .topLeading) {
                if pts.count > 1 {
                    Path { p in
                        p.move(to: CGPoint(x: 0, y: h)); pts.forEach { p.addLine(to: $0) }; p.addLine(to: CGPoint(x: pts.last!.x, y: h)); p.closeSubpath()
                    }
                    .fill(LinearGradient(colors: [tint.opacity(0.35), tint.opacity(0.02)], startPoint: .top, endPoint: .bottom))
                    Path { p in p.addLines(pts) }.stroke(tint, style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
                        .widgetAccentable()
                }
                HStack {
                    Text(labels.first ?? ""); Spacer(); Text(labels.last ?? "")
                }
                .font(.caption2).foregroundStyle(.secondary)
                .offset(y: h + 2)
            }
        }
    }
}
