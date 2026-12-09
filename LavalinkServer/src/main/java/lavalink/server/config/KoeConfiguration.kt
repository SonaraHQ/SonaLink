package lavalink.server.config

import com.sedmelluq.lava.common.natives.architecture.DefaultArchitectureTypes
import com.sedmelluq.lava.common.natives.architecture.DefaultOperatingSystemTypes
import com.sedmelluq.lava.common.natives.architecture.SystemType
import io.netty.buffer.ByteBuf
import moe.kyokobot.koe.KoeOptions
import moe.kyokobot.koe.MediaConnection
import moe.kyokobot.koe.codec.CodecInstance
import moe.kyokobot.koe.codec.OpusCodecInfo
import moe.kyokobot.koe.internal.MediaConnectionImpl
import moe.kyokobot.koe.internal.handler.DiscordUDPConnection
import moe.kyokobot.koe.media.AudioFrameProvider
import moe.kyokobot.koe.poller.AbstractFramePoller
import moe.kyokobot.koe.poller.AbstractOpusFramePoller
import moe.kyokobot.koe.poller.FramePollerFactory
import moe.kyokobot.koe.poller.udpqueue.QueueManagerPool
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.net.InetSocketAddress

private const val FRAME_NANOS = OpusCodecInfo.FRAME_DURATION * 1_000_000L
private const val DAVE_WAIT_NANOS = 2_000_000_000L

@Configuration
class KoeConfiguration(val serverConfig: ServerConfig) {

    private val log: Logger = LoggerFactory.getLogger(KoeConfiguration::class.java)
    private val supportedSystems = listOf(
        SystemType(DefaultArchitectureTypes.ARM, DefaultOperatingSystemTypes.LINUX),
        SystemType(DefaultArchitectureTypes.X86_64, DefaultOperatingSystemTypes.LINUX),
        SystemType(DefaultArchitectureTypes.X86_32, DefaultOperatingSystemTypes.LINUX),
        SystemType(DefaultArchitectureTypes.ARMv8_64, DefaultOperatingSystemTypes.LINUX),

        SystemType(DefaultArchitectureTypes.X86_64, DefaultOperatingSystemTypes.LINUX_MUSL),
        SystemType(DefaultArchitectureTypes.ARMv8_64, DefaultOperatingSystemTypes.LINUX_MUSL),

        SystemType(DefaultArchitectureTypes.X86_64, DefaultOperatingSystemTypes.WINDOWS),
        SystemType(DefaultArchitectureTypes.X86_32, DefaultOperatingSystemTypes.WINDOWS),
        SystemType(DefaultArchitectureTypes.ARMv8_64, DefaultOperatingSystemTypes.WINDOWS),

        SystemType(DefaultArchitectureTypes.X86_64, DefaultOperatingSystemTypes.DARWIN),
        SystemType(DefaultArchitectureTypes.ARMv8_64, DefaultOperatingSystemTypes.DARWIN)
    )

    @Bean
    fun koeOptions(): KoeOptions = KoeOptions.builder().apply {
        setDeafened(true)
        setSendSpeakingStop(serverConfig.isSendSpeakingStop)
        setEnableDAVELogSink(true)

        val systemType: SystemType? = try {
            SystemType(DefaultArchitectureTypes.detect(), DefaultOperatingSystemTypes.detect())
        } catch (e: IllegalArgumentException) {
            null
        }
        log.info("OS: ${systemType?.osType ?: "unknown"}, Arch: ${systemType?.architectureType ?: "unknown"}")

        var bufferSize = serverConfig.bufferDurationMs ?: QueueManagerPool.DEFAULT_BUFFER_DURATION
        if (bufferSize <= 0) {
            log.info("JDA-NAS is disabled! GC pauses may cause your bot to stutter during playback.")
            return@apply
        }

        val nasSupported = systemType != null && supportedSystems.any { it.osType == systemType.osType && it.architectureType == systemType.architectureType }

        if (nasSupported) {
            log.info("Enabling JDA-NAS")
            if (bufferSize < 40) {
                log.warn("Buffer size of ${bufferSize}ms is illegal. Defaulting to ${QueueManagerPool.DEFAULT_BUFFER_DURATION}ms")
                bufferSize = QueueManagerPool.DEFAULT_BUFFER_DURATION
            }
            try {
                setFramePollerFactory(
                    GapAwareUdpQueueFramePollerFactory(
                        QueueManagerPool(
                            Runtime.getRuntime().availableProcessors(),
                            bufferSize
                        )
                    )
                )
            } catch (e: Throwable) {
                log.warn("Failed to enable JDA-NAS! GC pauses may cause your bot to stutter during playback.", e)
            }
        } else {
            log.warn(
                "This system and architecture appears to not support native audio sending! "
                        + "GC pauses may cause your bot to stutter during playback."
            )
        }
    }.create()
}

interface SkippableFrameProvider : AudioFrameProvider {
    fun skipFrame()
}

class GapAwareUdpQueueFramePollerFactory(private val pool: QueueManagerPool) : FramePollerFactory {
    override fun createFramePoller(codec: CodecInstance, connection: MediaConnection): AbstractFramePoller? =
        if (codec.info is OpusCodecInfo) GapAwareUdpQueueOpusFramePoller(pool, codec, connection) else null
}

/* koe numbers RTP timestamps by packets sent, so once the native queue drains the Discord client reads the silence as network delay */
private class GapAwareUdpQueueOpusFramePoller(
    private val pool: QueueManagerPool,
    codec: CodecInstance,
    connection: MediaConnection
) : AbstractOpusFramePoller(connection, codec) {
    private var queue = pool.nextWrapper
    private var lastAddress: InetSocketAddress? = null
    private var cadenceStartNanos = 0L
    private var cadenceFrames = 0L
    private var timestampOffset = 0
    private var daveWaitStart: Long? = null
    private var skippedFrames = 0L

    override fun getPollsPerTick() = queue.remainingCapacity

    override fun canSendFrame() = connection.connectionHandler is DiscordUDPConnection

    /* koe polls no frame until the DAVE key is ready, which never comes while the bot is alone in the channel, and Lavaplayer cleans up a player nobody polls for a minute: past a short wait, frames are skipped in real time so the track keeps playing */
    override fun pollAndSend(): Boolean {
        val dave = (connection as? MediaConnectionImpl)?.daveManager
        val provider = resolveProvider()
        if (dave == null || dave.isReadyToSend || !canSendFrame() || provider !is SkippableFrameProvider) {
            daveWaitStart = null
            return super.pollAndSend()
        }

        val now = System.nanoTime()
        val start = daveWaitStart ?: now.also {
            daveWaitStart = it
            skippedFrames = 0L
        }
        val skipping = now - start - DAVE_WAIT_NANOS
        if (skipping < 0) return false

        val due = skipping / FRAME_NANOS + 1
        while (skippedFrames < due) {
            provider.skipFrame()
            skippedFrames++
        }
        return false
    }

    override fun sendFramePayload(buf: ByteBuf, len: Int, timestamp: Int) {
        val handler = connection.connectionHandler
        if (handler !is DiscordUDPConnection) return
        val address = handler.serverAddress
        if (address !is InetSocketAddress) return

        /* udpqueue sends one packet every 20 ms from the first one and restarts that cadence after falling 40 ms behind */
        val now = System.nanoTime()
        val sameAddress = lastAddress == address
        val late = now - cadenceStartNanos - cadenceFrames * FRAME_NANOS
        val restart = !sameAddress || late >= 2 * FRAME_NANOS
        val offset = if (restart && sameAddress) timestampOffset + (late * 48_000 / 1_000_000_000).toInt() else timestampOffset

        val packet = handler.createPacket(codec.type, codec.payloadType, timestamp + offset, buf, len, false) ?: return
        try {
            if (!sameAddress) {
                if (lastAddress != null) queue = pool.nextWrapper
                lastAddress = address
            }
            if (restart) {
                cadenceStartNanos = now
                cadenceFrames = 0L
            }
            cadenceFrames++
            timestampOffset = offset
            queue.queuePacket(packet.nioBuffer(), address)
        } finally {
            packet.release()
        }
    }
}
