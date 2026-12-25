package com.nadi2.client.data.computers

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class ComputersStoreTest {
    private fun FakeThreadServer.transport() = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)

    private fun FakeThreadServer.devices() {
        json("/api/app/devices", """{"devices":[{"deviceId":"d1","name":"MacBook","platform":"macos","connected":true,"preferred":true},{"deviceId":"d2","name":"Mini","connected":false,"needsUpdate":true}],"phones":[{"deviceId":"p1","name":"iPhone"}],"browsers":[{"deviceId":"w1","name":"Chrome on MacBook"}]}""")
        json("/api/app/devices/d1/bots", """{"bots":[{"botId":"b1","name":"Writer","spaceId":"s","spaceName":"Home","mode":"ask"},{"botId":"b2","name":"nadi","spaceId":"s","spaceName":"Home"},{"botId":"b3","name":"Cook","spaceId":"s2","spaceName":"Work","mode":"never"},{"botId":"b4","name":"Atlas","spaceId":"s","spaceName":"Home","mode":"allow"}]}""")
    }

    private fun FakeThreadServer.store(cloud: Boolean = false, bots: Boolean = true) =
        ComputersStore(PairedDevicesApi(transport()), bots) { if (cloud) CloudComputersApi(transport(), "s") else null }

    @Test
    fun listsWhatThePersonPaired() = runTest {
        val server = FakeThreadServer(this).apply { devices() }
        val store = server.store()
        store.load()
        val devices = store.state.value.devices!!
        assertEquals(listOf("d1", "d2", "w1", "p1"), devices.map { it.id })
        assertEquals(listOf(DeviceKind.COMPUTER, DeviceKind.COMPUTER, DeviceKind.BROWSER, DeviceKind.PHONE), devices.map { it.kind })
        assertTrue(devices[0].isDefault && devices[0].connected == true && devices[1].needsUpdate)
        assertNull(devices[2].connected)
        assertNull(store.state.value.cloud)
        assertEquals(4, store.state.value.access["d1"]?.size)
    }

    @Test
    fun aBotNeverSetIsAlwaysAllowed() = runTest {
        val server = FakeThreadServer(this).apply { devices() }
        val store = server.store().apply { load(); open("d1") }
        val draft = assertNotNull(store.state.value.open?.bots)
        assertEquals(listOf("Atlas", "nadi", "Cook", "Writer"), draft.bots.map { it.name })
        assertEquals(BotAccessMode.ALLOW, draft.bots[1].mode)
        assertTrue(draft.severalSpaces)
    }

    @Test
    fun nothingIsSentUntilSave() = runTest {
        val server = FakeThreadServer(this).apply { devices() }
        val store = server.store().apply { load(); open("d1") }
        val (atlas, _, cook, writer) = store.state.value.open!!.bots!!.bots
        val before = server.bodies.size
        store.setAccess(atlas, BotAccessMode.NEVER)
        store.setAccess(writer, BotAccessMode.ALLOW)
        store.setAccess(cook, BotAccessMode.ASK)
        store.setAccess(cook, BotAccessMode.NEVER)
        assertEquals(before, server.bodies.size)
        assertEquals(setOf("b4", "b1"), store.state.value.open!!.bots!!.changed.keys, "one put back is not a change")
        assertEquals(listOf("Atlas", "nadi", "Cook", "Writer"), store.state.value.open!!.bots!!.bots.map { it.name }, "no row moves")

        server.json("/api/app/devices/d1/bots", """{"mode":"never"}""")
        assertTrue(store.saveAccess())
        assertEquals(listOf("""{"botId":"b4","mode":"never"}""", """{"botId":"b1","mode":"allow"}"""), server.bodies.drop(before))
        assertFalse(store.state.value.open!!.bots!!.dirty)
        assertEquals(BotAccessMode.NEVER, store.state.value.access["d1"]!!.first { it.botId == "b4" }.mode)
    }

    @Test
    fun whatWasNotSavedStaysToSaveAgainAndClosingDropsIt() = runTest {
        val server = FakeThreadServer(this).apply { devices() }
        val store = server.store().apply { load(); open("d1") }
        store.setAccess(store.state.value.open!!.bots!!.bots.last(), BotAccessMode.NEVER)
        server.json("/api/app/devices/d1/bots", """{"code":"NOT_FOUND","status":404,"message":"Not Found"}""", HttpStatusCode.NotFound)
        assertFalse(store.saveAccess())
        assertEquals(ComputersChange.SAVE_ACCESS, store.state.value.failed?.change)
        assertTrue(store.state.value.open!!.bots!!.dirty)
        store.close()
        assertNull(store.state.value.open)
        assertEquals(BotAccessMode.ASK, store.state.value.access["d1"]!!.first { it.botId == "b1" }.mode)
    }

    @Test
    fun makesOneTheDefaultAndRemovesAnother() = runTest {
        val server = FakeThreadServer(this).apply { devices() }
        val store = server.store().apply { load(); open("d2") }
        assertTrue(store.makeDefault("d2"))
        assertEquals(listOf("d2"), store.state.value.devices!!.filter { it.isDefault }.map { it.id })
        assertTrue(store.remove("d2"))
        assertEquals(listOf("d1", "w1", "p1"), store.state.value.devices!!.map { it.id })
        assertNull(store.state.value.open, "its page closes with it")
        assertEquals(1, server.paths("/api/app/devices/d2/remove").size)
        assertEquals(1, server.paths("/api/app/devices/d2/default").size)
    }

    @Test
    fun aSizeThisAppDoesNotKnowHidesOnlyThatSize() = runTest {
        val server = FakeThreadServer(this).apply { devices() }
        server.json("/api/app/spaces/s/computers", """[{"computerId":"c1","scope":"team","state":"running","configuredSize":"s","startedSize":"xl","canManage":true,"enabledSizes":["s","m","xl"]}]""")
        val computer = server.store(cloud = true).apply { load() }.state.value.cloud!!.single()
        assertNull(computer.size)
        assertEquals(MachineSize.S, computer.configuredSize)
        assertEquals(listOf(MachineSize.S, MachineSize.M), computer.enabledSizes)
    }

    @Test
    fun changesTheCloudComputersOfTheSpace() = runTest {
        val server = FakeThreadServer(this).apply { devices() }
        server.json(
            "/api/app/spaces/s/computers",
            """[{"computerId":"c1","scope":"team","unused":false,"kind":"k","name":null,"state":"running","configuredSize":"s","startedSize":"s","hasMachine":true,"savedBytes":18000000000,"savedAt":null,"lastActiveAt":null,"bots":[{"id":"b1","name":"Writer"},{"id":"b2","name":"Nadi"}],"busyBotName":null,"canManage":true,"enabledSizes":["s","m"]},
            {"computerId":null,"scope":"dedicated","unused":false,"kind":null,"name":"Travel planner","state":"not_started","configuredSize":"s","startedSize":null,"hasMachine":false,"savedBytes":null,"savedAt":null,"lastActiveAt":null,"bots":[{"id":"b3","name":"Travel planner"}],"busyBotName":null,"canManage":true,"enabledSizes":["s"]}]""",
        )
        val store = server.store(cloud = true).apply { load() }
        val (team, own) = store.state.value.cloud!!
        assertTrue(team.shared && team.canReset && team.canDelete && team.canResize)
        assertFalse(own.canReset || own.canDelete || own.canResize)

        assertTrue(store.resize(team, MachineSize.M, now = true))
        assertEquals("""{"size":"m"}""", server.bodies.last())
        assertEquals(1, server.paths("/api/app/spaces/s/computers/c1/resize").size)
        store.resize(team, MachineSize.M, now = false)
        assertEquals("""{"size":"m"}""", server.bodies.last())
        store.resize(own, MachineSize.S, now = true)
        assertEquals("""{"size":"s","botId":"b3"}""", server.bodies.last(), "one that has no machine is only saved")
        assertEquals(2, server.paths("/api/app/spaces/s/computers/size").size)
        store.reset(team)
        store.deleteData(team)
        assertEquals(1, server.paths("/api/app/spaces/s/computers/c1/reset").size)
        assertEquals(1, server.paths("/api/app/spaces/s/computers/c1/delete-data").size)
    }
}
