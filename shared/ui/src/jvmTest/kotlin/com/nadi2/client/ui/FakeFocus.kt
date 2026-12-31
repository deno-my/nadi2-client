package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi

/** Longer than the app waits for the system's answer once the person is back in the window. */
internal const val BACK_MILLIS = 2_100L

/** Whether the app's window is in front, which a test decides. */
internal class FakeFocus {
    private var focused by mutableStateOf(true)

    @Composable
    fun Window(content: @Composable () -> Unit) {
        val window = LocalWindowInfo.current
        val shown = remember(window) {
            object : WindowInfo by window {
                override val isWindowFocused get() = focused
            }
        }
        CompositionLocalProvider(LocalWindowInfo provides shown, content = content)
    }

    @OptIn(ExperimentalTestApi::class)
    fun leave(test: ComposeUiTest) = test.show(false)

    /** Back in the window, for as long as [millis]. */
    @OptIn(ExperimentalTestApi::class)
    fun comeBack(test: ComposeUiTest, millis: Long = BACK_MILLIS) {
        test.show(true)
        test.mainClock.advanceTimeBy(millis)
        test.waitForIdle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun ComposeUiTest.show(front: Boolean) {
        focused = front
        waitForIdle()
    }
}
