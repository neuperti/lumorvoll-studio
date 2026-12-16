package de.neuperti.studiostats.widget

import androidx.glance.appwidget.GlanceAppWidgetReceiver

class TodayPostsReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = TodayPostsWidget() }
class NextPostReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = NextPostWidget() }
class CommentsReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = CommentsWidget() }
class GigsReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = GigsWidget() }
class ApplyNextReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = ApplyNextWidget() }
class DeadlinesReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = DeadlinesWidget() }
class StatsReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = StatsWidget() }
class LiveFollowersReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = LiveFollowersWidget() }
class TopContentReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = TopContentWidget() }
class WatchTimeReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = WatchTimeWidget() }
class PinnedIdeasReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = PinnedIdeasWidget() }
class IdeasBoardReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = IdeasBoardWidget() }
