package cz.kuclab.hertzchat.ui.profile

import cz.kuclab.hertzchat.network.p2p.HertzId
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileQrTextTest {
    private val id = HertzId(
        contactId = "contact",
        nickname = "PeerA",
        identityKeyBase64 = "key",
        i2pDestination = "destination",
    )

    @Test
    fun unavailablePayloadStaysNullInsteadOfBecomingLiteralNull() {
        assertNull(encodeProfileQrText(null, id))
        assertNull(encodeProfileQrText(" ", id))
        assertNull(encodeProfileQrText("destination", null))
    }

    @Test
    fun payloadRoundTripsTheCommittedIdentity() {
        val encoded = encodeProfileQrText("destination", id)
        val decoded = Json.decodeFromString(HertzId.serializer(), encoded!!)
        assertEquals(id, decoded)
    }
}
