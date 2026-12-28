package lavalink.server.config

import com.sedmelluq.discord.lavaplayer.udpqueue.natives.UdpQueueManagerLibrary
import io.netty.buffer.ByteBuf
import io.prometheus.metrics.core.metrics.Counter
import moe.kyokobot.koe.codec.OpusCodecInfo
import moe.kyokobot.koe.internal.handler.DiscordUDPConnection
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.net.InetSocketAddress
import java.net.StandardProtocolFamily
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.DatagramChannel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReferenceArray
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.ChaCha20ParameterSpec
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

private const val RTCP_HEADER_SIZE = 8
private const val RTCP_NONCE_SIZE = 4
private const val RTCP_TAG_SIZE = 16
private const val RTCP_TRANSPORT_FEEDBACK = 205
private const val RTCP_NACK = 1
private const val RESENDABLE_FRAMES = 64

private val log: Logger = LoggerFactory.getLogger(UdpQueuePool::class.java)

class UdpQueuePool(size: Int, bufferDuration: Int) {
    companion object {
        val resentPackets: Counter = Counter.builder()
            .name("lavalink_voice_packets_resent_total")
            .help("Total number of lost voice packets sent to Discord again")
            .register()
    }

    private val sockets = List(size) { UdpQueueSocket(it, bufferDuration / OpusCodecInfo.FRAME_DURATION) }
    private val nextKey = AtomicLong()

    init {
        if (sockets.any { it.channel == null }) {
            log.warn("Lost voice packets can't be sent again, because the JVM hides its socket handles. Start SonaLink with java -jar, or add --add-exports=java.base/sun.nio.ch=ALL-UNNAMED")
        }
    }

    fun nextQueue(): UdpQueue {
        val key = nextKey.getAndIncrement()
        return UdpQueue(sockets[(key % sockets.size).toInt()], key)
    }
}

class UdpQueue(private val socket: UdpQueueSocket, private val key: Long) {
    val remainingCapacity get() = socket.library.getRemainingCapacity(socket.instance, key)

    fun track(handler: DiscordUDPConnection, address: InetSocketAddress) =
        SentPackets(handler, address, socket).also { socket.connections.add(it) }

    fun queuePacket(packet: ByteBuf, address: InetSocketAddress) {
        socket.library.queuePacket(socket.instance, key, address.address.hostAddress, address.port, packet.nioBuffer(), packet.readableBytes())
    }
}

/* Discord asks for lost packets on the port the music comes from, so the native queue has to send from a socket that Java can read */
class UdpQueueSocket(index: Int, val capacity: Int) {
    val library: UdpQueueManagerLibrary = UdpQueueManagerLibrary.getInstance()
    val instance = library.create(capacity, OpusCodecInfo.FRAME_DURATION * 1_000_000L)
    val connections = CopyOnWriteArrayList<SentPackets>()
    val channel: DatagramChannel?

    init {
        val opened = DatagramChannel.open(StandardProtocolFamily.INET).bind(null)
        val handle = try {
            Class.forName("sun.nio.ch.SelChImpl").getMethod("getFDVal").invoke(opened) as Int
        } catch (e: ReflectiveOperationException) {
            log.debug("No access to the handle of a socket", e)
            opened.close()
            null
        }
        channel = opened.takeIf { handle != null }

        thread(name = "udpqueue-$index", isDaemon = true, priority = (Thread.NORM_PRIORITY + Thread.MAX_PRIORITY) / 2) {
            if (handle != null) library.processWithSocket(instance, handle.toLong(), 0) else library.process(instance)
        }
        if (handle != null) {
            thread(name = "udpqueue-$index-resend", isDaemon = true) { receive(opened) }
        }
    }

    private fun receive(channel: DatagramChannel) {
        val buffer = ByteBuffer.allocateDirect(2048)
        while (channel.isOpen) {
            try {
                buffer.clear()
                val sender = channel.receive(buffer)
                buffer.flip()
                if (buffer.remaining() < RTCP_HEADER_SIZE + RTCP_TAG_SIZE + RTCP_NONCE_SIZE || buffer.get(1).toInt() and 0xFF !in 200..207) continue

                val rtcp = ByteArray(buffer.remaining())
                buffer.get(rtcp)
                for (connection in connections) {
                    if (connection.address == sender && connection.answer(rtcp, channel)) break
                }
            } catch (e: Exception) {
                log.debug("Failed to read a packet from Discord", e)
            }
        }
    }
}

/* the ring also covers the packets that still wait in the native queue */
class SentPackets(val handler: DiscordUDPConnection, val address: InetSocketAddress, private val socket: UdpQueueSocket) {
    private val packets = AtomicReferenceArray<ByteArray>(Integer.highestOneBit(socket.capacity + RESENDABLE_FRAMES - 1) shl 1)
    private var resent = 0

    fun add(packet: ByteBuf) {
        val copy = ByteArray(packet.readableBytes())
        packet.getBytes(packet.readerIndex(), copy)
        packets.set(sequence(copy) and packets.length() - 1, copy)
    }

    fun close() {
        socket.connections.remove(this)
        log.debug("Sent {} lost packets again to {}", resent, address)
    }

    /* returns false if the packet belongs to another connection to the same voice server */
    fun answer(rtcp: ByteArray, channel: DatagramChannel): Boolean {
        val data = ByteBuffer.wrap(rtcp.copyOf(RTCP_HEADER_SIZE) + (decrypt(rtcp) ?: return false))
        var start = 0
        while (start + RTCP_HEADER_SIZE <= data.limit()) {
            val end = start + 4 + (data.getShort(start + 2).toInt() and 0xFFFF) * 4
            if (end > data.limit()) break

            val isNack = data.get(start + 1).toInt() and 0xFF == RTCP_TRANSPORT_FEEDBACK && data.get(start).toInt() and 0x1F == RTCP_NACK
            if (isNack && end >= start + 12 && data.getInt(start + 8) == handler.ssrc) {
                for (entry in start + 12..end - 4 step 4) {
                    /* the first lost packet, then one bit for each of the 16 packets after it */
                    val first = data.getShort(entry).toInt()
                    val lost = (data.getShort(entry + 2).toInt() and 0xFFFF shl 1) or 1
                    for (offset in 0..16) {
                        if (lost shr offset and 1 == 1) resend(first + offset and 0xFFFF, channel)
                    }
                }
            }
            start = end
        }
        return true
    }

    private fun resend(sequence: Int, channel: DatagramChannel) {
        val packet = packets.get(sequence and packets.length() - 1)
        if (packet == null || sequence(packet) != sequence) return
        channel.send(ByteBuffer.wrap(packet), address)
        resent++
        UdpQueuePool.resentPackets.inc()
    }

    private fun sequence(packet: ByteArray) = (packet[2].toInt() and 0xFF shl 8) or (packet[3].toInt() and 0xFF)

    private fun decrypt(rtcp: ByteArray): ByteArray? {
        val key = handler.secretKey ?: return null
        val nonceStart = rtcp.size - RTCP_NONCE_SIZE
        val cipher = when (handler.encryptionMode.name) {
            "aead_aes256_gcm_rtpsize" -> Cipher.getInstance("AES/GCM/NoPadding").apply {
                val nonce = rtcp.copyOfRange(nonceStart, rtcp.size).copyOf(12)
                init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(RTCP_TAG_SIZE * 8, nonce))
            }
            "aead_xchacha20_poly1305_rtpsize" -> Cipher.getInstance("ChaCha20-Poly1305").apply {
                val nonce = ByteBuffer.wrap(rtcp).order(ByteOrder.LITTLE_ENDIAN).getInt(nonceStart)
                init(Cipher.DECRYPT_MODE, SecretKeySpec(xChaCha20Key(key, nonce), "ChaCha20"), IvParameterSpec(ByteArray(12)))
            }
            else -> return null
        }
        cipher.updateAAD(rtcp, 0, RTCP_HEADER_SIZE)
        return try {
            cipher.doFinal(rtcp, RTCP_HEADER_SIZE, nonceStart - RTCP_HEADER_SIZE)
        } catch (_: AEADBadTagException) {
            null
        }
    }

    /* The JDK has no XChaCha20. Its key is HChaCha20: a ChaCha20 block without the final addition of the constants and the nonce, so they are subtracted again */
    private fun xChaCha20Key(key: ByteArray, nonce: Int): ByteArray {
        val chaCha20 = Cipher.getInstance("ChaCha20")
        chaCha20.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "ChaCha20"), ChaCha20ParameterSpec(ByteArray(12), nonce))
        val block = ByteBuffer.wrap(chaCha20.doFinal(ByteArray(64))).order(ByteOrder.LITTLE_ENDIAN)
        return ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(block.getInt(0) - 0x61707865)
            .putInt(block.getInt(4) - 0x3320646e)
            .putInt(block.getInt(8) - 0x79622d32)
            .putInt(block.getInt(12) - 0x6b206574)
            .putInt(block.getInt(48) - nonce)
            .putInt(block.getInt(52))
            .putInt(block.getInt(56))
            .putInt(block.getInt(60))
            .array()
    }
}
