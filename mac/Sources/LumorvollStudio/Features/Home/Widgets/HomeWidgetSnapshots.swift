import SwiftUI
import AppKit

/// Test aid: started with LUMORVOLL_WIDGET_SNAPSHOTS=<folder>, the app renders every widget at every size it
/// supports (live data, empty, loading; light and dark) and the board at 2, 4 and 6 columns into PNGs there.
/// Does nothing in normal use.
@MainActor
enum HomeWidgetSnapshots {
    private static var done = false

    static func runIfAsked(data: () -> HomeWidgetData, loaded: Bool, model: AppModel) async {
        guard !done, loaded, let dir = ProcessInfo.processInfo.environment["LUMORVOLL_WIDGET_SNAPSHOTS"], !dir.isEmpty else { return }
        done = true
        try? await Task.sleep(for: .seconds(10))   // comments, live followers and the Apply next pick arrive
        let live = data()
        let empty = HomeWidgetData(now: live.now, today: live.today, loaded: true, connected: true)
        let loading = HomeWidgetData(now: live.now, today: live.today, loaded: false, connected: true)
        let folder = URL(fileURLWithPath: dir, isDirectory: true)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let cell = CGSize(width: 170, height: 170)

        for scheme in [ColorScheme.light, .dark] {
            let tag = scheme == .dark ? "dark" : "light"
            for kind in HomeWidgetKind.allCases {
                let states: [(String, HomeWidgetData, Bool)] = [("live", live, false), ("live, glass", live, true), ("empty", empty, false), ("loading", loading, false)]
                let sheet = VStack(alignment: .leading, spacing: 18) {
                    Text("\(kind.title) · \(kind.section.title)").font(.title2.bold())
                    ForEach(Array(states.enumerated()), id: \.offset) { _, st in
                        VStack(alignment: .leading, spacing: 6) {
                            Text(st.0).font(.caption).foregroundStyle(.secondary)
                            HStack(alignment: .top, spacing: 24) {
                                ForEach(kind.sizes) { s in
                                    let f = HomeWidgetGrid.frame(s, cell: cell)
                                    HomeWidgetView(item: HomeWidgetItem(kind: kind, size: s, glass: st.2), size: s, data: st.1)
                                        .frame(width: f.width, height: f.height)
                                }
                            }
                        }
                    }
                }
                .padding(24)
                .background(LinearGradient(colors: scheme == .dark ? [Color(hex: 0x1C2A2A), Color(hex: 0x2A1E2E)] : [Color(hex: 0xE6F2F0), Color(hex: 0xF1E6F0)],
                                           startPoint: .topLeading, endPoint: .bottomTrailing))
                write(sheet, scheme: scheme, model: model, to: folder.appendingPathComponent("\(kind.rawValue)-\(tag).png"))
            }
            for cols in [2, 4, 6] {
                let w = CGFloat(cols) * cell.width + CGFloat(cols - 1) * HomeWidgetGrid.gap
                let board = HomeWidgetBoard(data: live, width: w)
                    .padding(24)
                    .background(scheme == .dark ? Color(hex: 0x1C2424) : Color(hex: 0xEEF3F2))
                write(board, scheme: scheme, model: model, to: folder.appendingPathComponent("board-\(cols)col-\(tag).png"))
            }
        }
        try? "done".write(to: folder.appendingPathComponent("DONE"), atomically: true, encoding: .utf8)
    }

    private static func write(_ view: some View, scheme: ColorScheme, model: AppModel, to url: URL) {
        let r = ImageRenderer(content: view.environment(model).environment(\.colorScheme, scheme))
        r.scale = 1.5
        guard let cg = r.cgImage else { return }
        let rep = NSBitmapImageRep(cgImage: cg)
        if let png = rep.representation(using: .png, properties: [:]) { try? png.write(to: url) }
    }
}
