package com.nadi2.client.ui.computers

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.nadi2.client.data.computers.CloudComputer
import com.nadi2.client.data.computers.ComputersChange
import com.nadi2.client.data.computers.ComputersStore
import com.nadi2.client.data.computers.DeviceKind
import com.nadi2.client.data.computers.PairedDevice
import com.nadi2.client.data.computers.changesIn
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.devices_leave_confirm
import com.nadi2.client.ui.resources.devices_leave_text
import com.nadi2.client.ui.resources.devices_leave_title
import com.nadi2.client.ui.resources.devices_remove_confirm
import com.nadi2.client.ui.resources.devices_remove_other_text
import com.nadi2.client.ui.resources.devices_remove_text
import com.nadi2.client.ui.resources.devices_remove_title
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The person's devices in Settings, or the hosted computers of a Space in its settings, with the pages and questions over their list. */
@Stable
internal class DeviceSettings(private val store: ComputersStore, val showsDevices: Boolean, val showsCloud: Boolean, canSetBots: Boolean, private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) : ViewModel(scope) {
    private var openCloud: String? by mutableStateOf(null)
    private var removing: PairedDevice? by mutableStateOf(null)
    private var leaving by mutableStateOf(false)
    private var question: CloudQuestion? by mutableStateOf(null)
    private val search = TextFieldState()

    private val actions = DevicesActions(
        canSetBots,
        onRetry = { launch { store.state.value.open?.let { store.open(it.id) } ?: store.load() } },
        onOpen = {
            search.clearText()
            launch { store.open(it.id) }
        },
        onDefault = { launch { store.makeDefault(it.id) } },
        onRemove = { removing = it },
        onAccess = store::setAccess,
        onSave = { launch { store.saveAccess() } },
        onOpenCloud = {
            store.dismissFailed()
            openCloud = it.key
        },
        onCloud = { question = it },
    )

    fun open() = launch { store.load() }

    /** What was not saved is gone. */
    fun leave() {
        closeAll()
        store.dismissFailed()
    }

    private fun closeAll() {
        store.close()
        openCloud = null
        removing = null
        question = null
        leaving = false
    }

    /** Goes back to the lists; false when they show. Choices that were not saved are asked about first. */
    fun back(): Boolean {
        val open = store.state.value.open
        when {
            open?.bots?.dirty == true && !leaving -> leaving = true
            open != null || openCloud != null -> closeAll()
            else -> return false
        }
        return true
    }

    @Composable
    fun Lists(/** In place of the hosted computers while there are none. */ noCloud: @Composable () -> Unit = {}) {
        val state by store.state.collectAsState()
        DeviceLists(state, showsDevices, showsCloud, actions, noCloud)
    }

    /** The page over the lists; null while none is. */
    @Composable
    fun page(): SettingsAreaPage? {
        val state by store.state.collectAsState()
        state.openDevice?.let { device -> return SettingsAreaPage("device ${device.id}", device.name) { DevicePage(device, state, search, actions) } }
        val computer = cloud(state.cloud) ?: return null
        return SettingsAreaPage("cloud ${computer.key}", cloudName(computer)) { CloudPage(computer, state, actions) }
    }

    private fun cloud(all: List<CloudComputer>?): CloudComputer? = openCloud?.let { key -> all?.firstOrNull { it.key == key } }

    @Composable
    fun Questions() {
        removing?.let { device ->
            ConfirmDialog(
                stringResource(Res.string.devices_remove_title, device.name),
                stringResource(if (device.kind == DeviceKind.COMPUTER) Res.string.devices_remove_text else Res.string.devices_remove_other_text),
                stringResource(Res.string.devices_remove_confirm),
                onConfirm = {
                    removing = null
                    launch { store.remove(device.id) }
                },
                onDismiss = { removing = null },
                destructive = true,
            )
        }
        if (leaving) ConfirmDialog(
            stringResource(Res.string.devices_leave_title), stringResource(Res.string.devices_leave_text), stringResource(Res.string.devices_leave_confirm),
            onConfirm = ::closeAll, onDismiss = { leaving = false }, destructive = true,
        )
        question?.let { asked ->
            val state by store.state.collectAsState()
            fun change(work: suspend () -> Unit) {
                question = null
                launch(work)
            }
            val pricing = (state.cloud?.firstOrNull { it.key == asked.computer.key } ?: asked.computer).pricing
            if (asked.change == ComputersChange.RESIZE) {
                // Settings may have been open since before the promotion ended, or be open when it does.
                LaunchedEffect(asked) { store.refreshCloud() }
                LaunchedEffect(asked, pricing?.serverNow) {
                    delay(pricing?.changesIn ?: return@LaunchedEffect)
                    store.refreshCloud()
                }
            }
            CloudQuestionDialog(
                asked, pricing, state.busy,
                onResize = { size, now -> change { store.resize(asked.computer, size, now) } },
                onReset = { change { store.reset(asked.computer) } },
                onDelete = { change { store.deleteData(asked.computer) } },
                onDismiss = { question = null },
            )
        }
    }

    private fun launch(work: suspend () -> Unit) {
        scope.launch { work() }
    }
}
