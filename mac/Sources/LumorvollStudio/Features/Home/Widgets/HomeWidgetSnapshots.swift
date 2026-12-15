import SwiftUI
import AppKit
import WidgetKit
import StudioWidgetShared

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
        // Normal cells, and the smallest the board shrinks to (wide and low) to fit the window.
        for (cell, suffix) in [(CGSize(width: 170, height: 170), ""), (CGSize(width: 190, height: HomeWidgetGrid.minHeight), "-min")] {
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
                                    HomeWidgetView(item: HomeWidgetItem(kind: kind, size: s), size: s, data: st.1)
                                        .frame(width: f.width, height: f.height)
                                        .environment(\.homeWidgetGlass, st.2)
                                        .environment(\.homeWidgetLow, cell.height < 150)
                                }
                            }
                        }
                    }
                }
                .padding(24)
                .background(LinearGradient(colors: scheme == .dark ? [Color(hex: 0x1C2A2A), Color(hex: 0x2A1E2E)] : [Color(hex: 0xE6F2F0), Color(hex: 0xF1E6F0)],
                                           startPoint: .topLeading, endPoint: .bottomTrailing))
                write(sheet, scheme: scheme, model: model, to: folder.appendingPathComponent("\(kind.rawValue)\(suffix)-\(tag).png"))
            }
            if !suffix.isEmpty { continue }
            for cols in [2, 4, 6] {
                let w = CGFloat(cols) * cell.width + CGFloat(cols - 1) * HomeWidgetGrid.gap
                let board = HomeWidgetBoard(data: live, width: w)
                    .padding(24)
                    .background(scheme == .dark ? Color(hex: 0x1C2424) : Color(hex: 0xEEF3F2))
                write(board, scheme: scheme, model: model, to: folder.appendingPathComponent("board-\(cols)col-\(tag).png"))
            }
        }
        }
        desktop(folder: folder, model: model)
        try? "done".write(to: folder.appendingPathComponent("DONE"), atomically: true, encoding: .utf8)
    }

    /// The desktop (WidgetKit) widgets from the snapshot file, every family, light and dark; the second row
    /// imitates the glass style (no brand background, white text on a dark wallpaper).
    private static func desktop(folder: URL, model: AppModel) {
        let snap = StudioWidgetStore.read()
        let sizes: [WidgetFamily: CGSize] = [.systemSmall: CGSize(width: 170, height: 170), .systemMedium: CGSize(width: 364, height: 170),
                                             .systemLarge: CGSize(width: 364, height: 382), .systemExtraLarge: CGSize(width: 768, height: 382)]
        for scheme in [ColorScheme.light, .dark] {
            for kind in StudioWidgetKind.allCases {
                let sheet = VStack(alignment: .leading, spacing: 18) {
                    Text(kind.displayName).font(.title2.bold())
                    ForEach([false, true], id: \.self) { glass in
                        HStack(alignment: .top, spacing: 24) {
                            ForEach(kind.families, id: \.self) { f in
                                let sz = sizes[f] ?? CGSize(width: 170, height: 170)
                                StudioWidgetContent(kind: kind, family: f, snapshot: snap, now: .now, links: false)
                                    .padding(16)
                                    .frame(width: sz.width, height: sz.height)
                                    .background {
                                        if glass { RoundedRectangle(cornerRadius: 22).fill(.ultraThinMaterial) }
                                        else { StudioWidgetBackground().clipShape(.rect(cornerRadius: 22)) }
                                    }
                            }
                        }
                    }
                }
                .padding(24)
                .background(LinearGradient(colors: [Color(hex: 0x2B5876), Color(hex: 0x4E4376)], startPoint: .topLeading, endPoint: .bottomTrailing))
                write(sheet, scheme: scheme, model: model, to: folder.appendingPathComponent("desktop-\(kind.rawValue)-\(scheme == .dark ? "dark" : "light").png"))
            }
        }
    }

    private static func write(_ view: some View, scheme: ColorScheme, model: AppModel, to url: URL) {
        let r = ImageRenderer(content: view.environment(model).environment(\.colorScheme, scheme))
        r.scale = 1.5
        guard let cg = r.cgImage else { return }
        let rep = NSBitmapImageRep(cgImage: cg)
        if let png = rep.representation(using: .png, properties: [:]) { try? png.write(to: url) }
    }
}
