# Lumorvoll Studio feature inventory (Android 3.0.2, Mac 2.52), 16 Dec 2026

Baseline for the 4.0 redesign: every function here must survive (moved or merged is fine, dropped is not, unless Luca agrees).
Android source: stats-app/source/app/src/main/kotlin/de/neuperti/studiostats/. Mac: repo mac/Sources/LumorvollStudio/{App,Core,Features,UI}, LumorvollWidgets, StudioWidgetShared.

## Navigation
- Android: bottom bar Home, Stats, Comments (red badge), Ideas, Gigs (blue badges). Settings gear in collapsing top bar. Stats = swipe pager Overview, Content, Upcoming, History, Posts (+ YouTube-expired banner). Gigs = pager Gigs, Formats. Sub-screens: settings, hidden, post, content:ID, history:KEY, idea:ID/new/edit, gig:ID/new/edit, format:ID, comment:ID. Sheets: quick-capture idea, reply, new gig, delete-idea confirm, merge confirm, move-to, widget gallery, background. Deep links lumorvoll-studio://<section>[/<id>]. Snackbars with Undo. Selection mode bar. Pull-to-refresh everywhere.
- Mac: NavigationSplitView sidebar: Home; Stats (Content, Overview, Upcoming, History, Posts); Inbox (Comments, Ideas); Stage (Gigs, Formats). Server-status pill (Not connected / unreachable / YouTube reconnect / Connected + last collection). Resizable list column. Settings window. ⌘N, ⌘⇧A, ⌘↩. Badges refresh every 5 min.

## Screens
- Home: widget board + greeting hero.
- Overview (stats.json): per-platform totals + week change; chart metric (Views, Interactions, Watch hours, Followers); range 48 h/7 d/30 d/90 d/All; granularity weekly/daily/hourly; log scale; tap platform to hide; Profile/Studio views; live followers (24 h, 7 d change); Analyst takeaways with week selector; cached-data notice.
- Content (needs key): list with per-platform numbers; search; sort Newest/Most views; kind chips Short/Long/Carousel/Post/Other; "Single platform" filter; greyed icons for missing platforms. Detail: per-platform bars, over-time chart with ranges, watch time (≈ estimated), post cards, link/unlink/merge, "Linked by hand". Hide via long-press + Undo. Mac extras: edit (rename, kind, notes), move post, split into own item, copy link, hidden items view.
- Upcoming: planned posts with state Confirmed/Pending/Missing/Dismissed/Unknown; sections Now/Next/Earlier; hide done; dismiss missing; tap to numbers.
- History: post picker + search; ranges 48 h/7 d/30 d/All; metrics views, likes, comments, reach, shares, saves, watch time; total chart; hourly gain bars ("Picked up"). Android key-less fallback from Nextcloud live.json.
- Posts: latest post per platform/URL; sort Views/Likes/Newest; Android platform chips + hide by URL; Mac search + context menu. Post detail with metric/range chart, Show in Content, Open on platform.
- Comments: platform tabs with counts; Unanswered/All; reply (MAX_REPLY), mark answered, hide, like (optimistic; no-like-API platforms open on platform); note that the Mac Mini worker sends replies (not IG). Android multi-select. Mac detail pane.
- Ideas: Inbox/Pinned/Backlog/Archive; sort Newest/Oldest/Score/Least crowded/Title; search; quick capture (title, notes, auto emoji, column). Fields: score, competition (Open field/Some competition/Crowded), niche, source URL, tags, notes, research. Research ideas (slug) not editable/deletable. Mac Kanban drag, inspector.
- Gigs: Upcoming/Past/Cancelled; public/private; search; organiser colour tags. Detail: Directions, Event page, edit, delete + Undo. Editor: dates (multi-day, times), status/type, address/hotel, link/contact/notes, organiser list, Public toggle (synced to calendar + Obsidian).
- Formats: Open / Interesting-applying / All; search; pinned; status new/interesting/applying/applied/accepted/rejected/dismissed; notes, deadline, markers; bulk Pin/Applied/Dismiss/Restore.
- Settings: appearance; server URL + key; Nextcloud share + history link; hidden items; version; Simple Icons credit. Mac: glass toggle, background, Test connection.

## Home widget board (same ids both platforms)
Sizes S 1x1, M 2x1, L 2x2, XL 4x2 (XL = L on phones). Kinds: todayPosts, nextPost, missingPosts, topContent, stats, liveFollowers, watchTime, analyst, history, latestPosts, comments, pinnedIdeas, ideasBoard, gigs, applyNext, deadlines, newFormats. Default: todayPosts, comments, gigs, topContent, pinnedIdeas, applyNext (all L). Edit mode: drag, wiggle, remove, size badge, gallery with live previews, backgrounds (Default, Lumorvoll, Night, Warm, Soft, Plain, own image, Mac Desktop) with blur/dim, glass toggle. Apply next = one open call per day (Mac Apple Intelligence, Android pref home.applyNext).

## OS widgets (12, both): Today's posts, Next post, Comments, Next gigs, Apply next, Deadlines, This week, Live followers, Top content, Watch time, Pinned ideas, Ideas board. Read a snapshot widgets.json the app writes.

## Persisted local state 3.0 must find untouched after a rollback
- Android DataStore `settings`: share_link, history_link, data_url, api_server_url, api_key_enc (AndroidKeyStore alias studio_api_key), hidden_urls.
- Android SharedPreferences `ui_prefs`: theme, dismissed_warnings, home.widgets.v1, home.widgets.glass, home.background, home.background.blur, home.background.dim, home.background.stamp, home.applyNext.
- Android files: stats-cache.json, live-cache.json, ideas-cache.json, gigs-cache.json, formats-cache.json, widgets.json, backgrounds/home.jpg, crash.txt, cache favicons/.
- Mac UserDefaults: shareLink, server, historyLink, appearance, home.widgets.v1, home.widgets.glass, home.background, home.background.image, home.background.blur, home.background.dim, home.applyNext, dismissedWarnings, ideasBadgeMark, ideasSeenAt, formatsSeenIds, overviewRange, overviewBucket, listColumnWidth.
- Mac Keychain: service science.luca.lumorvoll-studio, account app-key. Files: ~/Library/Application Support/LumorvollStudio/{stats,ideas}-cache.json, .../Lumorvoll Studio/backgrounds/, app group QHS43VX8T3.science.luca.lumorvoll-studio widgets.json.

## Only on one platform
- Android: multi-select + hide everywhere, Hidden items screen, key-less History, pull-to-refresh, Custom Tabs, crash log, favicons, merge confirm, Reset to default.
- Mac: sidebar sections, server pill, Desktop background, Apple Intelligence apply-next, Test connection, keyboard shortcuts, idea drag + inspector, context menus, resizable column, content edit/split, persisted Overview range, trackpad swipe, snapshot export.
