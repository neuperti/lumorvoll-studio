# Lumorvoll Studio for Mac

Native SwiftUI app (macOS 26 Tahoe, Liquid Glass) for the Studio server at `lumorvoll-studio.luca.science`:
Stats (Content, Overview, Upcoming, History, Posts, Links), Comments, Ideas, Gigs and Formats.
It uses the same API as the Android app (`studio-backend/API.md`); the app key is kept in the login keychain.

## Build

Needs Xcode 26 on macOS 26.

```
cd mac
scripts/bundle.sh          # -> build/Lumorvoll Studio.app (ad-hoc signed)
open "build/Lumorvoll Studio.app"
```

`scripts/bundle.sh` runs `swift build`, assembles the .app, compiles `Resources/Assets.xcassets` and the
Liquid Glass icon `Resources/AppIcon.icon` (Icon Composer format) with `actool`, and signs it ad hoc.
If `actool` cannot read the `.icon`, it falls back to a flat icon from `Resources/AppIcon-1024.png`.

To work in Xcode: open `mac/Package.swift`.

## Layout

- `Sources/LumorvollStudio/App`: app entry, sidebar, settings
- `Sources/LumorvollStudio/Core`: API client, models, keychain, formatting
- `Sources/LumorvollStudio/UI`: shared design system (glass chips, selection bar, cards, ambient background)
- `Sources/LumorvollStudio/Features`: Stats, Comments, Ideas, Gigs (incl. Formats)
- `Resources`: Info.plist, asset catalog (platform glyphs from Simple Icons, CC0), Liquid Glass icon

## Design rules

Liquid Glass only on the navigation/control layer (sidebar, toolbar, floating chips and selection bars);
content sits on calm cards over a soft brand ambience (teal #00C0B4, pink #FA7CE8, deep teal #123B3F).
