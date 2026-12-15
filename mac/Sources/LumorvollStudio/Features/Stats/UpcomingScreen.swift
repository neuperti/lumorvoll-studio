import SwiftUI

struct UpcomingScreen: View {
    @Environment(AppModel.self) private var model
    @Remembered("upcoming.hideDone") private var hideDone = false
    @Remembered("upcoming.showEarlier") private var showEarlier = false
    /// A posted slot whose post is shown in the inspector column.
    @State private var opened: DashUpcoming?
    private let index = PostsIndex.shared

    var body: some View {
        TimelineView(.everyMinute) { ctx in
            DashScaffold(title: "Upcoming") { d in
                UpcomingContent(d: d, hideDone: hideDone, showEarlier: $showEarlier, now: ctx.date,
                                posts: index.lastLoad == nil ? nil : index.posts,
                                opened: opened?.id) { u in opened = u }
            }
            // Recheck against the server's posts every minute (reloaded at most every 2 minutes).
            .task(id: "\(Int(ctx.date.timeIntervalSince1970 / 60))|\(model.refreshTick)") {
                await index.refreshIfStale(api: model.api, tick: model.refreshTick)
            }
        }
        .inspector(isPresented: Binding(get: { opened != nil }, set: { if !$0 { opened = nil } })) {
            Group {
                if let u = opened { PostDetailView(source: .plan(u)).id(u.id) }
            }
            .inspectorColumnWidth(min: 380, ideal: 480, max: 720)
        }
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Toggle(isOn: $hideDone) { Label("Hide done", systemImage: "checkmark.circle") }
                    .toggleStyle(.button)
                    .help("Hide posts already uploaded")
            }
        }
    }
}

private struct UpcomingGroup: Identifiable {
    let day: String
    let items: [DashUpcoming]
    var id: String { day }
}

private struct UpcomingContent: View {
    let d: DashDashboard
    let hideDone: Bool
    @Binding var showEarlier: Bool

    /// The real current day and time in Berlin (stats.json's `today` is when the file was written, so it can be yesterday).
    private var todayString: String { ISODate.dayString(now) }
    private var nowTime: String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = "HH:mm"
        return f.string(from: now)
    }
    let now: Date
    /// The server's posts; nil when not loaded (no key yet).
    let posts: [APIPost]?
    let opened: Int?
    let open: (DashUpcoming) -> Void

    /// Its slot has passed (marked done, an earlier day, or today after its effective time).
    private func isPast(_ u: DashUpcoming) -> Bool {
        if u.done { return true }
        if u.day < todayString { return true }
        if u.day == todayString, let t = PostCheck.effective(u).time, !t.isEmpty { return t <= nowTime }
        return false
    }

    /// Whether a passed slot really went up.
    private func state(_ u: DashUpcoming) -> PostCheckState {
        _ = DismissedWarningsStore.shared.version  // redraw after a dismiss
        return PostCheck.check(u, now: now, posts: posts, plan: d.upcoming)
    }

    /// The next slot still to come today (highlighted as "Next").
    private var nextToday: DashUpcoming? {
        sorted.first { $0.day == todayString && !isPast($0) }
    }

    private var tomorrowString: String {
        guard let t = ISODate.day(todayString), let n = Calendar.current.date(byAdding: .day, value: 1, to: t) else { return "" }
        return ISODate.dayString(n)
    }

    private var sorted: [DashUpcoming] {
        d.upcoming
            .filter { !(hideDone && ($0.done || ($0.day == todayString && state($0) == .confirmed))) }
            .sorted { ($0.day, PostCheck.effective($0).time ?? "", Platform.rank($0.platform)) < ($1.day, PostCheck.effective($1).time ?? "", Platform.rank($1.platform)) }
    }

    /// Passed slots that never showed up on the server.
    private var missing: [DashUpcoming] {
        d.upcoming.filter { isPast($0) && state($0) == .missing }
            .sorted { ($0.day, PostCheck.effective($0).time ?? "", -Platform.rank($0.platform)) > ($1.day, PostCheck.effective($1).time ?? "", -Platform.rank($1.platform)) }
    }

    private func groups(_ items: [DashUpcoming]) -> [UpcomingGroup] {
        var out: [UpcomingGroup] = []
        for day in Array(Set(items.map { $0.day })).sorted() {
            out.append(UpcomingGroup(day: day, items: items.filter { $0.day == day }))
        }
        return out
    }

    private func heading(_ day: String) -> String {
        let base = Fmt.day(day)
        if day == todayString { return "Today · " + base }
        if day == tomorrowString { return "Tomorrow · " + base }
        return base
    }

    var body: some View {
        let all = sorted
        let past = all.filter { $0.day < todayString }
        let future = all.filter { $0.day >= todayString }
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 8) {
                let miss = missing
                if !miss.isEmpty { MissingBanner(items: miss) }
                if all.isEmpty {
                    ContentUnavailableView("Nothing scheduled", systemImage: "calendar", description: Text("Planned posts appear here."))
                        .padding(.top, 60)
                }
                ForEach(groups(future)) { g in
                    HStack(alignment: .firstTextBaseline) {
                        Text(heading(g.day)).font(.title3.weight(.semibold))
                        if g.day == todayString {
                            let left = g.items.filter { !isPast($0) }.count
                            let states = g.items.filter { isPast($0) }.map(state)
                            let lost = states.filter { $0 == .missing }.count
                            let waiting = states.contains { if case .pending = $0 { return true }; return false }
                            Text(left > 0 ? "\(left) still to come" : lost > 0 ? "\(lost) not found" : waiting ? "checking" : "all posted")
                                .font(.callout).foregroundStyle(lost > 0 && left == 0 ? Color.red : .secondary)
                        }
                    }
                    .padding(.top, 10)
                    let anyPostedToday = g.day == todayString && g.items.contains { isPast($0) }
                    ForEach(g.items) { u in
                        let isNext = u.id == nextToday?.id
                        if isNext && anyPostedToday { NowDivider() }
                        row(UpcomingRow(u: u, showDate: false, posted: isPast(u), check: isPast(u) ? state(u) : .unknown,
                                        isNext: isNext, isToday: g.day == todayString, now: now), u, posted: isPast(u))
                    }
                }
                if !past.isEmpty { earlier(past) }
            }
            .padding(20)
            .frame(maxWidth: 820)
            .frame(maxWidth: .infinity)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
        .rememberScroll("upcoming", ready: !all.isEmpty)
    }

    /// Posted slots open their post's detail; planned ones stay plain rows.
    @ViewBuilder
    private func row(_ r: UpcomingRow, _ u: DashUpcoming, posted: Bool) -> some View {
        if posted {
            Button { open(u) } label: { r.contentShape(.rect) }
                .buttonStyle(.plain)
                .overlay {
                    if opened == u.id {
                        RoundedRectangle(cornerRadius: 14).strokeBorder(Brand.teal, lineWidth: 1.5)
                    }
                }
                .help("Show this post's numbers")
        } else {
            r
        }
    }

    @ViewBuilder
    private func earlier(_ past: [DashUpcoming]) -> some View {
        Button {
            withAnimation(.smooth) { showEarlier.toggle() }
        } label: {
            HStack {
                Text("Earlier (\(past.count))").font(.title3.weight(.semibold))
                Spacer()
                Image(systemName: showEarlier ? "chevron.up" : "chevron.down")
            }
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .padding(.top, 14)
        if showEarlier {
            ForEach(Array(past.reversed())) { u in
                row(UpcomingRow(u: u, showDate: true, posted: true, check: state(u), isNext: false, isToday: false, now: now),
                    u, posted: true)
            }
        }
    }
}

private struct UpcomingRow: View {
    let u: DashUpcoming
    let showDate: Bool
    /// Its slot has passed (done, or the time is over).
    let posted: Bool
    /// For a passed slot: whether the server has it.
    let check: PostCheckState
    /// The next slot still to come today.
    let isNext: Bool
    let isToday: Bool
    let now: Date

    /// "in 2 h 15 min" for a slot still to come today.
    private var until: String {
        guard isToday, !posted, let at = HomeLogic.instant(PostCheck.effective(u)) else { return "" }
        return HomeLogic.untilText(at, now: now)
    }

    /// Greyed once the post is confirmed, its warning dismissed, or marked done without a server check.
    private var dimmed: Bool { posted && (check == .confirmed || check == .dismissed || (check == .unknown && u.done)) }
    private var isMissing: Bool { posted && check == .missing }

    private var detail: String {
        var parts: [String] = []
        if showDate { parts.append(Fmt.day(u.date)) }
        if let t = DashStyle.pretty(u.type) { parts.append(t) }
        parts.append(Platform.name(u.platform))
        return parts.joined(separator: " · ")
    }

    var body: some View {
        HStack(spacing: 12) {
            Text(PostCheck.effective(u).time ?? "–")
                .font(.system(.callout, design: .rounded, weight: .semibold)).monospacedDigit()
                .foregroundStyle(isNext ? Brand.tealText : Color.primary)
                .frame(width: 48, alignment: .leading)
            PlatformGlyph(key: u.platform, size: 22)
                .saturation(dimmed ? 0 : 1)
            VStack(alignment: .leading, spacing: 2) {
                Text(u.firstLine).lineLimit(2)
                Text(detail).font(.caption).foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            if posted {
                statusLabel
            } else if isNext {
                if !until.isEmpty {
                    Text(until).font(.caption.weight(.semibold)).monospacedDigit().foregroundStyle(Brand.tealText)
                }
                Text("Next")
                    .font(.caption.weight(.bold))
                    .padding(.horizontal, 8).padding(.vertical, 3)
                    .background(Brand.teal.opacity(0.22), in: .capsule)
                    .foregroundStyle(Brand.tealText)
            } else if isToday {
                Text(until.isEmpty ? "Today" : until)
                    .font(.caption.weight(.semibold)).monospacedDigit()
                    .foregroundStyle(Brand.tealText)
            }
        }
        .dashRow(dimmed: dimmed)
        .overlay {
            if isMissing {
                RoundedRectangle(cornerRadius: 14).fill(Color.red.opacity(0.12))
                    .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(Color.red.opacity(0.55), lineWidth: 1))
                    .allowsHitTesting(false)
            }
        }
        .overlay(alignment: .leading) {
            if isNext {
                Capsule().fill(Brand.teal).frame(width: 3).padding(.vertical, 6).offset(x: -8)
            }
        }
    }

    @ViewBuilder
    private var statusLabel: some View {
        switch check {
        case .confirmed:
            Label("Posted", systemImage: "checkmark.circle.fill")
                .font(.caption.weight(.semibold)).foregroundStyle(.secondary)
        case .pending(let why):
            Label(why, systemImage: "clock")
                .font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                .help("Not on the server yet; checked again every few minutes")
        case .missing:
            Label("not found", systemImage: "exclamationmark.triangle.fill")
                .font(.caption.weight(.bold)).foregroundStyle(.red)
                .help("No matching post on the server: the upload may have gone wrong")
        case .dismissed:
            Label("dismissed", systemImage: "xmark")
                .font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                .help("Not found on the server; the warning was dismissed")
        case .unknown:
            if u.done {
                Label("Done", systemImage: "checkmark.circle.fill")
                    .font(.caption.weight(.semibold)).foregroundStyle(.secondary)
            } else {
                Label("not checked", systemImage: "questionmark.circle")
                    .font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                    .help("The server doesn't collect this platform, or the posts aren't loaded")
            }
        }
    }
}

/// Big red warning above the list: planned posts that never showed up on the server.
private struct MissingBanner: View {
    let items: [DashUpcoming]

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label(items.count == 1 ? "1 post didn't go up" : "\(items.count) posts didn't go up",
                  systemImage: "exclamationmark.triangle.fill")
                .font(.title3.weight(.bold))
                .foregroundStyle(.red)
            Text("Planned, its time has passed, and no matching post is on the server. Check the upload.")
                .font(.callout).foregroundStyle(.secondary)
            ForEach(items.prefix(8)) { u in
                HStack(spacing: 10) {
                    PlatformGlyph(key: u.platform, size: 18)
                    Text(Fmt.day(u.date) + ", " + (PostCheck.effective(u).time ?? "–"))
                        .font(.callout.weight(.semibold)).monospacedDigit()
                    Text(u.firstLine).font(.callout).lineLimit(1)
                    Spacer(minLength: 8)
                    Button("Dismiss") {
                        withAnimation(.smooth) { DismissedWarningsStore.shared.dismiss(PostCheck.warningKey(u)) }
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
                    .help("Hide this warning (e.g. it goes up later). It turns green by itself once the post is found.")
                }
            }
            if items.count > 8 {
                Text("+\(items.count - 8) more").font(.caption).foregroundStyle(.secondary)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.red.opacity(0.12), in: .rect(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(Color.red.opacity(0.6), lineWidth: 1.5))
    }
}

/// Marks where "now" falls in today's list: a teal label and a 1 pt teal line.
private struct NowDivider: View {
    var body: some View {
        HStack(spacing: 8) {
            Text("now").font(.caption.weight(.bold)).foregroundStyle(Brand.tealText)
            Rectangle().fill(Brand.teal).frame(height: 1)
        }
        .padding(.vertical, 2)
        .accessibilityLabel("Now")
    }
}
