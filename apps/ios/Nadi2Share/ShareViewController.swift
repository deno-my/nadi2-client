import ImageIO
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Takes what another app shares into a chat: the person picks a bot, and the app opens that chat
/// with the files and words in its message box. Nothing is sent from here, and nothing goes to the server.
@objc(ShareViewController)
final class ShareViewController: UIViewController {
    private let shared = SharedThings()

    override func viewDidLoad() {
        super.viewDidLoad()
        let sheet = UIHostingController(rootView: ShareSheet(shared: shared, shelf: HomeShelf.load(), onCancel: { [weak self] in self?.cancel() }, onPick: { [weak self] in self?.open($0) }))
        addChild(sheet)
        sheet.view.frame = view.bounds
        sheet.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(sheet.view)
        sheet.didMove(toParent: self)
        let items = (extensionContext?.inputItems ?? []).compactMap { $0 as? NSExtensionItem }
        Task { await shared.load(items.flatMap { $0.attachments ?? [] }) }
    }

    private func cancel() {
        shared.discard()
        extensionContext?.cancelRequest(withError: CocoaError(.userCancelled))
    }

    private func open(_ bot: HomeShelf.Bot) {
        guard shared.leave(for: bot) else { return }
        // An extension has no call to open its app. Without it, what was shared waits until the person opens the app.
        if let link = ContainingApp.link("share", [:]) {
            var next: UIResponder? = self
            while let responder = next, !(responder is UIApplication) { next = responder.next }
            (next as? UIApplication)?.open(link, options: [:], completionHandler: nil)
        }
        extensionContext?.completeRequest(returningItems: nil)
    }
}

/// What was shared, copied into the folder the app shares with this sheet.
@MainActor
@Observable
final class SharedThings {
    struct File: Identifiable {
        let id = UUID()
        let name: String
        let path: String
        let size: Int
        let isPhoto: Bool
        let picture: UIImage?
    }

    private(set) var files: [File] = []
    private(set) var text = ""
    private(set) var loading = true

    /// Named by its time, so that one left behind can be told without reading file dates.
    private let folder = AppGroup.shared?.appending(path: "\(Int(Date.now.timeIntervalSince1970))-\(UUID().uuidString)", directoryHint: .isDirectory)

    var size: Int { files.reduce(0) { $0 + $1.size } }

    func load(_ providers: [NSItemProvider]) async {
        clearLeftovers()
        for provider in providers {
            if let kind = Self.fileType(provider) {
                if let file = await copy(provider, kind) { files.append(file) }
            } else if let words = await Self.words(provider), !words.isEmpty, !text.contains(words) {
                text += text.isEmpty ? words : "\n" + words
            }
        }
        loading = false
    }

    /// Writes what the app reads as `SharedItem`. It comes last, so that the app never takes half of it.
    func leave(for bot: HomeShelf.Bot) -> Bool {
        struct Item: Encodable {
            struct File: Encodable { let name: String, path: String }
            let botId: String, spaceId: String, text: String, files: [File], at: Int
        }
        let item = Item(botId: bot.id, spaceId: bot.spaceId, text: text, files: files.map { .init(name: $0.name, path: $0.path) }, at: Int(Date.now.timeIntervalSince1970 * 1000))
        guard let folder, let data = try? JSONEncoder().encode(item) else { return false }
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        return (try? data.write(to: folder.appending(path: "share.json"), options: .atomic)) != nil
    }

    func discard() {
        if let folder { try? FileManager.default.removeItem(at: folder) }
    }

    /// The type to read a file as; null for words and links.
    private static func fileType(_ provider: NSItemProvider) -> UTType? {
        let types = provider.registeredTypeIdentifiers.compactMap { UTType($0) }
        // A web page comes with its link, and Notes comes with a picture of its words.
        if let link = types.first(where: { $0.conforms(to: .url) }), !link.conforms(to: .fileURL), !types.contains(where: { $0.conforms(to: .fileURL) }) { return nil }
        if types.contains(where: { $0.conforms(to: .plainText) }), provider.suggestedName == nil, !types.contains(where: { $0.conforms(to: .image) }) { return nil }
        return types.first { $0.conforms(to: .data) && !$0.conforms(to: .url) } ?? types.first { $0.conforms(to: .fileURL) }
    }

    private static func words(_ provider: NSItemProvider) async -> String? {
        if provider.canLoadObject(ofClass: URL.self) {
            return await withCheckedContinuation { done in _ = provider.loadObject(ofClass: URL.self) { url, _ in done.resume(returning: url?.absoluteString) } }
        }
        guard provider.canLoadObject(ofClass: String.self) else { return nil }
        return await withCheckedContinuation { done in _ = provider.loadObject(ofClass: String.self) { words, _ in done.resume(returning: words) } }
    }

    private func copy(_ provider: NSItemProvider, _ type: UTType) async -> File? {
        guard let folder else { return nil }
        let suggested = provider.suggestedName
        let place = "\(files.count)"
        return await withCheckedContinuation { done in
            // The file is there only while this runs, and is never read into memory: an extension has little of it.
            provider.loadFileRepresentation(forTypeIdentifier: type.identifier) { from, _ in
                guard let from else { return done.resume(returning: nil) }
                let ending = from.pathExtension.isEmpty ? type.preferredFilenameExtension ?? "" : from.pathExtension
                let base = suggested.map { ($0 as NSString).pathExtension.lowercased() == ending.lowercased() ? ($0 as NSString).deletingPathExtension : $0 } ?? from.deletingPathExtension().lastPathComponent
                let name = (ending.isEmpty ? base : "\(base).\(ending)").replacingOccurrences(of: "/", with: "-")
                let to = folder.appending(path: place, directoryHint: .isDirectory)
                do {
                    try FileManager.default.createDirectory(at: to, withIntermediateDirectories: true)
                    let file = to.appending(path: name)
                    try FileManager.default.copyItem(at: from, to: file)
                    let size = (try? file.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0
                    let isPhoto = UTType(filenameExtension: ending)?.conforms(to: .image) ?? type.conforms(to: .image)
                    done.resume(returning: File(name: name, path: "\(place)/\(name)", size: size, isPhoto: isPhoto, picture: isPhoto ? thumbnail(file) : nil))
                } catch {
                    done.resume(returning: nil)
                }
            }
        }
    }

    /// Files a share sheet left when iOS closed it before a bot was picked.
    private func clearLeftovers() {
        guard let all = AppGroup.shared, let names = try? FileManager.default.contentsOfDirectory(atPath: all.path) else { return }
        for name in names where !FileManager.default.fileExists(atPath: all.appending(path: "\(name)/share.json").path) {
            let made = name.split(separator: "-").first.flatMap { Double($0) } ?? 0
            if made < Date.now.timeIntervalSince1970 - 3600 { try? FileManager.default.removeItem(at: all.appending(path: name)) }
        }
    }
}

/// Small enough for a sheet, read without opening the whole picture.
private func thumbnail(_ file: URL) -> UIImage? {
    guard let source = CGImageSourceCreateWithURL(file as CFURL, nil) else { return nil }
    let options: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true, kCGImageSourceThumbnailMaxPixelSize: 224]
    return CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary).map { UIImage(cgImage: $0) }
}

private struct ShareSheet: View {
    let shared: SharedThings
    let shelf: HomeShelf?
    let onCancel: () -> Void
    let onPick: (HomeShelf.Bot) -> Void
    @State private var search = ""

    private var words: Words { Words(shelf?.language) }

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                Text(words("Share to")).font(.system(size: 17, weight: .semibold)).foregroundStyle(Paint.ink)
                Button(words("Cancel"), action: onCancel).font(.system(size: 16)).foregroundStyle(Paint.ink).frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(minHeight: 44)
            .padding(.horizontal, 22)
            .padding(.top, 10)
            if let bots = shelf?.bots, !bots.isEmpty {
                summary.padding(16)
                field.padding(.horizontal, 16)
                list(bots)
            } else {
                Text(words("Open Nadi Bot to see your bots")).font(.system(size: 16)).foregroundStyle(Paint.muted).multilineTextAlignment(.center)
                    .padding(32).frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(Paint.sheet.ignoresSafeArea())
    }

    private var summary: some View {
        HStack(spacing: 12) {
            ForEach(shared.files.filter { $0.picture != nil }.prefix(2)) { file in
                Image(uiImage: file.picture!).resizable().scaledToFill().frame(width: 56, height: 56).clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            if shared.loading {
                ProgressView().frame(width: 56, height: 56)
            } else if !shared.files.contains(where: { $0.picture != nil }) {
                Image(systemName: shared.files.isEmpty ? "text.alignleft" : "doc").font(.system(size: 22)).foregroundStyle(Paint.muted)
                    .frame(width: 56, height: 56).background(Paint.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.system(size: 17, weight: .semibold)).foregroundStyle(Paint.ink).lineLimit(shared.files.isEmpty ? 2 : 1).truncationMode(.middle)
                if shared.size > 0 { Text(Int64(shared.size).formatted(.byteCount(style: .file))).font(.system(size: 14)).foregroundStyle(Paint.muted) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .accessibilityElement(children: .combine)
    }

    private var allPhotos: Bool { shared.files.allSatisfy(\.isPhoto) }

    private var title: String {
        let count = shared.files.count
        if count == 0 { return shared.loading ? "" : shared.text.isEmpty ? words("Nothing to share") : shared.text }
        if count == 1 { return allPhotos ? words("1 photo") : shared.files[0].name }
        return words(allPhotos ? "%@ photos" : "%@ files", count.formatted())
    }

    private var note: String {
        if shared.files.isEmpty { return words("The chat opens with the text in the message box. Nothing is sent until you press send.") }
        if !allPhotos { return words("The chat opens with the files in the message box. Nothing is sent until you press send.") }
        return words(shared.files.count == 1 ? "The chat opens with the photo in the message box. Nothing is sent until you press send." : "The chat opens with the photos in the message box. Nothing is sent until you press send.")
    }

    private var field: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass").font(.system(size: 16)).foregroundStyle(Paint.muted)
            TextField("", text: $search, prompt: Text(words("Search bots")).foregroundStyle(Paint.muted))
                .font(.system(size: 17)).foregroundStyle(Paint.ink).autocorrectionDisabled().submitLabel(.search)
                .accessibilityLabel(words("Search bots"))
        }
        .padding(.horizontal, 13)
        .frame(minHeight: 44)
        .background(Paint.field, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func list(_ all: [HomeShelf.Bot]) -> some View {
        let named = search.trimmingCharacters(in: .whitespaces)
        let bots = all.filter { named.isEmpty || $0.name.localizedStandardContains(named) }.sorted { ($0.updatedAt ?? 0) > ($1.updatedAt ?? 0) }
        // The spaces keep the order of the app's own list.
        let spaces = all.map(\.spaceId).reduce(into: [String]()) { if !$0.contains($1) { $0.append($1) } }
        return ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                ForEach(spaces, id: \.self) { space in
                    let rows = bots.filter { $0.spaceId == space }
                    if let first = rows.first {
                        Text(first.spaceName).font(.system(size: 14)).foregroundStyle(Paint.muted).padding(.horizontal, 16).padding(.top, 20).padding(.bottom, 6)
                            .accessibilityAddTraits(.isHeader)
                        VStack(spacing: 0) {
                            ForEach(rows) { bot in
                                if bot.id != first.id { Paint.line.frame(height: 0.5).padding(.leading, 16) }
                                row(bot)
                            }
                        }
                        .background(Paint.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                }
                if bots.isEmpty {
                    Text(words("No bots found")).font(.system(size: 16)).foregroundStyle(Paint.muted).frame(maxWidth: .infinity).padding(32)
                } else {
                    Text(note).font(.system(size: 14)).foregroundStyle(Paint.muted).padding(.horizontal, 16).padding(.top, 8)
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 24)
        }
        .scrollDismissesKeyboard(.interactively)
    }

    private func row(_ bot: HomeShelf.Bot) -> some View {
        Button { onPick(bot) } label: {
            HStack(spacing: 12) {
                picture(bot)
                Text(bot.name).font(.system(size: 17)).foregroundStyle(Paint.ink).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                state(bot)
            }
            .padding(.horizontal, 16)
            .frame(minHeight: 55)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(shared.loading || (shared.files.isEmpty && shared.text.isEmpty))
    }

    private func picture(_ bot: HomeShelf.Bot) -> some View {
        Group {
            if let image = bot.image(34) { Image(uiImage: image).resizable().scaledToFit() } else {
                Circle().fill(.gray.opacity(0.25)).overlay { Text(bot.name.prefix(1)).font(.system(size: 14, weight: .semibold)).foregroundStyle(.gray) }
            }
        }
        .frame(width: 34, height: 34)
        .overlay(alignment: .bottomTrailing) {
            if bot.doing == .working { Circle().fill(Paint.dot).frame(width: 7, height: 7).padding(1.5).background(Paint.card, in: Circle()) }
        }
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private func state(_ bot: HomeShelf.Bot) -> some View {
        switch bot.doing {
        case .needsYou:
            HStack(spacing: 4) {
                Image(systemName: "hand.raised").accessibilityHidden(true)
                Text(words("Needs you"))
            }
            .font(.system(size: 15, weight: .semibold)).foregroundStyle(Paint.needsYou)
        case .working: Text(words("Working")).font(.system(size: 15)).foregroundStyle(Paint.success)
        default:
            if let at = bot.updatedAt { Text(day(Date(timeIntervalSince1970: at))).font(.system(size: 15)).foregroundStyle(Paint.muted) }
        }
    }

    /// Today, Yesterday, the day of this week, or the date.
    private func day(_ date: Date) -> String {
        let calendar = Calendar.current
        let format = DateFormatter()
        format.locale = shelf.map { Locale(identifier: $0.language) } ?? .current
        if calendar.isDateInToday(date) || calendar.isDateInYesterday(date) {
            format.dateStyle = .medium
            format.timeStyle = .none
            format.doesRelativeDateFormatting = true
        } else {
            let recent = date > calendar.date(byAdding: .day, value: -6, to: calendar.startOfDay(for: .now)) ?? .now
            format.setLocalizedDateFormatFromTemplate(recent ? "EEEE" : "d MMM")
        }
        return format.string(from: date)
    }
}

/// The shared app's colours, from `Nadi2Tokens.kt`.
private enum Paint {
    static let sheet = pair(0xFFFFFF, 0x1E1E1E)
    static let ink = pair(0x26282C, 0xE3E5E8)
    static let muted = pair(0x555A63, 0xA4A8B0)
    static let card = pair(0xEFEFEF, 0x2B2B2E)
    static let field = pair(0xEDEDEF, 0x3B3B3E)
    static let line = pair(0xDCDCDE, 0x414144)
    static let success = pair(0x006A3C, 0x4BAD70)
    static let needsYou = pair(0xB51721, 0xFF9592)
    static let dot = pair(0x3FA266, 0x3FA266)

    private static func pair(_ light: Int, _ dark: Int) -> Color {
        Color(uiColor: UIColor { traits in
            let rgb = traits.userInterfaceStyle == .dark ? dark : light
            return UIColor(red: CGFloat(rgb >> 16) / 255, green: CGFloat(rgb >> 8 & 255) / 255, blue: CGFloat(rgb & 255) / 255, alpha: 1)
        })
    }
}
