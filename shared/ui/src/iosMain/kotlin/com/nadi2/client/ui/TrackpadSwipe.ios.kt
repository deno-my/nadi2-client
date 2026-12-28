package com.nadi2.client.ui

import androidx.compose.ui.input.pointer.PointerEvent

internal actual fun PointerEvent.scrollDevice(): ScrollDevice = ScrollDevice.OTHER
