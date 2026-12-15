#!/bin/bash
# Builds "Lumorvoll Studio.app" from the Swift package (needs Xcode 26 on macOS 26).
# Usage: scripts/bundle.sh [debug|release]   (default release)
# Output: build/Lumorvoll Studio.app  (signed with "Lumorvoll Studio Local" if present, else ad hoc)
set -euo pipefail
cd "$(dirname "$0")/.."
CONFIG="${1:-release}"
APP="build/Lumorvoll Studio.app"
VERSION_FILE="Resources/version.txt"

echo "==> swift build ($CONFIG)"
swift build -c "$CONFIG" --arch arm64 -Xswiftc -continue-building-after-errors
BIN="$(swift build -c "$CONFIG" --arch arm64 --show-bin-path)/LumorvollStudio"

rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp "$BIN" "$APP/Contents/MacOS/LumorvollStudio"
cp Resources/Info.plist "$APP/Contents/Info.plist"
if [ -f "$VERSION_FILE" ]; then
  /usr/libexec/PlistBuddy -c "Set :CFBundleShortVersionString $(cat "$VERSION_FILE")" "$APP/Contents/Info.plist"
fi
/usr/libexec/PlistBuddy -c "Set :CFBundleVersion $(date +%Y%m%d%H%M)" "$APP/Contents/Info.plist"

echo "==> actool (Liquid Glass icon + assets)"
mkdir -p build/actool
if xcrun actool Resources/Assets.xcassets Resources/AppIcon.icon \
    --compile "$APP/Contents/Resources" \
    --platform macosx --target-device mac --minimum-deployment-target 26.0 \
    --app-icon AppIcon --accent-color AccentColor \
    --output-partial-info-plist build/actool/partial.plist \
    --output-format human-readable-text --notices --warnings --errors; then
  echo "    actool ok"
else
  echo "!!  actool with the .icon failed; compiling assets alone and using the flat fallback icon (A3 "lu in the spotlight")"
  xcrun actool Resources/Assets.xcassets --compile "$APP/Contents/Resources" \
    --platform macosx --target-device mac --minimum-deployment-target 26.0 \
    --accent-color AccentColor --output-partial-info-plist build/actool/partial.plist
fi

if [ ! -f "$APP/Contents/Resources/AppIcon.icns" ]; then
  echo "==> iconutil fallback .icns"
  ICONSET=build/AppIcon.iconset; rm -rf "$ICONSET"; mkdir -p "$ICONSET"
  for s in 16 32 128 256 512; do
    sips -z $s $s Resources/AppIcon-1024.png --out "$ICONSET/icon_${s}x${s}.png" >/dev/null
    d=$((s*2)); sips -z $d $d Resources/AppIcon-1024.png --out "$ICONSET/icon_${s}x${s}@2x.png" >/dev/null
  done
  iconutil -c icns "$ICONSET" -o "$APP/Contents/Resources/AppIcon.icns"
fi

# Signing identity, first found of:
#   1. $SIGN_IDENTITY
#   2. an "Apple Development: …" certificate (Xcode > Settings > Accounts, free Personal Team is enough). It has a
#      Team ID, so the login keychain trusts every rebuild after one "Always Allow": no password prompts.
#   3. the self-signed "Lumorvoll Studio Local" (no Team ID: macOS asks for the keychain password after each rebuild)
#   4. ad hoc
IDENTITY="${SIGN_IDENTITY:-}"
if [ -z "$IDENTITY" ]; then
  IDENTITY="$(security find-identity -v -p codesigning 2>/dev/null | awk '/"Apple Development: / { print $2; exit }')"
fi
if [ -z "$IDENTITY" ]; then
  IDENTITY="$(security find-identity -p codesigning 2>/dev/null | awk '/"Lumorvoll Studio Local"/ { print $2; exit }')"
fi
if [ -n "$IDENTITY" ]; then
  echo "==> codesign (identity $IDENTITY)"
  codesign --force --deep --sign "$IDENTITY" "$APP"
else
  echo "==> codesign (ad-hoc: no Apple Development or \"Lumorvoll Studio Local\" identity found)"
  codesign --force --deep --sign - "$APP"
fi
echo "Built: $APP"
