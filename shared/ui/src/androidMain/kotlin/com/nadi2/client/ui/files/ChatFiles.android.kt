package com.nadi2.client.ui.files

import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.Composable
import com.nadi2.client.data.thread.FileCacheDisk

/** Not built here yet: files show as cards and pictures as tiles, as before. */
actual fun platformFileCacheDisk(): FileCacheDisk? = null

private object NoFileActions : FileActions {
    override val canShare: Boolean = false

    override fun open(path: String, name: String, onFailed: () -> Unit) = onFailed()

    override fun save(path: String, name: String, picture: Boolean, done: (SaveResult) -> Unit) = done(SaveResult(SaveOutcome.FAILED))

    override fun share(path: String, name: String, anchor: Rect?) = Unit
}

@Composable
internal actual fun rememberPlatformFileActions(): FileActions = NoFileActions

internal actual fun whiteSystemBars(on: Boolean) = Unit

internal actual fun deviceInDarkMode(): Boolean? = null
