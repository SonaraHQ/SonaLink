package lavalink.server.config

import io.netty.buffer.Unpooled
import moe.kyokobot.koe.internal.crypto.EncryptionMode
import moe.kyokobot.koe.internal.handler.DiscordUDPConnection
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import kotlin.random.Random

class UdpQueuePoolTest {

    @ParameterizedTest
    @ValueSource(strings = ["aead_aes256_gcm_rtpsize", "aead_xchacha20_poly1305_rtpsize"])
    fun sendsLostPacketsAgain(mode: String) {
        DatagramSocket(0, InetAddress.getLoopbackAddress()).use { discord ->
            discord.soTimeout = 1000
            val address = InetSocketAddress(discord.localAddress, discord.localPort)
            val pool = UdpQueuePool(1, 400)
            val connections = listOf(7, 8).map { ssrc ->
                val handler = mock(DiscordUDPConnection::class.java)
                `when`(handler.ssrc).thenReturn(ssrc)
                `when`(handler.secretKey).thenReturn(Random(ssrc).nextBytes(32))
                `when`(handler.encryptionMode).thenReturn(EncryptionMode.get(mode))
                handler to pool.nextQueue().track(handler, address)
            }
            val (handler, sentPackets) = connections[1]
            val queue = pool.nextQueue()
            val sent = listOf(65534, 65535, 0, 1, 2).map { sequence ->
                val packet = Unpooled.directBuffer().writeShort(0x8078).writeShort(sequence).writeBytes(Random(sequence).nextBytes(300))
                sentPackets.add(packet)
                queue.queuePacket(packet, address)
                ByteArray(packet.readableBytes()).also { packet.readBytes(it) }
            }
            val received = DatagramPacket(ByteArray(2048), 2048)
            val receive = { discord.receive(received); received.data.copyOf(received.length) }
            sent.forEach { assertArrayEquals(it, receive()) }

            /* a receiver report, then a request for 65535, 1 and 2, and for 500, which was never sent */
            val request = Unpooled.buffer().writeInt(8).writeInt(0).writeInt(0).writeInt(0).writeInt(0).writeInt(0)
                .writeShort(0x81CD).writeShort(4).writeInt(1).writeInt(8).writeShort(65535).writeShort(0b110).writeShort(500).writeShort(0)
            val rtcp = Unpooled.buffer().writeShort(0x81C9).writeShort(7).writeInt(1)
            handler.encryptionMode.box(request, request.readableBytes(), rtcp, handler.secretKey)
            val answer = DatagramPacket(rtcp.array(), rtcp.readableBytes(), received.socketAddress)

            val resentBefore = UdpQueuePool.resentPackets.get()
            discord.send(answer)
            listOf(1, 3, 4).forEach { assertArrayEquals(sent[it], receive()) }
            sentPackets.close()
            discord.send(answer)
            assertThrows(SocketTimeoutException::class.java) { discord.receive(received) }
            assertEquals(3.0, UdpQueuePool.resentPackets.get() - resentBefore)
        }
    }
}
