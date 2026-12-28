package lavalink.server.player.filters

import com.sedmelluq.discord.lavaplayer.filter.AudioPipelineFactory
import com.sedmelluq.discord.lavaplayer.filter.PcmFormat
import com.sedmelluq.discord.lavaplayer.format.StandardAudioDataFormats
import com.sedmelluq.discord.lavaplayer.player.DefaultAudioPlayerManager
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo
import com.sedmelluq.discord.lavaplayer.track.BaseAudioTrack
import com.sedmelluq.discord.lavaplayer.track.playback.LocalAudioTrackExecutor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class TimescalePositionTest {

    /** Silence with a beep at the start of each minute after the first one. */
    private class BeepingTrack : BaseAudioTrack(AudioTrackInfo("title", "author", 250_000, "id", false, "uri")) {
        override fun process(executor: LocalAudioTrackExecutor) {
            val pipeline = AudioPipelineFactory.create(executor.processingContext, PcmFormat(2, 48000))

            executor.executeProcessingLoop({
                for (position in 0 until 250_000 step 20) {
                    val beeping = position >= 60_000 && position % 60_000 < 200

                    val samples = ShortArray(1920) {
                        if (beeping) (sin(2 * PI * 1000 * (it / 2) / 48000) * 20000).toInt().toShort() else 0
                    }

                    pipeline.process(samples, 0, samples.size)
                }

                pipeline.flush()
            }, null)
        }
    }

    @ParameterizedTest
    @CsvSource(
        "1.0, 1.0, 1.0",
        "1.5, 1.0, 1.0",
        "1.0, 1.5, 1.0",
        "1.0, 1.0, 1.5",
        "1.1, 1.125, 1.05",
        "0.7, 1.0, 0.8",
        "2.0, 1.0, 1.0"
    )
    fun `each beep is heard at its position in the track`(speed: Double, pitch: Double, rate: Double) {
        val manager = DefaultAudioPlayerManager()

        try {
            manager.configuration.outputFormat = StandardAudioDataFormats.DISCORD_PCM_S16_BE
            manager.configuration.isFilterHotSwapEnabled = true

            val player = manager.createPlayer()
            player.setFilterFactory(FilterChain(timescale = TimescaleConfig(speed, pitch, rate)))
            player.playTrack(BeepingTrack())

            val beeps = mutableListOf<Long>()
            var silent = true

            while (true) {
                val frame = player.provide(5, TimeUnit.SECONDS) ?: break
                val samples = ByteBuffer.wrap(frame.data).asShortBuffer()
                val loud = (0 until samples.limit()).any { abs(samples.get(it).toInt()) > 5000 }

                if (loud && silent) beeps += player.playingTrack.position
                silent = !loud
            }

            assertEquals(4, beeps.size)
            beeps.forEachIndexed { index, position ->
                assertEquals((index + 1) * 60_000.0, position.toDouble(), 100.0)
            }
        } finally {
            manager.shutdown()
        }
    }
}
