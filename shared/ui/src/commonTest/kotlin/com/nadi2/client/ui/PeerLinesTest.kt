package com.nadi2.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** The web app's translated peer label cases: the avatar goes before the name's last place. */
class PeerLinesTest {
    @Test
    fun theAvatarGoesBeforeTheLastPlaceOfTheName() {
        assertEquals(PeerLabelParts("Peer: messages with ", "Peer", " today"), splitPeerLabel("Peer: messages with Peer today", "Peer"))
    }

    @Test
    fun withNoNameTheAvatarComesFirst() {
        assertEquals(PeerLabelParts("", "", "Translated label"), splitPeerLabel("Translated label", "Peer"))
    }

    @Test
    fun malayPutsTheNameLast() {
        assertEquals(PeerLabelParts("Menghantar mesej kepada ", "Otto", ""), splitPeerLabel("Menghantar mesej kepada Otto", "Otto"))
    }
}
