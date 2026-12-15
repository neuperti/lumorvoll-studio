import SwiftUI
import MapKit
import CoreLocation

// MARK: - Organisers

/// Slam organisers with their own look: Science & Stories (yellow) and scienceslam.de (green).
enum GigsOrganizer: String, CaseIterable, Identifiable {
    case scienceStories = "science-and-stories"
    case scienceSlam = "scienceslam.de"

    var id: String { rawValue }
    var label: String { self == .scienceStories ? "Science & Stories" : "scienceslam.de" }
    var color: Color { self == .scienceStories ? Color(hex: 0xFFED00) : Color(hex: 0x319D55) }
    var onColor: Color { self == .scienceStories ? Color(hex: 0x111111) : .white }
    var monogram: String { self == .scienceStories ? "S&S" : "SS" }

    /// The gig's organizer field first; when empty, guessed from link, contact and notes. Another name gives nil.
    static func of(_ g: Gig) -> GigsOrganizer? {
        let o = (g.organizer ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if !o.isEmpty {
            if let k = GigsOrganizer(rawValue: o) { return k }
            if o.contains("science") && o.contains("stories") { return .scienceStories }
            if o.replacingOccurrences(of: " ", with: "") == "scienceslam.de" { return .scienceSlam }
            return nil
        }
        let t = [g.link, g.contact, g.notes].compactMap { $0 }.joined(separator: " ").lowercased()
        if t.contains("science-slam.com") || t.contains("science-and-stories") { return .scienceStories }
        if t.contains("scienceslam.de") { return .scienceSlam }
        return nil
    }

    /// Organiser name to show: the known label, else the free name.
    static func name(of g: Gig) -> String? {
        if let o = of(g) { return o.label }
        let t = (g.organizer ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? nil : t
    }
}

struct GigsOrganizerLogo: View {
    let organizer: GigsOrganizer
    var size: CGFloat = 30
    var body: some View {
        ZStack {
            Circle().fill(organizer == .scienceSlam ? Color.white : organizer.color)
            Text(organizer.monogram)
                .font(.system(size: size * 0.34, weight: .heavy, design: .rounded))
                .foregroundStyle(organizer == .scienceSlam ? organizer.color : organizer.onColor)
                .minimumScaleFactor(0.6)
        }
        .frame(width: size, height: size)
        .overlay(Circle().strokeBorder(.separator, lineWidth: 0.5))
        .accessibilityLabel(organizer.label)
    }
}

// MARK: - Status pill

struct GigsStatusPill: View {
    let status: String
    var body: some View {
        switch status {
        case "requested":
            Text("requested")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(.orange)
                .padding(.horizontal, 7).padding(.vertical, 2)
                .overlay(Capsule().strokeBorder(Color.orange, lineWidth: 1))
        case "cancelled":
            Text("cancelled")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(.red)
                .strikethrough()
                .padding(.horizontal, 7).padding(.vertical, 2)
                .background(Color.red.opacity(0.14), in: Capsule())
        default:
            Text("confirmed")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(Brand.tealText)
                .padding(.horizontal, 7).padding(.vertical, 2)
                .background(Brand.teal.opacity(0.16), in: Capsule())
        }
    }
}

struct GigsTypePill: View {
    let text: String
    var body: some View {
        Text(text)
            .font(.caption2.weight(.medium))
            .foregroundStyle(.secondary)
            .padding(.horizontal, 7).padding(.vertical, 2)
            .background(.quaternary, in: Capsule())
    }
}

// MARK: - Links in free text

private struct GigsTextLink {
    var range: NSRange
    var url: String
}

private enum GigsRegex {
    static let email = try! NSRegularExpression(pattern: "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    static let web = try! NSRegularExpression(pattern: "https?://[^\\s,;]+")
    static let phone = try! NSRegularExpression(pattern: "(?<![\\w@.])\\+?\\d[\\d ()/.\\-]{5,}\\d")
}

/// Text with e-mail addresses (mailto:), web links and phone numbers (tel:, at least 7 digits) made clickable.
func gigsLinkified(_ text: String) -> AttributedString {
    let ns = text as NSString
    let full = NSRange(location: 0, length: ns.length)
    var links: [GigsTextLink] = []

    func free(_ r: NSRange) -> Bool {
        for l in links where NSIntersectionRange(l.range, r).length > 0 { return false }
        return true
    }

    for m in GigsRegex.email.matches(in: text, range: full) {
        links.append(GigsTextLink(range: m.range, url: "mailto:" + ns.substring(with: m.range)))
    }
    for m in GigsRegex.web.matches(in: text, range: full) {
        var r = m.range
        while r.length > 1, let last = ns.substring(with: r).last, last == "." || last == ")" { r.length -= 1 }
        if free(r) { links.append(GigsTextLink(range: r, url: ns.substring(with: r))) }
    }
    for m in GigsRegex.phone.matches(in: text, range: full) {
        let raw = ns.substring(with: m.range)
        let digits = raw.filter { $0.isNumber || $0 == "+" }
        if digits.filter({ $0.isNumber }).count >= 7 && free(m.range) {
            links.append(GigsTextLink(range: m.range, url: "tel:" + digits))
        }
    }
    links.sort { $0.range.location < $1.range.location }

    var result = AttributedString()
    var at = 0
    for l in links {
        if l.range.location < at { continue }
        result += AttributedString(ns.substring(with: NSRange(location: at, length: l.range.location - at)))
        var part = AttributedString(ns.substring(with: l.range))
        part.link = URL(string: l.url)
        result += part
        at = l.range.location + l.range.length
    }
    if at < ns.length { result += AttributedString(ns.substring(from: at)) }
    return result
}

// MARK: - Maps

/// What to search a map for: the street address (with the city added when missing), else venue name + city.
func gigsMapQuery(address: String?, name: String?, city: String?) -> String? {
    let a = (address ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    let c = (city ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    let n = (name ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    if !a.isEmpty {
        if c.isEmpty || a.localizedCaseInsensitiveContains(c) { return a }
        return a + ", " + c
    }
    if n.isEmpty { return nil }
    return c.isEmpty ? n : n + ", " + c
}

enum GigsGeoResult {
    case found(CLLocationCoordinate2D)
    case notFound
}

/// Address to coordinates with CLGeocoder, once per address (kept in memory for the session).
@MainActor
final class GigsGeocoder {
    static let shared = GigsGeocoder()
    private var cache: [String: GigsGeoResult] = [:]

    func find(_ query: String) async -> GigsGeoResult {
        let key = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if let hit = cache[key] { return hit }
        do {
            let marks = try await CLGeocoder().geocodeAddressString(query)
            if let c = marks.first?.location?.coordinate {
                cache[key] = .found(c)
                return .found(c)
            }
            cache[key] = .notFound
            return .notFound
        } catch {
            if let e = error as? CLError, e.code == .geocodeFoundNoResult { cache[key] = .notFound }
            return .notFound
        }
    }
}

/// A real map with a marker for [query], plus an "Open in Maps" button.
struct GigsMapCard: View {
    let query: String
    let title: String
    @Environment(\.openURL) private var openURL
    @State private var result: GigsGeoResult?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            mapArea
                .frame(height: 190)
                .clipShape(.rect(cornerRadius: 14))
                .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(.separator.opacity(0.6), lineWidth: 0.5))
            Button { openInMaps() } label: {
                Label("Open in Maps", systemImage: "map")
            }
            .buttonStyle(.bordered)
            .controlSize(.small)
        }
        .task(id: query) {
            result = nil
            result = await GigsGeocoder.shared.find(query)
        }
    }

    @ViewBuilder private var mapArea: some View {
        if let r = result {
            switch r {
            case .found(let c):
                Map(initialPosition: .region(MKCoordinateRegion(center: c, span: MKCoordinateSpan(latitudeDelta: 0.008, longitudeDelta: 0.008))),
                    interactionModes: []) {
                    Marker(title, coordinate: c)
                }
                .id(query)
            case .notFound:
                placeholder(text: "No map for this address", symbol: "mappin.slash")
            }
        } else {
            ZStack {
                Rectangle().fill(.quaternary)
                ProgressView()
            }
        }
    }

    private func placeholder(text: String, symbol: String) -> some View {
        ZStack {
            Rectangle().fill(.quaternary)
            VStack(spacing: 6) {
                Image(systemName: symbol).font(.title2)
                Text(text).font(.caption)
            }
            .foregroundStyle(.secondary)
        }
    }

    private func openInMaps() {
        let enc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query
        if let u = URL(string: "maps://?q=" + enc) { openURL(u) }
    }
}
