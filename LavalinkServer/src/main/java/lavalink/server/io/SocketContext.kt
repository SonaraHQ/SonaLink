/*
 * Copyright (c) 2021 Freya Arbjerg and contributors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package lavalink.server.io

import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager
import dev.arbjerg.lavalink.api.AudioPluginInfoModifier
import dev.arbjerg.lavalink.api.ISocketContext
import dev.arbjerg.lavalink.api.PluginEventHandler
import dev.arbjerg.lavalink.protocol.v4.Message
import dev.arbjerg.lavalink.protocol.v4.json
import kotlinx.serialization.SerializationStrategy
import lavalink.server.config.ServerConfig
import lavalink.server.player.LavalinkPlayer
import moe.kyokobot.koe.KoeEventListener
import moe.kyokobot.koe.MediaConnection
import moe.kyokobot.koe.KoeClient
import org.slf4j.LoggerFactory
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.adapter.standard.StandardWebSocketSession
import java.io.IOException
import java.net.InetSocketAddress
import java.net.SocketException
import java.net.UnknownHostException
import java.util.*
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean

class SocketContext(
    override val sessionId: String,
    val audioPlayerManager: AudioPlayerManager,
    private val serverConfig: ServerConfig,
    private var session: WebSocketSession,
    private val socketServer: SocketServer,
    statsCollector: StatsCollector,
    override val userId: Long,
    override val clientName: String?,
    val koe: KoeClient,
    eventHandlers: Collection<PluginEventHandler>,
    private val pluginInfoModifiers: List<AudioPluginInfoModifier>,
) : ISocketContext {

    companion object {
        private val log = LoggerFactory.getLogger(SocketContext::class.java)
    }

    //guildId <-> LavalinkPlayer
    override val players = ConcurrentHashMap<Long, LavalinkPlayer>()

    val eventEmitter = EventEmitter(this, eventHandlers)

    @Volatile
    var sessionPaused = false
    private val resumeEventQueue = ConcurrentLinkedQueue<String>()
    private val sendQueue = ConcurrentLinkedDeque<String>()
    private val sending = AtomicBoolean()

    /** Null means disabled. See implementation notes */
    var resumable: Boolean = false
    var resumeTimeout = 60L // Seconds
    private var sessionTimeoutFuture: ScheduledFuture<Unit>? = null
    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    val playerUpdateService: ScheduledExecutorService

    override val state: ISocketContext.State
        get() = when {
            session.isOpen -> ISocketContext.State.OPEN
            sessionPaused -> ISocketContext.State.RESUMABLE
            else -> ISocketContext.State.DESTROYED
        }

    val playingPlayers: List<LavalinkPlayer>
        get() {
            val newList = LinkedList<LavalinkPlayer>()
            players.values.forEach { player -> if (player.isPlaying) newList.add(player) }
            return newList
        }


    init {
        val task = statsCollector.createTask(this)
        executor.scheduleAtFixedRate(task, 0, 1, TimeUnit.MINUTES)
        playerUpdateService = Executors.newScheduledThreadPool(2) { r ->
            val thread = Thread(r)
            thread.name = "player-update"
            thread.isDaemon = true
            thread
        }
    }

    override fun getPlayer(guildId: Long) = players.computeIfAbsent(guildId) {
        val player = LavalinkPlayer(this, guildId, serverConfig, audioPlayerManager, pluginInfoModifiers)
        eventEmitter.onNewPlayer(player)
        player
    }

    /**
     * Gets or creates a media connection
     */
    fun getMediaConnection(player: LavalinkPlayer): MediaConnection {
        val guildId = player.guildId
        var conn = koe.getConnection(guildId)
        if (conn == null) {
            conn = koe.createConnection(guildId)
            conn.registerListener(WsEventHandler(player))
        }
        return conn
    }

    /**
     * Disposes of a voice connection
     */
    override fun destroyPlayer(guildId: Long) {
        val player = players.remove(guildId)
        if (player != null) {
            eventEmitter.onDestroyPlayer(player)
            player.destroy()
        }
        koe.destroyConnection(guildId)
    }

    fun pause() {
        sessionPaused = true
        sessionTimeoutFuture = executor.schedule<Unit>({
            socketServer.onSessionResumeTimeout(this)
        }, resumeTimeout, TimeUnit.SECONDS)
        eventEmitter.onSocketContextPaused()
    }

    override fun <T : Any?> sendMessage(serializer: SerializationStrategy<T>, message: T) =
        send(json.encodeToString(serializer, message))

    /**
     * Either sends the payload now or queues it up
     */
    private fun send(payload: String) {
        eventEmitter.onWebSocketMessageOut(payload)

        synchronized(sendQueue) {
            if (sessionPaused) {
                resumeEventQueue.add(payload)
                return
            }

            if (!session.isOpen) return

            sendQueue.add(payload)
        }
        flushSendQueue()
    }

    /* jakarta.websocket allows a single async send in flight, the next one starts from the completion handler */
    private fun flushSendQueue() {
        val current = session
        if (current !is StandardWebSocketSession || !sending.compareAndSet(false, true)) return
        val payload = sendQueue.poll()
        if (payload == null) {
            sending.set(false)
            if (sendQueue.isNotEmpty()) flushSendQueue()
            return
        }
        try {
            val remote = current.nativeSession.asyncRemote
            /* tomcat fails every send at once with a timeout of 0, a negative one means no timeout */
            remote.sendTimeout = if (serverConfig.websocketSendTimeoutMs > 0) serverConfig.websocketSendTimeoutMs else -1
            remote.sendText(payload) { result ->
                if (result.isOK) {
                    log.trace("Sent {}", payload)
                    sending.set(false)
                    flushSendQueue()
                    return@sendText
                }
                val kept = synchronized(sendQueue) { session === current && sendQueue.offerFirst(payload) }
                sending.set(false)
                if (!kept) {
                    log.debug("Dropped message for replaced websocket session {}: {}", sessionId, result.exception.message)
                    flushSendQueue()
                    return@sendText
                }
                if (!current.isOpen) return@sendText
                /* tomcat closes the socket after a failed or timed out send but leaves the session open, so afterConnectionClosed never runs */
                log.warn("Closing websocket session {} after a failed send: {}", sessionId, result.exception.toString())
                try {
                    current.close(CloseStatus.SESSION_NOT_RELIABLE)
                } catch (e: IOException) {
                    log.debug("Failed to close websocket session {}: {}", sessionId, e.message)
                }
            }
        } catch (e: IllegalStateException) {
            val kept = synchronized(sendQueue) { session === current && !current.isOpen && sendQueue.offerFirst(payload) }
            if (!kept) log.debug("Dropped message for websocket session {}: {}", sessionId, e.message)
            sending.set(false)
            if (session !== current) flushSendQueue()
        }
    }

    /**
     * @return true if we can resume, false otherwise
     */
    fun stopResumeTimeout() = sessionTimeoutFuture?.cancel(false) ?: false

    fun resume(session: WebSocketSession) {
        val ready = json.encodeToString(Message.Serializer, Message.ReadyEvent(true, sessionId))
        eventEmitter.onWebSocketMessageOut(ready)
        log.info("Replaying ${sendQueue.size + resumeEventQueue.size} events")

        /* messages the old session never sent go after ready and before the events queued while paused */
        synchronized(sendQueue) {
            this.session = session
            sendQueue.offerFirst(ready)
            while (true) {
                val payload = resumeEventQueue.poll() ?: break
                eventEmitter.onWebSocketMessageOut(payload)
                sendQueue.add(payload)
            }
            sessionPaused = false
        }
        flushSendQueue()

        players.values.forEach { SocketServer.sendPlayerUpdate(this, it) }
    }

    internal fun shutdown() {
        log.info("Shutting down ${playingPlayers.size} playing players.")
        executor.shutdown()
        playerUpdateService.shutdown()
        players.values.forEach {
            this.destroyPlayer(it.guildId)
        }
        koe.close()
        eventEmitter.onSocketContextDestroyed()
    }

    override fun closeWebSocket(closeCode: Int, reason: String?) {
        session.close(CloseStatus(closeCode, reason))
    }

    override fun closeWebSocket(closeCode: Int) {
        closeWebSocket(closeCode, null)
    }

    override fun closeWebSocket() {
        session.close()
    }

    private inner class WsEventHandler(private val player: LavalinkPlayer) : KoeEventListener {
        override fun gatewayClosed(code: Int, reason: String?, byRemote: Boolean) {
            val event = Message.EmittedEvent.WebSocketClosedEvent(
                player.guildId.toString(),
                code,
                reason ?: "",
                byRemote
            )

            sendMessage(Message.Serializer, event)
            SocketServer.sendPlayerUpdate(this@SocketContext, player)
        }

        override fun gatewayReady(target: InetSocketAddress?, ssrc: Int) {
            SocketServer.sendPlayerUpdate(this@SocketContext, player)
        }

        override fun gatewayError(cause: Throwable) {
            if (cause.javaClass == SocketException::class.java || cause.javaClass.name == "io.netty.channel.unix.Errors\$NativeIoException") {
                log.info("Voice gateway connection for guild {} was reset by Discord: {}", player.guildId, cause.message)
                return
            }
            if (cause is UnknownHostException) {
                log.warn("Could not resolve the Discord voice server for guild {}: {}", player.guildId, cause.message)
                return
            }
            log.error("Koe encountered a voice gateway exception for guild ${player.guildId}", cause)
        }
    }
}
