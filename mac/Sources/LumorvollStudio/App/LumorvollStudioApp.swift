import SwiftUI
import AppKit

@main
struct LumorvollStudioApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    @State private var model = AppModel()

    var body: some Scene {
        WindowGroup("Lumorvoll Studio", id: "main") {
            RootView()
                .environment(model)
                .frame(minWidth: 980, minHeight: 620)
                // Widget links (lumorvoll-studio://…) go to the open window instead of opening a new one.
                .handlesExternalEvents(preferring: ["*"], allowing: ["*"])
        }
        .defaultSize(width: 1320, height: 840)
        .windowToolbarStyle(.unified)
        .commands {
            SidebarCommands()
            CommandGroup(after: .toolbar) {
                Button("Refresh") { model.refresh() }
                    .keyboardShortcut("r", modifiers: .command)
                Menu("Appearance") {
                    AppearancePicker().pickerStyle(.inline).labelsHidden()
                }
            }
            CommandMenu("Go") {
                ForEach(Array(Destination.allCases.enumerated()), id: \.element) { i, d in
                    Button(d.title) { model.destination = d }
                        .keyboardShortcut(i < 9 ? KeyEquivalent(Character(String(i + 1))) : "0", modifiers: .command)
                }
            }
        }

        Settings {
            SettingsView()
                .environment(model)
        }
    }
}

/// Makes the SwiftPM-built binary behave like a normal Dock app.
final class AppDelegate: NSObject, NSApplicationDelegate {
    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.setActivationPolicy(.regular)
        AppAppearance.current.apply()
        NSApp.activate()
    }
    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }
}
