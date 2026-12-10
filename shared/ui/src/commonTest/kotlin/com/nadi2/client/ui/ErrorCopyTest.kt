package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.error_forbidden
import com.nadi2.client.ui.resources.error_not_found
import com.nadi2.client.ui.resources.error_rate
import com.nadi2.client.ui.resources.error_server
import com.nadi2.client.ui.resources.error_session
import com.nadi2.client.ui.resources.error_unexpected
import com.nadi2.client.ui.resources.signin_error_network
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ErrorCopyTest {
    @Test
    fun commonFailuresGetTheAppsOwnWords() {
        assertEquals(Res.string.signin_error_network, errorCopy(Nadi2Error.Network("timeout")))
        assertEquals(Res.string.error_session, errorCopy(Nadi2Error.Unauthorized()))
        assertEquals(Res.string.error_session, errorCopy(Nadi2Error.Http(401, "Unauthorized")))
        assertEquals(Res.string.error_forbidden, errorCopy(Nadi2Error.Http(403, "FORBIDDEN")))
        assertEquals(Res.string.error_not_found, errorCopy(Nadi2Error.Http(404, "NOT_FOUND")))
        assertEquals(Res.string.error_rate, errorCopy(Nadi2Error.Http(429, "Too many")))
        assertEquals(Res.string.error_server, errorCopy(Nadi2Error.Http(500, "TypeError: x is undefined")))
        assertEquals(Res.string.error_server, errorCopy(Nadi2Error.Http(503, "")))
    }

    @Test
    fun aRefusalTheServerExplainsKeepsItsWords() {
        assertNull(errorCopy(Nadi2Error.Http(400, "That name is taken.")))
        assertNull(errorCopy(Nadi2Error.Unexpected("Sign-in was cancelled.")))
        assertEquals(Res.string.error_unexpected, errorCopy(Nadi2Error.Http(409, " ")))
        assertEquals(Res.string.error_unexpected, errorCopy(Nadi2Error.Unexpected("")))
    }
}
