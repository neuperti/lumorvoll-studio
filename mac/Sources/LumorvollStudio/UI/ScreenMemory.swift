import SwiftUI

/// What a screen should still have when you come back to it from another sidebar section (the screen view
/// itself is rebuilt on every switch): its scroll offsets and remembered values (filter, sort, selection).
@MainActor
final class ScreenMemory {
    static let shared = ScreenMemory()
    var offsets: [String: CGFloat] = [:]
    var values: [String: Any] = [:]
}

/// `@State` that survives a sidebar switch: starts from the last value stored under `key`.
@MainActor @propertyWrapper
struct Remembered<Value>: DynamicProperty {
    private let key: String
    @State private var value: Value

    init(wrappedValue: Value, _ key: String) {
        self.key = key
        _value = State(initialValue: (ScreenMemory.shared.values[key] as? Value) ?? wrappedValue)
    }

    var wrappedValue: Value {
        get { value }
        nonmutating set {
            value = newValue
            ScreenMemory.shared.values[key] = newValue
        }
    }

    var projectedValue: Binding<Value> {
        let key = self.key
        let state = $value
        return Binding(get: { state.wrappedValue }, set: {
            state.wrappedValue = $0
            ScreenMemory.shared.values[key] = $0
        })
    }
}

/// Keeps a list's scroll offset under `key` and puts it back when the list is shown again (once `ready`,
/// i.e. its rows are there). Works on the list's own NSScrollView, which `List` and `ScrollView` both use on
/// the Mac; SwiftUI's scrollPosition doesn't move a `List`. Selecting, refreshing and polling don't touch it.
private struct RememberScroll: ViewModifier {
    let key: String
    let ready: Bool

    func body(content: Content) -> some View {
        content.background { ScrollProbe(key: key, ready: ready).allowsHitTesting(false) }
    }
}

private struct ScrollProbe: NSViewRepresentable {
    let key: String
    let ready: Bool

    func makeNSView(context: Context) -> ScrollProbeView { ScrollProbeView() }

    func updateNSView(_ v: ScrollProbeView, context: Context) {
        if v.key != key {
            // Another filter: its own remembered offset.
            v.key = key
            v.restored = false
        }
        v.ready = ready
        v.attachSoon()
    }

    static func dismantleNSView(_ v: ScrollProbeView, coordinator: ()) { v.detach() }
}

final class ScrollProbeView: NSView {
    var key = ""
    var ready = false
    var restored = false
    private weak var scroll: NSScrollView?
    private var observer: NSObjectProtocol?
    private var pending = false

    override func hitTest(_ point: NSPoint) -> NSView? { nil }

    override func viewDidMoveToWindow() {
        super.viewDidMoveToWindow()
        if window == nil { detach() } else { attachSoon() }
    }

    func attachSoon() {
        guard !pending else { return }
        pending = true
        DispatchQueue.main.async { [weak self] in
            self?.pending = false
            self?.attach()
            self?.restoreIfReady()
        }
    }

    func detach() {
        if let observer { NotificationCenter.default.removeObserver(observer) }
        observer = nil
        scroll = nil
    }

    /// The scroll view this probe sits behind: the NSScrollView nearby whose frame matches the probe's.
    private func attach() {
        guard scroll == nil, window != nil else { return }
        let mine = convert(bounds, to: nil)
        guard mine.width > 10, mine.height > 10 else { return }
        var found: NSScrollView?
        if let root = window?.contentView?.superview ?? window?.contentView { found = Self.match(in: root, frame: mine) }
        guard let s = found else { return }
        scroll = s
        let clip = s.contentView
        clip.postsBoundsChangedNotifications = true
        observer = NotificationCenter.default.addObserver(forName: NSView.boundsDidChangeNotification, object: clip,
                                                          queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.record() }
        }
    }

    private static func match(in root: NSView, frame: NSRect) -> NSScrollView? {
        var best: (NSScrollView, CGFloat)?
        var stack: [NSView] = [root]
        var seen = 0
        while let v = stack.popLast(), seen < 4000 {
            seen += 1
            if let s = v as? NSScrollView, s.window != nil {
                let f = s.convert(s.bounds, to: nil)
                let inter = f.intersection(frame)
                // Lists reach under the sidebar and toolbar, so the probe's frame lies inside theirs:
                // take the smallest scroll view that covers (nearly) all of the probe.
                if !inter.isNull {
                    let covered = (inter.width * inter.height) / max(frame.width * frame.height, 1)
                    let area = f.width * f.height
                    if covered > 0.9, area < (best?.1 ?? .infinity) { best = (s, area) }
                }
                continue
            }
            stack.append(contentsOf: v.subviews)
        }
        return best?.0
    }

    private func record() {
        guard restored, let clip = scroll?.contentView else { return }
        ScreenMemory.shared.offsets[key] = clip.bounds.origin.y
    }

    private func restoreIfReady() {
        guard ready, !restored, let s = scroll else { return }
        guard let y = ScreenMemory.shared.offsets[key] else { restored = true; return }
        let clip = s.contentView
        let top = -s.contentInsets.top
        guard y > top + 1 else { restored = true; return }
        // Rows may still be laying out: try again a few times until the list is tall enough.
        func attempt(_ n: Int) {
            let maxY = (s.documentView?.frame.height ?? 0) - clip.bounds.height
            if maxY >= y || n == 0 {
                clip.scroll(to: NSPoint(x: clip.bounds.origin.x, y: min(y, max(maxY, top))))
                s.reflectScrolledClipView(clip)
                restored = true
            } else {
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.08) { [weak self] in
                    guard self != nil else { return }
                    attempt(n - 1)
                }
            }
        }
        attempt(8)
    }
}

extension View {
    /// Remembers this list's scroll position across sidebar switches (see `RememberScroll`).
    func rememberScroll(_ key: String, ready: Bool) -> some View {
        modifier(RememberScroll(key: key, ready: ready))
    }
}

extension ContentStore { static let shared = ContentStore() }
extension HistoryStore { static let shared = HistoryStore() }
extension CommentsStore { static let shared = CommentsStore() }
extension IdeasStore { static let shared = IdeasStore() }
extension GigsStore { static let shared = GigsStore() }
extension FormatsStore { static let shared = FormatsStore() }
