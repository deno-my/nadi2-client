package com.nadi2.client.ui.computers

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsSectionScope
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pointask.Note
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.computers_open
import com.nadi2.client.ui.resources.computers_permission_hint
import com.nadi2.client.ui.resources.pointask_setup_accessibility
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.stringResource

/** Whether to help with a permission that the person went to allow. */
@Stable
internal class PermissionHelp {
    /** Open was pressed. */
    var opened = false

    var shown by mutableStateOf(false)
        internal set
}

/**
 * Help with a permission while it is [missing]: it shows once the person pressed Open, came back to this window
 * and the system had time to say that it is allowed now.
 */
@Composable
internal fun rememberPermissionHelp(missing: Boolean): PermissionHelp {
    val window = LocalWindowInfo.current
    val help = remember(missing) { PermissionHelp() }
    if (missing) LaunchedEffect(help, window) {
        var left = false
        snapshotFlow { window.isWindowFocused }.collectLatest { inFront ->
            if (!inFront) {
                left = help.opened
            } else if (left) {
                delay(ANSWER_MILLIS)
                help.shown = true
            }
        }
    }
    return help
}

/** The system is asked every second, so this long after coming back its answer is known. */
private const val ANSWER_MILLIS = 2_000L

/** The help under the row of the permission. */
internal fun SettingsSectionScope.permissionHint() = custom {
    Note(
        Nadi2Icons.CircleAlert, Nadi2Theme.colors.mutedForeground, stringResource(Res.string.computers_permission_hint), Nadi2Theme.colors.mutedForeground,
        Modifier.padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp),
    )
}

/** The one permission Point and Ask needs, with its [help]. Settings, Computers has the full list. */
@Composable
internal fun NeededPermission(systemVersion: Int, allowed: Set<ComputerPermission>, help: PermissionHelp, onOpen: () -> Unit, modifier: Modifier = Modifier, title: String? = null, footer: String? = null) {
    val name = permissionName(ComputerPermission.ACCESSIBILITY, systemVersion)
    val detail = stringResource(Res.string.pointask_setup_accessibility)
    val open = stringResource(Res.string.computers_open)
    SettingsSection(title, modifier.semantics { liveRegion = LiveRegionMode.Polite }, footer) {
        row(name, subtitle = detail, trailing = permissionTrailing(ComputerPermission.ACCESSIBILITY, allowed, open) {
            help.opened = true
            onOpen()
        })
        if (help.shown) permissionHint()
    }
}
