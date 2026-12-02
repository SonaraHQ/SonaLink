package lavalink.server.config

import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import moe.kyokobot.koe.KoeOptions
import moe.kyokobot.koe.MediaConnection
import moe.kyokobot.koe.codec.CodecType
import moe.kyokobot.koe.codec.CodecInstance
import moe.kyokobot.koe.codec.OpusCodecInfo
import moe.kyokobot.koe.media.AudioFrameProvider
import moe.kyokobot.koe.poller.FramePollerFactory
import moe.kyokobot.koe.poller.udpqueue.QueueManagerPool
import moe.kyokobot.koe.internal.handler.DiscordUDPConnection
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.*
import org.mockito.Mockito.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.nio.ByteBuffer

class UdpQueueTimestampTest {

    @Test
    fun pauseDoesNotLookLikeNetworkDelay() {
        val pool = QueueManagerPool(1, 400)
        try {
            val delay = maxArrivalDelayMs(GapAwareUdpQueueFramePollerFactory(pool, 20))
            assertTrue(delay <= 60, "WebRTC would see $delay ms of network delay after a pause")
        } finally {
            pool.close()
        }
    }

    /* same estimate as webrtc PacketArrivalHistory::GetPacketArrivalDelayMs over its 2 s RTP window */
    private fun maxArrivalDelayMs(factory: FramePollerFactory): Long {
        val socket = DatagramSocket(0, InetAddress.getLoopbackAddress())
        val arrivals = ArrayList<LongArray>()
        val receiver = Thread {
            val packet = DatagramPacket(ByteArray(64), 64)
            while (!socket.isClosed) {
                try {
                    socket.receive(packet)
                } catch (_: Exception) {
                    break
                }
                val timestamp = ByteBuffer.wrap(packet.data, 0, 4).int.toLong() and 0xFFFFFFFFL
                synchronized(arrivals) { arrivals.add(longArrayOf(System.nanoTime(), timestamp)) }
            }
        }.apply { isDaemon = true; start() }

        val options = KoeOptions.builder().create()
        val handler = mock(DiscordUDPConnection::class.java)
        `when`(handler.serverAddress).thenReturn(InetSocketAddress(InetAddress.getLoopbackAddress(), socket.localPort))
        `when`(handler.createPacket(any(), anyByte(), anyInt(), any(), anyInt(), anyBoolean())).thenAnswer {
            Unpooled.directBuffer(8).writeInt(it.getArgument(2)).writeInt(0)
        }
        val codec = mock(CodecInstance::class.java)
        `when`(codec.info).thenReturn(OpusCodecInfo.INSTANCE)
        `when`(codec.type).thenReturn(CodecType.AUDIO)
        `when`(codec.payloadType).thenReturn(OpusCodecInfo.DEFAULT_PAYLOAD_TYPE)

        val playing = AtomicBoolean(true)
        val provider = object : AudioFrameProvider {
            override fun onCodecChanged(codec: CodecInstance) {}
            override fun dispose() {}
            override fun canProvide() = playing.get()
            override fun provideFrame(buf: ByteBuf): Boolean {
                buf.writeBytes(OpusCodecInfo.SILENCE_FRAME)
                return true
            }
        }
        val connection = mock(MediaConnection::class.java)
        `when`(connection.options).thenReturn(options)
        `when`(connection.connectionHandler).thenReturn(handler)
        `when`(connection.audioSender).thenReturn(provider)
        `when`(connection.speakingMask).thenReturn(1)

        val poller = factory.createFramePoller(codec, connection)
        poller.start()
        Thread.sleep(1500)
        playing.set(false)
        Thread.sleep(1500)
        playing.set(true)
        Thread.sleep(1500)
        poller.stop()
        poller.close()
        Thread.sleep(500)
        socket.close()
        receiver.join()
        options.eventLoopGroup.shutdownGracefully()

        var maxDelay = 0L
        synchronized(arrivals) {
            for (i in arrivals.indices) {
                var reference = Long.MAX_VALUE
                for (j in 0..i) {
                    if (arrivals[j][1] + 2000 * 48 < arrivals[i][1]) continue
                    reference = minOf(reference, arrivals[j][0] / 1_000_000 - arrivals[j][1] / 48)
                }
                maxDelay = maxOf(maxDelay, arrivals[i][0] / 1_000_000 - arrivals[i][1] / 48 - reference)
            }
            assertTrue(arrivals.size > 100, "only ${arrivals.size} packets received")
        }
        return maxDelay
    }
}
