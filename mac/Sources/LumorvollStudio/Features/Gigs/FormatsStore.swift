import SwiftUI
import Observation

enum FormatsFilter: String, CaseIterable, Hashable {
    case all, open, interesting, pinned
    var title: String {
        switch self {
        case .open: return "Open"
        case .interesting: return "Interesting & applying"
        case .all: return "All"
        case .pinned: return "Pinned"
        }
    }
}

enum FormatsText {
    static func statusLabel(_ s: String) -> String { s.prefix(1).uppercased() + String(s.dropFirst()) }

    static func eligibility(_ z: String?) -> String? {
        switch z {
        case "ja": return "Eligible"
        case "nein": return "Not eligible"
        case nil, "": return nil
        default: return "Eligibility unclear"
        }
    }

    static func prestige(_ p: String?) -> String {
        switch p {
        case "hoch": return "★★★"
        case "mittel": return "★★"
        case "niedrig": return "★"
        default: return ""
        }
    }

    /// Host of a URL without "www.", lower case; nil when there is none.
    static func siteHost(_ url: String?) -> String? {
        let u = (url ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if u.isEmpty { return nil }
        let full = u.contains("://") ? u : "https://" + u
        guard var h = URL(string: full)?.host?.lowercased() else { return nil }
        if h.hasPrefix("www.") { h.removeFirst(4) }
        return h.isEmpty ? nil : h
    }

    static func faviconURL(_ url: String?) -> URL? {
        guard let h = siteHost(url) else { return nil }
        return URL(string: "https://www.google.com/s2/favicons?domain=\(h)&sz=64")
    }

    /// Whole days from `today` to `day` (both "YYYY-MM-DD", Berlin).
    static func daysUntil(_ day: String, today: String) -> Int? {
        guard let a = ISODate.day(today), let b = ISODate.day(day) else { return nil }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "Europe/Berlin") ?? .current
        return cal.dateComponents([.day], from: a, to: b).day
    }

    /// "today", "tomorrow", "in 28 days", "in 3 months", "5 days ago" ...
    static func countdown(_ n: Int) -> String {
        switch n {
        case 0: return "today"
        case 1: return "tomorrow"
        case -1: return "yesterday"
        case 2...90: return "in \(n) days"
        case 91...: return "in \(n / 30) months"
        case -90 ... -2: return "\(-n) days ago"
        default: return "\(-n / 30) months ago"
        }
    }
}

extension StudioFormat {
    var formatsDeadlineKey: String? {
        guard let d = deadline, d.count >= 10 else { return nil }
        return String(d.prefix(10))
    }
    var formatsHidden: Bool { researchState == "removed" || researchState == "excluded" }
    var formatsIsPinned: Bool { status == "interesting" }
    var formatsEstimated: Bool { deadlineEstimated ?? false }
    var formatsMissing: Bool { missing ?? false }

    func formatsIsOpen(_ today: String) -> Bool {
        if formatsHidden || zulaessig == "nein" || status == "dismissed" { return false }
        if let d = formatsDeadlineKey { return d >= today }
        return true
    }
    var formatsIsInteresting: Bool { !formatsHidden && ["interesting", "applying", "applied"].contains(status) }

    /// Deadline within the next 14 days.
    func formatsDeadlineSoon(_ today: String) -> Bool {
        guard let d = formatsDeadlineKey, let n = FormatsText.daysUntil(d, today: today) else { return false }
        return d >= today && n <= 14
    }

    func formatsMatches(_ q: String) -> Bool {
        let s = q.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty { return true }
        let fields: [String?] = [name, kategorie, was, bewerbung]
        return fields.contains { ($0 ?? "").localizedCaseInsensitiveContains(s) }
    }

    func formatsIsNew(_ today: String) -> Bool {
        guard let a = addedOn, a.count >= 10, let n = FormatsText.daysUntil(String(a.prefix(10)), today: today) else { return false }
        return n <= 0 && n >= -31
    }
}

@MainActor @Observable
final class FormatsStore {
    var items: [StudioFormat] = []
    var filter: FormatsFilter = .open
    var query = ""
    var state: LoadState = .idle
    var message: String?
    var today = GigsDates.today()

    func load(api: APIClient?) async {
        guard let api else { return }
        today = GigsDates.today()
        if items.isEmpty { state = .loading }
        do {
            items = try await api.formats().items
            state = .loaded
            message = nil
        } catch {
            if Task.isCancelled { return }
            message = (error as? APIError)?.errorDescription ?? error.localizedDescription
            state = .failed(message ?? "")
        }
    }

    func format(id: Int) -> StudioFormat? { items.first { $0.id == id } }

    private func matchesFilter(_ f: StudioFormat, _ filter: FormatsFilter) -> Bool {
        switch filter {
        case .open: return f.formatsIsOpen(today)
        case .interesting: return f.formatsIsInteresting
        case .all: return !f.formatsHidden
        case .pinned: return !f.formatsHidden && f.formatsIsPinned
        }
    }

    /// Soonest upcoming deadline first, then no deadline, then past deadlines (most recent first).
    private func byDeadline(_ list: [StudioFormat]) -> [StudioFormat] {
        struct Key { var f: StudioFormat; var rank: Int; var days: Int; var name: String }
        let keyed: [Key] = list.map { f in
            if let d = f.formatsDeadlineKey, let n = FormatsText.daysUntil(d, today: today) {
                return Key(f: f, rank: d >= today ? 0 : 2, days: d >= today ? n : -n, name: f.name.lowercased())
            }
            return Key(f: f, rank: 1, days: 0, name: f.name.lowercased())
        }
        let sortedKeys = keyed.sorted { a, b in
            if a.rank != b.rank { return a.rank < b.rank }
            if a.days != b.days { return a.days < b.days }
            return a.name < b.name
        }
        return sortedKeys.map { $0.f }
    }

    func count(_ f: FormatsFilter) -> Int { items.filter { matchesFilter($0, f) }.count }

    var visible: [StudioFormat] {
        byDeadline(items.filter { $0.formatsMatches(query) && matchesFilter($0, filter) })
    }
    var pinned: [StudioFormat] { visible.filter { $0.formatsIsPinned } }
    var unpinned: [StudioFormat] { visible.filter { !$0.formatsIsPinned } }

    // MARK: Changes (optimistic, rolled back on error)

    private func replace(_ f: StudioFormat) {
        items = items.map { $0.id == f.id ? f : $0 }
    }

    /// Sets my status of several formats at once; each one's notes are kept.
    func setStatus(api: APIClient?, ids: [Int], status: String) async {
        guard let api else { return }
        let before = items
        let idSet = Set(ids)
        items = items.map { f in
            var c = f
            if idSet.contains(f.id) { c.myStatus = status }
            return c
        }
        var failed = 0
        for id in ids {
            do {
                let saved = try await api.updateFormat(id: id, status: status)
                replace(saved)
            } catch {
                failed += 1
                if let old = before.first(where: { $0.id == id }) { replace(old) }
                message = (error as? APIError)?.errorDescription ?? error.localizedDescription
            }
        }
        if failed > 1 { message = "\(failed) of \(ids.count) not saved" }
    }

    func togglePin(api: APIClient?, _ f: StudioFormat) async {
        await setStatus(api: api, ids: [f.id], status: f.formatsIsPinned ? "new" : "interesting")
    }

    /// Saves my notes; empty notes clear the field (null).
    func setNotes(api: APIClient?, id: Int, notes: String) async {
        guard let api else { return }
        let trimmed = notes.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let before = format(id: id) else { return }
        if trimmed == (before.myNotes ?? "").trimmingCharacters(in: .whitespacesAndNewlines) { return }
        var opt = before
        opt.myNotes = trimmed.isEmpty ? nil : trimmed
        replace(opt)
        do {
            let body: [String: Any] = ["my_notes": trimmed.isEmpty ? NSNull() as Any : trimmed as Any]
            let saved: StudioFormat = try await api.call("PATCH", "/formats/\(id)", body: body)
            replace(saved)
        } catch {
            replace(before)
            message = (error as? APIError)?.errorDescription ?? error.localizedDescription
        }
    }
}
