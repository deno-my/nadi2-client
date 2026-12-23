package com.nadi2.client.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch

/**
 * Saves bytes as a file under a name: a save dialog on a computer, the Files app on a phone. The key
 * tells the copies the app keeps apart. [onNotice] gets the line that says how it went, or null when
 * the person cancelled.
 */
@Composable
internal fun rememberFileSaver(onNotice: (String?) -> Unit): (key: String, name: String, bytes: ByteArray) -> Unit {
    val files = LocalChatFiles.current
    val actions = rememberFileActions()
    val scope = rememberCoroutineScope()
    val notice by rememberUpdatedState(onNotice)
    return remember(files, actions, scope) {
        { key, name, bytes ->
            if (files != null) scope.launch {
                val path = files.cache.store("saved-$key-${bytes.contentHashCode().toUInt()}", bytes)
                actions.save(path, name, picture = false) { result -> scope.launch { notice(saveNotice(result, name)) } }
            }
        }
    }
}
