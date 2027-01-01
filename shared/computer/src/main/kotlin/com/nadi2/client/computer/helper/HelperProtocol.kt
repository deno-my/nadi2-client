package com.nadi2.client.computer.helper

import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.DesktopWindow
import com.nadi2.client.computer.LeftOut
import com.nadi2.client.computer.PageText
import com.nadi2.client.computer.RefusalReason
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/*
 * The messages of the helper in shared/computer/helper, whose README describes them. The helper refuses a
 * request with a field it does not know.
 */

internal const val HELPER_PROTOCOL = 1

/** For cleaning up, where the reason for it is what matters and not that a step of it failed too. */
internal inline fun ignoringFailure(step: () -> Unit) {
    try {
        step()
    } catch (_: Exception) {
        // The caller has a better reason to report.
    }
}

internal val helperJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

@Serializable
internal data class HelperRequest(val id: Long, val session: Long, val method: String, val params: JsonObject, val v: Int = HELPER_PROTOCOL)

@Serializable
internal data class HelperAnswer(
    val v: Int,
    val id: Long? = null,
    val session: Long? = null,
    val ok: JsonObject? = null,
    val error: HelperError? = null,
    /** Said without being asked: `person`, with what they did in [what], and for a `press` the process that made it in [by]. */
    val event: String? = null,
    val what: String? = null,
    val by: Long? = null,
)

@Serializable
internal data class HelperError(val code: String, val message: String) {
    fun toException(): ComputerUseException {
        val reason = when (code) {
            "stale" -> return ComputerUseException.StaleTarget(message)
            // With "busy" another helper takes the pictures: this one is well, and nobody has to allow anything.
            "failed", "not_found", "ambiguous", "busy" -> return ComputerUseException.Failed(message)
            "not_in_front" -> RefusalReason.NotInFront
            "covered" -> RefusalReason.Covered
            "outside_window" -> RefusalReason.OutsideWindow
            "window_gone", "window_changed" -> RefusalReason.WindowGone
            "user_took_over" -> RefusalReason.UserTookOver
            "no_permission" -> RefusalReason.NoPermission
            "cancelled", "dropped" -> RefusalReason.Cancelled
            else -> RefusalReason.Other
        }
        return ComputerUseException.Refused(message, reason)
    }
}

@Serializable
internal data class WireStatus(
    val protocol: Int,
    @SerialName("screen_recording") val screenRecording: Boolean,
    val accessibility: Boolean,
)

@Serializable
internal data class WireWindows(val windows: List<WireWindow>)

@Serializable
internal data class WireWindow(
    val window: Long,
    val pid: Long,
    @SerialName("started_ms") val startedMillis: Long,
    val app: String,
    val title: String,
    val bounds: List<Int>,
    @SerialName("belongs_as") val belongsAs: String? = null,
) {
    fun toWindow() = DesktopWindow(window, pid, startedMillis, app, title, bounds.toBounds(), belongsAs != null, belongsAs == "dialog")
}

@Serializable
internal data class WireExplained(
    @SerialName("on_screen") val onScreen: List<WireOwnWindow>,
    @SerialName("not_on_screen") val notOnScreen: List<WireOffScreen>,
)

/** A window of the target's app, front to back, and what the helper made of it. */
@Serializable
internal data class WireOwnWindow(
    val window: Long,
    val layer: Int,
    val order: String,
    val bounds: List<Int>,
    /** Without a clear margin around the window. */
    val frame: List<Int>? = null,
    val listed: List<WireListed>,
    val middle: String? = null,
    @SerialName("counted_as") val countedAs: String? = null,
    @SerialName("why_not") val whyNot: String? = null,
)

/** A window that Accessibility lists and that is not on the screen. */
@Serializable
internal data class WireOffScreen(val bounds: List<Int>? = null, val listed: WireListed)

/** A window as Accessibility lists it. */
@Serializable
internal data class WireListed(val role: String, val subrole: String, val modal: Boolean)

@Serializable
internal data class WireTarget(val target: Long)

@Serializable
internal data class WireControl(
    val id: String,
    val role: String,
    val name: String = "",
    val text: String = "",
    val bounds: List<Int>,
    val editable: Boolean = false,
    val focused: Boolean = false,
) {
    fun toControl() = UiControl(id, role, name, text, bounds.toBounds(), editable, focused)
}

@Serializable
internal data class WireText(val text: String, val row: Boolean = false)

@Serializable
internal data class WireControls(
    val revision: Long,
    /** Also when changes were asked for: the helper forgets old readings. */
    val full: Boolean,
    val controls: List<WireControl> = emptyList(),
    val truncated: Boolean = false,
    val added: List<WireControl> = emptyList(),
    val changed: List<WireControl> = emptyList(),
    val removed: List<String> = emptyList(),
    val texts: List<WireText> = emptyList(),
    @SerialName("left_out") val leftOut: List<String> = emptyList(),
) {
    fun toTree(): UiTree = if (full) {
        val missing = LeftOut.entries.filter { it.name.lowercase() in leftOut }.toSet()
        UiTree.Full(revision, controls.map { it.toControl() }, truncated, texts.map { PageText(it.text, it.row) }, missing)
    } else {
        UiTree.Changes(revision, added.map { it.toControl() }, changed.map { it.toControl() }, removed)
    }
}

@Serializable
internal data class WireScreenshot(
    val frame: Long,
    val unchanged: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val jpeg: String = "",
)

/** A window as `window_at` and `front_window` give it. */
@Serializable
internal data class WireChosen(
    val window: Long,
    val pid: Long,
    @SerialName("started_ms") val startedMillis: Long,
    val app: String,
    val title: String,
    val bounds: List<Int>,
    val spot: List<Int>? = null,
)

/** The same window as `window_again` gives it. */
@Serializable
internal data class WireAgain(val title: String, val bounds: List<Int>, val hidden: Boolean)

/** Where an action on a live window happened. */
@Serializable
internal data class WireActed(val at: List<Int>? = null, val bounds: List<Int>? = null)

internal fun List<Int>.toBounds(): ControlBounds {
    require(size == 4) { "there are $size bounds, not 4" }
    return ControlBounds(this[0], this[1], this[2], this[3])
}
