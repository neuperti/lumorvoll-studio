import SwiftUI
import AppKit

/// The platforms Luca posts on. Keys match the API's `platform` values.
enum Platform {
    /// The default order wherever platforms are listed and not sorted by a value (Luca, 15 Dec);
    /// unknown platforms come last, alphabetically. Value sorts use it for ties.
    static let order = ["instagram", "youtube", "linkedin", "mastodon", "dailymotion", "peertube", "pixelfed", "loops"]
    static func rank(_ key: String) -> Int { order.firstIndex(of: key) ?? order.count }
    /// Canonical order: a before b.
    static func before(_ a: String, _ b: String) -> Bool {
        let ra = rank(a), rb = rank(b)
        return ra != rb ? ra < rb : a < b
    }

    /// Platforms that count no views, only likes, comments and boosts.
    static let noViews: Set<String> = ["pixelfed", "mastodon"]
    static func countsViews(_ key: String) -> Bool { !noViews.contains(key) }
    static let noViewsNote = "Mastodon and Pixelfed don't count views, only likes, comments and boosts."

    static func name(_ key: String) -> String {
        switch key {
        case "youtube": return "YouTube"
        case "instagram": return "Instagram"
        case "linkedin": return "LinkedIn"
        case "dailymotion": return "Dailymotion"
        case "peertube": return "PeerTube"
        case "pixelfed": return "Pixelfed"
        case "mastodon": return "Mastodon"
        case "loops": return "Loops"
        default: return key.prefix(1).uppercased() + key.dropFirst()
        }
    }

    /// Brand colour per platform; lighter in dark mode so arcs, bars and glyphs keep their contrast.
    static func color(_ key: String) -> Color {
        switch key {
        case "youtube": return Color(light: Color(hex: 0xE53935), dark: Color(hex: 0xFF5F57))
        case "instagram": return Color(light: Color(hex: 0xC13584), dark: Color(hex: 0xE465B0))
        case "linkedin": return Color(light: Color(hex: 0x0A66C2), dark: Color(hex: 0x4EA1F0))
        case "dailymotion": return Color(light: Color(hex: 0x00A6A6), dark: Color(hex: 0x2FCACA))
        case "peertube": return Color(light: Color(hex: 0xF1680D), dark: Color(hex: 0xFF8A3D))
        case "loops": return Color(light: Color(hex: 0x7E57C2), dark: Color(hex: 0xA98BE6))
        case "pixelfed": return Color(light: Color(hex: 0x2E7D32), dark: Color(hex: 0x5CC062))
        case "mastodon": return Color(light: Color(hex: 0x6364FF), dark: Color(hex: 0x8F90FF))
        default: return .gray
        }
    }

    /// Whether the asset catalog has a brand glyph for this key (Simple Icons, CC0).
    static func hasGlyph(_ key: String) -> Bool { NSImage(named: "glyph-\(key)") != nil }

    /// Where a "Open in …" link goes for a post URL.
    static func studioURL(_ key: String) -> URL? {
        switch key {
        case "youtube": return URL(string: "https://studio.youtube.com")
        case "instagram": return URL(string: "https://www.instagram.com/lumorvoll/")
        case "linkedin": return URL(string: "https://www.linkedin.com/in/me/recent-activity/all/")
        default: return nil
        }
    }
}

extension Color {
    init(hex: UInt32, opacity: Double = 1) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255, opacity: opacity)
    }
}

/// luca.science brand colours.
enum Brand {
    static let teal = Color(hex: 0x00C0B4)
    static let deep = Color(hex: 0x123B3F)
    static let pink = Color(hex: 0xFA7CE8)
    static let mint = Color(hex: 0xE8F3F1)
    /// Teal dark enough for text on light backgrounds (4.5:1).
    static let tealText = Color(light: Color(hex: 0x00756E), dark: Color(hex: 0x3DDCD1))
}

extension Color {
    /// A colour that differs between light and dark appearance.
    init(light: Color, dark: Color) {
        self.init(nsColor: NSColor(name: nil) { appearance in
            appearance.bestMatch(from: [.darkAqua, .vibrantDark]) != nil ? NSColor(dark) : NSColor(light)
        })
    }
}

extension ContentKind {
    /// Colour per kind so shorts, long videos, carousels and posts tell apart at a glance.
    static func color(_ k: String?) -> Color {
        switch of(k) {
        case "short": return Color(light: Color(hex: 0xD63FB8), dark: Color(hex: 0xE06FCA))
        case "long": return Color(light: Color(hex: 0x00897B), dark: Color(hex: 0x40A79C))
        case "carousel": return Color(light: Color(hex: 0xB86F00), dark: Color(hex: 0xE8A740))
        case "post": return Color(light: Color(hex: 0x5C6BC0), dark: Color(hex: 0x8590D0))
        default: return Color(light: Color(hex: 0x607D8B), dark: Color(hex: 0x9AACB5))
        }
    }
}
