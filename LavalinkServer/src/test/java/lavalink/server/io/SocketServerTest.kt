package lavalink.server.io

import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager
import lavalink.server.config.ServerConfig
import moe.kyokobot.koe.KoeOptions
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.WebSocketSession

class SocketServerTest {

    private val options = KoeOptions.builder().create()
    private val server = SocketServer(ServerConfig(), mock(AudioPlayerManager::class.java), options, emptyList(), emptyList())
    private val context = mock(SocketContext::class.java).also { `when`(it.sessionId).thenReturn("id") }

    @AfterEach
    fun close() {
        options.eventLoopGroup.shutdownGracefully()
    }

    /* a client resuming between the two would be paused again and shut down by the resume timeout */
    @Test
    fun sessionIsPausedBeforeItCanBeResumed() {
        var resumableWhilePausing = false
        `when`(context.resumable).thenReturn(true)
        `when`(context.pause()).then { resumableWhilePausing = server.resumableSessions.containsKey("id"); null }
        val session = mock(WebSocketSession::class.java)
        `when`(session.attributes).thenReturn(mutableMapOf<String, Any>("sessionId" to "id"))
        server.sessions["id"] = context

        server.afterConnectionClosed(session, CloseStatus.NORMAL)

        assertFalse(resumableWhilePausing)
        assertSame(context, server.resumableSessions["id"])
    }

    @Test
    fun lateResumeTimeoutKeepsResumedSession() {
        server.sessions["id"] = context

        server.onSessionResumeTimeout(context)

        verify(context, never()).shutdown()
    }

    @Test
    fun resumeTimeoutShutsDownPausedSession() {
        server.resumableSessions["id"] = context

        server.onSessionResumeTimeout(context)

        verify(context).shutdown()
        assertFalse(server.resumableSessions.containsKey("id"))
    }
}
