package lavalink.server.config

import com.sedmelluq.lava.common.natives.architecture.DefaultArchitectureTypes
import com.sedmelluq.lava.common.natives.architecture.DefaultOperatingSystemTypes
import com.sedmelluq.lava.common.natives.architecture.SystemType
import io.netty.buffer.ByteBuf
import moe.kyokobot.koe.KoeOptions
import moe.kyokobot.koe.MediaConnection
import moe.kyokobot.koe.codec.CodecInstance
import moe.kyokobot.koe.codec.OpusCodecInfo
import moe.kyokobot.koe.internal.handler.DiscordUDPConnection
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
private const val FRAME_SAMPLES = 960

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

        val nasSupported = supportedSystems.any { it.osType == systemType?.osType && it.architectureType == systemType.architectureType }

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
                        ),
                        bufferSize / OpusCodecInfo.FRAME_DURATION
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

class GapAwareUdpQueueFramePollerFactory(private val pool: QueueManagerPool, private val capacity: Int) : FramePollerFactory {
    override fun createFramePoller(codec: CodecInstance, connection: MediaConnection): AbstractFramePoller? =
        if (codec.info is OpusCodecInfo) GapAwareUdpQueueOpusFramePoller(pool, capacity, codec, connection) else null
}

/* koe numbers RTP timestamps by packets sent, so once the native queue drains the Discord client reads the silence as network delay */
private class GapAwareUdpQueueOpusFramePoller(
    private val pool: QueueManagerPool,
    private val capacity: Int,
    codec: CodecInstance,
    connection: MediaConnection
) : AbstractOpusFramePoller(connection, codec) {
    private var queue = pool.nextWrapper
    private var lastAddress: InetSocketAddress? = null
    private var drainedSince = 0L
    private var timestampOffset = 0

    override fun getPollsPerTick(): Int {
        val remaining = queue.remainingCapacity
        if (remaining < capacity) {
            drainedSince = 0L
        } else if (drainedSince == 0L) {
            drainedSince = System.nanoTime()
        }
        return remaining
    }

    override fun canSendFrame() = connection.connectionHandler is DiscordUDPConnection

    override fun sendFramePayload(buf: ByteBuf, len: Int, timestamp: Int) {
        val handler = connection.connectionHandler
        if (handler !is DiscordUDPConnection) return
        val address = handler.serverAddress
        if (address !is InetSocketAddress) return

        if (drainedSince != 0L) {
            val idleFrames = (System.nanoTime() - drainedSince) / FRAME_NANOS - 1
            if (idleFrames > 0) timestampOffset += (idleFrames * FRAME_SAMPLES).toInt()
            drainedSince = 0L
        }

        val packet = handler.createPacket(codec.type, codec.payloadType, timestamp + timestampOffset, buf, len, false) ?: return
        try {
            if (lastAddress != null && lastAddress != address) {
                queue = pool.nextWrapper
            }
            lastAddress = address
            queue.queuePacket(packet.nioBuffer(), address)
        } finally {
            packet.release()
        }
    }
}
