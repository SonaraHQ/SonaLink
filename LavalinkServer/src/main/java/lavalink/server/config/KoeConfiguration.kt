package lavalink.server.config

import com.sedmelluq.lava.common.natives.architecture.DefaultArchitectureTypes
import com.sedmelluq.lava.common.natives.architecture.DefaultOperatingSystemTypes
import com.sedmelluq.lava.common.natives.architecture.SystemType
import io.netty.buffer.ByteBuf
import io.netty.buffer.PooledByteBufAllocator
import moe.kyokobot.koe.KoeOptions
import moe.kyokobot.koe.MediaConnection
import moe.kyokobot.koe.codec.CodecInstance
import moe.kyokobot.koe.codec.DefaultCodecRegistry
import moe.kyokobot.koe.codec.OpusCodecInfo
import moe.kyokobot.koe.experimental.KoeOptionsExperimental
import moe.kyokobot.koe.experimental.crypto.CipherPreferencePolicy
import moe.kyokobot.koe.internal.MediaConnectionImpl
import moe.kyokobot.koe.internal.handler.DiscordUDPConnection
import moe.kyokobot.koe.media.AudioFrameProvider
import moe.kyokobot.koe.poller.AbstractFramePoller
import moe.kyokobot.koe.poller.AbstractOpusFramePoller
import moe.kyokobot.koe.poller.FramePollerFactory
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.net.InetSocketAddress

private const val FRAME_NANOS = OpusCodecInfo.FRAME_DURATION * 1_000_000L
private const val DAVE_WAIT_NANOS = 2_000_000_000L
private const val DEFAULT_BUFFER_DURATION = 400

/* 128 KB instead of 4 MB: koe sends from two threads per core, and each one reserves a chunk for packets of about 1 KB */
private const val PACKET_CHUNK_ORDER = 4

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
    fun koeOptions(): KoeOptions = KoeOptionsExperimental.builder().apply {
        val koe = serverConfig.koe

        // The experimental builder registers video codecs by default
        setCodecRegistry(DefaultCodecRegistry())
        setDeafened(true)
        setSendSpeakingStop(serverConfig.isSendSpeakingStop)
        setCipherPreferencePolicy(createCipherPreferencePolicy(koe))
        setEnableDAVELogSink(koe.daveLogging)
        setGatewayConnectTimeout(koe.gatewayConnectTimeoutMs)
        setVerifyWSSHostname(koe.verifyWSSHostname)
        setByteBufAllocator(
            PooledByteBufAllocator(
                false,
                PooledByteBufAllocator.defaultNumHeapArena(),
                PooledByteBufAllocator.defaultNumDirectArena(),
                PooledByteBufAllocator.defaultPageSize(),
                minOf(PACKET_CHUNK_ORDER, PooledByteBufAllocator.defaultMaxOrder()),
                PooledByteBufAllocator.defaultSmallCacheSize(),
                PooledByteBufAllocator.defaultNormalCacheSize(),
                PooledByteBufAllocator.defaultUseCacheForAllThreads()
            )
        )

        val systemType: SystemType? = try {
            SystemType(DefaultArchitectureTypes.detect(), DefaultOperatingSystemTypes.detect())
        } catch (e: IllegalArgumentException) {
            null
        }
        log.info("OS: ${systemType?.osType ?: "unknown"}, Arch: ${systemType?.architectureType ?: "unknown"}")

        var bufferSize = serverConfig.bufferDurationMs ?: DEFAULT_BUFFER_DURATION
        if (bufferSize <= 0) {
            log.info("JDA-NAS is disabled! GC pauses may cause your bot to stutter during playback.")
            return@apply
        }

        val nasSupported = systemType != null && supportedSystems.any { it.osType == systemType.osType && it.architectureType == systemType.architectureType }

        if (nasSupported) {
            log.info("Enabling JDA-NAS")
            if (bufferSize < 40) {
                log.warn("Buffer size of ${bufferSize}ms is illegal. Defaulting to ${DEFAULT_BUFFER_DURATION}ms")
                bufferSize = DEFAULT_BUFFER_DURATION
            }
            try {
                setFramePollerFactory(
                    GapAwareUdpQueueFramePollerFactory(
                        UdpQueuePool(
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

    private fun createCipherPreferencePolicy(koe: KoeConfig): CipherPreferencePolicy {
        log.info("Using ${koe.cipherPreferencePolicy} cipher preference policy")
        return when (koe.cipherPreferencePolicy) {
            CipherPreferencePolicyType.HEURISTIC -> CipherPreferencePolicy.heuristic()
            CipherPreferencePolicyType.SERVER_ORDER -> CipherPreferencePolicy.serverOrder()
            CipherPreferencePolicyType.PREFERRING -> {
                if (koe.ciphers.isEmpty()) {
                    log.warn("No ciphers specified for the preferring cipher preference policy, falling back to server order")
                }
                CipherPreferencePolicy.preferring(koe.ciphers)
            }
            CipherPreferencePolicyType.BENCHMARK -> CipherPreferencePolicy.benchmark()
        }
    }
}

interface SkippableFrameProvider : AudioFrameProvider {
    fun skipFrame()
}

class GapAwareUdpQueueFramePollerFactory(private val pool: UdpQueuePool) : FramePollerFactory {
    override fun createFramePoller(codec: CodecInstance, connection: MediaConnection): AbstractFramePoller? =
        if (codec.info is OpusCodecInfo) GapAwareUdpQueueOpusFramePoller(pool, codec, connection) else null
}

/* koe numbers RTP timestamps by packets sent, so once the native queue drains the Discord client reads the silence as network delay */
private class GapAwareUdpQueueOpusFramePoller(
    private val pool: UdpQueuePool,
    codec: CodecInstance,
    connection: MediaConnection
) : AbstractOpusFramePoller(connection, codec) {
    private var queue = pool.nextQueue()
    private var sentPackets: SentPackets? = null
    private var lastAddress: InetSocketAddress? = null
    private var cadenceStartNanos = 0L
    private var cadenceFrames = 0L
    private var timestampOffset = 0
    private var daveWaitStart: Long? = null
    private var skippedFrames = 0L

    override fun getPollsPerTick() = queue.remainingCapacity

    override fun canSendFrame() = connection.connectionHandler is DiscordUDPConnection

    @Synchronized
    override fun stop() {
        super.stop()
        sentPackets?.close()
        sentPackets = null
    }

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
                if (lastAddress != null) queue = pool.nextQueue()
                lastAddress = address
            }
            if (restart) {
                cadenceStartNanos = now
                cadenceFrames = 0L
            }
            cadenceFrames++
            timestampOffset = offset
            synchronized(this) {
                if (isPolling && sentPackets?.handler !== handler) {
                    sentPackets?.close()
                    sentPackets = queue.track(handler, address)
                }
                sentPackets?.add(packet)
            }
            queue.queuePacket(packet, address)
        } finally {
            packet.release()
        }
    }
}
