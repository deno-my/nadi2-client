import Foundation

/// The folder the app and its extensions share. A Debug build has a group of its own, so it never
/// reads or changes what an installed release keeps there.
enum AppGroup {
    static let id = Bundle.main.object(forInfoDictionaryKey: "NadiAppGroup") as? String ?? ""

    /// Null in a build without the App Groups entitlement, such as an unsigned one.
    static var folder: URL? { FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: id) }
}
