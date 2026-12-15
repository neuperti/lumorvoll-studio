// swift-tools-version: 6.2
import PackageDescription

let package = Package(
    name: "LumorvollStudio",
    platforms: [.macOS("26.0")],
    targets: [
        // Snapshot model and desktop widget views, shared by the app and the widget extension.
        .target(
            name: "StudioWidgetShared",
            path: "Sources/StudioWidgetShared",
            swiftSettings: [.swiftLanguageMode(.v5)]
        ),
        .executableTarget(
            name: "LumorvollStudio",
            dependencies: ["StudioWidgetShared"],
            path: "Sources/LumorvollStudio",
            swiftSettings: [.swiftLanguageMode(.v5)]
        ),
        // The WidgetKit extension's binary; scripts/bundle.sh wraps it into Contents/PlugIns/LumorvollWidgets.appex.
        .executableTarget(
            name: "LumorvollWidgets",
            dependencies: ["StudioWidgetShared"],
            path: "Sources/LumorvollWidgets",
            swiftSettings: [.swiftLanguageMode(.v5), .unsafeFlags(["-application-extension"])],
            // Entry point as Xcode links app extensions: NSExtensionMain sets up the extension, then calls main.
            linkerSettings: [.unsafeFlags(["-Xlinker", "-application_extension", "-Xlinker", "-e", "-Xlinker", "_NSExtensionMain"]),
                             .linkedFramework("Foundation")]
        ),
    ]
)
