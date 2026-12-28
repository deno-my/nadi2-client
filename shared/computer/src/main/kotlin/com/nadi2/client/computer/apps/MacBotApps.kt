package com.nadi2.client.computer.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.computer.AppQuestion
import com.nadi2.client.data.computer.ComputerApps
import com.nadi2.client.data.computers.BotAccessMode
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** One thing a bot asks of this Mac, which the server waits [remainingMs] for. */
@Serializable
internal data class AppRequest(val id: String, val runId: String, val threadId: String, val remainingMs: Long, val operation: Operation) {
    @Serializable
    data class Operation(val action: String, val input: JsonObject)
}

/**
 * The Mac's own apps for bots. What a bot may not have is refused before any app hears of it: with the switch
 * off, for a bot the person keeps from this computer, and for Messages while its own switch is off.
 *
 * @param isOn whether bots may use this computer now.
 * @param messagesOn whether they may use Messages too.
 * @param accessOf what the person chose for a bot and this computer; null when it cannot be read.
 */
internal class MacBotApps(
    private val helper: AppHelper,
    private val isOn: () -> Boolean,
    private val messagesOn: () -> Boolean,
    private val accessOf: suspend (botId: String) -> BotAccessMode?,
    private val time: TimeSource = TimeSource.Monotonic,
    clock: Clock = Clock.systemUTC(),
) : ComputerApps {
    override val deviceKey: String = "mac-v1:${UUID.randomUUID()}"

    private val actions = CALENDAR_ACTIONS + REMINDER_ACTIONS + NOTES_ACTIONS + CONTACTS_ACTIONS + MAIL_ACTIONS + locationActions(clock) + MESSAGES_ACTIONS

    override suspend fun open(botId: String, accessServed: Boolean): Boolean = refusalFor(botId, accessServed) == null

    private suspend fun refusalFor(botId: String, accessServed: Boolean): String? = when {
        !isOn() -> DENIED
        !accessServed -> null
        else -> when (accessOf(botId)) {
            BotAccessMode.ALLOW, BotAccessMode.ASK -> null
            BotAccessMode.NEVER -> DENIED
            null -> UNAVAILABLE
        }
    }

    override suspend fun serve(transport: AppApiTransport, botId: String, accessServed: Boolean, current: () -> Boolean, ask: suspend (AppQuestion) -> Boolean) {
        val read = time.markNow()
        val query = listOf("botId" to botId, "deviceKey" to deviceKey)
        val requests = (transport.get(ServerRoute.DEVICE_REQUESTS.path, query, ListSerializer(AppRequest.serializer())) as? Nadi2Result.Success)?.value ?: return
        for (request in requests) {
            val left = { request.remainingMs.milliseconds - read.elapsedNow() }
            val live = { current() && isOn() && left() > Duration.ZERO }
            if (!live()) continue
            val action = actions[request.operation.action]
            // The question goes away with the time, and the server lets the request go by itself.
            val prepared = withTimeoutOrNull(left()) { outcome { prepare(request.operation, action, botId, accessServed, ask) } } ?: continue
            if (!live()) continue
            answer(transport, request, action, prepared, live, current)
        }
    }

    private suspend fun prepare(operation: AppRequest.Operation, action: AppAction?, botId: String, accessServed: Boolean, ask: suspend (AppQuestion) -> Boolean): Perform {
        refusalFor(botId, accessServed)?.let(::refuse)
        if (action == null) refuse(UNSUPPORTED)
        if (action.app == MESSAGES && !messagesOn()) refuse(DENIED)
        return action.prepare(AppWork(action.app, operation.input, helper, ask))
    }

    /** Takes the request for this Mac, does the work, and tells the server what came of it. */
    private suspend fun answer(transport: AppApiTransport, request: AppRequest, action: AppAction?, prepared: Outcome<Perform>, live: () -> Boolean, current: () -> Boolean) {
        val ids = fields("id" to request.id, "runId" to request.runId, "threadId" to request.threadId, "deviceKey" to deviceKey, "attemptId" to UUID.randomUUID())
        // The server lets one device answer, and says how long is left to start. Asking twice with one attempt is safe.
        val (asked, claim) = transport.claim(ids, live) ?: return
        var response = refusal(UNAVAILABLE)
        try {
            val inTime = current() && isOn() && claim.operation == request.operation && asked.elapsedNow() < claim.remainingMs.milliseconds
            response = when {
                !inTime -> response
                prepared is Outcome.Refused -> refusal(prepared.status)
                action?.app == MESSAGES && !messagesOn() -> refusal(DENIED)
                else -> {
                    val writes = action?.writes == true
                    val perform = (prepared as Outcome.Done).value
                    // What changes something is not cut off, so that the server hears what came of it.
                    val done = if (writes) withContext(NonCancellable) { outcome(UNCERTAIN) { perform() } } else outcome { perform() }
                    when {
                        done is Outcome.Refused -> refusal(done.status)
                        // Turned off while it was read, what was read stays here.
                        !writes && !isOn() -> response
                        else -> fields("status" to "ok", "data" to (done as Outcome.Done).value)
                    }
                }
            }
        } finally {
            withContext(NonCancellable) { twice({ true }) { transport.post(RESULT, JsonObject(ids + ("response" to response)), JsonElement.serializer()) } }
        }
    }

    private suspend fun AppApiTransport.claim(ids: JsonObject, live: () -> Boolean): Pair<TimeMark, AppRequest>? {
        var asked = time.markNow()
        val answer = twice(live) {
            asked = time.markNow()
            post(CLAIM, ids, AppRequest.serializer().nullable)
        }
        return (answer as? Nadi2Result.Success)?.value?.let { asked to it }
    }

    /** Only a request to the server is sent again, never what was done in an app. */
    private suspend fun <T> twice(again: () -> Boolean, send: suspend () -> Nadi2Result<T>): Nadi2Result<T> {
        val first = send()
        return if (first is Nadi2Result.Failure && first.error is Nadi2Error.Network && again()) send() else first
    }

    private suspend fun <T> AppApiTransport.post(path: String, body: JsonObject, answer: KSerializer<T>): Nadi2Result<T> =
        send("POST", path, emptyList(), body, JsonObject.serializer(), answer)

    private fun refusal(status: String) = fields("status" to status)

    private sealed interface Outcome<out T> {
        class Done<T>(val value: T) : Outcome<T>

        class Refused(val status: String) : Outcome<Nothing>
    }

    /** What went wrong without a name is [unknown]. Nothing of it is written down, as it can hold what was read. */
    private suspend fun <T> outcome(unknown: String = UNAVAILABLE, work: suspend () -> T): Outcome<T> = try {
        Outcome.Done(work())
    } catch (e: CancellationException) {
        throw e
    } catch (refused: Refusal) {
        Outcome.Refused(refused.status)
    } catch (_: Exception) {
        Outcome.Refused(unknown)
    }

    companion object {
        /** Beside [ServerRoute.DEVICE_REQUESTS]: this device takes a request, and what came of it. */
        const val CLAIM = "/thread/device-requests/claim"
        const val RESULT = "/thread/device-requests/result"

        private const val MESSAGES = "messages"
    }
}
