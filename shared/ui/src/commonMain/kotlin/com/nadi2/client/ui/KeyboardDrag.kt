package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * On an iPhone, a finger that drags the messages down to the composer takes the keyboard down with
 * it, as in Messages: this element, the chat, follows the keyboard, which goes away or comes back
 * when the finger lifts. [barHeight] is the height in pixels of what stands on the keyboard. Other
 * systems leave the element as it is.
 */
@Composable
expect fun Modifier.keyboardFollowsDrag(barHeight: () -> Int): Modifier
