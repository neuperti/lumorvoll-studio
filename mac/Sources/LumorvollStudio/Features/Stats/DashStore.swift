import Foundation
import Observation

/// Parsed Nextcloud public share link (https://HOST/s/TOKEN).
struct DashShare {
    let base: String
    let token: String
    var link: String { "\(base)/s/\(token)" }
    var download: String { "\(link)/download" }
    func davFile(_ name: String) -> String { "\(base)/public.php/dav/files/\(token)/\(name)" }

    static func parse(_ link: String) -> DashShare? {
        let s = link.trimmingCharacters(in: .whitespacesAndNewlines)
        let pattern = #"^(https?://[^/?#]+(?:/[^?#]*?)?)/s/([A-Za-z0-9]+)(?:/download)?/?(?:[?#].*)?$"#
        guard let re = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) else { return nil }
        let range = NSRange(s.startIndex..., in: s)
        guard let m = re.firstMatch(in: s, options: [], range: range), m.numberOfRanges >= 3,
              let r1 = Range(m.range(at: 1), in: s), let r2 = Range(m.range(at: 2), in: s) else { return nil }
        return DashShare(base: String(s[r1]), token: String(s[r2]))
    }

    /// Where to look for stats.json: the shared folder first, then the link itself as a single-file share.
    static func statsURLs(_ link: String) -> [String] {
        if let sh = parse(link) { return [sh.davFile("stats.json"), sh.download] }
        return [link.trimmingCharacters(in: .whitespacesAndNewlines)]
    }
}

/// Shared by Overview, Upcoming, Posts and Links so switching screens does not refetch.
@MainActor
enum DashShared {
    static let store = DashStore()
}

@MainActor
@Observable
final class DashStore {
    private(set) var data: DashDashboard?
    /// When the data on screen was fetched (or the cache file was written).
    private(set) var fetchedAt: Date?
    private(set) var state: LoadState = .idle
    /// Error text while showing older data (or none).
    private(set) var notice: String?
    /// Network was reached but the file had no content.
    private(set) var emptyReply = false

    @ObservationIgnored private var lastTick = -1
    @ObservationIgnored private var lastLink = ""
    @ObservationIgnored private var lastAttempt: Date?
    @ObservationIgnored private var inflight: Task<Void, Never>?
    @ObservationIgnored private var cacheLoaded = false

    private static let maxAge: TimeInterval = 300

    private static var cacheURL: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory())
        return base.appendingPathComponent("LumorvollStudio", isDirectory: true).appendingPathComponent("stats-cache.json")
    }

    /// Loads when the refresh tick or share link changed, or the data is older than 5 minutes.
    func refresh(shareLink: String, tick: Int) async {
        loadCacheIfNeeded()
        let forced = tick != lastTick || shareLink != lastLink
        let stale = lastAttempt.map { Date().timeIntervalSince($0) > Self.maxAge } ?? true
        guard forced || stale || data == nil && state != .loading else { return }
        lastTick = tick
        lastLink = shareLink
        if let t = inflight { await t.value; return }
        let t = Task { await self.fetch(shareLink: shareLink) }
        inflight = t
        await t.value
    }

    private func loadCacheIfNeeded() {
        guard !cacheLoaded else { return }
        cacheLoaded = true
        let url = Self.cacheURL
        guard let d = try? Data(contentsOf: url), let parsed = DashDashboard.parse(d), !parsed.isEmpty else { return }
        data = parsed
        if let attrs = try? FileManager.default.attributesOfItem(atPath: url.path),
           let m = attrs[.modificationDate] as? Date { fetchedAt = m }
    }

    private func fetch(shareLink: String) async {
        state = .loading
        lastAttempt = Date()
        defer { inflight = nil }
        var status = 0
        var body = Data()
        do {
            let token = DashShare.parse(shareLink)?.token
            for u in DashShare.statsURLs(shareLink) {
                let (code, b) = try await Self.get(u, davToken: token)
                status = code; body = b
                if !(400...499).contains(code) { break }
            }
        } catch {
            state = .failed(error.localizedDescription)
            notice = error.localizedDescription
            return
        }
        guard (200...299).contains(status) else {
            let msg = "Server answered HTTP \(status)."
            state = .failed(msg); notice = msg
            return
        }
        guard let parsed = DashDashboard.parse(body), !parsed.isEmpty else {
            emptyReply = true
            state = .loaded
            notice = data == nil ? nil : "The data file has no content."
            return
        }
        emptyReply = false
        data = parsed
        fetchedAt = Date()
        notice = nil
        state = .loaded
        let url = Self.cacheURL
        try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? body.write(to: url, options: .atomic)
    }

    /// Public Nextcloud WebDAV wants the share token as user name and an empty password.
    private static func get(_ urlString: String, davToken: String?) async throws -> (Int, Data) {
        guard let url = URL(string: urlString.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            throw URLError(.badURL)
        }
        var req = URLRequest(url: url)
        req.timeoutInterval = 20
        req.setValue("LumorvollStudio-Mac", forHTTPHeaderField: "User-Agent")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        if let t = davToken, urlString.contains("/public.php/dav/") {
            let cred = Data("\(t):".utf8).base64EncodedString()
            req.setValue("Basic \(cred)", forHTTPHeaderField: "Authorization")
        }
        let (data, resp) = try await URLSession.shared.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        return (code, data)
    }

    /// "updated Mon 14 Dec, 09:00" from the file's own timestamp.
    var updatedText: String? {
        guard let g = data?.generated, ISODate.parse(g) != nil else { return nil }
        return "updated " + Fmt.dateTime(g)
    }

    var syncedText: String? {
        guard let f = fetchedAt else { return nil }
        return "synced " + Fmt.relative(f)
    }
}
