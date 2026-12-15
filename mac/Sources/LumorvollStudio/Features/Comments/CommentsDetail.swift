import SwiftUI

/// One comment, in a calm, readable column (about 620 pt) instead of across the whole pane.
struct CommentsDetail: View {
    let comment: Comment
    @Bindable var store: CommentsStore
    @Environment(AppModel.self) private var model
    @Environment(\.openURL) private var openURL
    @FocusState private var replyFocused: Bool

    static let column: CGFloat = 620

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    commentCard
                    actionRow
                    outboxSection
                }
                .padding(.horizontal, 24).padding(.vertical, 28)
                .frame(maxWidth: Self.column + 48)
                .frame(maxWidth: .infinity)
            }
            .scrollEdgeEffectStyle(.soft, for: .top)
            composer
        }
        .background { AmbientBackground() }
        // Opened from the Home card: the reply box takes the keyboard.
        .task(id: comment.id) {
            guard store.focusReply == comment.id else { return }
            store.focusReply = nil
            try? await Task.sleep(for: .milliseconds(250))
            replyFocused = true
        }
    }

    // MARK: Comment

    private var commentCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .center, spacing: 12) {
                PlatformGlyph(key: comment.platform, size: 26)
                VStack(alignment: .leading, spacing: 1) {
                    Text(comment.authorTitle).font(.headline)
                    HStack(spacing: 6) {
                        if let h = comment.authorSubtitle {
                            Text(h)
                        }
                        Text(Fmt.relative(comment.createdAt)).help(Fmt.dateTime(comment.createdAt))
                    }
                    .font(.subheadline).foregroundStyle(.secondary)
                }
                Spacer()
                if comment.isMine { CommentsStatusPill(text: "You", color: Brand.tealText) }
                else if comment.isAnswered { CommentsStatusPill(text: "Answered", color: Brand.tealText) }
            }
            Text(comment.text)
                .font(.system(size: 16))
                .lineSpacing(4)
                .textSelection(.enabled)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let title = postTitle {
                Divider().opacity(0.6)
                Button { if let u = comment.postUrl, !u.isEmpty { openURLString(u, with: openURL) } } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "text.bubble").foregroundStyle(.secondary)
                        Text("on ").foregroundStyle(.secondary) + Text(title).foregroundStyle(Brand.tealText)
                        if (comment.postUrl ?? "").isEmpty == false {
                            Image(systemName: "arrow.up.right").font(.caption2).foregroundStyle(.tertiary)
                        }
                    }
                    .font(.callout)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                    .contentShape(.rect)
                }
                .buttonStyle(.plain)
                .disabled((comment.postUrl ?? "").isEmpty)
                .help("Open the post on \(Platform.name(comment.platform))")
            }
        }
        .padding(22)
        .background(.background.secondary, in: .rect(cornerRadius: 20))
        .overlay(RoundedRectangle(cornerRadius: 20).strokeBorder(.separator.opacity(0.5), lineWidth: 0.5))
    }

    private var postTitle: String? {
        let t = (comment.postTitle ?? "").trimmingCharacters(in: .whitespaces)
        if !t.isEmpty { return t }
        let u = (comment.postUrl ?? "").trimmingCharacters(in: .whitespaces)
        return u.isEmpty ? nil : u
    }

    // MARK: Actions: one compact row

    private var actionRow: some View {
        HStack(spacing: 8) {
            likeControl
            if !comment.isAnswered {
                Button { Task { await store.mark([comment.id], .answered, model: model) } } label: {
                    Label("Mark answered", systemImage: "checkmark.circle")
                }
                .help("Mark as answered without replying")
            }
            if let u = CommentsLinks.openURL(comment) ?? comment.postUrl, !u.isEmpty {
                Button { openURLString(u, with: openURL) } label: {
                    Label("Open", systemImage: "arrow.up.right.square")
                }
                .help("Open on \(Platform.name(comment.platform))")
            }
            Spacer(minLength: 0)
            Button(role: .destructive) { Task { await store.mark([comment.id], .hidden, model: model) } } label: {
                Label("Hide", systemImage: "eye.slash")
            }
            .help("Hide this comment in the app")
        }
        .buttonStyle(.glass)
        .controlSize(.small)
    }

    @ViewBuilder private var likeControl: some View {
        if comment.canLike ?? false {
            Button { Task { await store.toggleLike(comment.id, model: model) } } label: {
                Label(likeTitle, systemImage: comment.liked ? "heart.fill" : "heart")
                    .foregroundStyle(comment.liked ? Color(hex: 0xE0245E) : Color.primary)
            }
            .accessibilityLabel(comment.liked ? "Unlike" : "Like")
            if comment.likeSync == "pending" { ProgressView().controlSize(.mini) }
            if comment.likeSync == "failed" {
                Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.red)
                    .help(comment.likeError ?? "Like failed")
            }
        } else if let u = CommentsLinks.openURL(comment) {
            Button {
                openURLString(u, with: openURL)
                store.showToast("\(Platform.name(comment.platform)) doesn't allow liking comments via its API. Opened in browser.")
            } label: { Label(likeTitle, systemImage: "heart") }
            .help("\(Platform.name(comment.platform)) can't like via its API: opens the comment")
        }
    }

    private var likeTitle: String {
        let n = comment.likeCount ?? 0
        let base = comment.liked ? "Liked" : "Like"
        return n > 0 ? "\(base) · \(Fmt.compact(n))" : base
    }

    // MARK: Your replies, as a small conversation

    @ViewBuilder private var outboxSection: some View {
        let items = store.outboxItems(for: comment.id)
        if !items.isEmpty {
            VStack(alignment: .trailing, spacing: 10) {
                ForEach(items) { item in CommentsOutboxCard(item: item, store: store) }
            }
            .frame(maxWidth: .infinity, alignment: .trailing)
            .padding(.top, 6)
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
        Group {
            if comment.isMine {
                composerNote("This is your own comment.", symbol: "person.fill", openPost: false)
            } else if !store.canReply(comment) {
                composerNote("\(Platform.name(comment.platform)) has no reply API: open the post", symbol: "arrow.up.right.square", openPost: true)
            } else {
                HStack(alignment: .bottom, spacing: 10) {
                    TextField("Reply to \(comment.authorTitle)…", text: draft, axis: .vertical)
                        .textFieldStyle(.plain)
                        .focused($replyFocused)
                        .lineLimit(1...8)
                        .padding(.horizontal, 14).padding(.vertical, 10)
                        .background(.background.secondary, in: .rect(cornerRadius: 18))
                        .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(.separator, lineWidth: 0.5))
                        .overlay(alignment: .bottomTrailing) {
                            let n = (store.drafts[comment.id] ?? "").count
                            if n > CommentsStore.maxReplyLength - 200 {
                                Text("\(n) / \(CommentsStore.maxReplyLength)")
                                    .font(.caption2).monospacedDigit().foregroundStyle(.secondary)
                                    .padding(6)
                            }
                        }
                    Button { Task { await store.send(comment, model: model) } } label: {
                        if store.sending.contains(comment.id) { ProgressView().controlSize(.small) }
                        else { Label("Send", systemImage: "paperplane.fill") }
                    }
                    .buttonStyle(.glassProminent)
                    .controlSize(.large)
                    .keyboardShortcut(.return, modifiers: .command)
                    .disabled(trimmedDraft.isEmpty || store.sending.contains(comment.id))
                    .help("Send reply (⌘↩)")
                }
            }
        }
        .padding(.horizontal, 24).padding(.vertical, 14)
        .frame(maxWidth: Self.column + 48)
        .frame(maxWidth: .infinity)
        .background(.bar)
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
    }
}

struct CommentsOutboxCard: View {
    let item: OutboxItem
    @Bindable var store: CommentsStore

    var body: some View {
        VStack(alignment: .trailing, spacing: 6) {
            Text(item.text)
                .textSelection(.enabled)
                .padding(.horizontal, 14).padding(.vertical, 10)
                .background(Brand.teal.opacity(0.18), in: .rect(cornerRadius: 16))
                .frame(maxWidth: 460, alignment: .trailing)
            HStack(spacing: 8) {
                if item.status == "failed" {
                    Text(item.lastError ?? "Sending failed").foregroundStyle(.red).lineLimit(2)
                    Button { Task { await store.retry(item) } } label: { Label("Retry", systemImage: "arrow.clockwise") }
                        .buttonStyle(.borderless)
                } else if item.status == "queued" {
                    Text("Sent by the Mac Mini within a few minutes").foregroundStyle(.secondary)
                }
                if item.status == "queued" || item.status == "failed" {
                    Button("Cancel", role: .destructive) { Task { await store.cancel(item) } }
                        .buttonStyle(.borderless)
                }
                CommentsPill(item: item)
                Text(Fmt.relative(item.createdAt)).foregroundStyle(.secondary)
            }
            .font(.caption)
        }
        .frame(maxWidth: .infinity, alignment: .trailing)
    }
}
