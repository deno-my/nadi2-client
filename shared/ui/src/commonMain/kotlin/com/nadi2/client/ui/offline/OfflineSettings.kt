package com.nadi2.client.ui.offline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.formatSize
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.offline_clear
import com.nadi2.client.ui.resources.offline_clear_body
import com.nadi2.client.ui.resources.offline_clear_confirm
import com.nadi2.client.ui.resources.offline_clear_title
import com.nadi2.client.ui.resources.offline_footer
import com.nadi2.client.ui.resources.offline_keep
import com.nadi2.client.ui.resources.offline_kept
import com.nadi2.client.ui.resources.offline_section
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** Whether this device keeps chats and opened files, and the way to delete them; nothing where it cannot. */
@Composable
internal fun OfflineSettings() {
    val store = LocalOfflineStore.current ?: return
    val on by store.on.collectAsStateWithLifecycle()
    val used by store.used.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf(false) }
    LaunchedEffect(store, on) { store.measure() }
    val keep = stringResource(Res.string.offline_keep)
    val clear = stringResource(Res.string.offline_clear)
    val kept = used?.let { stringResource(Res.string.offline_kept, formatSize(it)) }
    val red = Nadi2Theme.colors.destructive
    SettingsSection(stringResource(Res.string.offline_section), footer = stringResource(Res.string.offline_footer)) {
        row(keep, trailing = SettingsTrailing.Switch(on, store::setOn))
        if (on) row(clear, subtitle = kept, titleColor = red, onClick = { asking = true })
    }
    if (asking) {
        ConfirmDialog(
            title = stringResource(Res.string.offline_clear_title),
            message = stringResource(Res.string.offline_clear_body),
            confirmLabel = stringResource(Res.string.offline_clear_confirm),
            destructive = true,
            onConfirm = {
                asking = false
                store.clear()
            },
            onDismiss = { asking = false },
        )
    }
}
