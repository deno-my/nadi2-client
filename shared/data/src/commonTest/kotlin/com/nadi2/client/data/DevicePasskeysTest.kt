package com.nadi2.client.data

import com.nadi2.client.data.auth.PasskeyCreation
import com.nadi2.client.data.auth.PasskeyRequest
import com.nadi2.client.data.auth.createdPasskey
import com.nadi2.client.data.auth.signedPasskey
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class DevicePasskeysTest {
    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun readsWhatTheSystemNeedsFromTheServersOptions() {
        val made = assertNotNull(PasskeyCreation.of(json("""{"challenge":"-_8","rp":{"id":"nadi.bot","name":"Nadi Bot"},"user":{"id":"dTE","name":"aina@example.com","displayName":"Aina"},"excludeCredentials":[{"id":"AQI","type":"public-key"}]}""")))
        assertEquals("nadi.bot", made.domain)
        assertContentEquals(byteArrayOf(-5, -1), made.challenge)
        assertEquals("u1", made.userId.decodeToString())
        assertContentEquals(byteArrayOf(1, 2), made.existing.single())
        assertEquals("nadi.bot", PasskeyRequest.of(json("""{"challenge":"AQI","rpId":"nadi.bot"}"""))?.domain)
        assertNull(PasskeyRequest.of(json("""{"challenge":"AQI"}""")))
    }

    @Test
    fun answersAsABrowserDoes() {
        val id = byteArrayOf(-5, -1)
        val made = createdPasskey(id, byteArrayOf(1), byteArrayOf(2))
        assertEquals(json("""{"id":"-_8","rawId":"-_8","type":"public-key","authenticatorAttachment":"platform","clientExtensionResults":{},"response":{"clientDataJSON":"AQ","attestationObject":"Ag","transports":["internal","hybrid"]}}"""), made)
        val signed = signedPasskey(id, byteArrayOf(1), byteArrayOf(2), byteArrayOf(3), "u1".encodeToByteArray())
        assertEquals(json("""{"clientDataJSON":"AQ","authenticatorData":"Ag","signature":"Aw","userHandle":"dTE"}"""), signed["response"])
        assertNull((signedPasskey(id, id, id, id, null)["response"])?.jsonObject?.get("userHandle"))
    }
}
