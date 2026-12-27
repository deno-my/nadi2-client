import ActivityKit
import AppIntents
import AVFoundation
import Nadi2UI
import Speech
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

/// Press to talk, then pause or press again to send it to the bot whose chat was opened last. The
/// words are written on the phone itself when it can, and only they are sent.
struct RecordVoiceMessageIntent: AudioRecordingIntent, LiveActivityIntent, ForegroundContinuableIntent {
    static let title: LocalizedStringResource = "Record Message"
    static let description = IntentDescription("Talk, then pause or press again to send it to the bot you talked to last.")
    // The session it sends with can be read only while the iPhone is unlocked.
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresAuthentication

    @MainActor
    func perform() async throws -> some IntentResult {
        let recorder = VoiceRecorder.shared
        // Before deciding, so that a second press meanwhile finds the first one's recording.
        await recorder.clearLeftovers()
        if recorder.recording {
            await recorder.finish()
        } else {
            // iOS asks for the microphone and speech only while the app is in front.
            if VoiceRecorder.mayAsk {
                try await requestToContinueInForeground()
                await VoiceRecorder.ask()
            }
            try await recorder.start()
        }
        return .result()
    }
}

/// Why a recording did not begin, or what stopped it.
private enum VoiceFailure: Error, CustomLocalizedStringResourceConvertible {
    case permission, speech, activities, microphone, busy
    case refused(String)

    var localizedStringResource: LocalizedStringResource {
        switch self {
        case .permission: "Allow the microphone and speech recognition for Nadi Bot in Settings."
        case .speech: "Speech recognition isn't available right now."
        case .activities: "Turn on Live Activities for Nadi Bot in Settings."
        case .microphone: "Couldn't start recording."
        case .busy: "The microphone is in use in Nadi Bot."
        case .refused(let reason): "\(reason)"
        }
    }
}

/// Records one message at a time, with a Live Activity from the first word to the bot at work. What
/// could not be sent stays there with the reason until the person closes it, and its words wait in
/// the chat's message box.
@MainActor
final class VoiceRecorder {
    static let shared = VoiceRecorder()

    private typealias Card = Activity<VoiceMessageAttributes>

    private let engine = AVAudioEngine()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private var card: Card?
    private var chat = ""
    private var text = ""
    private var pause: Task<Void, Never>?
    private var started = Date()
    private var starting = false
    private var cleanup: Task<Void, Never>?
    /// Messages on their way. Each keeps the microphone, and with it the app, running.
    private var sending = 0

    var recording: Bool { request != nil }

    static var mayAsk: Bool {
        AVAudioApplication.shared.recordPermission == .undetermined || SFSpeechRecognizer.authorizationStatus() == .notDetermined
    }

    static func ask() async {
        _ = await AVAudioApplication.requestRecordPermission()
        await withCheckedContinuation { done in SFSpeechRecognizer.requestAuthorization { _ in done.resume() } }
    }

    /// Ends what an earlier run of the app left when iOS closed it, once in this run. A message that was not sent stays.
    func clearLeftovers() async {
        if cleanup == nil {
            cleanup = Task {
                for left in Card.activities where left.content.state.status != .failed { await left.end(nil, dismissalPolicy: .immediate) }
            }
        }
        await cleanup?.value
    }

    func start() async throws {
        guard !starting, !recording else { return }
        starting = true
        defer { starting = false }
        guard AVAudioApplication.shared.recordPermission == .granted, SFSpeechRecognizer.authorizationStatus() == .authorized else { throw VoiceFailure.permission }
        guard let recognizer = SFSpeechRecognizer(), recognizer.isAvailable else { throw VoiceFailure.speech }
        // iOS lets the app record in the background only while its Live Activity shows.
        guard ActivityAuthorizationInfo().areActivitiesEnabled else { throw VoiceFailure.activities }
        let (chat, refusal) = await withCheckedContinuation { done in
            IosPhone.shared.voiceChat { done.resume(returning: ($0, $1)) }
        }
        guard let chat else { throw VoiceFailure.refused(refusal) }
        let botId = String(chat.split(separator: "/").last ?? "")
        let attributes = VoiceMessageAttributes(botId: botId, botName: HomeShelf.load()?.bot(botId)?.name ?? "Nadi Bot")
        // A meeting being recorded keeps the microphone.
        guard IosPhone.shared.takeMicrophone() else { throw VoiceFailure.busy }
        guard let card = try? Activity.request(attributes: attributes, content: content(.listening, "")) else {
            if sending == 0 { IosPhone.shared.giveBackMicrophone() }
            throw VoiceFailure.microphone
        }
        let request = SFSpeechAudioBufferRecognitionRequest()
        request.shouldReportPartialResults = true
        request.requiresOnDeviceRecognition = recognizer.supportsOnDeviceRecognition
        do {
            let session = AVAudioSession.sharedInstance()
            // Music turns down while listening, as a start from the background cannot pause it. Headphones keep both the microphone and the music.
            try session.setCategory(.playAndRecord, mode: .default, options: [.duckOthers, .allowBluetoothHFP, .allowBluetoothA2DP])
            try session.setAllowHapticsAndSystemSoundsDuringRecording(true)
            try session.setActive(true)
            // The message before this one may still hold the microphone.
            if engine.isRunning { engine.stop() }
            listen { request.append($0) }
            engine.prepare()
            try engine.start()
        } catch {
            releaseMicrophone()
            await card.end(nil, dismissalPolicy: .immediate)
            throw VoiceFailure.microphone
        }
        // A light tap says that it listens. Feedback generators do nothing in the background.
        AudioServicesPlaySystemSound(1519)
        self.card = card
        self.request = request
        self.chat = chat
        text = ""
        started = Date()
        SendVoiceMessageIntent.send = { [weak self] in await self?.finish() }
        CancelVoiceMessageIntent.cancel = { [weak self] in await self?.cancel($0) ?? false }
        task = recognizer.recognitionTask(with: request) { [weak self] result, error in
            let heard = result?.bestTranscription.formattedString
            let failed = error != nil
            Task { @MainActor in self?.heard(heard, failed: failed, in: request) }
        }
        sendAfter(seconds: 8)
    }

    private func heard(_ heard: String?, failed: Bool, in request: SFSpeechAudioBufferRecognitionRequest) {
        // The last words of a recording can come after the next one began.
        guard self.request === request else { return }
        if let heard, !heard.isEmpty, heard != text {
            text = heard
            Task { [card] in await card?.update(content(.listening, heard)) }
            sendAfter(seconds: 2.5)
        }
        if failed { Task { await finish(only: request, failed: true) } }
    }

    /// Sends after a pause, and after a minute at most.
    private func sendAfter(seconds: Double) {
        pause?.cancel()
        let left = max(0, 60 - Date().timeIntervalSince(started))
        pause = Task { [weak self, request] in
            try? await Task.sleep(for: .seconds(min(seconds, left)))
            // finish() cancels this wait, and must not be cancelled with it.
            if !Task.isCancelled { Task { await self?.finish(only: request) } }
        }
    }

    /// - Parameter only: keeps a pause or a last word from ending a newer recording.
    func finish(only: SFSpeechAudioBufferRecognitionRequest? = nil, failed: Bool = false) async {
        guard let request, let card, only == nil || only === request else { return }
        let chat = chat
        let message = text.trimmingCharacters(in: .whitespacesAndNewlines)
        // From here on it is this message's own card, so that the next one can begin meanwhile.
        stopListening(request)
        sending += 1
        holdMicrophone()
        defer {
            sending -= 1
            releaseMicrophone()
        }
        guard !message.isEmpty else {
            // There are no words to keep. The island drops an ended card at once, so the reason shows there first.
            let reason = failed ? VoiceFailure.speech.localizedStringResource : "Nothing heard."
            let last = content(.failed, "", String(localized: reason))
            await card.update(last)
            try? await Task.sleep(for: .seconds(4))
            return await card.end(last, dismissalPolicy: .after(.now + 4))
        }
        await card.update(content(.sending, message))
        let answer = await withCheckedContinuation { done in
            SiriBridge.shared.message(id: chat, text: message, fileName: nil, fileType: nil, file: nil) { done.resume(returning: $0) }
        }
        if answer.failed {
            IosPhone.shared.keepUnsent(chat: chat, text: message)
            return await card.update(content(.failed, message, answer.text))
        }
        // The reply comes as the bot's usual notification, so the card does not wait for it.
        await card.update(content(.working, message))
        try? await Task.sleep(for: .seconds(5))
        await card.end(nil, dismissalPolicy: .immediate)
    }

    /// Stops listening and sends nothing, when `shown` is the card of the recording. False when it is another one.
    private func cancel(_ shown: String) async -> Bool {
        guard let request, let card, card.id == shown else { return false }
        stopListening(request)
        releaseMicrophone()
        await card.end(nil, dismissalPolicy: .immediate)
        return true
    }

    private func stopListening(_ request: SFSpeechAudioBufferRecognitionRequest) {
        self.request = nil
        card = nil
        pause?.cancel()
        request.endAudio()
        task?.cancel()
        task = nil
    }

    private func listen(_ hear: @escaping @Sendable (AVAudioPCMBuffer) -> Void) {
        let input = engine.inputNode
        input.removeTap(onBus: 0)
        input.installTap(onBus: 0, bufferSize: 1024, format: input.outputFormat(forBus: 0)) { buffer, _ in hear(buffer) }
    }

    /// iOS stops a background app as soon as it no longer records, so while a message is sent the microphone stays open and what it hears is dropped.
    private func holdMicrophone() {
        listen { _ in }
        if !engine.isRunning { try? engine.start() }
    }

    /// Lets go of the microphone, unless a newer recording or a message on its way needs it.
    private func releaseMicrophone() {
        if recording { return }
        if sending > 0 { return holdMicrophone() }
        engine.stop()
        engine.inputNode.removeTap(onBus: 0)
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        IosPhone.shared.giveBackMicrophone()
    }
}

/// Without an alert: it stays small, as opening the island always vibrates.
private func content(_ status: VoiceMessageAttributes.ContentState.Status, _ text: String, _ reason: String = "") -> ActivityContent<VoiceMessageAttributes.ContentState> {
    ActivityContent(state: .init(status: status, text: text, reason: reason), staleDate: nil)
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
        AppShortcut(intent: RecordVoiceMessageIntent(), phrases: ["Record a message in \(.applicationName)"], shortTitle: "Record Message", systemImageName: "mic")
    }
}
