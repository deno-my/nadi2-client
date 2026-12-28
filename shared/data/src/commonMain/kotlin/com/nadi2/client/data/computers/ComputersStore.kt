package com.nadi2.client.data.computers

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What a change to the person's devices or the cloud computers did not do. */
enum class ComputersChange { REMOVE, MAKE_DEFAULT, SAVE_ACCESS, RESIZE, RESET, DELETE }

data class ComputersState(
    /** Null until they are read, and where the server does not give them. */
    val devices: List<PairedDevice>? = null,
    val cloud: List<CloudComputer>? = null,
    /** How each computer's bots are set, by its id. */
    val access: Map<String, List<DeviceBot>> = emptyMap(),
    val loadFailed: Boolean = false,
    val busy: Boolean = false,
    val failed: Failed? = null,
    /** The computer whose page is open, and its bots as the person sets them. */
    val open: OpenDevice? = null,
) {
    data class Failed(val change: ComputersChange, val error: Nadi2Error)

    data class OpenDevice(val id: String, val bots: BotAccessDraft? = null, val failed: Boolean = false)

    val openDevice: PairedDevice? get() = open?.let { o -> devices.orEmpty().firstOrNull { it.id == o.id } }
}

/**
 * The person's devices and the hosted computers of the Space whose chats show, for Settings. A part
 * the server does not give is null.
 */
class ComputersStore(
    private val devices: PairedDevicesApi?,
    /** The server tells which bots may use a computer. */
    private val canSetBots: Boolean,
    private val cloudIn: () -> CloudComputersApi?,
) {
    private val mutableState = MutableStateFlow(ComputersState())
    val state: StateFlow<ComputersState> = mutableState.asStateFlow()

    suspend fun load() = coroutineScope {
        val hosted = cloudIn()?.let { async { it.list() } }
        val own = devices?.list()
        mutableState.update {
            it.copy(
                devices = own?.getOrNull() ?: it.devices,
                loadFailed = own is Nadi2Result.Failure && it.devices == null,
            )
        }
        val cloud = hosted?.await()
        mutableState.update { it.copy(cloud = if (hosted == null) null else cloud?.getOrNull() ?: it.cloud, loadFailed = it.loadFailed || cloud is Nadi2Result.Failure && it.cloud == null) }
        if (canSetBots && devices != null) {
            val read = own?.getOrNull().orEmpty().filter { it.kind == DeviceKind.COMPUTER }.map { device -> async { device.id to devices.bots(device.id).getOrNull() } }
            for (answer in read) {
                val (id, bots) = answer.await()
                if (bots != null) mutableState.update { it.copy(access = it.access + (id to bots)) }
            }
        }
    }

    /** Opens the page of the computer [id] and reads its bots afresh. */
    suspend fun open(id: String) {
        mutableState.update { it.copy(open = ComputersState.OpenDevice(id), failed = null) }
        if (!canSetBots || devices == null || state.value.openDevice?.kind != DeviceKind.COMPUTER) return
        when (val read = devices.bots(id)) {
            is Nadi2Result.Success -> mutableState.update {
                if (it.open?.id != id) it else it.copy(open = ComputersState.OpenDevice(id, BotAccessDraft.of(read.value)), access = it.access + (id to read.value))
            }
            is Nadi2Result.Failure -> mutableState.update { if (it.open?.id != id) it else it.copy(open = ComputersState.OpenDevice(id, failed = true)) }
        }
    }

    /** Closes the page. What was not saved is gone. */
    fun close() = mutableState.update { it.copy(open = null, failed = null) }

    fun setAccess(bot: DeviceBot, mode: BotAccessMode) = mutableState.update { s ->
        val open = s.open ?: return@update s
        s.copy(open = open.copy(bots = open.bots?.with(bot, mode)), failed = null)
    }

    /** Saves the bots whose choice changed. One that fails stays unsaved, and those before it stay saved. */
    suspend fun saveAccess(): Boolean = change(ComputersChange.SAVE_ACCESS) {
        val open = state.value.open
        val draft = open?.bots
        if (devices == null || draft == null) return@change null
        for ((botId, mode) in draft.changed) {
            val sent = devices.setAccess(open.id, botId, mode)
            if (sent is Nadi2Result.Failure) return@change sent
            mutableState.update { s ->
                val bots = s.open?.takeIf { it.id == open.id }?.bots?.saved(botId) ?: return@update s
                s.copy(open = s.open.copy(bots = bots), access = s.access + (open.id to bots.bots))
            }
        }
        null
    }

    suspend fun makeDefault(id: String): Boolean = change(ComputersChange.MAKE_DEFAULT) {
        val sent = devices?.makeDefault(id)
        if (sent is Nadi2Result.Success) mutableState.update { s -> s.copy(devices = s.devices?.map { it.copy(isDefault = it.id == id) }) }
        sent
    }

    suspend fun remove(id: String): Boolean = change(ComputersChange.REMOVE) {
        val sent = devices?.remove(id)
        if (sent is Nadi2Result.Success) mutableState.update { s -> s.copy(devices = s.devices?.filter { it.id != id }, open = s.open?.takeIf { it.id != id }) }
        sent
    }

    /** Reads the hosted computers again, for prices that may have changed. What shows stays when that fails. */
    suspend fun refreshCloud() {
        cloudIn()?.let { readCloud(it) }
    }

    private suspend fun readCloud(api: CloudComputersApi) {
        api.list().getOrNull()?.let { list -> mutableState.update { it.copy(cloud = list) } }
    }

    suspend fun resize(computer: CloudComputer, size: MachineSize, now: Boolean): Boolean = changeCloud(ComputersChange.RESIZE) { it.resize(computer, size, now) }

    suspend fun reset(computer: CloudComputer): Boolean = changeCloud(ComputersChange.RESET) { api -> computer.computerId?.let { api.reset(it) } }

    suspend fun deleteData(computer: CloudComputer): Boolean = changeCloud(ComputersChange.DELETE) { api -> computer.computerId?.let { api.deleteData(it) } }

    fun dismissFailed() = mutableState.update { it.copy(failed = null) }

    private suspend fun changeCloud(what: ComputersChange, send: suspend (CloudComputersApi) -> Nadi2Result<Unit>?): Boolean = change(what) {
        val api = cloudIn() ?: return@change null
        val sent = send(api)
        readCloud(api)
        sent
    }

    /** One change at a time. Whether it went through. */
    private suspend fun change(what: ComputersChange, send: suspend () -> Nadi2Result<Unit>?): Boolean {
        if (state.value.busy) return false
        mutableState.update { it.copy(busy = true, failed = null) }
        val refused = send() as? Nadi2Result.Failure
        mutableState.update { it.copy(busy = false, failed = refused?.let { r -> ComputersState.Failed(what, r.error) }) }
        return refused == null
    }
}
