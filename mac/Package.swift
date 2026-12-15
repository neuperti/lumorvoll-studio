// swift-tools-version: 6.2
import PackageDescription

let package = Package(
    name: "LumorvollStudio",
    platforms: [.macOS("26.0")],
    targets: [
        .executableTarget(
            name: "LumorvollStudio",
            path: "Sources/LumorvollStudio",
            swiftSettings: [.swiftLanguageMode(.v5)]
        )
    ]
)
