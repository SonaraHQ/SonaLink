package lavalink.server.io

import lavalink.server.config.GapAwareUdpQueueFramePollerFactory
import moe.kyokobot.koe.KoeOptions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.ActiveProfiles
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SessionResumeTest {

    @LocalServerPort
    var port = 0

    @Autowired
    lateinit var socketServer: SocketServer

    @Autowired
    lateinit var koeOptions: KoeOptions

    private val http = HttpClient.newHttpClient()

    private fun connect(sessionId: String? = null): Pair<WebSocket, String> {
        val ready = CompletableFuture<String>()
        val builder = http.newWebSocketBuilder()
            .header("Authorization", "youshallnotpass")
            .header("User-Id", "1")
            .header("Client-Name", "test")
        if (sessionId != null) builder.header("Session-Id", sessionId)
        val socket = builder.buildAsync(URI("ws://localhost:$port/v4/websocket"), object : WebSocket.Listener {
            private val text = StringBuilder()
            override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                text.append(data)
                if (last) ready.complete(text.toString())
                webSocket.request(1)
                return null
            }
        }).get(10, TimeUnit.SECONDS)
        return socket to ready.get(10, TimeUnit.SECONDS)
    }

    private fun patch(sessionId: String, body: String) = http.send(
        HttpRequest.newBuilder(URI("http://localhost:$port/v4/sessions/$sessionId"))
            .header("Authorization", "youshallnotpass")
            .header("Content-Type", "application/json")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(body)).build(),
        HttpResponse.BodyHandlers.ofString()
    )

    @Test
    fun usesGapAwareFramePoller() {
        assertInstanceOf(GapAwareUdpQueueFramePollerFactory::class.java, koeOptions.framePollerFactory)
    }

    @Test
    fun rejectsTimeoutOfZeroWithoutChangingTheSession() {
        val (socket, _) = connect()
        val context = socketServer.sessions.values.single()

        assertEquals(400, patch(context.sessionId, """{"resuming":true,"timeout":0}""").statusCode())
        assertEquals(400, patch(context.sessionId, """{"timeout":-5}""").statusCode())
        assertEquals(false, context.resumable)
        assertEquals(60L, context.resumeTimeout)

        socket.sendClose(WebSocket.NORMAL_CLOSURE, "").get(10, TimeUnit.SECONDS)
        waitUntil { socketServer.sessions.isEmpty() }
    }

    @Test
    fun resumesWithinTheTimeout() {
        val (socket, _) = connect()
        val context = socketServer.sessions.values.single()
        assertEquals(200, patch(context.sessionId, """{"resuming":true,"timeout":4}""").statusCode())

        socket.sendClose(WebSocket.NORMAL_CLOSURE, "").get(10, TimeUnit.SECONDS)
        waitUntil { socketServer.resumableSessions.containsKey(context.sessionId) }
        val (resumed, ready) = connect(context.sessionId)
        assertTrue(""""resumed":true""" in ready, ready)

        // past the old timeout the resumed session must still be there
        Thread.sleep(4500)
        assertTrue(socketServer.sessions[context.sessionId] === context)

        resumed.sendClose(WebSocket.NORMAL_CLOSURE, "").get(10, TimeUnit.SECONDS)
        waitUntil { socketServer.sessions.isEmpty() && socketServer.resumableSessions.isEmpty() }
    }

    private fun waitUntil(condition: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            assertTrue(System.nanoTime() < end, "timed out")
            Thread.sleep(20)
        }
    }
}
