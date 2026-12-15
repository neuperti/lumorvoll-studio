# Lumorvoll Studio for Mac

Native SwiftUI app (macOS 26 Tahoe, Liquid Glass) for the Studio server at `lumorvoll-studio.luca.science`:
Stats (Content, Overview, Upcoming, History, Posts, Links), Comments, Ideas, Gigs and Formats.
It uses the same API as the Android app (`studio-backend/API.md`); the app key is kept in the login keychain.

## Build

Needs Xcode 26 on macOS 26.

```
cd mac
scripts/bundle.sh          # -> build/Lumorvoll Studio.app (see Signing)
open "build/Lumorvoll Studio.app"
```

`scripts/bundle.sh` runs `swift build`, assembles the .app, compiles `Resources/Assets.xcassets` and the
Liquid Glass icon `Resources/AppIcon.icon` (Icon Composer format) with `actool`, and signs it (see Signing).
If `actool` cannot read the `.icon`, it falls back to a flat icon from `Resources/AppIcon-1024.png`.

### Signing

`bundle.sh` signs with the first of:

1. `$SIGN_IDENTITY`, if set;
2. an **Apple Development** certificate (recommended);
3. the self-signed "Lumorvoll Studio Local" identity;
4. ad hoc.

The app keeps its app key in the login keychain, and macOS ties that item to the app's signature. Only a
certificate with a **Team ID** keeps that tie across rebuilds: an Apple Development certificate has one, so
after one "Always Allow" the app never asks for the keychain password again. "Lumorvoll Studio Local" and ad hoc
signing have no Team ID, so macOS asks for the password after **every** rebuild.

To get an Apple Development certificate (once per Mac, a free Apple ID is enough):

1. Xcode > Settings > Accounts > + > Apple ID, and sign in.
2. Select the Personal Team > Manage Certificates… > + > Apple Development.
3. Check: `security find-identity -v -p codesigning` lists `"Apple Development: …"`.

The next `bundle.sh` picks it up by itself; `codesign -dv "build/Lumorvoll Studio.app"` then shows a
`TeamIdentifier`. On the first launch of that build, enter the password once and click "Always Allow".

Fallback without an Apple ID: the self-signed identity below (expect a password prompt after each rebuild).

To create the identity on a new Mac (no admin needed):

```
cat > ext.cnf <<'EOF2'
[req]
distinguished_name = dn
x509_extensions = ext
prompt = no
[dn]
CN = Lumorvoll Studio Local
[ext]
basicConstraints = critical,CA:false
keyUsage = critical,digitalSignature
extendedKeyUsage = critical,codeSigning
EOF2
openssl req -x509 -newkey rsa:2048 -nodes -days 3650 -config ext.cnf -keyout key.pem -out cert.pem
openssl pkcs12 -export -legacy -inkey key.pem -in cert.pem -name "Lumorvoll Studio Local" -out id.p12 -passout pass:temp
security import id.p12 -k ~/Library/Keychains/login.keychain-db -P temp -T /usr/bin/codesign
rm ext.cnf key.pem cert.pem id.p12
```

(Homebrew OpenSSL 3; `security find-identity -p codesigning` then lists it as not trusted, which is fine for local use.)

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
