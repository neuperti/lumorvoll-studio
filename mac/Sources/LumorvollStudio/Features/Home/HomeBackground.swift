import SwiftUI
import AppKit
import ImageIO
import UniformTypeIdentifiers

/// What sits behind the Home widgets: the default ambience, a preset, the desktop picture or an image of Luca's.
enum HomeBackgroundKind: String, CaseIterable, Identifiable {
    case ambient, teal, night, warm, soft, plain, wallpaper, image

    static let key = "home.background"
    static let imageKey = "home.background.image"
    static let blurKey = "home.background.blur"
    static let dimKey = "home.background.dim"

    var id: String { rawValue }
    var title: String {
        switch self {
        case .ambient: "Default"
        case .teal: "Lumorvoll"
        case .night: "Night"
        case .warm: "Warm"
        case .soft: "Soft"
        case .plain: "Plain"
        case .wallpaper: "Desktop"
        case .image: "Your image"
        }
    }
    static let presets: [HomeBackgroundKind] = [.ambient, .teal, .night, .warm, .soft, .plain]
    var isPhoto: Bool { self == .wallpaper || self == .image }
}

/// Copies of chosen images live here, so the background survives moving or deleting the original.
enum HomeBackgroundFiles {
    static var folder: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Lumorvoll Studio/backgrounds", isDirectory: true)
    }

    static func url(_ name: String) -> URL? { name.isEmpty ? nil : folder.appendingPathComponent(name) }

    /// Asks for an image, copies it in, removes the previous copy; returns the new file name.
    @MainActor
    static func choose(replacing old: String) -> String? {
        let panel = NSOpenPanel()
        panel.allowedContentTypes = [.jpeg, .png, .heic, .tiff]
        panel.allowsMultipleSelection = false
        panel.canChooseDirectories = false
        panel.message = "Choose a picture for the Home background"
        guard panel.runModal() == .OK, let src = panel.url else { return nil }
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let name = UUID().uuidString + "." + (src.pathExtension.isEmpty ? "jpg" : src.pathExtension.lowercased())
        guard (try? FileManager.default.copyItem(at: src, to: folder.appendingPathComponent(name))) != nil else { return nil }
        if let o = url(old) { try? FileManager.default.removeItem(at: o) }   // our own earlier copy
        return name
    }

    /// The current desktop picture of the main screen, when it is a plain image file.
    @MainActor
    static var wallpaperURL: URL? {
        guard let screen = NSScreen.main, let u = NSWorkspace.shared.desktopImageURL(for: screen) else { return nil }
        var dir: ObjCBool = false
        guard FileManager.default.fileExists(atPath: u.path, isDirectory: &dir), !dir.boolValue else { return nil }
        return u
    }

    /// Loads an image scaled down to at most `maxPixel` (wallpapers can be 6K HEICs).
    static func load(_ url: URL, maxPixel: Int = 3200) -> CGImage? {
        guard let src = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        let opts: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true,
                                     kCGImageSourceCreateThumbnailWithTransform: true,
                                     kCGImageSourceThumbnailMaxPixelSize: maxPixel]
        return CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary)
    }
}

/// The background itself.
struct HomeBackgroundView: View {
    @AppStorage(HomeBackgroundKind.key) private var raw = HomeBackgroundKind.ambient.rawValue
    @AppStorage(HomeBackgroundKind.imageKey) private var imageName = ""
    @AppStorage(HomeBackgroundKind.blurKey) private var blur = 0.0
    @AppStorage(HomeBackgroundKind.dimKey) private var dim = 0.25
    @Environment(\.colorScheme) private var scheme
    @State private var photo: CGImage?
    @State private var photoKey = ""

    private var kind: HomeBackgroundKind { HomeBackgroundKind(rawValue: raw) ?? .ambient }
    private var photoURL: URL? {
        switch kind {
        case .image: HomeBackgroundFiles.url(imageName)
        case .wallpaper: HomeBackgroundFiles.wallpaperURL
        default: nil
        }
    }

    var body: some View {
        Group {
            if kind.isPhoto {
                if let photo { photoLayer(photo) } else { AmbientBackground() }
            } else {
                HomeBackgroundPreset(kind: kind)
            }
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .animation(.easeInOut(duration: 0.35), value: raw)
        .task(id: "\(raw)|\(imageName)") {
            guard let u = photoURL else { photo = nil; return }
            let key = u.path
            if key == photoKey, photo != nil { return }
            let img = await Task.detached(priority: .userInitiated) { HomeBackgroundFiles.load(u) }.value
            photo = img; photoKey = key
        }
    }

    private func photoLayer(_ img: CGImage) -> some View {
        let shade = scheme == .dark ? Color.black : Color.white
        return GeometryReader { geo in
            Image(decorative: img, scale: 1)
                .resizable()
                .scaledToFill()
                .frame(width: geo.size.width, height: geo.size.height)
                .blur(radius: blur, opaque: true)
                .clipped()
                .overlay(shade.opacity(dim))
                // A soft scrim at the top keeps the greeting readable on any photo.
                .overlay(alignment: .top) {
                    LinearGradient(colors: [shade.opacity(0.45), shade.opacity(0)], startPoint: .top, endPoint: .bottom)
                        .frame(height: min(220, geo.size.height * 0.3))
                }
        }
    }
}

/// The colour presets, each with a light and a dark version.
struct HomeBackgroundPreset: View {
    let kind: HomeBackgroundKind
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let dark = scheme == .dark
        switch kind {
        case .teal:
            mesh(dark ? [0x0E4B4A, 0x123B3F, 0x5B2E56, 0x0D2F33, 0x0F5C57, 0x1A2E3A, 0x123B3F, 0x0B3A3C, 0x2A4F55]
                      : [0xBFEDE8, 0xE8F3F1, 0xF6D2F0, 0xD7F2EE, 0x9FE3DC, 0xF1E6F0, 0xE8F3F1, 0xC9EEE9, 0xDDEFF5])
        case .night:
            mesh(dark ? [0x0B1026, 0x141B3D, 0x1D1240, 0x0E1530, 0x1B2550, 0x101330, 0x070A1A, 0x121A3A, 0x1A1036]
                      : [0xD6DDF5, 0xE4E8F8, 0xE2DAF5, 0xDCE2F7, 0xC9D3F2, 0xE6E1F7, 0xD0D7F0, 0xDDE3F6, 0xD9D2F2])
        case .warm:
            mesh(dark ? [0x3A1F14, 0x2E1A1F, 0x4A2233, 0x33201A, 0x5A3218, 0x2C1A24, 0x241512, 0x3D2416, 0x3A1C2A]
                      : [0xFFE3C7, 0xFFF1E3, 0xFFD9E4, 0xFFEBD6, 0xFFD3A8, 0xFFE6EC, 0xFFF4E8, 0xFFE0C2, 0xFFE9EF])
        case .soft:
            mesh(dark ? [0x23272E, 0x262A33, 0x2A2730, 0x22262B, 0x2B3036, 0x26252C, 0x1F2227, 0x272B31, 0x2A2830]
                      : [0xF5F3FA, 0xFBFAFD, 0xF3F7FB, 0xF8F6FB, 0xEEF2F9, 0xFAF6F8, 0xF4F6FA, 0xFBF9F6, 0xF2F5F9])
        case .plain:
            Color(nsColor: .windowBackgroundColor)
        default:
            AmbientBackground()
        }
    }

    private func mesh(_ hex: [UInt32]) -> some View {
        MeshGradient(width: 3, height: 3, points: [
            [0, 0], [0.5, 0], [1, 0],
            [0, 0.5], [0.55, 0.45], [1, 0.5],
            [0, 1], [0.5, 1], [1, 1]
        ], colors: hex.map { Color(hex: $0) })
    }
}

/// The chooser: swatches, the desktop picture, an own image, and blur/dim for photos.
/// Used in a popover on Home and in Settings › General.
struct HomeBackgroundPicker: View {
    @AppStorage(HomeBackgroundKind.key) private var raw = HomeBackgroundKind.ambient.rawValue
    @AppStorage(HomeBackgroundKind.imageKey) private var imageName = ""
    @AppStorage(HomeBackgroundKind.blurKey) private var blur = 0.0
    @AppStorage(HomeBackgroundKind.dimKey) private var dim = 0.25
    @AppStorage(HomeWidgetGlass.key) private var glass = false
    @State private var wallpaperMissing = false
    var showGlass = true

    private var kind: HomeBackgroundKind { HomeBackgroundKind(rawValue: raw) ?? .ambient }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            LazyVGrid(columns: Array(repeating: GridItem(.fixed(64), spacing: 10), count: 4), alignment: .leading, spacing: 10) {
                ForEach(HomeBackgroundKind.presets) { k in swatch(k) { HomeBackgroundPreset(kind: k) } }
                swatch(.wallpaper) {
                    ZStack {
                        Color.secondary.opacity(0.15)
                        Image(systemName: "menubar.dock.rectangle").font(.title3).foregroundStyle(.secondary)
                    }
                }
                swatch(.image) {
                    ZStack {
                        if let u = HomeBackgroundFiles.url(imageName), let img = HomeBackgroundFiles.load(u, maxPixel: 200) {
                            Image(decorative: img, scale: 1).resizable().scaledToFill()
                        } else {
                            Color.secondary.opacity(0.15)
                            Image(systemName: "photo.badge.plus").font(.title3).foregroundStyle(.secondary)
                        }
                    }
                }
            }
            if wallpaperMissing && kind == .wallpaper {
                Text("Your desktop picture isn't a single image (dynamic or shuffling), so Home shows the default for now.")
                    .font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            }
            Button("Choose Image…") {
                if let n = HomeBackgroundFiles.choose(replacing: imageName) {
                    imageName = n
                    raw = HomeBackgroundKind.image.rawValue
                }
            }
            if kind.isPhoto {
                LabeledContent("Blur") { Slider(value: $blur, in: 0...40).frame(width: 180) }
                LabeledContent("Dim") { Slider(value: $dim, in: 0...0.7).frame(width: 180) }
            }
            if showGlass {
                Divider()
                Toggle("Liquid Glass widgets", isOn: $glass)
                Text("Glass widgets let the background shine through.").font(.caption).foregroundStyle(.secondary)
            }
        }
        .onChange(of: raw, initial: true) { _, _ in
            wallpaperMissing = kind == .wallpaper && HomeBackgroundFiles.wallpaperURL == nil
        }
    }

    private func swatch<V: View>(_ k: HomeBackgroundKind, @ViewBuilder _ content: () -> V) -> some View {
        let selected = kind == k
        return Button {
            if k == .image && HomeBackgroundFiles.url(imageName) == nil {
                if let n = HomeBackgroundFiles.choose(replacing: imageName) { imageName = n } else { return }
            }
            withAnimation { raw = k.rawValue }
        } label: {
            VStack(spacing: 4) {
                content()
                    .frame(width: 64, height: 42)
                    .clipShape(.rect(cornerRadius: 9))
                    .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(selected ? Brand.teal : Color.secondary.opacity(0.3), lineWidth: selected ? 2.5 : 0.5))
                Text(k.title).font(.caption2).foregroundStyle(selected ? .primary : .secondary).lineLimit(1)
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Background: \(k.title)")
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
