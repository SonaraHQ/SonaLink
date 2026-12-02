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
            val shift = timelineShiftMs(GapAwareUdpQueueFramePollerFactory(pool))
            assertTrue(shift in -25..5, "packets after the pause arrive $shift ms later than their RTP timestamps say")
        } finally {
            pool.close()
        }
    }

    /* webrtc PacketArrivalHistory reads a positive shift of arrival minus RTP time as network delay */
    private fun timelineShiftMs(factory: FramePollerFactory): Long {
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

        synchronized(arrivals) {
            assertTrue(arrivals.size > 150, "only ${arrivals.size} packets received")
            var gap = 1
            for (i in 2 until arrivals.size) {
                if (arrivals[i][0] - arrivals[i - 1][0] > arrivals[gap][0] - arrivals[gap - 1][0]) gap = i
            }
            val before = LongArray(50) { arrivals[gap - 50 + it][0] / 1000 - arrivals[gap - 50 + it][1] * 1000 / 48 }.sorted()
            val after = LongArray(50) { arrivals[gap + it][0] / 1000 - arrivals[gap + it][1] * 1000 / 48 }.sorted()
            return (after[25] - before[25]) / 1000
        }
    }
}
