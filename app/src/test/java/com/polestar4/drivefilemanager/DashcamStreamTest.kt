package com.polestar4.drivefilemanager

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicReference

class DashcamStreamTest {
    private data class StubResponse(
        val status: Int,
        val body: ByteArray,
        val headers: List<Pair<String, String>> = emptyList(),
        val declaredLength: Int = body.size
    )

    private fun withServer(
        responseFor: (String) -> StubResponse,
        action: (String) -> Unit
    ): String {
        val server = ServerSocket().apply {
            bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
        }
        val failure = AtomicReference<Throwable?>()
        val thread = Thread {
            try {
                server.accept().use { socket ->
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1))
                    val request = buildString {
                        append(reader.readLine().orEmpty()).append('\n')
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            append(line).append('\n')
                        }
                    }
                    val response = responseFor(request)
                    val output = socket.getOutputStream()
                    val statusText = if (response.status == 206) "Partial Content" else "OK"
                    output.write("HTTP/1.1 ${response.status} $statusText\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                    output.write("Content-Length: ${response.declaredLength}\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                    output.write("Connection: close\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                    response.headers.forEach { (name, value) ->
                        output.write("$name: $value\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                    }
                    output.write("\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                    output.write(response.body)
                    output.flush()
                }
            } catch (error: Throwable) {
                failure.set(error)
            }
        }.apply { isDaemon = true; start() }
        val url = "http://127.0.0.1:${server.localPort}/recording.ts"
        try {
            action(url)
            thread.join(3_000)
            failure.get()?.let { throw AssertionError("DVR fixture failed", it) }
        } finally {
            server.close()
            thread.join(1_000)
        }
        return url
    }

    @Test fun resumesFromDvrRangeResponse() {
        val request = AtomicReference("")
        withServer({ headers ->
            request.set(headers)
            StubResponse(206, "efgh".toByteArray(), listOf("Content-Range" to "bytes 4-7/8"))
        }) { url ->
            val bytes = DashcamApi.shared.openStream(url, 4).use { it.readBytes() }
            assertArrayEquals("efgh".toByteArray(), bytes)
        }
        assertTrue(request.get().contains("Range: bytes=4-", ignoreCase = true))
    }

    @Test fun skipsToOffsetWhenDvrIgnoresRange() {
        val request = AtomicReference("")
        withServer({ headers ->
            request.set(headers)
            StubResponse(200, "abcdefgh".toByteArray())
        }) { url ->
            val bytes = DashcamApi.shared.openStream(url, 4).use { it.readBytes() }
            assertArrayEquals("efgh".toByteArray(), bytes)
        }
        assertTrue(request.get().contains("Range: bytes=4-", ignoreCase = true))
    }

    @Test fun requestsABoundedDvrRangeWindow() {
        val request = AtomicReference("")
        withServer({ headers ->
            request.set(headers)
            StubResponse(206, "cdef".toByteArray(), listOf("Content-Range" to "bytes 2-5/8"))
        }) { url ->
            val bytes = DashcamApi.shared.openStream(url, 2, 4).use { it.readBytes() }
            assertArrayEquals("cdef".toByteArray(), bytes)
        }
        assertTrue(request.get().contains("Range: bytes=2-5", ignoreCase = true))
    }

    @Test fun boundedWindowStopsWhenDvrIgnoresRangeHeader() {
        val request = AtomicReference("")
        withServer({ headers ->
            request.set(headers)
            StubResponse(200, "abcdefgh".toByteArray())
        }) { url ->
            val bytes = DashcamApi.shared.openStream(url, 2, 4).use { it.readBytes() }
            assertArrayEquals("cdef".toByteArray(), bytes)
        }
        assertTrue(request.get().contains("Range: bytes=2-5", ignoreCase = true))
    }

    @Test fun truncatedDvrResponseIsRetryableIoFailure() {
        val failure = AtomicReference<IOException?>()
        withServer({ StubResponse(200, "abcd".toByteArray(), declaredLength = 8) }) { url ->
            failure.set(org.junit.Assert.assertThrows(IOException::class.java) {
                DashcamApi.shared.openStream(url).use { it.readBytes() }
            })
        }
        assertTrue(failure.get()?.let { shouldRetryTransfer(it, 0) } == true)
        assertTrue(knownLengthReadFailure(4, 8) is IOException)
    }
}
