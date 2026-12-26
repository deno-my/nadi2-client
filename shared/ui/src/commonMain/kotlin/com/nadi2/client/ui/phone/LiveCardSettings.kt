package com.nadi2.client.ui.phone

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.phone_live_detail
import com.nadi2.client.ui.resources.phone_live_show
import com.nadi2.client.ui.resources.phone_live_title
import org.jetbrains.compose.resources.stringResource

/** Whether the bots at work show outside the app; nothing where the phone or the server has no such card. */
@Composable
internal fun LiveCardSettings() {
    val work = LocalPhoneSystem.current?.work ?: return
    val available by work.available.collectAsStateWithLifecycle()
    if (!available) return
    val on by work.on.collectAsStateWithLifecycle()
    val label = stringResource(Res.string.phone_live_show)
    SettingsSection(stringResource(Res.string.phone_live_title), footer = stringResource(Res.string.phone_live_detail)) {
        row(label, trailing = SettingsTrailing.Switch(on, work::setOn))
    }
}
