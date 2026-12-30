package com.nadi2.client.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import com.nadi2.client.ui.theme.contrastRatio

/*
 * The Nadi2 tile with eyes, which a bot in the logo avatar set has until it is given a shape. The
 * path data is copied from the web app's logo-avatar-art.ts.
 */

/** The tile's own box, 0 to this each way. */
internal const val LOGO_BOX = 100f

internal val logoTile: Path by lazy { parsePath(LOGO_TILE) }
internal val logoEyes: List<Path> by lazy { LOGO_EYES.map(::parsePath) }

private fun parsePath(data: String): Path = PathParser().parsePathString(data).toPath()

/** The logo avatar's eyes are white, or ink on a pale tile. */
internal fun logoEyeInk(tile: Color): Color = if (contrastRatio(Color.White, tile) < 2.5) Color(0xFF0B0B0F) else Color.White

/** A near-white tile gets a hairline, as it would vanish on a white page. */
internal fun logoNeedsOutline(tile: Color): Boolean = contrastRatio(Color.White, tile) < 1.5

/** The rounded tile of the logo avatar, in a box from 0 to 100. */
internal const val LOGO_TILE: String =
    "M24.088 0H75.912A24.088 24.088 0 0 1 100 24.088V75.912A24.088 24.088 0 0 1 75.912 100H24.088A24.088 24.088 0 0 1 0 75.912V24.088A24.088 24.088 0 0 1 " +
        "24.088 0Z"

/** The logo avatar's eyes, in the same box. */
internal val LOGO_EYES: List<String> = listOf(
    "M16.934 44.161L16.978 43.015L17.117 41.876L17.336 40.752L17.65 39.65L18.044 38.577L18.526 37.533L19.088 36.533L19.723 35.577L20.431 34.679L21.212 " +
        "33.839L22.051 33.058L22.949 32.35L23.905 31.715L24.905 31.153L25.949 30.686L27.044 30.336L28.175 30.182L29.343 30.358L30.496 30.949L31.533 " +
        "31.818L32.445 32.526L33.358 32.657L34.401 32.204L35.613 31.599L36.869 31.277L38.051 31.365L39.124 31.774L40.102 32.365L41.015 33.058L41.854 " +
        "33.839L42.635 34.679L43.343 35.577L43.978 36.533L44.54 37.533L45.022 38.577L45.416 39.65L45.73 40.752L45.949 41.876L46.088 43.015L46.131 " +
        "44.161V55.839A14.599 14.599 0 0 1 16.934 55.839V44.161Z",
    "M53.869 44.161L53.912 43.015L54.051 41.876L54.27 40.752L54.584 39.65L54.978 38.577L55.46 37.533L56.022 36.533L56.657 35.577L57.365 34.679L58.146 " +
        "33.839L58.985 33.058L59.883 32.35L60.839 31.708L61.818 31.109L62.766 30.409L63.635 29.299L64.504 27.642L65.62 26.168L67.044 26.044L68.467 " +
        "27.255L69.686 28.642L70.796 29.482L71.883 29.92L72.978 30.27L74.051 30.672L75.095 31.153L76.095 31.715L77.051 32.35L77.949 33.058L78.788 33.839L79.569 " +
        "34.679L80.277 35.577L80.912 36.533L81.474 37.533L81.956 38.577L82.35 39.65L82.664 40.752L82.883 41.876L83.022 43.015L83.066 44.161V55.839A14.599 " +
        "14.599 0 0 1 53.869 55.839V44.161Z",
)
