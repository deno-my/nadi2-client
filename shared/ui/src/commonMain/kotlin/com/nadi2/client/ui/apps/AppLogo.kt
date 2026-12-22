package com.nadi2.client.ui.apps

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AppLogos
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.AppMarks
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.photo.decodePhoto
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * An SVG picture's bytes as a painter, or null where the platform cannot draw SVG (Android), so the
 * app's built-in mark or first letter shows instead. Throws when the bytes are not a readable SVG.
 */
internal expect fun decodeSvg(bytes: ByteArray, density: Density): Painter?

/** The catalog's logos, drawn once and kept while the session lasts. */
class AppLogoPainters(private val logos: AppLogos) {
    private val painters = HashMap<String, Painter>()
    private val lock = Mutex()

    fun cached(path: String): Painter? = painters[path]

    suspend fun painter(path: String, density: Density): Painter? {
        painters[path]?.let { return it }
        return lock.withLock {
            painters[path] ?: logos.bytes(path)?.let { decode(it, density) }?.also { painters[path] = it }
        }
    }

    private fun decode(bytes: ByteArray, density: Density): Painter? {
        val head = bytes.copyOf(minOf(bytes.size, 256)).decodeToString().trimStart()
        return if (head.startsWith("<")) {
            try {
                decodeSvg(bytes, density)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        } else {
            decodePhoto(bytes)?.let(::BitmapPainter)
        }
    }
}

/** The logos of the signed-in session; null in previews and tests, which then draw first letters. */
val LocalAppLogos = staticCompositionLocalOf<AppLogoPainters?> { null }

/**
 * An app's logo at [size], from the catalog's [path]; the drawn mark the app has built in, or its
 * first letter on a tile, until it has loaded or when there is none. Custom servers show a plug.
 */
@Composable
fun AppLogo(name: String, path: String?, size: Dp, modifier: Modifier = Modifier, appId: String? = null, custom: Boolean = false) {
    val colors = Nadi2Theme.colors
    val logos = LocalAppLogos.current
    val density = LocalDensity.current
    val painter by produceState(path?.let { logos?.cached(it) }, path, logos) {
        if (path != null && logos != null && value == null) value = logos.painter(path, density)
    }
    val shape = RoundedCornerShape(size * 0.22f)
    val shown = painter
    when {
        shown != null -> Image(shown, null, modifier.size(size).clip(shape), contentScale = ContentScale.Fit)
        AppMarks.of(appId) != null -> Nadi2Icon(AppMarks.of(appId)!!, size, Color.Unspecified, modifier)
        else -> Box(
            // The name beside it says the same.
            modifier.size(size).clip(shape).background(colors.muted).clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) {
            if (custom) {
                Nadi2Icon(Nadi2Icons.Plug, size * 0.5f, colors.mutedForeground)
            } else {
                Text(name.take(1).uppercase(), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

/** A tile for an account in its card: its name's first letter. */
@Composable
internal fun AccountInitial(name: String, size: Dp = 32.dp) {
    val colors = Nadi2Theme.colors
    Box(
        Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(colors.muted).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) { Text(name.take(1).uppercase(), color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium)) }
}
