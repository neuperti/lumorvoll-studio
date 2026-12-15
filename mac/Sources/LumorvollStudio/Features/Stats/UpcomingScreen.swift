import SwiftUI

struct UpcomingScreen: View {
    @State private var hideDone = false
    @State private var showEarlier = false
    /// A posted slot whose post is shown in the inspector column.
    @State private var opened: DashUpcoming?

    var body: some View {
        TimelineView(.everyMinute) { ctx in
            DashScaffold(title: "Upcoming") { d in
                UpcomingContent(d: d, hideDone: hideDone, showEarlier: $showEarlier, now: ctx.date,
                                opened: opened?.id) { u in opened = u }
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
    let opened: Int?
    let open: (DashUpcoming) -> Void

    /// Uploaded: marked done, an earlier day, or today with its slot already passed.
    private func isPast(_ u: DashUpcoming) -> Bool {
        if u.done { return true }
        if u.day < todayString { return true }
        if u.day == todayString, let t = u.time, !t.isEmpty { return t <= nowTime }
        return false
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
            .filter { !(hideDone && ($0.done || ($0.day == todayString && isPast($0)))) }
            .sorted { ($0.day, $0.time ?? "") < ($1.day, $1.time ?? "") }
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
                if all.isEmpty {
                    ContentUnavailableView("Nothing scheduled", systemImage: "calendar", description: Text("Planned posts appear here."))
                        .padding(.top, 60)
                }
                ForEach(groups(future)) { g in
                    HStack(alignment: .firstTextBaseline) {
                        Text(heading(g.day)).font(.title3.weight(.semibold))
                        if g.day == todayString {
                            let left = g.items.filter { !isPast($0) }.count
                            Text(left == 0 ? "all posted" : "\(left) still to come")
                                .font(.callout).foregroundStyle(.secondary)
                        }
                    }
                    .padding(.top, 10)
                    let anyPostedToday = g.day == todayString && g.items.contains { isPast($0) }
                    ForEach(g.items) { u in
                        let isNext = u.id == nextToday?.id
                        if isNext && anyPostedToday { NowDivider() }
                        row(UpcomingRow(u: u, showDate: false, posted: isPast(u), isNext: isNext,
                                        isToday: g.day == todayString, now: now), u, posted: isPast(u))
                    }
                }
                if !past.isEmpty { earlier(past) }
            }
            .padding(20)
            .frame(maxWidth: 820)
            .frame(maxWidth: .infinity)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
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
            ForEach(Array(past.reversed())) { u in row(UpcomingRow(u: u, showDate: true, posted: true, isNext: false, isToday: false, now: now), u, posted: true) }
        }
    }
}

private struct UpcomingRow: View {
    let u: DashUpcoming
    let showDate: Bool
    /// Already uploaded (done, or its slot has passed).
    let posted: Bool
    /// The next slot still to come today.
    let isNext: Bool
    let isToday: Bool
    let now: Date

    /// "in 2 h 15 min" for a slot still to come today.
    private var until: String {
        guard isToday, !posted, let at = HomeLogic.instant(u) else { return "" }
        return HomeLogic.untilText(at, now: now)
    }

    private var detail: String {
        var parts: [String] = []
        if showDate { parts.append(Fmt.day(u.date)) }
        if let t = DashStyle.pretty(u.type) { parts.append(t) }
        parts.append(Platform.name(u.platform))
        return parts.joined(separator: " · ")
    }

    var body: some View {
        HStack(spacing: 12) {
            Text(u.time ?? "–")
                .font(.system(.callout, design: .rounded, weight: .semibold)).monospacedDigit()
                .foregroundStyle(isNext ? Brand.tealText : Color.primary)
                .frame(width: 48, alignment: .leading)
            PlatformGlyph(key: u.platform, size: 22)
                .saturation(posted ? 0 : 1)
            VStack(alignment: .leading, spacing: 2) {
                Text(u.firstLine).lineLimit(2)
                Text(detail).font(.caption).foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            if posted {
                Label(u.done ? "Done" : "Posted", systemImage: "checkmark.circle.fill")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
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
        .dashRow(dimmed: posted)
        .overlay(alignment: .leading) {
            if isNext {
                Capsule().fill(Brand.teal).frame(width: 3).padding(.vertical, 6).offset(x: -8)
            }
        }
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
