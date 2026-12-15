package com.nadi2.client.ui

import androidx.compose.runtime.Composable

/**
 * The system's own way back, such as Android's back button. It does nothing on iOS: there Compose
 * would take the swipe from the left edge for it, and [PhonePages] follows that swipe itself.
 */
@Composable
expect fun SystemBack(enabled: Boolean, onBack: () -> Unit)
