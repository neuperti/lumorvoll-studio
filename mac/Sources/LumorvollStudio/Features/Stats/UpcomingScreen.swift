import SwiftUI

struct UpcomingScreen: View {
    @State private var hideDone = false
    @State private var showEarlier = false

    var body: some View {
        DashScaffold(title: "Upcoming") { d in
            UpcomingContent(d: d, hideDone: hideDone, showEarlier: $showEarlier)
        }
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Toggle(isOn: $hideDone) { Label("Hide done", systemImage: "checkmark.circle") }
                    .toggleStyle(.button)
                    .help("Hide posts already done")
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

    private var todayString: String {
        if let t = d.today, t.count >= 10 { return String(t.prefix(10)) }
        return ISODate.dayString(Date())
    }

    private var tomorrowString: String {
        guard let t = ISODate.day(todayString), let n = Calendar.current.date(byAdding: .day, value: 1, to: t) else { return "" }
        return ISODate.dayString(n)
    }

    private var sorted: [DashUpcoming] {
        d.upcoming
            .filter { !(hideDone && $0.done) }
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
                    Text(heading(g.day)).font(.title3.weight(.semibold)).padding(.top, 10)
                    ForEach(g.items) { u in UpcomingRow(u: u, showDate: false) }
                }
                if !past.isEmpty { earlier(past) }
            }
            .padding(20)
            .frame(maxWidth: 820)
            .frame(maxWidth: .infinity)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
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
            ForEach(Array(past.reversed())) { u in UpcomingRow(u: u, showDate: true) }
        }
    }
}

private struct UpcomingRow: View {
    let u: DashUpcoming
    let showDate: Bool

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
                .frame(width: 48, alignment: .leading)
            PlatformGlyph(key: u.platform, size: 22)
            VStack(alignment: .leading, spacing: 2) {
                Text(u.firstLine).lineLimit(2).strikethrough(u.done, color: .secondary)
                Text(detail).font(.caption).foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            if u.done {
                Image(systemName: "checkmark.circle.fill")
                    .foregroundStyle(DashStyle.deltaColor(1))
                    .accessibilityLabel("Done")
            }
        }
        .dashRow(dimmed: u.done)
    }
}
