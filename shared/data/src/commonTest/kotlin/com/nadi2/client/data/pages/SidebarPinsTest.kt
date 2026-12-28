package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SidebarPinsTest {
    private val weekend = """{"id":"s1","pageId":"p1","position":0,"createdAt":"2026-12-20T10:00:00.000Z","page":{"id":"p1","title":"Penang weekend","icon":null,"botId":"b1","groupId":null}}"""
    private val folder = """{"id":"s2","collectionId":"c1","position":1,"createdAt":"2026-12-20T10:00:00.000Z","page":null,"collection":{"id":"c1","name":"Trips"}}"""
    private val gone = """{"id":"s3","pageId":"p9","position":2,"createdAt":"2026-12-20T10:00:00.000Z","page":null}"""

    private fun store(server: FakeThreadServer) = SidebarPinsStore(SidebarPinsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)))

    @Test
    fun onlyPagesThatAreThereAreListed() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/sidebar-pins", "[$weekend,$folder,$gone]")
        val store = store(server)
        assertFalse(store.state.value.loaded)
        store.load()
        assertEquals(listOf(PinnedPage("p1", "Penang weekend", botId = "b1")), store.state.value.pages)
        assertTrue(store.state.value.loaded)

        server.json("/api/app/sidebar-pins", "", HttpStatusCode.ServiceUnavailable)
        store.load()
        assertEquals(1, store.state.value.pages.size, "what showed stays")
    }

    @Test
    fun unpinningShowsAtOnceAndIsPutBackWhenRefused() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/sidebar-pins", "[$weekend]")
        val store = store(server)
        store.load()
        val page = store.state.value.pages.single()

        server.json("/api/app/sidebar-pins/remove", """{"code":"X","status":500,"message":"No"}""", HttpStatusCode.InternalServerError)
        assertFalse(store.setPinned(page, false))
        assertTrue(store.state.value.isPinned("p1"))
        assertEquals(false, store.state.value.failed?.pinning)

        server.json("/api/app/sidebar-pins/remove", """{"ok":true}""")
        server.json("/api/app/sidebar-pins", "[]")
        assertTrue(store.setPinned(page, false))
        assertEquals("""{"pageId":"p1"}""", server.bodies.last())
        assertFalse(store.state.value.isPinned("p1"))
        assertEquals(null, store.state.value.failed)
    }

    @Test
    fun aPagePinnedGoesAfterTheOthers() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/sidebar-pins", "[$weekend]")
        val store = store(server)
        store.load()
        server.json("/api/app/sidebar-pins", "", HttpStatusCode.BadRequest)
        assertFalse(store.setPinned(PinnedPage("p2", "Weekly plan"), true))
        assertEquals("""{"pageId":"p2"}""", server.bodies.last())
        assertEquals(listOf("p1"), store.state.value.pages.map { it.id })
        assertEquals(true, store.state.value.failed?.pinning)
    }
}
