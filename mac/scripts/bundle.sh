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
BINDIR="$(swift build -c "$CONFIG" --arch arm64 --show-bin-path)"
BIN="$BINDIR/LumorvollStudio"
APPEX="$APP/Contents/PlugIns/LumorvollWidgets.appex"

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

echo "==> widget extension (WidgetKit)"
mkdir -p "$APPEX/Contents/MacOS" "$APPEX/Contents/Resources"
cp "$BINDIR/LumorvollWidgets" "$APPEX/Contents/MacOS/LumorvollWidgets"
cp Resources/Widgets-Info.plist "$APPEX/Contents/Info.plist"
# The SDK and Xcode keys Xcode writes into every extension's Info.plist.
SDKV="$(xcrun --sdk macosx --show-sdk-version)"; SDKB="$(xcrun --sdk macosx --show-sdk-build-version)"
for kv in "DTSDKName:macosx$SDKV" "DTSDKBuild:$SDKB" "DTPlatformVersion:$SDKV" "DTPlatformBuild:$SDKB" \
          "DTXcode:$(xcodebuild -version | awk '/Xcode/{split($2,v,"."); printf "%d%d%d", v[1], v[2], v[3]}')" \
          "DTXcodeBuild:$(xcodebuild -version | awk '/Build version/{print $3}')" "BuildMachineOSBuild:$(sw_vers -buildVersion)"; do
  /usr/libexec/PlistBuddy -c "Add :${kv%%:*} string ${kv#*:}" "$APPEX/Contents/Info.plist"
done
/usr/libexec/PlistBuddy -c "Set :CFBundleShortVersionString $(/usr/libexec/PlistBuddy -c 'Print :CFBundleShortVersionString' "$APP/Contents/Info.plist")" "$APPEX/Contents/Info.plist"
/usr/libexec/PlistBuddy -c "Set :CFBundleVersion $(/usr/libexec/PlistBuddy -c 'Print :CFBundleVersion' "$APP/Contents/Info.plist")" "$APPEX/Contents/Info.plist"
# Platform glyphs for the widgets.
xcrun actool Resources/Assets.xcassets --compile "$APPEX/Contents/Resources" \
  --platform macosx --target-device mac --minimum-deployment-target 26.0 \
  --output-partial-info-plist build/actool/widgets-partial.plist >/dev/null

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
  # Inside out: the extension (sandboxed, app group), then the app (app group). No provisioning profile:
  # Team-ID-prefixed app groups need none on macOS.
  codesign --force --sign "$IDENTITY" --entitlements Resources/Widgets.entitlements --options runtime "$APPEX"
  codesign --force --sign "$IDENTITY" --entitlements Resources/App.entitlements "$APP"
else
  echo "==> codesign (ad-hoc: no Apple Development or \"Lumorvoll Studio Local\" identity found)"
  codesign --force --sign - --entitlements Resources/Widgets.entitlements "$APPEX"
  codesign --force --sign - --entitlements Resources/App.entitlements "$APP"
fi
echo "Built: $APP"
