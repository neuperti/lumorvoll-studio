import SwiftUI
import AppKit

// Two-finger trackpad swipes through a row of filters, like swiping between tabs on Android.
//
// Each trackpad gesture is locked to one direction after the first few points of movement: mostly sideways
// (anything flatter than ~48°) becomes a filter swipe, anything steeper stays a normal scroll. While a gesture
// is locked sideways, its scroll events are swallowed before they reach the list (so the list does not scroll
// up or down at the same time), and the content follows the fingers. On release it either moves on to the
// next filter (far enough or fast enough) or springs back.
//
// Two kinds of area:
// - pager (`swipeFilters`): a list column or page. The part marked `pagerPage()` slides with the fingers.
// - steps (`swipeSteps`): a chip row on its own; one step per gesture, no sliding.
// A pager under the pointer wins over chip rows inside it; otherwise the smallest area wins.

@MainActor
private final class SwipeCenter {
    static let shared = SwipeCenter()

    private final class Entry {
        weak var view: SwipeAreaView?
        init(_ v: SwipeAreaView) { view = v }
    }
    private var entries: [Entry] = []
    private var monitor: Any?

    private enum Lock { case undecided, horizontal, vertical }

    // Gesture in progress.
    private weak var target: SwipeAreaView?
    private var lock = Lock.undecided
    private var dx: CGFloat = 0
    private var dy: CGFloat = 0
    private var samples: [(t: TimeInterval, dx: CGFloat)] = []
    private var swallowMomentum = false

    /// Movement (points) before the direction is decided, and how flat a gesture must be to count as sideways
    /// (|dx| > |dy| * ratio; 0.9 ≈ up to 48° from horizontal).
    private let decideAfter: CGFloat = 7
    private let ratio: CGFloat = 0.9

    func register(_ v: SwipeAreaView) {
        entries.removeAll { $0.view == nil || $0.view === v }
        entries.append(Entry(v))
        if monitor == nil {
            monitor = NSEvent.addLocalMonitorForEvents(matching: .scrollWheel) { e in
                // Local monitors run on the main thread.
                nonisolated(unsafe) let event = e
                nonisolated(unsafe) var out: NSEvent? = e
                MainActor.assumeIsolated { out = SwipeCenter.shared.handle(event) }
                return out
            }
        }
    }

    func unregister(_ v: SwipeAreaView) {
        entries.removeAll { $0.view == nil || $0.view === v }
        if target === v { target = nil; lock = .undecided }
    }

    private func handle(_ e: NSEvent) -> NSEvent? {
        guard e.hasPreciseScrollingDeltas else { return e }

        // Momentum after a sideways gesture must not scroll the list either.
        if !e.momentumPhase.isEmpty {
            guard swallowMomentum else { return e }
            if e.momentumPhase.contains(.ended) || e.momentumPhase.contains(.cancelled) { swallowMomentum = false }
            return nil
        }

        if e.phase.contains(.mayBegin) || e.phase.contains(.began) {
            if e.phase.contains(.mayBegin) || lock == .undecided {
                if lock == .horizontal { target?.end(dx: dx, velocity: 0) }
                target = area(at: e)
                lock = .undecided
                dx = 0; dy = 0; samples = []
                swallowMomentum = false
            }
            return e
        }

        if e.phase.contains(.ended) || e.phase.contains(.cancelled) {
            defer { target = nil; lock = .undecided; samples = [] }
            guard lock == .horizontal else { return e }
            let v = velocity()
            target?.end(dx: dx, velocity: v)
            swallowMomentum = true
            return e   // lets the list below close its (empty) gesture
        }

        guard e.phase.contains(.changed), let t = target else { return e }
        // Fingers moving left = negative, whatever the "natural scrolling" setting.
        let fx = e.isDirectionInvertedFromDevice ? e.scrollingDeltaX : -e.scrollingDeltaX
        let fy = e.scrollingDeltaY
        dx += fx; dy += fy
        samples.append((e.timestamp, dx))
        samples.removeAll { e.timestamp - $0.t > 0.12 }

        switch lock {
        case .vertical:
            return e
        case .undecided:
            guard hypot(dx, dy) >= decideAfter else { return e }
            if abs(dx) > abs(dy) * ratio {
                lock = .horizontal
                stopSidewaysBounce(at: e)
                t.begin()
                t.change(dx: dx)
                return nil
            }
            lock = .vertical
            return e
        case .horizontal:
            t.change(dx: dx)
            return nil   // swallowed: the list must not scroll or bounce while the page follows the fingers
        }
    }

    /// Points per second over the last ~0.1 s.
    private func velocity() -> CGFloat {
        guard let first = samples.first, let last = samples.last, last.t - first.t > 0.005 else { return 0 }
        return (last.dx - first.dx) / CGFloat(last.t - first.t)
    }

    /// Lists have no sideways content, but their scroll view still rubber-bands sideways; switch that off
    /// for the scroll view under the pointer.
    private func stopSidewaysBounce(at e: NSEvent) {
        guard let root = e.window?.contentView else { return }
        var v = root.hitTest(root.convert(e.locationInWindow, from: nil))
        while let cur = v {
            if let sv = cur as? NSScrollView {
                if sv.documentView.map({ $0.frame.width <= sv.contentSize.width + 1 }) ?? true {
                    sv.horizontalScrollElasticity = .none
                }
                return
            }
            v = cur.superview
        }
    }

    /// The area under the event's pointer: the smallest pager if any, else the smallest chip row.
    private func area(at e: NSEvent) -> SwipeAreaView? {
        guard let w = e.window else { return nil }
        var best: (SwipeAreaView, CGFloat)?
        for entry in entries {
            guard let v = entry.view, v.window === w, !v.isHiddenOrHasHiddenAncestor else { continue }
            let p = v.convert(e.locationInWindow, from: nil)
            guard v.bounds.contains(p) else { continue }
            let a = v.bounds.width * v.bounds.height
            if let b = best {
                if v.isPager != b.0.isPager { if v.isPager { best = (v, a) } }
                else if a < b.1 { best = (v, a) }
            } else {
                best = (v, a)
            }
        }
        return best?.0
    }
}

/// Invisible view that marks a swipe area. Transparent to clicks.
final class SwipeAreaView: NSView {
    var isPager = false
    var onBegin: () -> Void = {}
    var onChange: (CGFloat) -> Void = { _ in }
    var onEnd: (CGFloat, CGFloat) -> Void = { _, _ in }

    func begin() { onBegin() }
    func change(dx: CGFloat) { onChange(dx) }
    func end(dx: CGFloat, velocity: CGFloat) { onEnd(dx, velocity) }

    override func hitTest(_ point: NSPoint) -> NSView? { nil }

    override func viewDidMoveToWindow() {
        super.viewDidMoveToWindow()
        if window != nil { SwipeCenter.shared.register(self) } else { SwipeCenter.shared.unregister(self) }
    }
}

private struct SwipeArea: NSViewRepresentable {
    var isPager: Bool
    var onBegin: () -> Void
    var onChange: (CGFloat) -> Void
    var onEnd: (CGFloat, CGFloat) -> Void

    func makeNSView(context: Context) -> SwipeAreaView {
        let v = SwipeAreaView()
        updateNSView(v, context: context)
        return v
    }
    func updateNSView(_ v: SwipeAreaView, context: Context) {
        v.isPager = isPager
        v.onBegin = onBegin
        v.onChange = onChange
        v.onEnd = onEnd
    }
    static func dismantleNSView(_ v: SwipeAreaView, coordinator: ()) {
        SwipeCenter.shared.unregister(v)
    }
}

// MARK: - Pager (content follows the fingers)

extension EnvironmentValues {
    @Entry var pagerOffset: CGFloat = 0
    @Entry var pagerWidth: CGFloat = 400
}

private struct SwipePager<T: Hashable>: ViewModifier {
    let options: [T]
    @Binding var selection: T
    @State private var offset: CGFloat = 0
    @State private var width: CGFloat = 400
    @State private var settling = false
    @State private var lastDx: CGFloat = 0
    @State private var tick = 0

    private func neighbour(_ step: Int) -> T? {
        guard let i = options.firstIndex(of: selection) else { return options.first }
        let j = i + step
        return options.indices.contains(j) ? options[j] : nil
    }

    func body(content: Content) -> some View {
        content
            .environment(\.pagerOffset, offset)
            .environment(\.pagerWidth, width)
            .clipped()
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = max($0, 1) }
            .background {
                SwipeArea(isPager: true, onBegin: {}, onChange: change, onEnd: end)
            }
            .onChange(of: selection) { _, _ in
                // Chosen by a chip tap: never leave the page half-way.
                if !settling && offset != 0 { withAnimation(.smooth(duration: 0.25)) { offset = 0 } }
            }
    }

    private func setOffset(_ x: CGFloat) {
        var t = Transaction(); t.disablesAnimations = true
        withTransaction(t) { offset = x }
    }

    private func change(_ dx: CGFloat) {
        guard !settling else { return }
        let step = dx < 0 ? 1 : -1
        // Rubber band at the first and last filter.
        setOffset(neighbour(step) == nil ? dx * 0.2 : dx)
        // Safety net: if the gesture's end never arrives, settle by itself after a short pause.
        lastDx = dx
        tick &+= 1
        let mine = tick
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) {
            if tick == mine && !settling && offset != 0 { end(lastDx, 0) }
        }
    }

    private func end(_ dx: CGFloat, _ v: CGFloat) {
        tick &+= 1
        guard !settling else { return }
        let step = dx < 0 ? 1 : -1
        // Where the swipe would land with its speed: a short flick counts as much as a long drag.
        let sameWay = v == 0 || (v < 0) == (dx < 0)
        let projected = abs(dx) + (sameWay ? abs(v) * 0.15 : 0)
        let commit = abs(dx) > 12 && projected > min(width * 0.2, 90)
        guard commit, let next = neighbour(step) else {
            if commit {
                NSHapticFeedbackManager.defaultPerformer.perform(.generic, performanceTime: .now)
            }
            withAnimation(.spring(duration: 0.3, bounce: 0.15)) { offset = 0 }
            return
        }
        settling = true
        NSHapticFeedbackManager.defaultPerformer.perform(.alignment, performanceTime: .now)
        let out: CGFloat = step > 0 ? -width : width
        withAnimation(.easeIn(duration: 0.12)) { offset = out }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.13) {
            selection = next
            setOffset(-out * 0.45)
            withAnimation(.smooth(duration: 0.28)) { offset = 0 }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { settling = false }
        }
    }
}

private struct PagerPage: ViewModifier {
    @Environment(\.pagerOffset) private var x
    @Environment(\.pagerWidth) private var w
    func body(content: Content) -> some View {
        content
            .offset(x: x)
            .opacity(1 - min(abs(x) / w, 1) * 0.6)
    }
}

// MARK: - Steps (chip rows)

private struct SwipeSteps<T: Hashable>: ViewModifier {
    let options: [T]
    @Binding var selection: T
    @State private var fired = false

    func body(content: Content) -> some View {
        content.background {
            SwipeArea(isPager: false, onBegin: { fired = false }, onChange: { dx in
                guard !fired, abs(dx) > 40 else { return }
                fired = true
                step(dx < 0 ? 1 : -1)
            }, onEnd: { _, _ in fired = false })
        }
    }

    private func step(_ s: Int) {
        let haptics = NSHapticFeedbackManager.defaultPerformer
        guard let i = options.firstIndex(of: selection) else {
            if let f = options.first { withAnimation(.smooth(duration: 0.3)) { selection = f } }
            return
        }
        let j = i + s
        guard options.indices.contains(j) else { haptics.perform(.generic, performanceTime: .now); return }
        haptics.perform(.alignment, performanceTime: .now)
        withAnimation(.smooth(duration: 0.3)) { selection = options[j] }
    }
}

extension View {
    /// Makes this list column (or page) swipeable through `options` with two fingers: the part marked
    /// `pagerPage()` follows the fingers and the filter changes on release (fingers left = next).
    func swipeFilters<T: Hashable>(_ options: [T], selection: Binding<T>) -> some View {
        modifier(SwipePager(options: options, selection: selection))
    }

    /// The content that slides during a `swipeFilters` swipe (the list, not the chips above it).
    func pagerPage() -> some View { modifier(PagerPage()) }

    /// A chip row on its own: one step per sideways swipe.
    func swipeSteps<T: Hashable>(_ options: [T], selection: Binding<T>) -> some View {
        modifier(SwipeSteps(options: options, selection: selection))
    }
}
