package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun Modifier.keyboardFollowsDrag(barHeight: () -> Int): Modifier = this
