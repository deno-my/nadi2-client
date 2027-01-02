// swift-tools-version: 5.9
import PackageDescription

// Only for the tests of the Apple Watch's code that needs no Watch: `swift test` in this folder.
// The apps are built from Nadi2.xcodeproj.
let package = Package(
    name: "WatchTests",
    platforms: [.macOS(.v14)],
    targets: [
        .target(
            name: "WatchCode", path: ".",
            exclude: ["build", "Nadi2.xcodeproj", "Nadi2Notifications", "Nadi2Share", "Nadi2Widgets", "Nadi2WatchComplications", "WatchTests"]
                + ["Assets.xcassets", "Localizable.xcstrings", "AppShortcuts.xcstrings", "InfoPlist.xcstrings", "Info.plist"].flatMap { ["Nadi2/\($0)", "Nadi2Watch/\($0)"] }
                + ["Nadi2/PrivacyInfo.xcprivacy", "Nadi2Watch/PrivacyInfo.xcprivacy", "Nadi2/Nadi2.entitlements", "Nadi2Watch/Nadi2Watch.entitlements"],
            sources: ["Shared/WatchExchange.swift", "Shared/WatchLog.swift", "Nadi2/WatchNote.swift"]
                + ["WatchPhone", "WatchTries", "WatchHome", "WatchTalk", "WatchShelf", "WatchEar", "WatchText"].map { "Nadi2Watch/\($0).swift" }),
        .testTarget(name: "WatchTests", dependencies: ["WatchCode"], path: "WatchTests"),
    ]
)
