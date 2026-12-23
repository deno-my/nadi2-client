package com.nadi2.client.ui

import androidx.compose.runtime.compositionLocalOf
import com.nadi2.client.data.settings.ChatChoices

/** The chat switches of Settings, for the open chat and its cards. */
val LocalChatChoices = compositionLocalOf { ChatChoices() }
