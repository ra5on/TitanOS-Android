package io.github.ra5on.titanos.net

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class UploaderResumeTest {
    @Test fun lostChunkReplyResumesAtStoredOffsetAndFinishesOnce() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            fun status(offset: Int) = MockResponse.Builder()
                .body("""{"id":"u1","size":6,"offset":$offset}""").build()
            for (offset in listOf(0, 3, 3, 6, 6)) server.enqueue(status(offset))
            val dropReply = AtomicBoolean(true)
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val response = chain.proceed(chain.request())
                if (chain.request().method == "PATCH" && dropReply.getAndSet(false)) {
                    response.close()
                    throw IOException("connection interrupted after the NAS accepted the chunk")
                }
                response
            }.build()
            val api = TitanApi(NasConnection(listOf(Endpoint(server.url("/"), client)), null))
            val start = api.uploadStart("volume/labor", "", "sample.txt", 6)
            val result = Uploader(api, chunkBytes = 3).upload(start, { "abcdef".byteInputStream() })
            assertEquals(6L, result.offset)
            assertEquals(5, server.requestCount)
            val requests = List(5) { server.takeRequest() }
            assertEquals(listOf("POST", "PATCH", "GET", "PATCH", "POST"), requests.map { it.method })
            assertEquals(listOf("0", "3"), requests.filter { it.method == "PATCH" }.map { it.url.queryParameter("offset") })
            assertEquals(listOf("abc", "def"), requests.filter { it.method == "PATCH" }.map { it.body?.utf8() })
            assertEquals("/api/v1/files/uploads/u1/finish", requests.last().url.encodedPath)
        }
    }
}
