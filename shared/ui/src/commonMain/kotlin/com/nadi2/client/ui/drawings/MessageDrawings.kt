package com.nadi2.client.ui.drawings

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import com.nadi2.client.ui.pages.HiddenWebs
import com.nadi2.client.ui.pages.PreviewWeb
import com.nadi2.client.ui.pages.RESIZED_MS
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.theme.Nadi2Colors
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** A formula's part of a [picture] of several, [scale] pixels to a point. */
@Immutable
internal class FormulaPicture(val picture: ImageBitmap, val box: FormulaBox, val scale: Float)

/** A diagram's picture, [box] points large. */
@Immutable
internal class DiagramPicture(val picture: ImageBitmap, val box: DiagramBox)

/**
 * The diagrams and formulas of the messages, drawn by the scripts the web uses, from the app's own
 * files, in a web view out of sight. The latest are kept. Main thread only.
 */
@Stable
internal class MessageDrawings(
    private val webs: HiddenWebs,
    private val scope: CoroutineScope,
    private val script: suspend (name: String) -> String = { Res.readBytes("files/drawings/$it").decodeToString() },
) {
    /** A null value is a formula that cannot be drawn. */
    private val formulas = mutableStateMapOf<Formula, FormulaPicture?>()
    private val order = ArrayDeque<Formula>()
    private val wanted = LinkedHashSet<Formula>()
    private var drawingFormulas: Job? = null

    private data class DiagramKey(val source: String, val colors: Nadi2Colors)

    private val diagrams = LinkedHashMap<DiagramKey, DiagramPicture?>()
    private val oneDiagram = Mutex()

    /** The drawn [formula], once it is; null while it is not and when it cannot be. */
    fun formula(formula: Formula): FormulaPicture? = formulas[formula]

    /** Asks for [asked] to be drawn. Those asked for together are drawn together. */
    fun want(asked: Collection<Formula>, density: Float) {
        wanted += asked.filter { it.tex.length <= MAX_FORMULA_LENGTH && it !in formulas }
        if (wanted.isEmpty() || drawingFormulas?.isActive == true) return
        drawingFormulas = scope.launch {
            delay(TOGETHER_MS)
            while (wanted.isNotEmpty()) {
                val batch = wanted.take(FORMULAS_AT_ONCE)
                wanted -= batch.toSet()
                val drawn = drawFormulas(batch, density) ?: continue
                batch.zip(drawn).forEach { (formula, picture) -> keep(formula, picture) }
            }
        }
    }

    private fun keep(formula: Formula, picture: FormulaPicture?) {
        formulas[formula] = picture
        order += formula
        while (order.size > KEPT_FORMULAS) formulas -= order.removeFirst()
    }

    private suspend fun drawFormulas(batch: List<Formula>, density: Float): List<FormulaPicture?>? {
        val page = formulaPage(script(KATEX), batch)
        return webs.open(page, FORMULAS_WIDTH, FORMULAS_HEIGHT, density) { web ->
            val boxes = answer(web)?.let { formulaBoxes(it, batch.size) } ?: return@open null
            val drawn = boxes.filterNotNull()
            if (drawn.isEmpty()) return@open boxes.map { null }
            val width = ceil(drawn.maxOf { it.x + it.width }).coerceAtMost(MAX_FORMULA_POINTS)
            web.resize(width, ceil(drawn.maxOf { it.y + it.height }).coerceAtMost(MAX_FORMULA_POINTS))
            delay(RESIZED_MS)
            val picture = web.picture(1f) ?: return@open null
            val scale = picture.width / width
            boxes.map { box -> box?.takeIf { it.x + it.width <= width && (it.y + it.height) * scale <= picture.height + 1 }?.let { FormulaPicture(picture, it, scale) } }
        }
    }

    /** The picture of [source] that is kept, if there is one. */
    fun diagram(source: String, colors: Nadi2Colors): DiagramPicture? = diagrams[DiagramKey(source, colors)]

    /** Draws [source]; null when it is no diagram Mermaid can draw, and then its source is shown. */
    suspend fun drawDiagram(source: String, colors: Nadi2Colors, dark: Boolean, density: Float): DiagramPicture? {
        val key = DiagramKey(source, colors)
        return oneDiagram.withLock {
            if (key in diagrams) return@withLock diagrams[key]
            var answered = false
            val drawn = webs.open(diagramPage(script(MERMAID), source, colors, dark), DIAGRAM_START, DIAGRAM_START, density) { web ->
                val answer = answer(web) ?: return@open null
                val box = diagramBox(answer) ?: return@open null.also { answered = true }
                web.resize(box.width, box.height)
                delay(RESIZED_MS)
                web.picture(1f)?.let { DiagramPicture(it, box) }
            }
            // One that ran out of time may still be drawn when its message is shown again.
            if (drawn != null || answered) {
                diagrams[key] = drawn
                if (diagrams.size > KEPT_DIAGRAMS) diagrams.remove(diagrams.keys.first())
            }
            drawn
        }
    }

    private suspend fun answer(web: PreviewWeb): String? = withTimeoutOrNull(DRAW_MS) {
        var said = drawingAnswer(web.title())
        while (said == null) {
            delay(POLL_MS)
            said = drawingAnswer(web.title())
        }
        said
    }

    private companion object {
        const val KATEX = "katex.min.js"
        const val MERMAID = "mermaid.min.js"
        const val TOGETHER_MS = 40L
        const val POLL_MS = 40L
        const val DRAW_MS = 15_000L
        const val FORMULAS_AT_ONCE = 12
        const val KEPT_FORMULAS = 400
        const val KEPT_DIAGRAMS = 16
        const val FORMULAS_WIDTH = 1_200f
        const val FORMULAS_HEIGHT = 400f
        const val MAX_FORMULA_POINTS = 2_000f
        const val DIAGRAM_START = 800f
    }
}

/** Draws the messages' diagrams and formulas; null where they are shown as their source. */
internal val LocalMessageDrawings = staticCompositionLocalOf<MessageDrawings?> { null }
