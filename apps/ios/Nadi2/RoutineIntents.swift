import AppIntents
import Nadi2UI

/// A routine of the Space the app showed last, as Siri and Shortcuts offer it. The id is
/// `spaceId/routineId`, so a shortcut keeps its routine after the app shows another Space.
struct RoutineEntity: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Routine"
    static let defaultQuery = RoutineQuery()

    let id: String
    let name: String
    let botName: String

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(name)", subtitle: "\(botName)")
    }

    /// Asks the shared code, which reads the app's own session: Swift holds no token.
    static func load(ids: [String]?) async -> [RoutineEntity] {
        await withCheckedContinuation { done in
            SiriBridge.shared.routines(ids: ids) { routines in
                done.resume(returning: routines.map { RoutineEntity(id: $0.id, name: $0.name, botName: $0.botName) })
            }
        }
    }
}

struct RoutineQuery: EntityQuery {
    func entities(for identifiers: [String]) async throws -> [RoutineEntity] {
        await RoutineEntity.load(ids: identifiers)
    }

    func suggestedEntities() async throws -> [RoutineEntity] {
        await RoutineEntity.load(ids: nil)
    }
}

struct RunRoutineIntent: AppIntent {
    static let title: LocalizedStringResource = "Run Routine"
    static let description = IntentDescription("Runs one of your bots' routines now.")
    // The session token is in the Keychain: Siri asks for the phone to be unlocked first.
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresAuthentication

    @Parameter(title: "Routine")
    var routine: RoutineEntity

    static var parameterSummary: some ParameterSummary {
        Summary("Run \(\.$routine)")
    }

    func perform() async throws -> some IntentResult & ProvidesDialog {
        let reply = await withCheckedContinuation { done in
            SiriBridge.shared.run(id: routine.id) { done.resume(returning: $0) }
        }
        return .result(dialog: IntentDialog(stringLiteral: reply))
    }
}

struct Nadi2Shortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: RunRoutineIntent(),
            phrases: ["Run a routine in \(.applicationName)"],
            shortTitle: "Run Routine",
            systemImageName: "play"
        )
    }
}
