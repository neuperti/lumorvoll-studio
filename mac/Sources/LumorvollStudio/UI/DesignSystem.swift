import SwiftUI

// Shared building blocks. Liquid Glass rule of thumb (Apple HIG, macOS 26): glass belongs to the
// navigation/control layer that floats above content (toolbars, sidebars, floating action bars, chips),
// never to the content itself (lists, cards, charts). Content sits on calm surfaces; glass floats on top.

// MARK: - Platform glyphs

/// Brand glyph of a platform (template image from the asset catalog), tinted in the platform colour.
struct PlatformGlyph: View {
    let key: String
    var size: CGFloat = 16
    var tinted = true
    /// Overrides the tint (e.g. white on a platform-coloured badge).
    var color: Color? = nil

    var body: some View {
        // stats.json writes "youtube shorts" where the server writes "youtube".
        let k = Platform.hasGlyph(key) ? key : PostMatch.platform(key)
        Group {
            if Platform.hasGlyph(k) {
                Image("glyph-\(k)").resizable().renderingMode(.template).scaledToFit()
            } else {
                Image(systemName: "circle.dashed").resizable().scaledToFit()
            }
        }
        .frame(width: size, height: size)
        .foregroundStyle(color ?? (tinted ? Platform.color(k) : Color.primary))
        .accessibilityLabel(Platform.name(k))
    }
}

/// A row of platform glyphs.
struct PlatformRow: View {
    let keys: [String]
    var size: CGFloat = 14
    var body: some View {
        HStack(spacing: 5) {
            ForEach(keys, id: \.self) { PlatformGlyph(key: $0, size: size) }
        }
    }
}

// MARK: - Surfaces

/// A calm content card: no glass, just a soft filled rounded rectangle that adapts to light/dark.
struct Card<Content: View>: View {
    var padding: CGFloat = 16
    @ViewBuilder var content: Content
    var body: some View {
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(.background.secondary, in: .rect(cornerRadius: 18))
            .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(.separator.opacity(0.6), lineWidth: 0.5))
    }
}

/// A big number with a label, an optional change line and an SF Symbol.
struct StatTile: View {
    let label: String
    let value: String
    var detail: String? = nil
    var symbol: String? = nil
    var tint: Color = Brand.teal

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                if let symbol { Image(systemName: symbol).foregroundStyle(tint) }
                Text(label).foregroundStyle(.secondary)
            }
            .font(.callout)
            Text(value)
                .font(.system(size: 30, weight: .semibold, design: .rounded))
                .monospacedDigit()
                .contentTransition(.numericText())
            if let detail {
                Text(detail).font(.caption).foregroundStyle(Brand.tealText)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.background.secondary, in: .rect(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(.separator.opacity(0.6), lineWidth: 0.5))
    }
}

/// Soft brand-coloured ambience behind a screen, so the floating glass above it has something to refract.
/// Kept subtle so text contrast never suffers.
struct AmbientBackground: View {
    @Environment(\.colorScheme) private var scheme
    var body: some View {
        let a = scheme == .dark ? 0.30 : 0.16
        MeshGradient(width: 3, height: 3, points: [
            [0, 0], [0.5, 0], [1, 0],
            [0, 0.5], [0.6, 0.45], [1, 0.5],
            [0, 1], [0.5, 1], [1, 1]
        ], colors: [
            Brand.teal.opacity(a), .clear, Brand.pink.opacity(a * 0.7),
            .clear, Brand.teal.opacity(a * 0.35), .clear,
            Brand.deep.opacity(a * 0.6), .clear, Brand.teal.opacity(a * 0.5)
        ])
        .ignoresSafeArea()
        .allowsHitTesting(false)
    }
}

/// A large page header: title, subtitle and trailing accessory, on top of the ambience.
struct PageHeader<Accessory: View>: View {
    let title: String
    var subtitle: String? = nil
    @ViewBuilder var accessory: Accessory
    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.system(size: 28, weight: .bold, design: .rounded))
                if let subtitle { Text(subtitle).foregroundStyle(.secondary) }
            }
            Spacer()
            accessory
        }
    }
}

extension PageHeader where Accessory == EmptyView {
    init(title: String, subtitle: String? = nil) { self.init(title: title, subtitle: subtitle) { EmptyView() } }
}

// MARK: - Glass controls

/// A floating Liquid Glass capsule of filter chips. Selected chip is tinted; chips morph between states.
/// Lays its children out left to right and wraps onto a new line when the width runs out (filter chips, Android 2.27).
struct FlowLayout: Layout {
    var spacing: CGFloat = 6
    var lineSpacing: CGFloat = 6

    private func rows(_ maxWidth: CGFloat, _ subviews: Subviews) -> [[(Int, CGSize)]] {
        var rows: [[(Int, CGSize)]] = [[]]
        var x: CGFloat = 0
        for (i, v) in subviews.enumerated() {
            let size = v.sizeThatFits(.unspecified)
            if !rows[rows.count - 1].isEmpty && x + size.width > maxWidth {
                rows.append([])
                x = 0
            }
            rows[rows.count - 1].append((i, size))
            x += size.width + spacing
        }
        return rows
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        let rs = rows(maxWidth, subviews)
        var width: CGFloat = 0
        var height: CGFloat = 0
        for (n, r) in rs.enumerated() {
            let w = r.map(\.1.width).reduce(0, +) + spacing * CGFloat(max(r.count - 1, 0))
            width = max(width, w)
            height += (r.map(\.1.height).max() ?? 0) + (n > 0 ? lineSpacing : 0)
        }
        return CGSize(width: maxWidth.isFinite ? min(width, maxWidth) : width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var y = bounds.minY
        for r in rows(bounds.width, subviews) {
            let h = r.map(\.1.height).max() ?? 0
            var x = bounds.minX
            for (i, size) in r {
                subviews[i].place(at: CGPoint(x: x, y: y + (h - size.height) / 2), proposal: ProposedViewSize(size))
                x += size.width + spacing
            }
            y += h + lineSpacing
        }
    }
}

struct GlassChips<T: Hashable>: View {
    let options: [T]
    @Binding var selection: T
    let label: (T) -> String
    var symbol: (T) -> String? = { _ in nil }
    var disabled: (T) -> Bool = { _ in false }
    @Namespace private var ns

    init(options: [T], selection: Binding<T>, symbol: @escaping (T) -> String? = { _ in nil },
         disabled: @escaping (T) -> Bool = { _ in false }, label: @escaping (T) -> String) {
        self.options = options
        self._selection = selection
        self.symbol = symbol
        self.disabled = disabled
        self.label = label
    }

    var body: some View {
        GlassEffectContainer(spacing: 6) {
            FlowLayout(spacing: 6) {
                ForEach(options, id: \.self) { opt in
                    let on = opt == selection
                    Button {
                        withAnimation(.smooth(duration: 0.3)) { selection = opt }
                    } label: {
                        HStack(spacing: 5) {
                            if let s = symbol(opt) { Image(systemName: s) }
                            Text(label(opt))
                        }
                        .font(.callout.weight(on ? .semibold : .regular))
                        .padding(.horizontal, 12).padding(.vertical, 6)
                    }
                    .buttonStyle(.plain)
                    .disabled(disabled(opt))
                    .opacity(disabled(opt) ? 0.4 : 1)
                    .glassEffect(on ? .regular.tint(Brand.teal.opacity(0.55)) : .regular, in: .capsule)
                    .glassEffectID(String(describing: opt), in: ns)
                }
            }
        }
        .swipeSteps(options, selection: $selection)
    }
}

/// Floating action bar for multi-selection (like the Android app's Signal-style bar), in Liquid Glass.
struct SelectionBar<Actions: View>: View {
    let count: Int
    let onClose: () -> Void
    @ViewBuilder var actions: Actions

    var body: some View {
        GlassEffectContainer(spacing: 10) {
            HStack(spacing: 10) {
                HStack(spacing: 8) {
                    Button(action: onClose) { Image(systemName: "xmark") }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Clear selection")
                    Text("\(count) selected").font(.callout.weight(.semibold)).monospacedDigit()
                }
                .padding(.horizontal, 14).padding(.vertical, 9)
                .glassEffect(.regular, in: .capsule)
                HStack(spacing: 4) { actions }
                    .padding(.horizontal, 8).padding(.vertical, 5)
                    .glassEffect(.regular, in: .capsule)
            }
        }
        .padding(.bottom, 18)
        .transition(.move(edge: .bottom).combined(with: .opacity))
    }
}

/// One icon+label action inside `SelectionBar`.
struct BarAction: View {
    let title: String
    let symbol: String
    var role: ButtonRole? = nil
    let action: () -> Void
    var body: some View {
        Button(role: role, action: action) {
            Label(title, systemImage: symbol).labelStyle(.titleAndIcon).padding(.horizontal, 8).padding(.vertical, 4)
        }
        .buttonStyle(.plain)
        .foregroundStyle(role == .destructive ? Color.red : Color.primary)
    }
}

// MARK: - Loading / empty / error

/// Common states of a screen's data.
enum LoadState: Equatable {
    case idle, loading, loaded, failed(String)
}

/// Shown instead of content when there is no key yet.
struct ConnectServerView: View {
    @Environment(\.openSettings) private var openSettings
    var body: some View {
        ContentUnavailableView {
            Label("Connect your server", systemImage: "key.horizontal")
        } description: {
            Text("Paste the app key (stu_app_…) in Settings to load this from lumorvoll-studio.luca.science.")
        } actions: {
            Button("Open Settings") { openSettings() }.buttonStyle(.glassProminent)
        }
    }
}

/// A slim error banner with a retry button, floating in glass at the top of a screen.
struct ErrorBanner: View {
    let message: String
    var retry: (() -> Void)? = nil
    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
            Text(message).lineLimit(2)
            Spacer(minLength: 8)
            if let retry { Button("Retry", action: retry).buttonStyle(.glass) }
        }
        .padding(.horizontal, 14).padding(.vertical, 10)
        .glassEffect(.regular.tint(.orange.opacity(0.15)), in: .rect(cornerRadius: 14))
        .padding(.horizontal, 16).padding(.top, 8)
    }
}

/// Placeholder rows while loading.
struct SkeletonList: View {
    var rows = 8
    var body: some View {
        VStack(spacing: 10) {
            ForEach(0..<rows, id: \.self) { _ in
                RoundedRectangle(cornerRadius: 12).fill(.quaternary).frame(height: 54)
            }
        }
        .padding()
        .redacted(reason: .placeholder)
        .phaseAnimator([0.45, 1.0]) { v, phase in v.opacity(phase) } animation: { _ in .easeInOut(duration: 0.9) }
    }
}

/// SF Symbol of the "All" chip at the left of every filter row (Σ).
let allChipSymbol = "sum"

// MARK: - Layout

/// List column on the left, detail on the right. The list column has one width shared by every section:
/// it never changes on its own, the user drags the divider to resize it, and the width is remembered.
/// (`listWidth` is ignored; kept so call sites still compile.)
struct MasterDetail<ListContent: View, Detail: View>: View {
    var listWidth: CGFloat = 0
    @ViewBuilder var list: ListContent
    @ViewBuilder var detail: Detail

    static var defaultWidth: Double { 480 }
    static var minWidth: Double { 300 }
    static var maxWidth: Double { 720 }
    static var minDetail: Double { 420 }

    @AppStorage("listColumnWidth") private var stored: Double = MasterDetail.defaultWidth
    @State private var dragStart: Double?
    @State private var live: Double?

    var body: some View {
        GeometryReader { geo in
            let upper = max(Self.minWidth, min(Self.maxWidth, geo.size.width - Self.minDetail))
            let w = min(max(live ?? stored, Self.minWidth), upper)
            HStack(spacing: 0) {
                list
                    .frame(width: w)
                    .frame(maxHeight: .infinity)
                ColumnDivider { translation in
                    if dragStart == nil { dragStart = w }
                    live = min(max(dragStart! + translation, Self.minWidth), upper)
                } onEnd: {
                    if let live { stored = live.rounded() }
                    live = nil; dragStart = nil
                } onReset: {
                    stored = Self.defaultWidth
                }
                .zIndex(1)
                detail
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .frame(minWidth: Self.minWidth + Self.minDetail)
    }
}

/// A hairline between list and detail with a wider invisible handle: drag to resize, double-click to reset.
private struct ColumnDivider: View {
    let onDrag: (Double) -> Void
    let onEnd: () -> Void
    let onReset: () -> Void

    var body: some View {
        Rectangle()
            .fill(.separator)
            .frame(width: 1)
            .frame(maxHeight: .infinity)
            .overlay {
                Color.clear
                    .frame(width: 10)
                    .contentShape(.rect)
                    .pointerStyle(.columnResize)
                    .gesture(
                        DragGesture(minimumDistance: 1, coordinateSpace: .global)
                            .onChanged { onDrag($0.translation.width) }
                            .onEnded { _ in onEnd() }
                    )
                    .onTapGesture(count: 2) { onReset() }
                    .help("Drag to resize. Double-click to reset.")
            }
    }
}

// MARK: - Links

extension View {
    /// Opens a URL string in the default browser.
    func openURLString(_ s: String?, with openURL: OpenURLAction) {
        guard let s, let u = URL(string: s) else { return }
        openURL(u)
    }
}
