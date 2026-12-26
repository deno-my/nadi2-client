package com.nadi2.client.ui.offline

import androidx.compose.runtime.Composable
import com.nadi2.client.data.offline.OfflineDisk

/** A browser keeps nothing: its storage is open to whoever uses the computer next. */
@Composable
internal actual fun rememberOfflineDisk(): OfflineDisk? = null
