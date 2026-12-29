package com.nadi2.client.ui.pointask

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.data.live.LiveAnswer
import com.nadi2.client.data.live.LiveGrant
import com.nadi2.client.data.live.LiveLook
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveStart
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.live.LiveYes
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.BotFace
import com.nadi2.client.ui.computers.SETTLE_MILLIS
import java.awt.MouseInfo
import java.awt.event.KeyEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The permission while it is open. The box is empty in each new one, and is kept nowhere else. */
class LiveAsking(target: LiveTarget) {
    var target by mutableStateOf(target)

    /** Why it cannot be allowed now. */
    var why: LiveRefusal? by mutableStateOf(null)

    /** What it says has been there long enough to be read. */
    var settled by mutableStateOf(false)
    var switching by mutableStateOf(false)
    var answering by mutableStateOf(false)

    val canAllow: Boolean get() = settled && why == null && !answering

    /** It never comes back, whatever else looks like it. */
    val isGone: Boolean get() = why == LiveRefusal.Closed || why == LiveRefusal.Restarted
}

/**
 * One time of choosing a window and answering for it, as the layers show it. All that chooses or allows something is
 * heard only from the person's own mouse and keyboard.
 */
class LiveView(
    val bot: PointBot,
    /** Who gets what the bot hears and sees. */
    val provider: String,
    val faceOf: suspend (botId: String) -> BotFace?,
    private val isPerson: () -> Boolean,
    private val onClick: (ScreenPlace) -> Unit,
    private val onAllow: (LiveAsking) -> Unit,
    private val onClose: () -> Unit,
) {
    /** Where the pointer is; null when the system does not say. */
    var pointer: ScreenPlace? by mutableStateOf(null)
    var hover: LiveLook? by mutableStateOf(null)

    /** Null while a window is being chosen. */
    var asking: LiveAsking? by mutableStateOf(null)

    /** On the screen with this place the permission is shown. */
    var askedAt: ScreenPlace? by mutableStateOf(null)

    fun click(place: ScreenPlace) {
        if (asking == null && isPerson()) onClick(place)
    }

    fun switching(on: Boolean) {
        asking?.takeIf { it.settled && !it.answering && isPerson() }?.switching = on
    }

    fun change() {
        if (asking?.answering != false || !isPerson()) return
        asking = null
        hover = null
    }

    fun allow() {
        asking?.takeIf { it.canAllow && isPerson() }?.let(onAllow)
    }

    /** Anything may close it, as nothing comes of that. */
    fun close() = onClose()

    /** Whether the key goes no further: Escape closes, and nothing else does anything until the permission has settled. */
    fun press(event: KeyEvent): Boolean {
        if (event.id == KeyEvent.KEY_PRESSED && event.keyCode == KeyEvent.VK_ESCAPE) {
            close()
            return true
        }
        return asking?.settled != true
    }
}

/** What Live Assist draws. All of it is called on the drawing thread. */
internal interface LiveScreens {
    fun prepare()

    /** Shows the layers, with the keyboard, and answers their window numbers. */
    suspend fun open(view: LiveView): List<Long>

    /** The keyboard belongs to the layer with this place. */
    fun keyboardAt(place: ScreenPlace)

    fun changed(): Boolean

    fun close()

    /** Says for a moment, over other apps and without the keyboard, why nothing started. */
    fun tell(why: LiveRefusal)
}

/**
 * From the menu, a button or the shortcut to the person's Allow: chooses the window, asks, and hands on what was
 * allowed. While any of it is open, bots' commands on this Mac stand still ([hold]) and presses that a program makes
 * are not heard ([guard]). Nothing but a press in this app calls [start], and nothing but Allow makes a permission.
 */
class MacLiveAssist internal constructor(
    private val scope: CoroutineScope,
    private val device: LiveStart,
    private val bots: StateFlow<List<PointBot>?>,
    private val screens: LiveScreens,
    private val guard: PressGuard,
    private val hold: () -> AutoCloseable,
    private val pointer: () -> ScreenPlace?,
    private val locked: () -> Boolean,
    /** Who gets what the bot hears and sees, as the server says it. Without that nothing can be asked, and nothing opens. */
    private val provider: () -> String?,
    private val faceOf: suspend (botId: String) -> BotFace?,
    private val openApp: () -> Unit,
    private val onAllowed: (LiveGrant) -> Unit,
) {
    private var running: Job? = null
    private var end = CompletableDeferred<LiveGrant?>()
    private var telling: Job? = null

    init {
        scope.launch {
            device.ended.collect {
                if (it.why == LiveRefusal.Silent) tellOnceBack(it.why) else if (!it.began && it.why != LiveRefusal.Locked) screens.tell(it.why)
            }
        }
    }

    /**
     * Begins with the bot with this id, or the one the person was last with. By the shortcut it is the window in front,
     * when that is certain. Closes when it is open already. From any thread.
     */
    fun start(byShortcut: Boolean = false, botId: String? = null) {
        scope.launch {
            if (running?.isActive == true) {
                end.complete(null)
            } else {
                end = CompletableDeferred()
                running = scope.launch { run(end, byShortcut, botId) }
            }
        }
    }

    /** Closes it and ends what was allowed, such as when the Mac goes to sleep. From any thread. */
    fun close() {
        device.end()
        scope.launch { end.complete(null) }
    }

    /** The person may be away, so it stays until the mouse moves, and then as long as any other. */
    private fun tellOnceBack(why: LiveRefusal) {
        val place = pointer()
        telling?.cancel()
        telling = scope.launch {
            do {
                screens.tell(why)
                delay(TELL_MILLIS)
            } while (place != null && pointer() == place)
        }
    }

    private suspend fun run(end: CompletableDeferred<LiveGrant?>, byShortcut: Boolean, botId: String?) {
        telling?.cancel()
        val bots = bots.value ?: return openApp()
        val provider = provider() ?: return
        val bot = (if (botId == null) bots.firstOrNull() else bots.firstOrNull { it.id == botId }) ?: return openApp()
        var pressed = false
        var allowed: LiveGrant? = null
        val held = hold()
        guard.guard(true)
        try {
            var begun = false
            val refusal = withTimeoutOrNull(BEGIN_MILLIS) { device.begin().also { begun = true } } ?: LiveRefusal.Failed.takeUnless { begun }
            if (refusal != null) return if (refusal == LiveRefusal.Locked) Unit else screens.tell(refusal)
            // Before the layers are over it.
            val front = if (byShortcut) (device.inFront() as? LiveLook.Seen)?.target else null
            if (!end.isCompleted) allowed = choose(end, bot, provider, front) { pressed = true }
        } finally {
            guard.guard(false)
            held.close()
            device.leave()
            // One that was made while this closed belongs to nobody.
            if (pressed && allowed == null) device.end()
        }
        allowed?.let(onAllowed)
    }

    private suspend fun choose(end: CompletableDeferred<LiveGrant?>, bot: PointBot, provider: String, front: LiveTarget?, onPress: () -> Unit): LiveGrant? = coroutineScope {
        var layers = emptyList<Long>()
        var choosing: Job? = null
        var settling: Job? = null
        lateinit var view: LiveView

        fun settle(asking: LiveAsking) {
            asking.settled = false
            settling?.cancel()
            settling = launch {
                delay(SETTLE_MILLIS)
                asking.settled = true
            }
        }

        fun ask(target: LiveTarget, at: ScreenPlace) {
            view.askedAt = at
            view.asking = LiveAsking(target).also(::settle)
            screens.keyboardAt(at)
        }

        /** What the window is like now, for a permission that is still open. */
        fun hear(asking: LiveAsking, look: LiveLook) {
            if (view.asking !== asking || asking.isGone) return
            when (look) {
                is LiveLook.Refused -> {
                    if (look.why == LiveRefusal.Locked) end.complete(null)
                    settling?.cancel()
                    asking.settled = true
                    asking.why = look.why
                }
                is LiveLook.Seen -> {
                    if (asking.why != null || look.target.title != asking.target.title) settle(asking)
                    asking.target = look.target
                    asking.why = null
                }
            }
        }

        view = LiveView(
            bot, provider, faceOf, guard::isPerson,
            onClick = { place ->
                if (choosing?.isActive != true) choosing = launch {
                    when (val look = device.at(place, layers)) {
                        is LiveLook.Seen -> ask(look.target, place)
                        is LiveLook.Refused -> view.hover = look
                    }
                }
            },
            onAllow = { asking ->
                asking.answering = true
                onPress()
                launch {
                    val answer = device.allow(LiveYes(asking.target, bot.id, bot.spaceId, asking.switching))
                    asking.answering = false
                    when (answer) {
                        is LiveAnswer.Given -> end.complete(answer.grant)
                        is LiveAnswer.Changed -> hear(asking, LiveLook.Seen(answer.target))
                        is LiveAnswer.Refused -> hear(asking, LiveLook.Refused(answer.why))
                    }
                }
            },
            onClose = { end.complete(null) },
        )
        try {
            view.pointer = pointer()
            val at = front?.box?.let { ScreenPlace(it.x + it.width / 2.0, it.y + it.height / 2.0) }
            layers = screens.open(view)
            if (front != null && at != null) ask(front, at)
            launch { follow(view) }
            launch { look(view) { layers } }
            launch {
                while (true) {
                    delay(WATCH_MILLIS)
                    val asking = view.asking?.takeUnless { it.isGone || it.answering } ?: continue
                    val look = device.again(asking.target)
                    // What Allow is told counts more.
                    if (!asking.answering) hear(asking, look)
                }
            }
            launch {
                while (!isLocked() && !screens.changed()) delay(WATCH_MILLIS)
                end.complete(null)
            }
            launch {
                // Signed out, or the bot is no longer one of the person's own.
                bots.first { bots -> bots?.none { it.id == bot.id } != false }
                end.complete(null)
            }
            end.await()
        } finally {
            screens.close()
            coroutineContext.cancelChildren()
        }
    }

    private suspend fun follow(view: LiveView) {
        while (true) {
            val place = pointer()
            if (view.asking == null && place != null && place != view.pointer) {
                view.pointer = place
                screens.keyboardAt(place)
            }
            delay(FOLLOW_MILLIS)
        }
    }

    /** Names the window under the pointer, also when another one comes there. */
    private suspend fun look(view: LiveView, layers: () -> List<Long>) {
        var looked: ScreenPlace? = null
        var still = 0L
        while (true) {
            val place = view.pointer
            if (view.asking != null) {
                looked = null
            } else if (place != null && (place != looked || still >= WATCH_MILLIS)) {
                looked = place
                still = 0
                val look = device.at(place, layers())
                if (view.asking == null) view.hover = look
            }
            delay(LOOK_MILLIS)
            still += LOOK_MILLIS
        }
    }

    private suspend fun isLocked() = withContext(Dispatchers.Default) { locked() }

    companion object {
        /** Live Assist on this Mac, in the look and the language of [settings]. It is only made where it is shown. */
        fun create(device: LiveStart, bots: StateFlow<List<PointBot>?>, settings: AppSettingsStore, hold: () -> AutoCloseable, locked: () -> Boolean, provider: () -> String?, faceOf: suspend (String) -> BotFace?, openApp: () -> Unit, onAllowed: (LiveGrant) -> Unit) = MacLiveAssist(
            CoroutineScope(SupervisorJob() + Dispatchers.Main), device, bots, LivePanels(settings, CarbonKeys), MacPressGuard, hold,
            pointer = { MouseInfo.getPointerInfo()?.location?.let { ScreenPlace(it.x.toDouble(), it.y.toDouble()) } }, locked, provider, faceOf, openApp, onAllowed,
        )

        /** Its helper starts in this time. */
        private const val BEGIN_MILLIS = 10_000L
        private const val WATCH_MILLIS = 500L
        private const val FOLLOW_MILLIS = 8L
        private const val LOOK_MILLIS = 40L

        /** Shorter than [LiveScreens.tell] shows it. */
        private const val TELL_MILLIS = 4_000L
    }
}
