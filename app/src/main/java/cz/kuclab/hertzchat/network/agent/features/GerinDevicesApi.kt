package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import okhttp3.OkHttpClient
import okhttp3.Request

/** Native connected-device client. Bearer tokens stay in headers; redirects are disabled. */
class GerinDevicesApi internal constructor(
    baseUrl: String,
    private val client: OkHttpClient,
) {
    private val baseUrl = baseUrl.trimEnd('/')

    @Inject constructor() : this(GerinAgentContract.BASE_URL, defaultFeatureHttpClient())

    init {
        require(this.baseUrl.startsWith("https://")) { "Devices API requires HTTPS" }
    }

    companion object {
        fun production(): GerinDevicesApi = GerinDevicesApi(
            GerinAgentContract.BASE_URL,
            defaultFeatureHttpClient(),
        )
    }

    /** GET /links with gerin.agent.read. Revoked history is not requested by the native UI. */
    suspend fun list(accessToken: String): List<AgentDeviceLink> {
        val response = executeFeatureJson(client, authorized(GerinDevicesContract.LINKS_PATH, accessToken))
        if (response.code != 200) throw AgentContractException("List devices expected HTTP 200")
        return GerinDevicesJson.parseList(response.body)
    }

    /** DELETE /links/<linkId> with gerin.agent.write; expects an explicit confirmation body. */
    suspend fun revoke(accessToken: String, linkId: String): AgentDeviceRevokeResult {
        require(isValidDeviceLinkId(linkId)) { "Invalid device link id" }
        val path = GerinDevicesContract.LINKS_PATH + "/" + encode(linkId)
        val request = authorized(path, accessToken).newBuilder().delete().build()
        val response = executeFeatureJson(client, request)
        if (response.code != 200) throw AgentContractException("Revoke device expected HTTP 200")
        return GerinDevicesJson.parseRevoke(response.body, linkId)
    }

    private fun authorized(path: String, token: String): Request = Request.Builder()
        .url(baseUrl + path)
        .header("Accept", "application/json")
        .header("Cache-Control", "no-store")
        .header("Authorization", "Bearer $token")
        .get()
        .build()

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
}
