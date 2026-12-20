package cz.kuclab.hertzchat.data.repository

import cz.kuclab.hertzchat.network.p2p.FriendRequestPayload
import cz.kuclab.hertzchat.network.p2p.PreKeyBundleWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IncomingRequestReducerTest {
    private fun request(id: String) = IncomingFriendRequest(
        contactId = id,
        nickname = id,
        request = FriendRequestPayload(
            nickname = id,
            identityKeyBase64 = "AA==",
            i2pDestination = "destination",
            preKeyBundle = PreKeyBundleWire(1, 1, 1, null, 1, "AA==", "AA==", "AA==", 1, "AA==", "AA=="),
        ),
    )

    @Test
    fun responseToCrossedScanRemovesTheIncomingRequest() {
        val pending = listOf(request("B"))
        val afterResponse = pending.withoutIncomingContact("B")
        assertTrue(afterResponse.isEmpty())
    }

    @Test
    fun repeatedRequestReplacesInsteadOfDuplicating() {
        val requests = listOf(request("B")).upsertIncomingRequest(request("B"))
        assertEquals(1, requests.size)
        assertEquals("B", requests.single().contactId)
    }
}
