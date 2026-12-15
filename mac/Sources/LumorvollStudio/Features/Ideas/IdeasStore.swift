import SwiftUI
import Observation

/// The four lists of the Video ideas dashboard.
enum IdeasSection: String, CaseIterable, Hashable, Identifiable {
    case all, pinned, new, backlog, archive
    var id: String { rawValue }
    var title: String {
        switch self {
        case .all: return "All"
        case .pinned: return "Pinned"
        case .new: return "New"
        case .backlog: return "Backlog"
        case .archive: return "Archive"
        }
    }
}

/// The board's columns, in pipeline order. Each maps to one server board value and one board action
/// (the server sets the target state whatever the current one is).
enum IdeaStage: String, CaseIterable, Hashable, Identifiable {
    case inbox, pinned, backlog, archive
    var id: String { rawValue }

    var title: String {
        switch self {
        case .inbox: return "Inbox"
        case .backlog: return "Backlog"
        case .pinned: return "Pinned"
        case .archive: return "Archive"
        }
    }

    /// One line under the column title: what being here means.
    var explanation: String {
        switch self {
        case .inbox: return "New from the research run or added by you, not sorted yet."
        case .backlog: return "Worth keeping, but not now."
        case .pinned: return "Your shortlist: the ideas you'll make next."
        case .archive: return "Set aside. Drag back out any time."
        }
    }

    var symbol: String {
        switch self {
        case .inbox: return "tray"
        case .backlog: return "tray.full"
        case .pinned: return "pin"
        case .archive: return "archivebox"
        }
    }

    var tint: Color {
        switch self {
        case .inbox: return Color(red: 0.18, green: 0.44, blue: 0.93)
        case .backlog: return .orange
        case .pinned: return Brand.teal
        case .archive: return .gray
        }
    }

    /// POST /v1/ideas/board action that puts an idea here.
    var action: String {
        switch self {
        case .inbox: return "unpin"
        case .backlog: return "backlog"
        case .pinned: return "pin"
        case .archive: return "discard"
        }
    }

    static func of(_ i: Idea) -> IdeaStage {
        switch i.boardState {
        case "pinned": return .pinned
        case "backlogged": return .backlog
        case "discarded": return .archive
        default: return .inbox
        }
    }

    /// The column one step to the left (-1) or right (+1), if any.
    func neighbour(_ step: Int) -> IdeaStage? {
        let all = Self.allCases
        guard let i = all.firstIndex(of: self), all.indices.contains(i + step) else { return nil }
        return all[i + step]
    }
}

/// Order of the cards inside each column.
enum IdeasBoardSort: String, CaseIterable, Identifiable {
    case newest, oldest, score, open, title
    var id: String { rawValue }
    var label: String {
        switch self {
        case .newest: return "Newest first"
        case .oldest: return "Oldest first"
        case .score: return "Highest score"
        case .open: return "Least crowded first"
        case .title: return "Title A–Z"
        }
    }
}

/// Editable fields of an idea.
struct IdeasDraft {
    var title = ""
    var body = ""
    var status = "inbox"
    var tags = ""
    var niche = ""
    var source = ""
    var sourceUrl = ""
    /// Emoji for the card (server update 27 accepts `icon` on create and edit).
    var icon = ""

    init() {}
    init(_ i: Idea) {
        title = i.title
        body = i.body ?? ""
        status = i.status ?? "inbox"
        tags = (i.tags ?? []).joined(separator: ", ")
        niche = i.niche ?? ""
        source = i.source ?? ""
        sourceUrl = i.sourceUrl ?? ""
        icon = i.icon ?? ""
    }

    var parsedTags: [String] {
        var out: [String] = []
        for part in tags.split(separator: ",") {
            let t = part.trimmingCharacters(in: .whitespaces)
            if !t.isEmpty && !out.contains(t) { out.append(t) }
        }
        return out
    }

    /// Request body. On create empty optional fields are left out, on update they clear the field.
    func fields(create: Bool) -> [String: Any] {
        var f: [String: Any] = ["title": title.trimmingCharacters(in: .whitespacesAndNewlines), "status": status, "tags": parsedTags]
        let optional: [(String, String)] = [("body", body), ("niche", niche), ("source", source), ("source_url", sourceUrl)]
        for (k, v) in optional {
            let t = v.trimmingCharacters(in: .whitespacesAndNewlines)
            if create { if !t.isEmpty { f[k] = t } } else { f[k] = t }
        }
        let ic = icon.trimmingCharacters(in: .whitespaces)
        if create { if !ic.isEmpty { f["icon"] = ic } } else { f["icon"] = ic }
        return f
    }
}

private struct IdeasSnapshot: Codable {
    var serverTime: String?
    var items: [Idea]
}

@MainActor
@Observable
final class IdeasStore {
    var items: [Idea] = []
    var section: IdeasSection = .pinned
    var query = ""
    var selection: Set<Int> = []
    var state: LoadState = .idle
    var message: String?
    var saving = false
    var hasKey = true
    var prevSeen: String?

    @ObservationIgnored private var api: APIClient?
    @ObservationIgnored private var since: String?
    @ObservationIgnored private static var sessionPrevSeen: String?

    init() {
        if let data = try? Data(contentsOf: Self.cacheURL),
           let snap = try? JSONDecoder().decode(IdeasSnapshot.self, from: data) {
            items = snap.items
            since = snap.serverTime
        }
        prevSeen = Self.sessionPrevSeen
    }

    // MARK: Cache

    private static var cacheURL: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory())
        return base.appendingPathComponent("LumorvollStudio", isDirectory: true).appendingPathComponent("ideas-cache.json")
    }

    private func saveCache() {
        let url = Self.cacheURL
        try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let data = try? JSONEncoder().encode(IdeasSnapshot(serverTime: since, items: items)) {
            try? data.write(to: url, options: .atomic)
        }
    }

    // MARK: Visit mark

    /// First visit of this app session: what was added since the previous visit counts as new (first ever: last 24 h).
    func onVisit() {
        if let s = Self.sessionPrevSeen { prevSeen = s; return }
        let d = UserDefaults.standard
        let prev = d.string(forKey: "ideasSeenAt") ?? ISODate.string(Date().addingTimeInterval(-86_400))
        Self.sessionPrevSeen = prev
        prevSeen = prev
        d.set(ISODate.string(Date()), forKey: "ideasSeenAt")
    }

    // MARK: Sections

    func section(of i: Idea) -> IdeasSection {
        let b = i.boardState
        if b == "pinned" { return .pinned }
        if b == "discarded" { return .archive }
        if b == "none", i.suggested == true, let p = prevSeen, (i.addedAt ?? i.createdAt ?? "") > p { return .new }
        return .backlog
    }

    /// "All" is every idea except the archive.
    private func isIn(_ i: Idea, _ s: IdeasSection) -> Bool {
        s == .all ? section(of: i) != .archive : section(of: i) == s
    }

    func count(_ s: IdeasSection) -> Int { items.filter { isIn($0, s) }.count }

    var visible: [Idea] {
        let q = query.trimmingCharacters(in: .whitespaces)
        let list = items.filter { i in
            guard isIn(i, section) else { return false }
            if q.isEmpty { return true }
            if i.title.localizedCaseInsensitiveContains(q) { return true }
            if let t = i.titleEn, t.localizedCaseInsensitiveContains(q) { return true }
            if let n = i.niche, n.localizedCaseInsensitiveContains(q) { return true }
            if let b = i.body, b.localizedCaseInsensitiveContains(q) { return true }
            return (i.tags ?? []).contains { $0.localizedCaseInsensitiveContains(q) }
        }
        if section == .pinned { return list.sorted { ($0.pinOrder ?? Int.max) < ($1.pinOrder ?? Int.max) } }
        return list.sorted { ($0.addedAt ?? $0.createdAt ?? "") > ($1.addedAt ?? $1.createdAt ?? "") }
    }

    // MARK: Board columns

    /// Added since the previous visit (the blue badge counts the same ideas).
    func isNew(_ i: Idea) -> Bool {
        guard i.boardState == "none", i.suggested == true, let p = prevSeen else { return false }
        return (i.addedAt ?? i.createdAt ?? "") > p
    }

    private func matches(_ i: Idea, _ q: String) -> Bool {
        if q.isEmpty { return true }
        if i.title.localizedCaseInsensitiveContains(q) { return true }
        if let t = i.titleEn, t.localizedCaseInsensitiveContains(q) { return true }
        if let n = i.niche, n.localizedCaseInsensitiveContains(q) { return true }
        if let b = i.body, b.localizedCaseInsensitiveContains(q) { return true }
        return (i.tags ?? []).contains { $0.localizedCaseInsensitiveContains(q) }
    }

    /// The cards of one column, searched and sorted. Pinned keeps its pin order unless sorted by score or title.
    func cards(_ stage: IdeaStage, sort: IdeasBoardSort) -> [Idea] {
        let q = query.trimmingCharacters(in: .whitespaces)
        let list = items.filter { IdeaStage.of($0) == stage && matches($0, q) }
        let date: (Idea) -> String = { $0.addedAt ?? $0.createdAt ?? "" }
        switch sort {
        case .score:
            return list.sorted { ($0.score ?? -1, date($0)) > ($1.score ?? -1, date($1)) }
        case .open:
            // Ideas without research go last.
            return list.sorted { ($0.sat ?? 999, date($1)) < ($1.sat ?? 999, date($0)) }
        case .title:
            return list.sorted { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
        case .newest, .oldest:
            if stage == .pinned { return list.sorted { ($0.pinOrder ?? Int.max) < ($1.pinOrder ?? Int.max) } }
            return sort == .newest ? list.sorted { date($0) > date($1) } : list.sorted { date($0) < date($1) }
        }
    }

    /// Quick capture: creates the idea (the server pins ideas made in the app), then moves it to the chosen column.
    func quickAdd(title: String, notes: String, icon: String, stage: IdeaStage) async -> Bool {
        var d = IdeasDraft()
        d.title = title
        d.body = notes.trimmingCharacters(in: .whitespacesAndNewlines)
        d.icon = icon
        guard await save(id: nil, draft: d) else { return false }
        if stage != .pinned, let id = selection.first { move(ids: [id], to: stage) }
        return true
    }

    func boardCount(_ stage: IdeaStage) -> Int { items.filter { IdeaStage.of($0) == stage }.count }

    /// Moves ideas to a column (optimistic; rolled back with a message if the server refuses). Keeps the selection.
    func move(ids: [Int], to stage: IdeaStage) {
        let ids = ids.filter { id in items.first { $0.id == id }.map { IdeaStage.of($0) != stage } ?? false }
        guard !ids.isEmpty else { return }
        board(ids: ids, action: stage.action, keepSelection: true)
    }

    var selectedIdeas: [Idea] { items.filter { selection.contains($0.id) } }
    var singleSelected: Idea? { selection.count == 1 ? selectedIdeas.first : nil }

    // MARK: Loading

    func load(api: APIClient?) async {
        self.api = api
        guard api != nil else { hasKey = false; return }
        hasKey = true
        if items.isEmpty { state = .loading }
        await sync()
    }

    /// Incremental when a server time from an earlier sync exists, else the full list.
    func sync() async {
        guard let api else { return }
        do {
            let r = try await api.ideas(since: since)
            if since == nil {
                items = r.items.filter { $0.deletedAt == nil }.sorted { ($0.updatedAt ?? "") > ($1.updatedAt ?? "") }
            } else {
                let deleted = Set(r.items.filter { $0.deletedAt != nil }.map(\.id))
                let changed = r.items.filter { $0.deletedAt == nil }
                let changedIds = Set(changed.map(\.id))
                var merged = items.filter { !deleted.contains($0.id) && !changedIds.contains($0.id) }
                merged += changed
                items = merged.sorted { ($0.updatedAt ?? "") > ($1.updatedAt ?? "") }
            }
            since = r.serverTime ?? since
            state = .loaded
            saveCache()
        } catch {
            state = .loaded
            message = error.localizedDescription
        }
    }

    /// Full reload (ignores the cached server time).
    func reload() async {
        since = nil
        await sync()
    }

    // MARK: Board

    /// pin | unpin | backlog | discard | restore, applied at once and rolled back if the server refuses.
    func board(ids: [Int], action: String, keepSelection: Bool = false) {
        guard let api, !ids.isEmpty else { return }
        let before = items
        let to: String
        switch action {
        case "pin": to = "pinned"
        case "unpin": to = "none"
        case "discard": to = "discarded"
        default: to = "backlogged"
        }
        var next = items.compactMap { $0.pinOrder }.max() ?? 0
        var updated = items
        for idx in updated.indices where ids.contains(updated[idx].id) {
            let wasPinned = updated[idx].board == "pinned"
            updated[idx].board = to
            if to == "pinned" {
                if !wasPinned || updated[idx].pinOrder == nil { next += 1; updated[idx].pinOrder = next }
            } else {
                updated[idx].pinOrder = nil
            }
        }
        withAnimation(.spring(duration: 0.35, bounce: 0.2)) { items = updated }
        if !keepSelection { selection.subtract(ids) }
        Task {
            do {
                _ = try await api.ideaBoard(ids: ids, action: action)
                await sync()
            } catch {
                withAnimation(.smooth) { items = before }
                message = error.localizedDescription
            }
        }
    }

    // MARK: Save / delete

    /// Creates (id nil, the server pins it) or updates an idea. Returns false on failure so the editor keeps its content.
    func save(id: Int?, draft: IdeasDraft) async -> Bool {
        guard let api else { message = "Connect your server in Settings first."; return false }
        let before = items
        saving = true
        defer { saving = false }
        let now = ISODate.string(Date())
        if let id, let idx = items.firstIndex(where: { $0.id == id }) {
            items[idx].title = draft.title.trimmingCharacters(in: .whitespacesAndNewlines)
            items[idx].body = draft.body.isEmpty ? nil : draft.body
            items[idx].status = draft.status
            items[idx].tags = draft.parsedTags
            items[idx].niche = draft.niche.isEmpty ? nil : draft.niche
            items[idx].source = draft.source.isEmpty ? nil : draft.source
            items[idx].sourceUrl = draft.sourceUrl.isEmpty ? nil : draft.sourceUrl
            items[idx].icon = draft.icon.isEmpty ? nil : draft.icon
            items[idx].updatedAt = now
        } else if id == nil {
            var tmp = Idea(id: -1, title: draft.title.trimmingCharacters(in: .whitespacesAndNewlines))
            tmp.body = draft.body.isEmpty ? nil : draft.body
            tmp.status = draft.status
            tmp.tags = draft.parsedTags
            tmp.niche = draft.niche.isEmpty ? nil : draft.niche
            tmp.icon = draft.icon.isEmpty ? nil : draft.icon
            tmp.createdAt = now
            tmp.updatedAt = now
            tmp.board = "pinned"
            tmp.pinOrder = (items.compactMap { $0.pinOrder }.max() ?? 0) + 1
            items.insert(tmp, at: 0)
        }
        do {
            let saved: Idea
            if let id { saved = try await api.updateIdea(id: id, draft.fields(create: false)) }
            else { saved = try await api.createIdea(draft.fields(create: true)) }
            items.removeAll { $0.id == -1 || $0.id == saved.id }
            items.insert(saved, at: 0)
            saveCache()
            await sync()
            if id == nil { section = .pinned; selection = [saved.id] }
            return true
        } catch {
            items = before
            message = error.localizedDescription
            return false
        }
    }

    func delete(ids: [Int]) {
        guard let api, !ids.isEmpty else { return }
        let before = items
        withAnimation(.smooth) { items.removeAll { ids.contains($0.id) } }
        selection.subtract(ids)
        Task {
            do {
                for id in ids { _ = try await api.deleteIdea(id: id) }
                saveCache()
            } catch {
                withAnimation(.smooth) { items = before }
                message = "Not deleted: \(error.localizedDescription)"
            }
        }
    }
}
