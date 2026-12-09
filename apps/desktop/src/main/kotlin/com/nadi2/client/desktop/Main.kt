package com.nadi2.client.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.nadi2.client.core.AppInfo
import com.nadi2.client.ui.Nadi2App

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = AppInfo.NAME,
        state = rememberWindowState(width = 900.dp, height = 640.dp),
    ) {
        Nadi2App()
    }
}
