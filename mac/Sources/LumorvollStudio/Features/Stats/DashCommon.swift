import SwiftUI

/// Shared frame of the four stats screens: ambience, load/empty/error states, shared store.
struct DashScaffold<Content: View>: View {
    let title: String
    private let content: (DashDashboard) -> Content
    @Environment(AppModel.self) private var model
    private let store = DashShared.store

    init(title: String, @ViewBuilder content: @escaping (DashDashboard) -> Content) {
        self.title = title
        self.content = content
    }

    private var taskID: String { "\(model.refreshTick)|\(model.shareLink)" }

    var body: some View {
        ZStack {
            AmbientBackground()
            if let d = store.data {
                content(d)
            } else if store.state == .loading || store.state == .idle {
                ScrollView { SkeletonList() }
            } else {
                ContentUnavailableView {
                    Label("No stats yet", systemImage: "chart.bar.xaxis")
                } description: {
                    Text(store.notice ?? "The data file has no content yet. Check the share link in Settings.")
                } actions: {
                    Button("Reload") { model.refresh() }.buttonStyle(.glass)
                }
            }
        }
        .overlay(alignment: .top) {
            if let n = store.notice, store.state != .loading {
                ErrorBanner(message: store.data != nil ? n + " Showing the last good data." : n) { model.refresh() }
            }
        }
        .navigationTitle(title)
        .navigationSubtitle(subtitle)
        .task(id: taskID) { await store.refresh(shareLink: model.shareLink, tick: model.refreshTick) }
    }

    private var subtitle: String {
        [store.updatedText, store.syncedText].compactMap { $0 }.joined(separator: " · ")
    }
}

enum DashStyle {
    static func deltaColor(_ d: Double?) -> Color {
        guard let d, d != 0 else { return .secondary }
        return d > 0 ? Color(light: Color(hex: 0x2E7D32), dark: Color(hex: 0x81C784))
                     : Color(light: Color(hex: 0xC62828), dark: Color(hex: 0xEF9A9A))
    }

    static func pretty(_ s: String?) -> String? {
        guard let s, !s.isEmpty else { return nil }
        return s.prefix(1).uppercased() + s.dropFirst()
    }
}

/// Calm row surface with a hover highlight (no glass: content layer).
struct DashRowSurface: ViewModifier {
    var dimmed = false
    @State private var hover = false
    func body(content: Content) -> some View {
        content
            .padding(.horizontal, 14).padding(.vertical, 11)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(hover ? AnyShapeStyle(.background.tertiary) : AnyShapeStyle(.background.secondary), in: .rect(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(.separator.opacity(0.5), lineWidth: 0.5))
            .opacity(dimmed ? 0.55 : 1)
            .contentShape(.rect(cornerRadius: 14))
            .onHover { hover = $0 }
            .animation(.smooth(duration: 0.15), value: hover)
    }
}

extension View {
    func dashRow(dimmed: Bool = false) -> some View { modifier(DashRowSurface(dimmed: dimmed)) }
}
