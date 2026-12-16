# Lumorvoll Studio 4.0 "Stage": build spec (Android + Mac)

Approved by Luca on 16 Dec 2026, with two changes: keep a few widget spots on Today, and give the latest reel's live performance a prominent place on Today.
Design canvas (source of truth for look): https://claude.ai/artifact/EnYyAwvhV7wwXc861D4a3P
Feature baseline: feature-inventory-3.0.md (nothing may be dropped; moved or merged is fine). Rollback rules: ROLLBACK.md (must hold).

## 0. Versions, branches, rollback
- Android: build from a copy at /mnt/project-files/stats-app/source-v4/ (3.0 source stays in source/ and in the repo's android/ folder for hotfixes). Beta: applicationId `de.neuperti.studiostats.v4`, versionName `4.0-beta1`, versionCode 100, label "Studio 4.0 beta", deep-link scheme `lumorvoll-studio-v4` (one constant), widget labels end in "(4.0 beta)". Same release keystore. R8 stays off. Keep CrashLog.
- Mac: branch `v4` from eeb0b18 (2.53). CFBundleShortVersionString 4.0, same bundle id and team. Only ADD UserDefaults keys.
- New persisted keys use a `v4.` prefix (Android `ui_prefs`, Mac UserDefaults). Never write 4.0 data into 3.0 keys. Seed new keys from the 3.0 ones on first start.

## 1. Look (both platforms)
- Tokens (dark default "Stage"): bg #0B1F21, surface #102C2F, raised #134044, hairline rgba(232,243,241,0.07-0.12), text #E8F3F1, secondary #B9D0CD, tertiary #8FB3AF, teal #00C0B4 (teal text on dark #5FE0D6), pink "now" #FA7CE8, warning #FFB08A, red #E5484D only for unanswered comments.
- Light "Paper": bg #F3F8F7, surface #FFFFFF, raised #E8F3F1, text #123B3F, secondary #3F6668, teal text #00756E, pink text #B5179E, red #C4262B, warning #A8501B. System/Light/Dark switch stays.
- Font DM Sans (bundle the variable font; OFL). Section labels 12 sp/pt uppercase, tracking 0.14 em, weight 600, tertiary colour. Big numerals weight 700, tracking -0.02 em, tabular figures. Titles 600.
- One soft teal radial "spotlight" glow at the top of each main screen (alpha ~0.16 dark, ~0.12 light). No other gradients except the hero cards.
- Platform icons: the existing Simple Icons glyphs, tinted monochrome (secondary colour). Brand colour only where a platform needs telling apart in a chart legend. Charts use quiet teal/mint/pink/grey tints, 2 px lines, hairline grid.
- Radii: cards 18-26, pills fully round. Touch targets >= 44/48.
- Badges: red only unanswered comments; non-urgent (new ideas/formats) = teal.
- Motion: numbers count up on change, countdown rings animate, spring transitions between screens (Android shared-element where cheap; Mac matchedGeometryEffect), respect reduced motion.
- Android: Material 3 under the hood, but custom colour scheme from the tokens (no default purple anywhere: FABs, chips, nav, switches, text fields). Mac: Liquid Glass sidebar and toolbars (macOS 26 glassEffect), content on the Stage background.

## 2. Navigation
- Five destinations: Today, Numbers, Inbox (red badge), Ideas (teal badge), Stage (teal badge for new formats).
- Android: floating pill bar (64 dp, inset 16 dp, translucent raised colour, hairline, shadow); selected tab = teal-tinted pill with icon + label, others icon only. Settings: gear in Today's header and a Spotlight action. Back gesture leaves sub-screens.
- Mac: sidebar items in the same order (⌘1-⌘5), server status pill at the bottom (kept), Settings window (⌘,).
- Deep links keep the same section/id paths, mapped: home→today, stats/overview/content/posts→numbers, upcoming→today/schedule, history→content detail, comments→inbox, gigs/formats→stage.

## 3. Today (replaces Home)
Order top to bottom (see Android Today and Mac Today artboards):
1. Date label + Spotlight button (Android) / ⌘K field in toolbar (Mac).
2. Brief: one sentence, built on device from data, max 3 clauses, priority: latest reel status ("Your new reel is running ahead" / "…is slower than usual" / "No new reel since Sunday"), unanswered comments ("7 comments waiting", red), missing posts ("Dailymotion didn't go up"), next gig within 7 days ("Leipzig on Friday"), deadline within 7 days. Fallback "All quiet. Nothing due today."
3. Latest reel · live card (prominent, Luca's ask). Definition: newest content item of kind Short with >= 1 live post (server content list, newest first). Shows: title, "Out for 9 h 37 min" + platforms with go-live times; big live view total (sum of its posts' latest readings); "+N last hour" (from GET /v1/posts/{id}?range=48h hourly, summed over its posts); benchmark pill "+38 % vs your typical reel at 9 h" = this reel's cumulative views at its current age vs the median of the last 20 shorts' cumulative views at the same age (each short's series fetched once with range=All and cached for 24 h; hide the pill until >= 5 comparable shorts); chart of this reel's cumulative views (teal) vs the median curve (dashed) with an interquartile band, pink "now" marker; row likes / comments / shares / avg watched % (where known); per-platform bars with views; platforms still planned today shown as "goes live 18:05". Refresh every 5 min while visible and on pull-to-refresh; "updated N min ago". Tap opens the content detail. Hide the card if no short was posted in the last 14 days (then show the most recent with "last reel" label).
4. Next cue: countdown ring to the next planned post today (or the next one tomorrow), title, platforms, then the one after.
5. Cue sheet: today's planned posts grouped by time slot (same title merged into one row with platforms listed), states live (teal dot) / missing (warning text, Dismiss kept) / planned (ring), pink now line, plus gigs/deadlines of the next 7 days as diamond rows. "See schedule" opens the full Upcoming (Now/Next/Earlier, hide done, dismiss) as a sub-screen. Mac shows a "Tomorrow" strip under it.
6. Your spots: 4 widget spots (Android 2x2 grid of S tiles, a spot may be M = full row; Mac 2x2 or 4 in a row). Any of the 17 existing widget kinds plus new `latestReel`. Edit button and long-press = swap/remove/resize (S/M only) via the existing gallery. Stored in `v4.today.spots` (JSON list {id, kind, size}), seeded from the first 4 entries of `home.widgets.v1`. Backgrounds and the glass toggle are dropped from Today (keys stay untouched for rollback). The full 17-widget board engine can stay in code for the spots.

## 4. Numbers (replaces Stats: Overview + Content + Posts)
- Header: range segmented 48 h / 7 d / 30 d / 90 d / All (default 7 d, persisted `v4.numbers.range`), metric switch Views / Interactions / Watch time / Followers, granularity and log scale in an overflow menu.
- Hero numeral + change vs previous period. Chart (area for total, quiet per-platform lines). Wrapping platform chips with values; tap toggles a platform in the chart; leftmost "All" with Σ.
- Analyst takeaway card (server /v1/analyst, week selector, "Read full summary" sheet).
- Live followers row (server).
- Top content list with "By content | By post" toggle. By content = old Content list (search, sort Newest/Most views, kind chips, single-platform filter in a filter sheet; greyed missing-platform icons; selection + hide + undo). By post = old Posts list (sort Views/Likes/Newest, platform chips, hide by URL).
- YouTube-expired banner and cached-data notice stay.

## 5. Content detail (absorbs History)
Header: title, kind, "posted 9 Dec on 6 platforms". Hero total + likes/comments/shares/saves. "How it picked up": range chips 48 h/7 d/30 d/All, metric chips, cumulative chart with pink go-live markers per platform, hourly gain bars with "Picked up" label. "Per platform": rows with glyph, views, avg view % (≈ for estimates), open chevron, watch time section. Actions: Open on platform, Link a post, Unlink, Merge (confirm), Hide; Mac adds Edit, Move, Split, Copy link. Post detail (single post) uses the same layout.
Android key-less fallback (Nextcloud live.json History) stays reachable from Settings > Data sources.

## 6. Inbox (Comments)
- Focus | List toggle (persist `v4.inbox.mode`, default Focus). Wrapping platform filter (All + per platform counts), Unanswered/All in overflow.
- Focus: one large card (author, platform glyph, age, text 20 sp, "on <post>"), queue edges behind it, "1 of 7", reply field with counter (MAX_REPLY), actions Like, Answered (primary), Skip, Hide, Open on platform. Android: swipe right = answered, left = skip, with undo snackbar. Mac: shortcuts L, ⌘⇧A, ⌘↩ send, J skip, H hide, K previous.
- List: the 3.0 list with multi-select (Answered, Hide/Unhide, Like). Note about Mac Mini worker stays.

## 7. Ideas
Column chips (Inbox, Pinned, Backlog, Archive with counts; wrap). Inbox explainer line. Android: swipe right = Pin, left = Backlog on Inbox cards (undo). Mac: Kanban with drag (kept), inspector. Cards: emoji, title, note line, 3-bar saturation meter (teal/grey/pink). Pinned preview on Inbox. Quick capture: inline field at the bottom (Android) / ⌘N card (Mac), auto emoji kept. Sort, search, select/move/delete, detail and editor unchanged in function.

## 8. Stage (Gigs + Formats)
Hero card for the next gig (date block, venue, time, "in 3 days", Public/Private tag, Directions, Event page). "Coming up" list with wrapping Upcoming/Past/Cancelled chips and search. "Open calls": formats with deadline countdown chips and status, New dot; "All formats" opens the full 3.0 Formats screen (filters, pinned, bulk actions). "+ New gig" in the header. Gig detail/editor unchanged in function.

## 9. Spotlight
Android: search button on Today + pull down at the top of any tab. Mac: ⌘K palette (glass, 620 pt). Searches local caches: content titles, comments (author/text), ideas, gigs, formats. Actions group first: New idea, New gig, Answer next comment, Open settings, Switch theme. Results grouped, keyboard navigable on Mac.

## 10. Mac extras
MenuBarExtra "Cue": title shows the countdown to the next post ("17 min") with a pink dot when < 30 min; menu: next post line, latest reel views + benchmark, comments waiting, Open Lumorvoll Studio. Toggle in Settings (default on).

## 11. OS widgets
Restyle all 12 with the tokens (number-first, monochrome glyphs, pink only for "now"). Keep receiver class names / WidgetKit kinds. Add "Latest reel" (S: views + benchmark; M: + mini chart). Snapshot JSON: add fields only.

## 12. Done means
- Every function in feature-inventory-3.0.md reachable; both themes; no purple Material defaults left.
- Screenshots of every screen (dark + light) in stats-app/screenshots/v4.0-beta1/ (Android Roborazzi) and mac-v4.0/ (Mac), checked against the canvas.
- Installing the Android beta leaves 3.0 untouched; the Mac 2.53 zip still restores.
- Each platform thread tells the other its versionName, as before.
