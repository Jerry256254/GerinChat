package cz.kuclab.hertzchat.network.agent.features

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

internal data class CapturedFeatureRequest(
    val method: String,
    val path: String,
    val query: String?,
    val authorization: String?,
    val body: String,
)

/**
 * Fake-interceptor transport for JVM tests: captures every request and answers
 * from a handler. No network is ever touched.
 */
internal class FakeFeatureTransport(
    private val handler: (CapturedFeatureRequest) -> Pair<Int, String>,
) {
    val requests = mutableListOf<CapturedFeatureRequest>()

    val client: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(Interceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            request.body?.writeTo(buffer)
            val captured = CapturedFeatureRequest(
                method = request.method,
                path = request.url.encodedPath,
                query = request.url.encodedQuery,
                authorization = request.header("Authorization"),
                body = buffer.readUtf8(),
            )
            requests += captured
            val (status, body) = handler(captured)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(status)
                .message("unit-test")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        })
        .build()
}

internal fun spaceJson(
    id: String,
    name: String = "Space $id",
    url: String? = "https://heygerin.com/s/$id",
    image: String? = "https://heygerin.com/s/$id/cover.png",
): String = buildString {
    append("{\"id\":\"").append(id).append("\"")
    append(",\"name\":\"").append(name).append("\"")
    append(",\"public\":true")
    append(",\"createdAt\":\"2026-12-22T21:57:47.988Z\"")
    append(",\"updatedAt\":\"2026-12-22T21:58:00.000Z\"")
    if (url != null) append(",\"url\":\"").append(url).append("\"")
    append(",\"title\":\"HTML title\",\"description\":\"Desc\"")
    if (image != null) append(",\"image\":\"").append(image).append("\"")
    append("}")
}

internal fun spacePageJson(vararg ids: String, total: Int = ids.size, limit: Int = 50, offset: Int = 0, hasMore: Boolean = false): String =
    """{"spaces":[${ids.joinToString(",") { spaceJson(it) }}],"total":$total,"limit":$limit,"offset":$offset,"hasMore":$hasMore}"""

internal fun galleryPageJson(vararg ids: String, total: Int = ids.size, limit: Int = 60, offset: Int = 0): String =
    """{"total":$total,"spaces":[${ids.joinToString(",") { gallerySpaceJson(it) }}],"limit":$limit,"offset":$offset}"""

internal fun gallerySpaceJson(id: String): String =
    """{"id":"$id","name":"Gallery $id","title":"T","description":"D","image":"https://heygerin.com/g/$id.png","url":"https://heygerin.com/s/$id","createdAt":"2026-12-22T21:57:47.988Z","updatedAt":"2026-12-22T21:58:00.000Z"}"""
