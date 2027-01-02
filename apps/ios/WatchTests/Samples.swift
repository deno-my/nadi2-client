import Foundation

/// The samples that the iPhone's tests read too.
func sample(_ name: String) throws -> Data {
    let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
    return try Data(contentsOf: root.appending(path: "shared/data/src/jvmTest/resources/watch/\(name).json"))
}
