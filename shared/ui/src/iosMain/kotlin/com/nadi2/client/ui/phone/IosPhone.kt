package com.nadi2.client.ui.phone

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.auth.KeychainSecureStore
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.meetings.MeetingChat
import com.nadi2.client.data.phone.Arrival
import com.nadi2.client.data.phone.Arrivals
import com.nadi2.client.data.phone.DeviceCalendar
import com.nadi2.client.data.phone.LiveCards
import com.nadi2.client.data.phone.SharedItem
import com.nadi2.client.data.phone.UnsentWords
import com.nadi2.client.data.phone.WorkCard
import com.nadi2.client.data.phone.WorkCards
import com.nadi2.client.data.phone.dropUnfinishedShares
import com.nadi2.client.data.prefs.UserDefaultsLocalPreferences
import com.nadi2.client.data.siri.SiriSession
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.LAST_CHAT_KEY
import com.nadi2.client.ui.attach.sharedAttachment
import com.nadi2.client.ui.defaultConfig
import com.nadi2.client.ui.meetings.MeetingCard
import com.nadi2.client.ui.meetings.MeetingHost
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.siri_no_chat
import com.nadi2.client.ui.resources.siri_signed_out
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification

/** What the app's Swift code does for the shared app: WidgetKit and ActivityKit cannot be called from Kotlin. Each call may come on any thread. */
interface PhoneBridge {
    fun reloadWidgets()

    /** Shows [card], the state of `WorkActivityAttributes` as JSON, unless a card shows already. */
    fun startWork(card: String)

    fun refreshWork()

    fun endWork()

    fun endUnfollowedWork(request: Int)

    /** Ends what a message spoken to Siri still shows. */
    fun endVoice()

    /** Whether the person lets the app show Live Activities. */
    fun cardsAllowed(): Boolean

    /** Shows the clock and Stop of a meeting that began at [startedAt], in seconds since 1970. */
    fun startMeeting(botId: String, spaceId: String, botName: String, startedAt: Double)

    fun endMeeting()
}

/** The phone's own places: what the app's Swift code tells the shared app, and asks of it. */
object IosPhone {
    private var bridge: PhoneBridge? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val preferences by lazy { UserDefaultsLocalPreferences() }
    private val session by lazy { SiriSession(SessionTokenStore(KeychainSecureStore()), defaultConfig(), { null }) }
    private val unsent by lazy { UnsentWords(preferences) }
    private val arrivals = Arrivals()
    private val shelf = BotShelf(AppGroupFolder, png = { it.png(PICTURE_PIXELS) }, reload = { bridge?.reloadWidgets() })

    private val work by lazy {
        WorkCards(
            object : LiveCards {
                override fun start(card: WorkCard) {
                    bridge?.startWork(card.encoded())
                }

                override fun refresh() {
                    bridge?.refreshWork()
                }

                override fun end() {
                    bridge?.endWork()
                }

                override fun endUnfollowed(request: Int) {
                    bridge?.endUnfollowedWork(request)
                }
            },
            preferences, scope,
        ) { session.transport(null) }
    }

    /** Records in-person meetings; there once the app's screens are. */
    internal var meetings: MeetingHost? = null

    /** Stop, pressed on the Lock Screen. Calls [done] once what was recorded is saved, or at once when nothing is recorded. */
    fun stopMeeting(done: () -> Unit) {
        meetings?.stopAndSave(done) ?: done()
    }

    /** Before a message is spoken to Siri: false while a meeting or dictation has the microphone. */
    fun takeMicrophone(): Boolean = MicrophoneTurn.device.let { it.take(MicrophoneUser.VOICE_MESSAGE) || it.user.value == MicrophoneUser.VOICE_MESSAGE }

    fun giveBackMicrophone() = MicrophoneTurn.device.giveBack(MicrophoneUser.VOICE_MESSAGE)

    internal val meetingCard = object : MeetingCard {
        override val allowed: Boolean get() = bridge?.cardsAllowed() != false

        override fun show(chat: MeetingChat, millis: Long) {
            bridge?.startMeeting(chat.botId, chat.spaceId.orEmpty(), chat.botName, (Clock.System.now().toEpochMilliseconds() - millis) / 1000.0)
        }

        override fun hide() {
            bridge?.endMeeting()
        }
    }

    internal val system by lazy { PhoneSystem(shelf, arrivals, work, DeviceCalendar(IosCalendars()), onWordsKept = unsent::remove) }

    /** Call as the app starts, also when iOS starts it in the background. */
    fun start(bridge: PhoneBridge) {
        if (this.bridge != null) return
        this.bridge = bridge
        for (words in unsent.all()) arrive(words)
        // The share sheet cannot always open the app. What it left is taken when the person does.
        NSNotificationCenter.defaultCenter.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) { _ -> takeShared() }
    }

    /** The showing live card's push [token], written as hex, and the number of the question it asks. */
    fun workToken(token: String, request: Int) = work.cardToken(token, request)

    /** The token this phone's live cards are started with. */
    fun workStartToken(token: String) = work.startToken(token)

    /**
     * Before a message is spoken to Siri: gives the chat it goes to, the one opened last, as
     * `spaceId/botId`, or else the reason there is none. Read before recording, as the phone can be
     * locked again by its end.
     */
    fun voiceChat(done: (chat: String?, reason: String) -> Unit) {
        scope.launch {
            val chat = preferences.string(LAST_CHAT_KEY)?.ifEmpty { null }
            when {
                session.transport(null) == null -> done(null, getString(Res.string.siri_signed_out))
                chat == null -> done(null, getString(Res.string.siri_no_chat))
                else -> done(chat, "")
            }
        }
    }

    /** Puts [text], which could not be sent to [chat], in that chat's message box, also when the app is closed meanwhile. */
    fun keepUnsent(chat: String, text: String) {
        // Signed out meanwhile: the next person to sign in must not find them.
        scope.launch { if (session.transport(null) != null) arrive(unsent.add(chat, text)) }
    }

    private fun arrive(words: UnsentWords.Words) =
        arrivals.add(Arrival(words.chat.substringAfter('/'), words.chat.substringBefore('/'), words.text, opens = false, key = words.key))

    /** Takes what the share sheet left for a chat. Its files move out of the shared folder, which keeps nothing of them. */
    internal fun takeShared() {
        val folder = AppGroupFolder
        val root = folder.root ?: return
        if (folder.names(SHARED).isEmpty()) return
        scope.launch {
            folder.dropUnfinishedShares(SHARED, Clock.System.now())
            for (name in folder.names(SHARED).sorted()) {
                val path = "$SHARED/$name"
                val shared = folder.read("$path/share.json")?.let { runCatching { Nadi2Json.decodeFromString(SharedItem.serializer(), it.decodeToString()) }.getOrNull() } ?: continue
                // Files were copied one by one while the share sheet was open. The list of them is written last, so it is whole.
                val files = shared.files.mapNotNull { sharedAttachment("$root/$path/${it.path}", it.name) }
                folder.delete(path)
                val fresh = Clock.System.now().toEpochMilliseconds() - shared.at < SHARE_AGE.inWholeMilliseconds
                arrivals.add(Arrival(shared.botId, shared.spaceId, shared.text, files, opens = fresh))
            }
        }
    }

    /** Nobody is signed in: nothing of theirs stays outside the app. */
    internal fun clear() {
        shelf.clear()
        AppGroupFolder.delete(SHARED)
        AppGroupFolder.forgetOldBots()
        arrivals.clear()
        unsent.clear()
        bridge?.endWork()
        bridge?.endVoice()
    }

    private const val SHARED = "shared"
    private const val PICTURE_PIXELS = 162

    /** After that, what was shared waits in its message box and does not open over what the person does. */
    private val SHARE_AGE = 5.minutes
}
