import SwiftUI
import WidgetKit
import StudioWidgetShared

/// The widget extension: reads the snapshot the app writes into the shared app-group folder (it never calls
/// the server and holds no key), and shows it in the same sections as the app.
struct SnapshotEntry: TimelineEntry {
    let date: Date
    let snapshot: StudioWidgetSnapshot?
}

struct SnapshotProvider: TimelineProvider {
    func placeholder(in context: Context) -> SnapshotEntry { SnapshotEntry(date: .now, snapshot: .preview) }

    func getSnapshot(in context: Context, completion: @escaping (SnapshotEntry) -> Void) {
        completion(SnapshotEntry(date: .now, snapshot: context.isPreview ? (StudioWidgetStore.read() ?? .preview) : StudioWidgetStore.read()))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<SnapshotEntry>) -> Void) {
        let s = StudioWidgetStore.read()
        let now = Date()
        // A new entry every 15 minutes for two hours (countdowns and "next post" move on), then read again.
        let entries = (0..<8).map { SnapshotEntry(date: now.addingTimeInterval(Double($0) * 900), snapshot: s) }
        completion(Timeline(entries: entries, policy: .after(now.addingTimeInterval(30 * 60))))
    }
}

struct StudioWidgetEntryView: View {
    let kind: StudioWidgetKind
    let entry: SnapshotEntry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        StudioWidgetContent(kind: kind, family: family, snapshot: entry.snapshot, now: entry.date)
            .containerBackground(for: .widget) { StudioWidgetBackground() }
    }
}

struct StudioWidget {
    let kind: StudioWidgetKind
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "lumorvoll." + kind.rawValue, provider: SnapshotProvider()) { entry in
            StudioWidgetEntryView(kind: kind, entry: entry)
        }
        .configurationDisplayName(kind.displayName)
        .description(kind.summary)
        .supportedFamilies(kind.families)
    }
}

// One Widget type per kind (WidgetBundle needs distinct types).
struct TodayPostsWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .todayPosts).body } }
struct NextPostWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .nextPost).body } }
struct CommentsWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .comments).body } }
struct GigsWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .gigs).body } }
struct ApplyNextWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .applyNext).body } }
struct DeadlinesWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .deadlines).body } }
struct StatsWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .stats).body } }
struct LiveFollowersWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .liveFollowers).body } }
struct TopContentWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .topContent).body } }
struct WatchTimeWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .watchTime).body } }
struct PinnedIdeasWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .pinnedIdeas).body } }
struct IdeasBoardWidget: Widget { var body: some WidgetConfiguration { StudioWidget(kind: .ideasBoard).body } }

@main
struct LumorvollWidgets: WidgetBundle {
    var body: some Widget {
        StatsWidget()
        LiveFollowersWidget()
        WatchTimeWidget()
        TopContentWidget()
        TodayPostsWidget()
        NextPostWidget()
        CommentsWidget()
        PinnedIdeasWidget()
        IdeasBoardWidget()
        GigsWidget()
        ApplyNextWidget()
        DeadlinesWidget()
    }
}
