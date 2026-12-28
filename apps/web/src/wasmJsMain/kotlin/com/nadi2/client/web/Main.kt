package com.nadi2.client.web

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.notify.PageInFront
import com.nadi2.client.data.notify.SystemNotifier
import com.nadi2.client.ui.Nadi2App
import com.nadi2.client.ui.Nadi2Environment
import kotlinx.browser.document

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    ComposeViewport(document.body!!) {
        val page = remember { PageInFront() }
        DisposableEffect(page) { onDispose { page.stop() } }
        // The browser gets no notifications of chat news, only whether the app is in front.
        Nadi2App(remember { Nadi2Environment.inMemory(notifications = AppNotifications(page.active, SystemNotifier.None)) })
    }
}
