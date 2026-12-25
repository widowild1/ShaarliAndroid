package com.straangli.shaarli.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ShaarliHttpTransportTest {
    @Test
    fun boundedReaderAcceptsExactLimitAndRejectsOverflow() {
        val exact = readBoundedBytes(ByteArrayInputStream(byteArrayOf(1, 2, 3)), 3)
        assertEquals(3, exact.size)
        assertThrows(ShaarliResponseTooLargeException::class.java) {
            readBoundedBytes(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)), 3)
        }
    }

    @Test
    fun getRetriesUnauthorizedAndTemporaryErrors() {
        val server = TestServer { call ->
            when (call) {
                0 -> TestResponse(401, "{}")
                1 -> TestResponse(503, "{}")
                else -> TestResponse(200, "{}")
            }
        }
        try {
            val transport = ShaarliHttpTransport(
                tokenProvider = { "token" },
                maxRetries = 2,
                retryDelayMs = 0L,
                sleeper = { }
            )
            val response = runBlocking {
                transport.execute(ShaarliHttpRequest(url = server.url, method = "GET"))
            }
            assertEquals(200, response.statusCode)
            assertEquals(3, server.callCount)
        } finally {
            server.close()
        }
    }

    @Test
    fun postIsNotRetriedAndHttpErrorKeepsBodyAndLocation() {
        val server = TestServer {
            TestResponse(409, "{\"error\":\"duplicate\"}", "/api/v1/links/42")
        }
        try {
            val transport = ShaarliHttpTransport(
                tokenProvider = { "token" },
                maxRetries = 3,
                retryDelayMs = 0L,
                sleeper = { }
            )
            val error = assertThrows(ShaarliHttpException::class.java) {
                runBlocking {
                    transport.execute(
                        ShaarliHttpRequest(url = server.url, method = "POST", body = "{}")
                    )
                }
            }
            assertEquals(409, error.statusCode)
            assertEquals("{\"error\":\"duplicate\"}", error.responseBody)
            assertEquals("/api/v1/links/42", error.location)
            assertEquals(1, server.callCount)
        } finally {
            server.close()
        }
    }

    private data class TestResponse(
        val status: Int,
        val body: String,
        val location: String? = null
    )

    /** Petit serveur HTTP JVM pur, sans dépendance au module jdk.httpserver. */
    private class TestServer(
        private val responder: (Int) -> TestResponse
    ) : AutoCloseable {
        private val calls = AtomicInteger()
        private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        private val thread = Thread {
            while (!socket.isClosed) {
                try {
                    socket.accept().use { client -> serve(client) }
                } catch (_: Exception) {
                    if (socket.isClosed) break
                }
            }
        }.apply {
            isDaemon = true
            start()
        }

        val url: String
            get() = "http://127.0.0.1:${socket.localPort}/"

        val callCount: Int
            get() = calls.get()

        private fun serve(client: Socket) {
            val input = client.getInputStream()
            val headerBytes = ByteArrayOutputStream()
            var matched = 0
            while (matched < 4) {
                val value = input.read()
                if (value < 0) return
                headerBytes.write(value)
                val expected = intArrayOf('\r'.code, '\n'.code, '\r'.code, '\n'.code)[matched]
                matched = if (value == expected) matched + 1 else if (value == '\r'.code) 1 else 0
            }
            val headers = headerBytes.toString(Charsets.UTF_8.name())
            val contentLength = headers.lineSequence()
                .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
            if (contentLength > 0) input.readNBytes(contentLength)

            val response = responder(calls.getAndIncrement())
            val body = response.body.toByteArray(Charsets.UTF_8)
            val location = response.location?.let { "Location: $it\r\n" }.orEmpty()
            val head = "HTTP/1.1 ${response.status} Test\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Connection: close\r\n$location\r\n"
            client.getOutputStream().use { output ->
                output.write(head.toByteArray(Charsets.UTF_8))
                output.write(body)
                output.flush()
            }
        }

        override fun close() {
            socket.close()
            thread.join(1_000L)
        }
    }
}
