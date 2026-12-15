import SwiftUI

struct CommentsRow: View {
    let comment: Comment
    let pill: OutboxItem?
    /// Blue dot for unanswered comments (only useful in the "All" view).
    var showUnanswered = false
    @State private var hover = false

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            PlatformGlyph(key: comment.platform, size: 20).padding(.top, 1)
                .overlay(alignment: .topLeading) {
                    if showUnanswered && !comment.isAnswered && !comment.isMine {
                        Circle().fill(Color(red: 0.18, green: 0.44, blue: 0.93)).frame(width: 7, height: 7)
                            .offset(x: -9, y: 7)
                            .accessibilityLabel("Unanswered")
                    }
                }
            VStack(alignment: .leading, spacing: 3) {
                header
                Text(comment.text).lineLimit(2).font(.callout)
                footer
            }
        }
        .padding(.vertical, 7)
        .contentShape(Rectangle())
        .onHover { hover = $0 }
        .accessibilityElement(children: .combine)
    }

    private var header: some View {
        HStack(spacing: 6) {
            Text(comment.authorTitle).font(.callout.weight(.semibold)).lineLimit(1)
            if let h = comment.authorSubtitle {
                Text(h).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer(minLength: 4)
            Text(Fmt.relative(comment.createdAt)).font(.caption).foregroundStyle(.secondary)
        }
    }

    private var footer: some View {
        HStack(spacing: 6) {
            if let t = comment.postTitle, !t.isEmpty {
                Text(t).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer(minLength: 4)
            if let p = pill { CommentsPill(item: p) }
            if comment.isAnswered { CommentsStatusPill(text: "Answered", color: Brand.tealText) }
            if let n = comment.likeCount, n > 0 || comment.liked {
                HStack(spacing: 3) {
                    Image(systemName: comment.liked ? "heart.fill" : "heart")
                        .foregroundStyle(comment.liked ? Color(hex: 0xE0245E) : Color.secondary)
                    Text(Fmt.compact(n)).monospacedDigit()
                }
                .font(.caption)
                .foregroundStyle(.secondary)
            }
        }
    }
}

struct CommentsStatusPill: View {
    let text: String
    let color: Color
    var body: some View {
        Text(text)
            .font(.caption2.weight(.semibold))
            .padding(.horizontal, 7).padding(.vertical, 2)
            .background(color.opacity(0.16), in: .capsule)
            .foregroundStyle(color)
    }
}

struct CommentsPill: View {
    let item: OutboxItem
    var body: some View {
        switch item.status {
        case "queued": CommentsStatusPill(text: "Queued", color: .orange)
        case "sending": CommentsStatusPill(text: "Sending", color: .blue)
        case "failed": CommentsStatusPill(text: "Reply failed", color: .red)
        default: CommentsStatusPill(text: "Replied", color: Brand.tealText)
        }
    }
}
