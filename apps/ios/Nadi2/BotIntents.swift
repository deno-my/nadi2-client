import AppIntents
import Nadi2UI
import UniformTypeIdentifiers

/// A bot of the Space the app showed last, as Siri and Shortcuts offer it. The id is
/// `spaceId/botId`, so a shortcut keeps its bot after the app shows another Space.
struct BotEntity: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Bot"
    static let defaultQuery = BotQuery()

    let id: String
    let name: String

    var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(name)") }

    static func load(ids: [String]?) async -> [BotEntity] {
        await withCheckedContinuation { done in
            SiriBridge.shared.bots(ids: ids) { bots in
                done.resume(returning: bots.map { BotEntity(id: $0.id, name: $0.name) })
            }
        }
    }
}

struct BotQuery: EntityQuery {
    func entities(for identifiers: [String]) async throws -> [BotEntity] {
        await BotEntity.load(ids: identifiers)
    }

    func suggestedEntities() async throws -> [BotEntity] {
        await BotEntity.load(ids: nil)
    }
}

/// Why an action stopped, in the app's language. Shortcuts shows it and does not run the next step.
struct SiriFailure: Error, CustomLocalizedStringResourceConvertible {
    let reason: String
    var localizedStringResource: LocalizedStringResource { "\(reason)" }
}

extension SiriAnswer {
    func said() throws -> String {
        if failed { throw SiriFailure(reason: text) }
        return text
    }
}

/// Without a chosen bot the message goes to the one whose chat was opened last, so it needs no setup.
struct MessageBotIntent: AppIntent {
    static let title: LocalizedStringResource = "Message Bot"
    static let description = IntentDescription("Send a message to a bot. It works on it in the background and doesn't wait for a reply.")
    // The session token is in the Keychain: Siri asks for the phone to be unlocked first.
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresAuthentication

    @Parameter(title: "Bot", description: "Leave empty to use the chat you opened last.")
    var bot: BotEntity?

    @Parameter(title: "Message", requestValueDialog: "What should it say?")
    var message: String

    @Parameter(title: "File")
    var file: IntentFile?

    static var parameterSummary: some ParameterSummary {
        Summary("Send \(\.$message) to \(\.$bot)") { \.$file }
    }

    func perform() async throws -> some IntentResult & ProvidesDialog {
        guard !message.isBlank else { throw $message.needsValueError() }
        let answer = await withCheckedContinuation { done in
            SiriBridge.shared.message(id: bot?.id, text: message, fileName: file?.filename, fileType: file?.type?.preferredMIMEType, file: file?.data) {
                done.resume(returning: $0)
            }
        }
        return .result(dialog: IntentDialog(stringLiteral: try answer.said()))
    }
}

/// Sends like Message Bot, then waits for the reply so Siri can read it out or a shortcut can use it.
struct AskBotIntent: AppIntent {
    static let title: LocalizedStringResource = "Ask Bot"
    static let description = IntentDescription("Ask a bot and get its reply here, to show, read aloud or use in the next step.")
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresAuthentication

    @Parameter(title: "Bot", description: "Leave empty to use the chat you opened last.")
    var bot: BotEntity?

    @Parameter(title: "Message", requestValueDialog: "What should it say?")
    var message: String

    @Parameter(title: "File")
    var file: IntentFile?

    static var parameterSummary: some ParameterSummary {
        Summary("Ask \(\.$bot) \(\.$message)") { \.$file }
    }

    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        guard !message.isBlank else { throw $message.needsValueError() }
        let answer = await withCheckedContinuation { done in
            SiriBridge.shared.ask(id: bot?.id, text: message, fileName: file?.filename, fileType: file?.type?.preferredMIMEType, file: file?.data) {
                done.resume(returning: $0)
            }
        }
        let said = try answer.said()
        guard !answer.reply.isEmpty else { return .result(value: "", dialog: IntentDialog(stringLiteral: said)) }
        // Siri would read a reply's Markdown signs out.
        let options = AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        let plain = (try? AttributedString(markdown: answer.reply, options: options)).map { String($0.characters) } ?? answer.reply
        return .result(value: plain, dialog: IntentDialog(stringLiteral: plain))
    }
}

/// Opens a bot's chat, as a tap on its notification does.
struct OpenBotIntent: AppIntent {
    static let title: LocalizedStringResource = "Open Bot"
    static let description = IntentDescription("Open a bot's chat in Nadi Bot.")
    static let openAppWhenRun = true

    @Parameter(title: "Bot")
    var bot: BotEntity

    static var parameterSummary: some ParameterSummary {
        Summary("Open \(\.$bot)")
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        SiriBridge.shared.openChat(id: bot.id)
        return .result()
    }
}

private extension String {
    var isBlank: Bool { trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
}

/// Puts the actions in Shortcuts, Spotlight and the Action button without the person building one.
struct Nadi2Shortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: MessageBotIntent(), phrases: ["Send a message with \(.applicationName)"], shortTitle: "Message Bot", systemImageName: "bubble.left")
        AppShortcut(intent: AskBotIntent(), phrases: ["Ask a question in \(.applicationName)"], shortTitle: "Ask Bot", systemImageName: "bubble.left.and.text.bubble.right")
        AppShortcut(intent: RunRoutineIntent(), phrases: ["Run a routine in \(.applicationName)"], shortTitle: "Run Routine", systemImageName: "play")
        AppShortcut(intent: OpenBotIntent(), phrases: ["Open a bot in \(.applicationName)"], shortTitle: "Open Bot", systemImageName: "arrow.up.forward.app")
    }
}
