import Foundation

/// An error from the Studio server or the network, with a message fit for the UI.
struct APIError: LocalizedError, Sendable {
    var status: Int
    var code: String
    var message: String

    var errorDescription: String? {
        switch status {
        case 401: return "Server key missing or wrong: check Settings"
        case 0: return message.isEmpty ? "Offline" : message
        case 500...599: return "Server error (\(code)): \(message)"
        default: return message.isEmpty ? "HTTP \(status) \(code)" : message
        }
    }

    static func offline(_ e: Error) -> APIError { APIError(status: 0, code: "offline", message: "Offline: \(e.localizedDescription)") }
}

/// Result of paging through a list endpoint.
struct SyncResult<T: Sendable>: Sendable {
    var items: [T]
    var serverTime: String?
}

/// Talks to https://<server>/v1 with the app key. Thread-safe and cheap to create.
struct APIClient: Sendable {
    let base: String
    let key: String

    init(server: String, key: String) {
        var b = server.trimmingCharacters(in: .whitespacesAndNewlines)
        if !b.lowercased().hasPrefix("http") { b = "https://" + b }
        while b.hasSuffix("/") { b.removeLast() }
        if b.hasSuffix("/v1") { b.removeLast(3) }
        self.base = b
        self.key = key
    }

    static let decoder: JSONDecoder = {
        let d = JSONDecoder()
        d.keyDecodingStrategy = .convertFromSnakeCase
        return d
    }()

    func url(_ path: String, _ query: [(String, String?)] = []) -> URL? {
        var c = URLComponents(string: base + "/v1" + path)
        let q = query.compactMap { k, v in v.map { URLQueryItem(name: k, value: $0) } }
        if !q.isEmpty { c?.queryItems = q }
        return c?.url
    }

    /// Low-level call. `body` is a JSON object built from Foundation values (use `NSNull()` for null).
    func call<T: Decodable>(_ method: String, _ path: String, query: [(String, String?)] = [],
                            body: [String: Any]? = nil, headers: [String: String] = [:]) async throws -> T {
        guard let u = url(path, query) else { throw APIError(status: -1, code: "bad_url", message: "Server URL is not valid: check Settings") }
        var req = URLRequest(url: u, timeoutInterval: 30)
        req.httpMethod = method
        req.setValue("Bearer \(key)", forHTTPHeaderField: "Authorization")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("LumorvollStudio-Mac/1.0", forHTTPHeaderField: "User-Agent")
        for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
        if let body {
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
        } else if method != "GET" {
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = Data("{}".utf8)
        }
        let data: Data, resp: URLResponse
        do { (data, resp) = try await URLSession.shared.data(for: req) } catch { throw APIError.offline(error) }
        let status = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200...299).contains(status) else {
            let env = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
            let err = env?["error"] as? [String: Any]
            throw APIError(status: status, code: err?["code"] as? String ?? "http_\(status)", message: err?["message"] as? String ?? "")
        }
        do { return try Self.decoder.decode(T.self, from: data) } catch {
            throw APIError(status: -2, code: "decode", message: "Unexpected answer from the server (\(path)): \(error)")
        }
    }

    /// Pages through a list endpoint (limit 500 per page).
    func pages<T: Decodable & Sendable>(_ path: String, _ query: [(String, String?)] = [], maxPages: Int = 10) async throws -> SyncResult<T> {
        var all: [T] = []
        var cursor: String? = nil
        var serverTime: String? = nil
        for _ in 0..<maxPages {
            let p: Page<T> = try await call("GET", path, query: query + [("limit", "500"), ("cursor", cursor)])
            all += p.items
            serverTime = serverTime ?? p.serverTime
            cursor = p.nextCursor
            if cursor == nil { break }
        }
        return SyncResult(items: all, serverTime: serverTime)
    }
}

struct AnalystList: Decodable, Sendable { var items: [DashAnalyst] = [] }

/// Health answer (no key needed).
struct Health: Decodable, Sendable { var ok: Bool?; var version: String?; var db: Bool? }

extension APIClient {
    // MARK: Health / overview
    func health() async throws -> Health { try await call("GET", "/health") }
    func overview() async throws -> Overview { try await call("GET", "/overview") }
    /// The Analyst's weekly summaries, newest week first (update 30); [] before the first push.
    func analyst(limit: Int = 8) async throws -> [DashAnalyst] {
        let r: AnalystList = try await call("GET", "/analyst", query: [("limit", String(limit))])
        return r.items
    }
    /// One week (e.g. "2026-W50") with its whole markdown file.
    func analystWeek(_ week: String) async throws -> DashAnalyst { try await call("GET", "/analyst/\(week)") }
    /// Gains per day or hour from the server's own readings (update 22); days 1–120.
    func overviewSeries(bucket: String, days: Int) async throws -> OverviewSeries {
        try await call("GET", "/overview/series", query: [("bucket", bucket), ("days", String(days))])
    }

    // MARK: Content and posts
    func content(since: String? = nil, includeHidden: Bool = false) async throws -> SyncResult<ContentItem> {
        try await pages("/content", [("since", since), ("include_hidden", includeHidden ? "1" : nil)])
    }
    func contentDetail(id: Int, range: String = "7d", includeHidden: Bool = false) async throws -> ContentDetail {
        try await call("GET", "/content/\(id)", query: [("range", range), ("include_hidden", includeHidden ? "1" : nil)])
    }
    func patchContent(id: Int, title: String? = nil, kind: String? = nil, notes: String? = nil) async throws -> ContentItem {
        var b: [String: Any] = [:]
        if let title { b["title"] = title }
        if let kind { b["kind"] = kind }
        if let notes { b["notes"] = notes }
        return try await call("PATCH", "/content/\(id)", body: b)
    }
    func posts(sort: String = "newest", platform: String? = nil, contentId: Int? = nil, since: String? = nil,
               includeHidden: Bool = false) async throws -> SyncResult<APIPost> {
        try await pages("/posts", [("sort", sort), ("platform", platform), ("content_id", contentId.map(String.init)),
                                   ("since", since), ("include_hidden", includeHidden ? "1" : nil)])
    }
    func post(id: Int, range: String = "7d") async throws -> APIPost { try await call("GET", "/posts/\(id)", query: [("range", range)]) }
    func linkPost(id: Int, to contentId: Int?) async throws -> APIPost {
        try await call("POST", "/posts/\(id)/link", body: ["content_id": contentId.map { $0 as Any } ?? NSNull()])
    }
    func hidePosts(ids: [Int] = [], urls: [String] = [], hidden: Bool = true) async throws -> HideResult {
        try await call("POST", "/posts/hide", body: ["ids": ids, "urls": urls, "hidden": hidden])
    }
    func hideContent(ids: [Int], hidden: Bool = true) async throws -> HideResult {
        try await call("POST", "/content/hide", body: ["ids": ids, "hidden": hidden])
    }

    // MARK: Comments and outbox
    func comments(unansweredOnly: Bool, platform: String? = nil) async throws -> SyncResult<Comment> {
        try await pages("/comments", [("status", unansweredOnly ? "unanswered" : "all"), ("platform", platform)], maxPages: 4)
    }
    func markComment(id: Int, answered: Bool? = nil, hidden: Bool? = nil) async throws -> Comment {
        var b: [String: Any] = [:]
        if let answered { b["answered"] = answered }
        if let hidden { b["hidden"] = hidden }
        return try await call("POST", "/comments/\(id)/mark", body: b)
    }
    func likeComment(id: Int, liked: Bool) async throws -> Comment {
        try await call("POST", "/comments/\(id)/like", body: ["liked": liked])
    }
    func reply(to commentId: Int, text: String, idempotencyKey: String = UUID().uuidString) async throws -> OutboxItem {
        try await call("POST", "/comments/\(commentId)/reply", body: ["text": text], headers: ["Idempotency-Key": idempotencyKey])
    }
    func outbox() async throws -> [OutboxItem] {
        let p: Page<OutboxItem> = try await call("GET", "/outbox", query: [("limit", "100")])
        return p.items
    }
    func retryOutbox(id: Int) async throws -> OutboxItem { try await call("POST", "/outbox/\(id)/retry") }
    func cancelOutbox(id: Int) async throws -> OutboxItem { try await call("POST", "/outbox/\(id)/cancel") }

    // MARK: Ideas
    func ideas(since: String? = nil) async throws -> SyncResult<Idea> { try await pages("/ideas", [("since", since)]) }
    func createIdea(_ fields: [String: Any]) async throws -> Idea { try await call("POST", "/ideas", body: fields) }
    func updateIdea(id: Int, _ fields: [String: Any]) async throws -> Idea { try await call("PATCH", "/ideas/\(id)", body: fields) }
    func deleteIdea(id: Int) async throws -> Idea { try await call("DELETE", "/ideas/\(id)") }
    /// action: pin | unpin | backlog | discard | restore
    func ideaBoard(ids: [Int], action: String) async throws -> BoardResult {
        try await call("POST", "/ideas/board", body: ["ids": ids, "action": action])
    }

    // MARK: Gigs and formats
    func gigs(since: String? = nil) async throws -> SyncResult<Gig> { try await pages("/gigs", [("since", since)]) }
    func createGig(_ fields: [String: Any]) async throws -> Gig { try await call("POST", "/gigs", body: fields) }
    func updateGig(id: Int, _ fields: [String: Any]) async throws -> Gig { try await call("PATCH", "/gigs/\(id)", body: fields) }
    func deleteGig(id: Int) async throws -> Gig { try await call("DELETE", "/gigs/\(id)") }
    func formats(since: String? = nil) async throws -> SyncResult<StudioFormat> { try await pages("/formats", [("since", since)]) }
    func updateFormat(id: Int, status: String? = nil, notes: String? = nil) async throws -> StudioFormat {
        var b: [String: Any] = [:]
        if let status { b["my_status"] = status }
        if let notes { b["my_notes"] = notes }
        return try await call("PATCH", "/formats/\(id)", body: b)
    }
}
