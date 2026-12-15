import SwiftUI
import Observation

// MARK: - Filters

enum GigsFilter: String, CaseIterable, Hashable {
    case all, upcoming, past, cancelled
    var title: String {
        switch self {
        case .all: return "All"
        case .upcoming: return "Upcoming"
        case .past: return "Past"
        case .cancelled: return "Cancelled"
        }
    }
}

enum GigsVisibility: String, CaseIterable, Hashable {
    case all, publicOnly, privateOnly
    var title: String {
        switch self {
        case .all: return "Public and private"
        case .publicOnly: return "Public only"
        case .privateOnly: return "Private only"
        }
    }
}

struct GigsMonth: Identifiable {
    var id: String
    var title: String
    var gigs: [Gig]
}

enum GigsDates {
    private static let monthFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US")
        f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = "MMMM yyyy"
        return f
    }()
    private static let longFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US")
        f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = "EEEE, d MMMM yyyy"
        return f
    }()
    private static let shortFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US")
        f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = "d MMM yyyy"
        return f
    }()
    private static let dayMonthFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US")
        f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = "d MMM"
        return f
    }()
    private static let weekdayFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US")
        f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = "EEE"
        return f
    }()
    private static let dayNumberFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US")
        f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = "d"
        return f
    }()

    static func today() -> String { ISODate.dayString(Date()) }
    static func month(_ d: Date) -> String { monthFormatter.string(from: d) }
    static func long(_ d: Date) -> String { longFormatter.string(from: d) }
    static func short(_ d: Date) -> String { shortFormatter.string(from: d) }
    static func dayMonth(_ d: Date) -> String { dayMonthFormatter.string(from: d) }
    static func weekday(_ d: Date) -> String { weekdayFormatter.string(from: d).uppercased() }
    static func dayNumber(_ d: Date) -> String { dayNumberFormatter.string(from: d) }

    /// "HH:MM" <-> Date (on an arbitrary day) in Europe/Berlin, for the time pickers.
    static func time(from s: String) -> Date? {
        let parts = s.split(separator: ":")
        guard parts.count == 2, let h = Int(parts[0]), let m = Int(parts[1]) else { return nil }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "Europe/Berlin") ?? .current
        return cal.date(bySettingHour: h, minute: m, second: 0, of: Date())
    }
    private static let timeFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = "HH:mm"
        return f
    }()
    static func timeString(_ d: Date) -> String { timeFormatter.string(from: d) }
}

extension Gig {
    var gigsLastDate: String {
        let a = String(date.prefix(10))
        guard let e = endDate, e.count >= 10 else { return a }
        return max(a, String(e.prefix(10)))
    }
    var gigsIsCancelled: Bool { status == "cancelled" }
    func gigsIsUpcoming(_ today: String) -> Bool { !gigsIsCancelled && gigsLastDate >= today }
    func gigsIsPast(_ today: String) -> Bool { !gigsIsCancelled && gigsLastDate < today }
    func gigsMatches(_ q: String) -> Bool {
        let s = q.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty { return true }
        let fields: [String?] = [title, venue, city, type, notes, contact, organizer, hotel]
        return fields.contains { ($0 ?? "").localizedCaseInsensitiveContains(s) }
    }
}

// MARK: - Draft

/// Editable gig fields. Dates are "YYYY-MM-DD", times "HH:MM"; blank optional values are sent as null.
struct GigsDraft: Equatable {
    var title = ""
    var date = GigsDates.today()
    var startTime = ""
    var endDate = ""
    var endTime = ""
    var venue = ""
    var city = ""
    var address = ""
    var hotel = ""
    var hotelAddress = ""
    var organizer = ""
    var type = ""
    var status = "confirmed"
    var isPublic = false
    var link = ""
    var contact = ""
    var notes = ""

    init() {}

    init(gig g: Gig) {
        title = g.title
        date = String(g.date.prefix(10))
        startTime = g.startTime ?? ""
        endDate = g.endDate.map { String($0.prefix(10)) } ?? ""
        endTime = g.endTime ?? ""
        venue = g.venue ?? ""
        city = g.city ?? ""
        address = g.address ?? ""
        hotel = g.hotel ?? ""
        hotelAddress = g.hotelAddress ?? ""
        organizer = g.organizer ?? ""
        type = g.type ?? ""
        status = g.status ?? "confirmed"
        isPublic = g.isPublic
        link = g.link ?? ""
        contact = g.contact ?? ""
        notes = g.notes ?? ""
    }

    private static func clean(_ s: String?) -> String? {
        let t = (s ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? nil : t
    }

    var isValid: Bool {
        if Self.clean(title) == nil { return false }
        guard ISODate.day(date) != nil else { return false }
        if let e = Self.clean(endDate), e < date { return false }
        return true
    }

    /// Request body: for a new gig every filled field; for an edit only the fields that changed (NSNull clears one).
    func fields(against original: Gig?) -> [String: Any] {
        var out: [String: Any] = [:]
        func put(_ key: String, _ new: String, _ old: String?) {
            let n = Self.clean(new)
            let o = Self.clean(old)
            if original == nil {
                if let n { out[key] = n }
            } else if n != o {
                if let n { out[key] = n } else { out[key] = NSNull() }
            }
        }
        put("title", title, original?.title)
        put("date", date, original.map { String($0.date.prefix(10)) })
        put("start_time", startTime, original?.startTime)
        put("end_date", endDate, original?.endDate.map { String($0.prefix(10)) })
        put("end_time", endTime, original?.endTime)
        put("venue", venue, original?.venue)
        put("city", city, original?.city)
        put("address", address, original?.address)
        put("hotel", hotel, original?.hotel)
        put("hotel_address", hotelAddress, original?.hotelAddress)
        put("organizer", organizer, original?.organizer)
        put("type", type, original?.type)
        put("link", link, original?.link)
        put("contact", contact, original?.contact)
        put("notes", notes, original?.notes)
        if original == nil || status != (original?.status ?? "confirmed") { out["status"] = status }
        if original == nil || isPublic != original?.isPublic { out["public"] = isPublic }
        return out
    }

    /// The gig as it will look once saved (for the optimistic update).
    func applied(to g: Gig) -> Gig {
        var c = g
        c.title = Self.clean(title) ?? g.title
        c.date = date
        c.startTime = Self.clean(startTime)
        c.endDate = Self.clean(endDate)
        c.endTime = Self.clean(endTime)
        c.venue = Self.clean(venue)
        c.city = Self.clean(city)
        c.address = Self.clean(address)
        c.hotel = Self.clean(hotel)
        c.hotelAddress = Self.clean(hotelAddress)
        c.organizer = Self.clean(organizer)
        c.type = Self.clean(type)
        c.status = status
        c.`public` = isPublic
        c.link = Self.clean(link)
        c.contact = Self.clean(contact)
        c.notes = Self.clean(notes)
        return c
    }
}

// MARK: - Store

@MainActor @Observable
final class GigsStore {
    var items: [Gig] = []
    var filter: GigsFilter = .upcoming
    var visibility: GigsVisibility = .all
    var query = ""
    var state: LoadState = .idle
    var message: String?
    var saving = false
    var today = GigsDates.today()

    func load(api: APIClient?) async {
        guard let api else { return }
        today = GigsDates.today()
        if items.isEmpty { state = .loading }
        do {
            let r = try await api.gigs()
            items = r.items.filter { $0.deletedAt == nil }
            state = .loaded
            message = nil
        } catch {
            if Task.isCancelled { return }
            message = (error as? APIError)?.errorDescription ?? error.localizedDescription
            state = .failed(message ?? "")
        }
    }

    func gig(id: Int?) -> Gig? {
        guard let id else { return nil }
        return items.first { $0.id == id }
    }

    private func passesVisibility(_ g: Gig) -> Bool {
        switch visibility {
        case .all: return true
        case .publicOnly: return g.isPublic
        case .privateOnly: return !g.isPublic
        }
    }

    private func sorted(_ list: [Gig], for f: GigsFilter) -> [Gig] {
        switch f {
        case .all:
            return list.sorted { a, b in
                if a.date != b.date { return a.date > b.date }
                let sa = a.startTime ?? "", sb = b.startTime ?? ""
                if sa != sb { return sa > sb }
                return a.id < b.id
            }
        case .upcoming:
            return list.filter { $0.gigsIsUpcoming(today) }.sorted { a, b in
                if a.date != b.date { return a.date < b.date }
                let sa = a.startTime ?? "", sb = b.startTime ?? ""
                if sa != sb { return sa < sb }
                return a.id < b.id
            }
        case .past:
            return list.filter { $0.gigsIsPast(today) }.sorted { a, b in
                if a.date != b.date { return a.date > b.date }
                let sa = a.startTime ?? "", sb = b.startTime ?? ""
                if sa != sb { return sa > sb }
                return a.id < b.id
            }
        case .cancelled:
            return list.filter { $0.gigsIsCancelled }.sorted { a, b in
                if a.date != b.date { return a.date > b.date }
                return a.id < b.id
            }
        }
    }

    func count(_ f: GigsFilter) -> Int {
        sorted(items.filter { passesVisibility($0) }, for: f).count
    }

    var visible: [Gig] {
        sorted(items.filter { $0.gigsMatches(query) && passesVisibility($0) }, for: filter)
    }

    var grouped: [GigsMonth] {
        var out: [GigsMonth] = []
        for g in visible {
            guard let d = g.day else { continue }
            let key = String(g.date.prefix(7))
            if let last = out.last, last.id == key {
                out[out.count - 1].gigs.append(g)
            } else {
                out.append(GigsMonth(id: key, title: GigsDates.month(d), gigs: [g]))
            }
        }
        return out
    }

    // MARK: Save / delete

    /// Creates (original nil) or edits a gig. Edits show at once and roll back on failure. Returns the saved gig.
    func save(api: APIClient?, original: Gig?, draft: GigsDraft) async -> Gig? {
        guard let api else { return nil }
        let fields = draft.fields(against: original)
        saving = true
        defer { saving = false }
        if let original {
            if fields.isEmpty { return original }
            let before = items
            items = items.map { $0.id == original.id ? draft.applied(to: $0) : $0 }
            do {
                let saved = try await api.updateGig(id: original.id, fields)
                items = items.map { $0.id == saved.id ? saved : $0 }
                message = nil
                return saved
            } catch {
                items = before
                message = (error as? APIError)?.errorDescription ?? error.localizedDescription
                return nil
            }
        } else {
            do {
                let saved = try await api.createGig(fields)
                items = items.filter { $0.id != saved.id } + [saved]
                message = nil
                return saved
            } catch {
                message = (error as? APIError)?.errorDescription ?? error.localizedDescription
                return nil
            }
        }
    }

    func delete(api: APIClient?, id: Int) async -> Bool {
        guard let api else { return false }
        let before = items
        items = items.filter { $0.id != id }
        do {
            _ = try await api.deleteGig(id: id)
            return true
        } catch {
            items = before
            message = "Not deleted: " + ((error as? APIError)?.errorDescription ?? error.localizedDescription)
            return false
        }
    }
}
