import SwiftUI

struct CommentsDetail: View {
    let comment: Comment
    @Bindable var store: CommentsStore
    @Environment(AppModel.self) private var model
    @Environment(\.openURL) private var openURL
    @FocusState private var replyFocused: Bool

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    commentCard
                    postCard
                    actionRow
                    outboxSection
                }
                .padding(20)
            }
            .scrollEdgeEffectStyle(.soft, for: .top)
            composer
        }
        // Opened from the Home card: the reply box takes the keyboard.
        .task(id: comment.id) {
            guard store.focusReply == comment.id else { return }
            store.focusReply = nil
            try? await Task.sleep(for: .milliseconds(250))
            replyFocused = true
        }
    }

    // MARK: Pieces

    private var commentCard: some View {
        Card(padding: 20) {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 10) {
                    PlatformGlyph(key: comment.platform, size: 22)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(comment.authorName ?? comment.authorHandle ?? "Unknown").font(.headline)
                        if let h = comment.authorHandle, !h.isEmpty {
                            Text(h.hasPrefix("@") ? h : "@" + h).font(.subheadline).foregroundStyle(.secondary)
                        }
                    }
                    Spacer()
                    VStack(alignment: .trailing, spacing: 1) {
                        Text(Fmt.dateTime(comment.createdAt)).font(.caption).foregroundStyle(.secondary)
                        if comment.isMine { CommentsStatusPill(text: "You", color: Brand.tealText) }
                        else if comment.isAnswered { CommentsStatusPill(text: "Answered", color: Brand.tealText) }
                    }
                }
                Text(comment.text)
                    .font(.system(size: 17))
                    .lineSpacing(3)
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    @ViewBuilder private var postCard: some View {
        if (comment.postTitle ?? "").isEmpty == false || (comment.postUrl ?? "").isEmpty == false {
            Card {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("On post").font(.caption).foregroundStyle(.secondary)
                        Text(comment.postTitle ?? comment.postUrl ?? "").font(.callout.weight(.medium)).lineLimit(2)
                    }
                    Spacer()
                    if let u = comment.postUrl, !u.isEmpty {
                        Button { openURLString(u, with: openURL) } label: { Label("Open post", systemImage: "arrow.up.right.square") }
                            .buttonStyle(.glass)
                    }
                }
            }
        }
    }

    private var actionRow: some View {
        HStack(spacing: 10) {
            likeControl
            Spacer()
            if !comment.isAnswered {
                Button { Task { await store.mark([comment.id], .answered, model: model) } } label: {
                    Label("Mark answered", systemImage: "checkmark.circle")
                }
                .buttonStyle(.glass)
            }
            Button(role: .destructive) { Task { await store.mark([comment.id], .hidden, model: model) } } label: {
                Label("Hide", systemImage: "eye.slash")
            }
            .buttonStyle(.glass)
        }
    }

    @ViewBuilder private var likeControl: some View {
        if comment.canLike ?? false {
            Button { Task { await store.toggleLike(comment.id, model: model) } } label: {
                Label(comment.liked ? "Liked" : "Like", systemImage: comment.liked ? "heart.fill" : "heart")
                    .foregroundStyle(comment.liked ? Color(hex: 0xE0245E) : Color.primary)
            }
            .buttonStyle(.glass)
            .accessibilityLabel(comment.liked ? "Unlike" : "Like")
            if comment.likeSync == "pending" { ProgressView().controlSize(.small) }
            if comment.likeSync == "failed" {
                Text(comment.likeError ?? "Like failed").font(.caption).foregroundStyle(.red).lineLimit(1)
            }
        } else if let u = CommentsLinks.openURL(comment) {
            Button {
                openURLString(u, with: openURL)
                store.showToast("\(Platform.name(comment.platform)) doesn't allow liking comments via its API. Opened in browser.")
            } label: { Label("Open to like", systemImage: "heart") }
            .buttonStyle(.glass)
        }
        if let n = comment.likeCount, n > 0 {
            Text("\(Fmt.compact(n))").font(.callout).monospacedDigit().foregroundStyle(.secondary)
        }
    }

    @ViewBuilder private var outboxSection: some View {
        let items = store.outboxItems(for: comment.id)
        if !items.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                Text("Your replies").font(.headline)
                ForEach(items) { item in CommentsOutboxCard(item: item, store: store) }
            }
        }
    }

    // MARK: Composer

    private var draft: Binding<String> {
        let id = comment.id
        return Binding(
            get: { store.drafts[id] ?? "" },
            set: { store.drafts[id] = String($0.prefix(CommentsStore.maxReplyLength)) }
        )
    }

    @ViewBuilder private var composer: some View {
        if comment.isMine {
            composerNote("This is your own comment.", symbol: "person.fill", openPost: false)
        } else if !store.canReply(comment) {
            composerNote("\(Platform.name(comment.platform)) has no reply API: open the post", symbol: "arrow.up.right.square", openPost: true)
        } else {
            VStack(alignment: .trailing, spacing: 8) {
                TextEditor(text: draft)
                    .focused($replyFocused)
                    .font(.body)
                    .scrollContentBackground(.hidden)
                    .padding(8)
                    .frame(height: 96)
                    .background(.background.secondary, in: .rect(cornerRadius: 14))
                    .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(.separator, lineWidth: 0.5))
                    .overlay(alignment: .topLeading) {
                        if (store.drafts[comment.id] ?? "").isEmpty {
                            Text("Reply to \(comment.authorName ?? "comment")...")
                                .foregroundStyle(.tertiary).padding(.horizontal, 13).padding(.top, 8).allowsHitTesting(false)
                        }
                    }
                HStack {
                    Text("\((store.drafts[comment.id] ?? "").count) / \(CommentsStore.maxReplyLength)")
                        .font(.caption).monospacedDigit().foregroundStyle(.secondary)
                    Spacer()
                    Button { Task { await store.send(comment, model: model) } } label: {
                        if store.sending.contains(comment.id) { ProgressView().controlSize(.small) }
                        else { Label("Send", systemImage: "paperplane.fill") }
                    }
                    .buttonStyle(.glassProminent)
                    .keyboardShortcut(.return, modifiers: .command)
                    .disabled(trimmedDraft.isEmpty || store.sending.contains(comment.id))
                    .help("Send reply (Command-Return)")
                }
            }
            .padding(14)
            .background(.bar)
        }
    }

    private var trimmedDraft: String { (store.drafts[comment.id] ?? "").trimmingCharacters(in: .whitespacesAndNewlines) }

    private func composerNote(_ text: String, symbol: String, openPost: Bool) -> some View {
        HStack {
            Image(systemName: symbol).foregroundStyle(.secondary)
            Text(text).foregroundStyle(.secondary)
            Spacer()
            if openPost, let u = comment.postUrl, !u.isEmpty {
                Button("Open") { openURLString(u, with: openURL) }.buttonStyle(.glassProminent)
            }
        }
        .padding(14)
        .background(.bar)
    }
}

struct CommentsOutboxCard: View {
    let item: OutboxItem
    @Bindable var store: CommentsStore

    var body: some View {
        Card {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    CommentsPill(item: item)
                    Text(Fmt.relative(item.createdAt)).font(.caption).foregroundStyle(.secondary)
                    Spacer()
                }
                Text(item.text).textSelection(.enabled)
                if item.status == "queued" {
                    Text("Sent by the Mac Mini, usually within a few minutes").font(.caption).foregroundStyle(.secondary)
                }
                if item.status == "failed" {
                    Text(item.lastError ?? "Sending failed").font(.caption).foregroundStyle(.red)
                }
                HStack {
                    if item.status == "failed" {
                        Button { Task { await store.retry(item) } } label: { Label("Retry", systemImage: "arrow.clockwise") }
                            .buttonStyle(.glass)
                    }
                    if item.status == "queued" || item.status == "failed" {
                        Button(role: .destructive) { Task { await store.cancel(item) } } label: { Text("Cancel") }
                            .buttonStyle(.glass)
                    }
                }
            }
        }
    }
}
