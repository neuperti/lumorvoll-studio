import SwiftUI
import AppKit

// Two-finger trackpad swipes that step through a row of filters, like swiping between tabs on Android.
// One local scroll-wheel monitor serves every swipe area; the innermost area under the pointer wins,
// so swiping over a chip row inside a list column steps that chip row. Events are never swallowed:
// vertical scrolling keeps working, and a swipe only fires for a clearly horizontal trackpad gesture.

@MainActor
private final class SwipeCenter {
    static let shared = SwipeCenter()

    private final class Entry {
        weak var view: SwipeAreaView?
        init(_ v: SwipeAreaView) { view = v }
    }
    private var entries: [Entry] = []
    private var monitor: Any?

    // State of the gesture in progress.
    private weak var target: SwipeAreaView?
    private var dx: CGFloat = 0
    private var dy: CGFloat = 0
    private var fired = false

    /// Horizontal travel (points) before a swipe counts, and how much it must dominate vertical travel.
    private let threshold: CGFloat = 50
    private let dominance: CGFloat = 1.6

    func register(_ v: SwipeAreaView) {
        entries.removeAll { $0.view == nil || $0.view === v }
        entries.append(Entry(v))
        if monitor == nil {
            monitor = NSEvent.addLocalMonitorForEvents(matching: .scrollWheel) { [weak self] e in
                MainActor.assumeIsolated { self?.handle(e) }
                return e
            }
        }
    }

    func unregister(_ v: SwipeAreaView) {
        entries.removeAll { $0.view == nil || $0.view === v }
        if target === v { target = nil }
    }

    private func handle(_ e: NSEvent) {
        // Trackpad only; ignore the momentum (coasting) part of a gesture.
        guard e.hasPreciseScrollingDeltas, e.momentumPhase.isEmpty else { return }
        if e.phase.contains(.began) || e.phase.contains(.mayBegin) {
            target = area(at: e)
            dx = 0; dy = 0; fired = false
            return
        }
        if e.phase.contains(.ended) || e.phase.contains(.cancelled) {
            target = nil; fired = false
            return
        }
        guard e.phase.contains(.changed), !fired, let t = target else { return }
        // Fingers moving left = next filter, whatever the "natural scrolling" setting.
        let finger = e.isDirectionInvertedFromDevice ? e.scrollingDeltaX : -e.scrollingDeltaX
        dx += finger
        dy += abs(e.scrollingDeltaY)
        if abs(dx) > threshold && abs(dx) > dy * dominance {
            fired = true
            t.onSwipe?(dx < 0 ? 1 : -1)
        }
    }

    /// The smallest registered area under the event's pointer, in the event's window.
    private func area(at e: NSEvent) -> SwipeAreaView? {
        guard let w = e.window else { return nil }
        var best: (SwipeAreaView, CGFloat)?
        for entry in entries {
            guard let v = entry.view, v.window === w, !v.isHiddenOrHasHiddenAncestor else { continue }
            let p = v.convert(e.locationInWindow, from: nil)
            guard v.bounds.contains(p) else { continue }
            let a = v.bounds.width * v.bounds.height
            if best == nil || a < best!.1 { best = (v, a) }
        }
        return best?.0
    }
}

/// Invisible view that marks a swipe area. Transparent to clicks.
final class SwipeAreaView: NSView {
    var onSwipe: ((Int) -> Void)?

    override func hitTest(_ point: NSPoint) -> NSView? { nil }

    override func viewDidMoveToWindow() {
        super.viewDidMoveToWindow()
        if window != nil { SwipeCenter.shared.register(self) } else { SwipeCenter.shared.unregister(self) }
    }
}

private struct SwipeArea: NSViewRepresentable {
    let onSwipe: (Int) -> Void
    func makeNSView(context: Context) -> SwipeAreaView {
        let v = SwipeAreaView()
        v.onSwipe = onSwipe
        return v
    }
    func updateNSView(_ v: SwipeAreaView, context: Context) { v.onSwipe = onSwipe }
    static func dismantleNSView(_ v: SwipeAreaView, coordinator: ()) {
        MainActor.assumeIsolated { SwipeCenter.shared.unregister(v) }
    }
}

extension View {
    /// Two-finger horizontal trackpad swipes over this view step `selection` through `options`
    /// (fingers left = next). Stops at the ends with a soft haptic bump.
    func swipeFilters<T: Hashable>(_ options: [T], selection: Binding<T>) -> some View {
        background {
            SwipeArea { step in
                let haptics = NSHapticFeedbackManager.defaultPerformer
                guard let i = options.firstIndex(of: selection.wrappedValue) else {
                    if let first = options.first { withAnimation(.smooth(duration: 0.3)) { selection.wrappedValue = first } }
                    return
                }
                let j = i + step
                guard options.indices.contains(j) else {
                    haptics.perform(.generic, performanceTime: .now)
                    return
                }
                haptics.perform(.alignment, performanceTime: .now)
                withAnimation(.smooth(duration: 0.3)) { selection.wrappedValue = options[j] }
            }
        }
    }
}
