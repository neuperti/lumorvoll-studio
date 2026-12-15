import SwiftUI

/// Blue "not looked at yet" counts in the sidebar (pairs with Android 2.28): new idea suggestions and new
/// science-communication formats. Loaded in the background with the overview, cleared while the screen is open.
@MainActor
@Observable
final class NewBadges {
    static let shared = NewBadges()
    /// Blue, not red: nothing urgent.
    static let color = Color(hex: 0x2F6FED)

    private(set) var ideas: [Idea] = []
    private(set) var formats: [StudioFormat] = []
    /// Ideas added after this count as new. Never opened: the last 24 h.
    private(set) var ideasMark: Date
    /// Format ids already seen; nil until Formats was opened once.
    private(set) var seenFormats: Set<Int>?

    private static let ideasKey = "ideasBadgeMark"
    private static let formatsKey = "formatsSeenIds"

    private init() {
        let d = UserDefaults.standard
        // Before the badge existed, the Ideas screen already kept "ideasSeenAt" (last visit): start from that.
        ideasMark = ISODate.parse(d.string(forKey: Self.ideasKey))
            ?? ISODate.parse(d.string(forKey: "ideasSeenAt"))
            ?? Date().addingTimeInterval(-86_400)
        seenFormats = (d.array(forKey: Self.formatsKey) as? [Int]).map(Set.init)
    }

    // MARK: Counts

    private static func added(_ i: Idea) -> Date? { ISODate.parse(i.addedAt ?? i.createdAt) }

    var newIdeas: Int {
        ideas.filter { i in
            guard i.deletedAt == nil, i.boardState == "none", i.suggested == true, let a = Self.added(i) else { return false }
            return a > ideasMark
        }.count
    }

    var newFormats: Int { newFormatList.count }

    /// Formats not looked at yet, newest first.
    var newFormatList: [StudioFormat] {
        let today = GigsDates.today()
        return formats.filter { f in
            guard f.status == "new", !f.formatsMissing, !f.formatsHidden else { return false }
            if let seen = seenFormats { return !seen.contains(f.id) }
            guard let a = f.addedOn, a.count >= 10, let n = FormatsText.daysUntil(String(a.prefix(10)), today: today) else { return false }
            return n <= 0 && n >= -7
        }.sorted { ($0.addedOn ?? "") > ($1.addedOn ?? "") }
    }

    // MARK: Loading

    func refresh(api: APIClient?) async {
        guard let api else { return }
        async let i = try? api.ideas()
        async let f = try? api.formats()
        let (ii, ff) = await (i, f)
        if let ii { ideas = ii.items.filter { $0.deletedAt == nil } }
        if let ff { formats = ff.items }
    }

    // MARK: Seen

    /// The Ideas screen is on screen: everything up to now (or the newest idea) is seen.
    func markIdeasSeen(_ items: [Idea] = []) {
        let newest = (items + ideas).compactMap(Self.added).max() ?? .distantPast
        let mark = max(Date(), newest)
        guard mark > ideasMark else { return }
        ideasMark = mark
        UserDefaults.standard.set(ISODate.string(mark), forKey: Self.ideasKey)
    }

    /// The Formats screen is on screen: every format there is counts as seen.
    func markFormatsSeen(_ items: [StudioFormat] = []) {
        let ids = Set((items + formats).map(\.id))
        let merged = (seenFormats ?? []).union(ids)
        guard merged != seenFormats else { return }
        seenFormats = merged
        UserDefaults.standard.set(Array(merged).sorted(), forKey: Self.formatsKey)
    }
}

/// White count on a blue capsule, for sidebar rows.
struct BlueCountBadge: View {
    let count: Int
    var body: some View {
        Text("\(count)")
            .font(.caption2.weight(.bold)).monospacedDigit()
            .foregroundStyle(.white)
            .padding(.horizontal, 6).padding(.vertical, 1.5)
            .background(NewBadges.color, in: .capsule)
            .accessibilityLabel("\(count) new")
    }
}
