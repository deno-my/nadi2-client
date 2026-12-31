package com.nadi2.client.data.appcards

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Which addresses a connected app's card may reach. */
class AppCardPolicyTest {
    private fun connect(vararg declared: String, own: List<String> = emptyList()) =
        AppCardDomains.of(JsonObject(mapOf("connectDomains" to JsonArray(declared.map(::JsonPrimitive)))), own).connect

    @Test
    fun publicNamesOverASafeConnectionAreLetThrough() = assertEquals(
        listOf("https://api.example.com", "wss://live.example.com:8443", "https://*.example.org"),
        connect("https://API.example.com/", "wss://live.example.com:8443", "https://*.example.org", "https://api.example.com"),
    )

    @Test
    fun everythingElseIsLeftOut() = assertEquals(
        emptyList(),
        connect(
            "*", "https://*", "http://example.com", "https://example.com/path", "https://localhost", "https://box.local", "https://db.internal", "https://a.localhost",
            "https://127.0.0.1", "https://10.1", "https://1.0x7f", "https://[::1]", "https://metadata.google.internal", "https://metadata.goog", "https://example.com:0",
            "https://example.com:70000", "https://example.com; script-src *", "https://a..com", "https://-a.com", "https://user@example.com", "https://${"a".repeat(300)}.com",
        ),
    )

    @Test
    fun theAppsOwnServerIsNeverReached() = assertEquals(
        listOf("https://other.example.com"),
        connect("https://app.example.com", "https://*.example.com", "https://other.example.com", own = listOf("App.example.com")),
    )

    @Test
    fun aSocketIsOnlyToConnectTo() {
        val declared = JsonArray(listOf(JsonPrimitive("wss://live.example.com"), JsonPrimitive(7), JsonArray(emptyList())))
        assertEquals(emptyList(), AppCardDomains.of(JsonObject(mapOf("resourceDomains" to declared))).resource)
    }

    @Test
    fun atMostThirtyTwoCount() = assertEquals(32, connect(*Array(50) { "https://a$it.example.com" }).size)

    @Test
    fun thePolicyLetsInOnlyWhatWasGiven() {
        assertEquals(
            "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; font-src data:; media-src data: blob:; " +
                "connect-src 'none'; frame-src 'none'; object-src 'none'; form-action 'none'; base-uri 'none'",
            AppCardDomains.of(null).policy,
        )
        val given = AppCardDomains(listOf("https://api.example.com"), listOf("https://cdn.example.com"))
        assertEquals(
            "default-src 'none'; script-src 'unsafe-inline' https://cdn.example.com; style-src 'unsafe-inline' https://cdn.example.com; " +
                "img-src data: blob: https://cdn.example.com; font-src data: https://cdn.example.com; media-src data: blob: https://cdn.example.com; " +
                "connect-src https://api.example.com; frame-src 'none'; object-src 'none'; form-action 'none'; base-uri 'none'",
            given.policy,
        )
        assertEquals("""{"connectDomains":["https://api.example.com"],"resourceDomains":["https://cdn.example.com"]}""", given.granted.toString())
    }
}
