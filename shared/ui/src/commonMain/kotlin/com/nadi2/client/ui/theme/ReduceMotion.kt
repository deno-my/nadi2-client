package com.nadi2.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/** Whether the person asked their system for less motion. It follows a change while the app runs. */
@Composable
expect fun systemReducesMotion(): Boolean

/** True while nothing decorative may move. [Nadi2Theme] sets it. */
val LocalReduceMotion = staticCompositionLocalOf { false }
