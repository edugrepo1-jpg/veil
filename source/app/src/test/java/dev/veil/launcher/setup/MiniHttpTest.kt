package dev.veil.launcher.setup

import dev.veil.launcher.data.NetflixHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MiniHttpTest {
    @Test fun acceptsCompleteCompanionRequests() {
        val text = "GET /api/id HTTP/1.1\r\nHost: veil.local\r\n\r\n"
        val request = MiniHttp.read(text.byteInputStream())
        assertEquals("/api/id", request?.path)
        assertEquals("veil.local", request?.headers?.get("host"))
    }

    @Test fun ignoresACompanionRequestWhenItsHeadersAreCutShort() {
        val text = "GET /api/id HTTP/1.1\r\nHost: veil.local\r\n"
        assertNull(MiniHttp.read(text.byteInputStream()))
    }
    @Test fun readsTheUtf8NetflixUploadUsedByTheCompanion() {
        val body = "Título;Data\nHistória em São Paulo;29/12/2026".toByteArray(Charsets.UTF_8)
        val headers = (
            "POST /api/netflix/history HTTP/1.1\r\n" +
                "Authorization: Bearer token-de-teste\r\n" +
                "Content-Length: " + body.size + "\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)

        val request = MiniHttp.read((headers + body).inputStream())!!
        assertEquals("/api/netflix/history", request.path)
        assertEquals("Bearer token-de-teste", request.headers["authorization"])
        assertEquals("História em São Paulo", NetflixHistory.parse(request.body)?.single()?.title)
    }

}
