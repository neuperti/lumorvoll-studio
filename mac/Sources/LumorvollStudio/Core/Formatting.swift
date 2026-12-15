import Foundation

/// ISO-8601 parsing for the API's timestamps (with or without milliseconds) and plain days.
enum ISODate {
    nonisolated(unsafe) private static let withMs: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter(); f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]; return f
    }()
    nonisolated(unsafe) private static let plain: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter(); f.formatOptions = [.withInternetDateTime]; return f
    }()
    private static let dayFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()

    static func parse(_ s: String?) -> Date? {
        guard let s, !s.isEmpty else { return nil }
        if let d = withMs.date(from: s) ?? plain.date(from: s) { return d }
        if s.count >= 10 { return day(String(s.prefix(10))) }
        return nil
    }

    /// "2026-12-15" as midnight in Berlin.
    static func day(_ s: String?) -> Date? {
        guard let s, s.count >= 10 else { return nil }
        return dayFormatter.date(from: String(s.prefix(10)))
    }

    static func dayString(_ d: Date) -> String { dayFormatter.string(from: d) }
    static func string(_ d: Date) -> String { withMs.string(from: d) }
}

enum Fmt {
    /// 842, 2.1K, 1.3M; nil -> "–".
    static func compact(_ v: Double?) -> String {
        guard let v else { return "–" }
        let a = abs(v)
        func trim(_ x: Double, _ suffix: String) -> String {
            var s = String(format: "%.1f", x)
            if s.hasSuffix(".0") { s.removeLast(2) }
            return s + suffix
        }
        if a >= 1_000_000 { return trim(v / 1_000_000, "M") }
        if a >= 1_000 { return trim(v / 1_000, "K") }
        if v == v.rounded() { return String(Int(v)) }
        return String(format: "%.1f", v)
    }

    static func compact(_ v: Int?) -> String { compact(v.map(Double.init)) }

    /// +1.2K, −30, ±0
    static func delta(_ v: Double?) -> String? {
        guard let v else { return nil }
        let sign = v > 0 ? "+" : (v < 0 ? "−" : "±")
        return sign + compact(abs(v))
    }

    static func grouped(_ v: Double?) -> String {
        guard let v else { return "–" }
        return v.formatted(.number.precision(.fractionLength(0)))
    }

    /// "<1 min", "42 min", "1 h 05 min", "12.5K h"
    static func watchTime(minutes: Double?) -> String {
        guard let minutes else { return "–" }
        if minutes <= 0 { return "0 min" }
        if minutes < 1 { return "<1 min" }
        let m = Int(minutes.rounded())
        if m < 60 { return "\(m) min" }
        if m < 60_000 { return "\(m / 60) h " + String(format: "%02d", m % 60) + " min" }
        return compact(Double(m) / 60) + " h"
    }

    /// 3:25 or 1:02:03
    static func duration(seconds: Double?) -> String {
        guard let seconds else { return "–" }
        let s = max(0, Int(seconds.rounded()))
        let h = s / 3600, m = (s % 3600) / 60, sec = s % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, sec) : String(format: "%d:%02d", m, sec)
    }

    static func percent(_ v: Double?) -> String { v.map { String(format: "%.0f %%", $0) } ?? "–" }

    /// "just now", "5 min ago", "3 h ago", "2 d ago", else a short date.
    static func relative(_ iso: String?, now: Date = .now) -> String {
        guard let d = ISODate.parse(iso) else { return "" }
        return relative(d, now: now)
    }

    static func relative(_ d: Date, now: Date = .now) -> String {
        let s = Int(now.timeIntervalSince(d))
        if s < 60 { return "just now" }
        if s < 3600 { return "\(s / 60) min ago" }
        if s < 86_400 { return "\(s / 3600) h ago" }
        if s < 86_400 * 14 { return "\(s / 86_400) d ago" }
        return d.formatted(.dateTime.day().month(.abbreviated).year())
    }

    /// "Mon 15 Dec, 13:05"
    static func dateTime(_ iso: String?) -> String {
        guard let d = ISODate.parse(iso) else { return iso ?? "–" }
        return d.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).hour().minute())
    }

    /// "Mon 15 Dec"
    static func day(_ iso: String?) -> String {
        guard let d = ISODate.parse(iso) else { return iso ?? "–" }
        return d.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated))
    }
}
