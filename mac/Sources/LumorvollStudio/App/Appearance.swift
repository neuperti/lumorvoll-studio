import SwiftUI
import AppKit

/// Light, dark or the Mac's own setting (pairs with Android 2.28). Stored under "appearance".
enum AppAppearance: String, CaseIterable, Identifiable {
    case system, light, dark
    var id: String { rawValue }
    static let key = "appearance"

    var title: String {
        switch self {
        case .system: return "System"
        case .light: return "Light"
        case .dark: return "Dark"
        }
    }

    var caption: String {
        switch self {
        case .system: return "Follows your Mac's light or dark setting."
        case .light: return "Always light, whatever your Mac is set to."
        case .dark: return "Always dark, whatever your Mac is set to."
        }
    }

    static var current: AppAppearance {
        AppAppearance(rawValue: UserDefaults.standard.string(forKey: key) ?? "") ?? .system
    }

    /// Applies app-wide at once: every window, sheet and menu, Settings included.
    @MainActor
    func apply() {
        switch self {
        case .system: NSApp.appearance = nil
        case .light: NSApp.appearance = NSAppearance(named: .aqua)
        case .dark: NSApp.appearance = NSAppearance(named: .darkAqua)
        }
    }
}

/// System | Light | Dark, for Settings and the View menu.
struct AppearancePicker: View {
    @AppStorage(AppAppearance.key) private var raw = AppAppearance.system.rawValue

    var body: some View {
        Picker("Appearance", selection: Binding(
            get: { AppAppearance(rawValue: raw) ?? .system },
            set: { raw = $0.rawValue; $0.apply() }
        )) {
            ForEach(AppAppearance.allCases) { Text($0.title).tag($0) }
        }
    }
}
