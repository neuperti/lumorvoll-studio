# Lumorvoll Studio 4.0: how to get back to 3.0 (both platforms)

Status 16 Dec 2026 00:10. Rollback points are secured; 4.0 is not built yet (design awaiting Luca's OK).

## Rollback points
| Platform | Version | Where |
|---|---|---|
| Android | 3.0.1 (versionCode 45), 3.0.2 (46) | stats-app/ (project files) archive/3.0/ (APKs + android-source-3.0.2.tar.gz, SHA256SUMS) |
| Mac | 2.52 (f8078a8, pushed, branch claude/project-thread-kh2845) | archive/3.0/mac-source-2.52-f8078a8.tar.gz |
| Mac | 2.53 (eeb0b18, local tag mac-v2.53 on the MacBook, not pushed) | MacBook: ~/non-sync/content studio/_archive/mac-2.53/Lumorvoll Studio 2.53.zip, sha256 fce1aec983c78f4034c1fbe40d23480ac3912762ea0c72736366bee985188b31 |

Note: the cloud proxy refuses pushing tags; tags live on the MacBook clone until Luca says "push".

## Android
Beta phase (recommended): 4.0 beta uses applicationId `de.neuperti.studiostats.v4`, label "Studio 4.0 beta", deep-link scheme `lumorvoll-studio-v4` (one constant for all widget intents), widget labels "4.0 beta". It installs beside 3.0; nothing of 3.0 is touched. Rollback = uninstall the beta. The server key must be pasted once into the beta.

Final 4.0 (original id `de.neuperti.studiostats`, versionCode ≥ 100):
- Only ADD prefs/files. Never rename, retype or delete 3.0 keys: SharedPreferences `ui_prefs` (theme, dismissed_warnings, home.widgets.v1, home.widgets.glass, home.background*, home.applyNext), DataStore `settings` (share_link, history_link, data_url, api_server_url, api_key_enc, hidden_urls), files *-cache.json, widgets.json (3.0 parses it with ignoreUnknownKeys: add fields only), backgrounds/home.jpg.
- New board layout goes in a NEW key (e.g. home.board.v2), seeded from home.widgets.v1 on first start; never write 4.0 kinds into home.widgets.v1.
- Keep the 12 Glance receiver class names (widget/Receivers.kt) and their manifest android:name, so placed widgets survive both directions.
- Keep release builds unminified (R8 off) unless tested on a device; keep CrashLog.
- Restore APK: build "3.0.2-restore" from archive/3.0/android-source-3.0.2.tar.gz with versionCode 999 (higher than any 4.x), same keystore (stats-app/signing/, never regenerate). Installing it over 4.0 keeps the API key, layout, background and caches. Build it together with the first final 4.0 and store it in archive/3.0/.
- Plain downgrade (uninstall 4.0, install 3.0.2) loses local data: API key (paste again), Home layout, background, dismissed warnings, hidden URLs. Server data (ideas, gigs, comments, stats) is unaffected.

## Mac
- 4.0 is developed on a separate branch (claude/project-thread-79uykt or a 4.0 branch the Mac thread picks); 2.5x stays on claude/project-thread-kh2845.
- Same bundle id, same Apple Development team (QHS43VX8T3): the keychain key (service science.luca.lumorvoll-studio, account app-key) keeps working across versions.
- Only ADD UserDefaults keys; keep shareLink, server, historyLink, appearance, home.widgets.v1, home.widgets.glass, home.background*, home.applyNext, dismissedWarnings, ideasBadgeMark, formatsSeenIds, overviewRange, overviewBucket, listColumnWidth. New board layout in a new key. App-group widgets.json: add fields only. Keep WidgetKit kinds "lumorvoll.<id>".
- Rollback = quit the app, unzip "Lumorvoll Studio 2.53.zip" over ~/Applications/Lumorvoll Studio.app, open it, then `killall chronod NotificationCenter` to reload widgets. First launch may ask for the keychain password once ("Always Allow").
