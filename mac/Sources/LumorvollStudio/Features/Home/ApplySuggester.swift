import Foundation
#if canImport(FoundationModels)
import FoundationModels
#endif

/// Picks one open call (format) for Luca to apply to next. Apple's on-device model ranks the candidates
/// when Apple Intelligence is on; otherwise pinned first, then the nearest deadline.
/// The pick is kept for the day (per candidate set), so it doesn't change on every refresh.
enum ApplySuggester {
    struct Pick: Codable, Equatable {
        let id: Int
        let reason: String
        var byModel: Bool
    }

    private struct Stored: Codable {
        var day: String
        var pick: Pick
        var skipped: [Int]
    }

    private static let key = "home.applyNext"
    static let profile = "Luca: German science slammer and science communicator on YouTube and Instagram; talks on technology & society, AI and the digital euro."

    /// Open calls worth applying to: not missing, removed or excluded; status new or interesting; deadline ahead or rolling.
    static func candidates(_ formats: [StudioFormat], today: String) -> [StudioFormat] {
        formats.filter { f in
            f.formatsIsOpen(today) && !f.formatsMissing && ["new", "interesting"].contains(f.status)
        }
    }

    /// Today's pick, if one was already made and is still a candidate.
    @MainActor static func cached(_ list: [StudioFormat], today: String) -> Pick? {
        guard let s = load(), s.day == today, list.contains(where: { $0.id == s.pick.id }) else { return nil }
        return s.pick
    }

    /// A fresh pick; `another` skips today's earlier picks.
    @MainActor static func suggest(_ list: [StudioFormat], today: String, another: Bool = false) async -> Pick? {
        var skipped = (load().flatMap { $0.day == today ? $0.skipped : nil }) ?? []
        if another, let cur = load()?.pick.id, !skipped.contains(cur) { skipped.append(cur) }
        var pool = list.filter { !skipped.contains($0.id) }
        if pool.isEmpty { skipped = []; pool = list }   // went round once: start over
        guard !pool.isEmpty else { return nil }
        let pick = await viaModel(pool, today: today) ?? fallback(pool, today: today)
        save(Stored(day: today, pick: pick, skipped: skipped))
        return pick
    }

    static func fallback(_ pool: [StudioFormat], today: String) -> Pick {
        let sorted = pool.sorted { a, b in
            if a.formatsIsPinned != b.formatsIsPinned { return a.formatsIsPinned }
            let da = a.formatsDeadlineKey ?? "9999", db = b.formatsDeadlineKey ?? "9999"
            return da != db ? da < db : a.name < b.name
        }
        let f = sorted[0]
        var reason = "No fixed deadline: apply any time."
        if let d = f.formatsDeadlineKey, let n = FormatsText.daysUntil(d, today: today) {
            reason = "Deadline " + FormatsText.countdown(n) + "."
        }
        if f.formatsIsPinned { reason = "Pinned by you. " + reason }
        return Pick(id: f.id, reason: reason, byModel: false)
    }

    #if canImport(FoundationModels)
    @Generable
    struct ModelChoice {
        @Guide(description: "The id number of the single best open call")
        var id: Int
        @Guide(description: "One short sentence in English: why this call fits Luca now")
        var reason: String
    }
    #endif

    private static func viaModel(_ pool: [StudioFormat], today: String) async -> Pick? {
        #if canImport(FoundationModels)
        guard EmojiSuggester.modelAvailable else { return nil }
        // Keep the prompt small: the 25 most relevant by the fallback order.
        let shortlist = Array(pool.sorted { ($0.formatsIsPinned ? 0 : 1, $0.formatsDeadlineKey ?? "9999") < ($1.formatsIsPinned ? 0 : 1, $1.formatsDeadlineKey ?? "9999") }.prefix(25))
        let lines = shortlist.map { f -> String in
            var parts = ["id \(f.id): \(f.name)"]
            if let h = FormatsText.siteHost(f.url) { parts.append("by \(h)") }
            if let k = f.kategorie, !k.isEmpty { parts.append(k) }
            if let d = f.formatsDeadlineKey, let n = FormatsText.daysUntil(d, today: today) { parts.append("deadline in \(n) days") }
            else { parts.append("rolling") }
            if f.formatsIsPinned { parts.append("pinned by Luca") }
            if let p = f.prestige, !p.isEmpty { parts.append("prestige \(p)") }
            if let w = f.was, !w.isEmpty { parts.append(String(w.prefix(160))) }
            return parts.joined(separator: " · ")
        }
        let session = LanguageModelSession(instructions: """
            You help a science communicator decide which open call (stage, festival, prize, fellowship, media format) \
            to apply to next. Weigh topical fit, reach and prestige, and urgency of the deadline. \
            Pick exactly one id from the list.
            """)
        do {
            let r = try await session.respond(to: "\(profile)\n\nOpen calls:\n" + lines.joined(separator: "\n"),
                                              generating: ModelChoice.self,
                                              options: GenerationOptions(sampling: .greedy))
            let c = r.content
            guard shortlist.contains(where: { $0.id == c.id }) else { return nil }
            let reason = c.reason.trimmingCharacters(in: .whitespacesAndNewlines)
            return Pick(id: c.id, reason: reason.isEmpty ? "Fits your profile." : reason, byModel: true)
        } catch {
            return nil
        }
        #else
        return nil
        #endif
    }

    @MainActor private static func load() -> Stored? {
        guard let d = UserDefaults.standard.data(forKey: key) else { return nil }
        return try? JSONDecoder().decode(Stored.self, from: d)
    }

    @MainActor private static func save(_ s: Stored) {
        if let d = try? JSONEncoder().encode(s) { UserDefaults.standard.set(d, forKey: key) }
    }
}
