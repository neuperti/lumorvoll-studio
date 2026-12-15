import SwiftUI

struct SettingsView: View {
    var body: some View {
        TabView {
            Tab("General", systemImage: "gearshape") { GeneralSettings() }
            Tab("Server", systemImage: "server.rack") { ServerSettings() }
            Tab("Nextcloud", systemImage: "cloud") { NextcloudSettings() }
            Tab("About", systemImage: "info.circle") { AboutSettings() }
        }
        .frame(width: 560, height: 360)
    }
}

private struct GeneralSettings: View {
    @AppStorage(AppAppearance.key) private var raw = AppAppearance.system.rawValue
    @AppStorage(HomeWidgetGlass.key) private var widgetGlass = false

    var body: some View {
        Form {
            Section("Appearance") {
                AppearancePicker()
                    .pickerStyle(.segmented)
                    .labelsHidden()
                Text((AppAppearance(rawValue: raw) ?? .system).caption)
                    .font(.callout).foregroundStyle(.secondary)
                Toggle("Liquid Glass widgets on Home", isOn: $widgetGlass)
                Text("All widgets on Home use Liquid Glass instead of solid cards.")
                    .font(.callout).foregroundStyle(.secondary)
            }
            Section("Home background") {
                HomeBackgroundPicker(showGlass: false)
            }
        }
        .formStyle(.grouped)
    }
}

private struct ServerSettings: View {
    @Environment(AppModel.self) private var model
    @State private var server = ""
    @State private var key = ""
    @State private var test: String?
    @State private var testing = false

    var body: some View {
        Form {
            Section {
                TextField("Server URL", text: $server, prompt: Text(AppModel.defaultServer))
                SecureField("API key (app)", text: $key, prompt: Text(model.hasKey ? "Saved in Keychain" : "stu_app_…"))
            } footer: {
                Text("The key is stored in your login keychain and only sent to this server.")
                    .font(.caption).foregroundStyle(.secondary)
            }
            HStack {
                if let test { Text(test).font(.callout).foregroundStyle(.secondary) }
                Spacer()
                Button("Test connection") { Task { await runTest() } }.disabled(testing)
                Button("Save") { save() }.buttonStyle(.glassProminent).keyboardShortcut(.defaultAction)
            }
        }
        .formStyle(.grouped)
        .onAppear { server = model.server }
    }

    private func save() {
        let s = server.trimmingCharacters(in: .whitespaces)
        model.server = s.isEmpty ? AppModel.defaultServer : s
        if !key.isEmpty { model.setKey(key); key = "" } else { model.refresh() }
        test = "Saved."
    }

    private func runTest() async {
        testing = true; defer { testing = false }
        let k = key.isEmpty ? (Keychain.read("app-key") ?? "") : key
        let api = APIClient(server: server.isEmpty ? AppModel.defaultServer : server, key: k)
        do {
            let h = try await api.health()
            let o = try await api.overview()
            test = "OK: server \(h.version ?? "?"), \(o.unansweredComments ?? 0) unanswered comments."
        } catch {
            test = error.localizedDescription
        }
    }
}

private struct NextcloudSettings: View {
    @Environment(AppModel.self) private var model
    var body: some View {
        @Bindable var model = model
        Form {
            Section {
                TextField("Stats share link", text: $model.shareLink, prompt: Text(AppModel.defaultShare))
                TextField("History link (optional)", text: $model.historyLink, prompt: Text("live.json in the same share"))
            } footer: {
                Text("Home, Overview, Upcoming and Posts read stats.json from this public Nextcloud share. History reads live.json when no server key is set.")
                    .font(.caption).foregroundStyle(.secondary)
            }
        }
        .formStyle(.grouped)
    }
}

private struct AboutSettings: View {
    var body: some View {
        VStack(spacing: 10) {
            Image(nsImage: NSApp.applicationIconImage).resizable().frame(width: 96, height: 96)
            Text("Lumorvoll Studio").font(.title2.bold())
            Text("Version \(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "dev")")
                .foregroundStyle(.secondary)
            Text("Platform glyphs: Simple Icons (CC0).").font(.caption).foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}
