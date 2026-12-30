import Intents
import UserNotifications

/// Shows a message with the name and picture of the bot that sent it, as iOS shows a message from a person.
/// The server puts the sender in the notification; one without a sender is shown as it came.
/// A bot the app has not kept a picture of, and that has no photo, gets its initial from iOS.
final class NotificationService: UNNotificationServiceExtension {
    /// The longest picture the server sends, in Base64. Apple limits the whole notification to 4 KB.
    private static let maxPictureCharacters = 1400

    private let lock = NSLock()
    private var handler: ((UNNotificationContent) -> Void)?
    private var original: UNNotificationContent?

    override func didReceive(_ request: UNNotificationRequest, withContentHandler contentHandler: @escaping (UNNotificationContent) -> Void) {
        let content = request.content
        handler = contentHandler
        original = content
        let data = content.userInfo["body"] as? [AnyHashable: Any] ?? content.userInfo
        guard let sender = data["sender"] as? [String: Any],
              let botId = sender["botId"] as? String, !botId.isEmpty,
              let name = sender["name"] as? String, !name.isEmpty
        else {
            finish(content)
            return
        }
        let sent = sender["avatar"] as? String ?? ""
        // The app's own picture of the bot, so it looks as it does in the app. The server draws bots
        // in an older style, so of what it sends only a photo is shown.
        let kept = HomeShelf.load()?.bot(botId)?.pictureData
        let photo = sent.count <= Self.maxPictureCharacters ? Data(base64Encoded: sent).flatMap(SenderPicture.photo) : nil
        let image = (kept ?? photo).map { INImage(imageData: SenderPicture.fitted($0)) }
        let person = INPerson(
            personHandle: INPersonHandle(value: botId, type: .unknown),
            nameComponents: nil, displayName: name, image: image,
            contactIdentifier: nil, customIdentifier: botId
        )
        let message = INSendMessageIntent(
            recipients: nil, outgoingMessageType: .outgoingMessageText,
            // The title says why it came, such as that a run failed, so it stays as the heading over the sender.
            content: content.body,
            speakableGroupName: content.title.isEmpty ? nil : INSpeakableString(spokenPhrase: content.title),
            conversationIdentifier: data["threadId"] as? String,
            serviceName: nil, sender: person, attachments: nil
        )
        let interaction = INInteraction(intent: message, response: nil)
        interaction.direction = .incoming
        interaction.donate { [weak self] _ in
            self?.finish((try? content.updating(from: message)) ?? content)
        }
    }

    override func serviceExtensionTimeWillExpire() {
        if let original { finish(original) }
    }

    private func finish(_ content: UNNotificationContent) {
        lock.lock()
        let answer = handler
        handler = nil
        lock.unlock()
        answer?(content)
    }
}
