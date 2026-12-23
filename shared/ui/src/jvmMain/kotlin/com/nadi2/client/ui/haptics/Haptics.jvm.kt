package com.nadi2.client.ui.haptics

import androidx.compose.runtime.Composable

@Composable
internal actual fun rememberHapticPlayer(): ((HapticMoment) -> Unit)? = null
