package lavalink.server.player

import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager
import com.sedmelluq.discord.lavaplayer.track.AudioItem
import com.sedmelluq.discord.lavaplayer.track.AudioTrack
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo
import com.sedmelluq.discord.lavaplayer.track.BasicAudioPlaylist
import dev.arbjerg.lavalink.protocol.v4.LoadResult
import jakarta.servlet.http.HttpServletRequest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class AudioLoaderRestHandlerTest {

    private val manager = mock(AudioPlayerManager::class.java)

    private fun load(item: AudioItem?): LoadResult {
        `when`(manager.loadItemSync("id")).thenReturn(item)
        val response = AudioLoaderRestHandler(manager, emptyList()).loadTracks(mock(HttpServletRequest::class.java), "id")
        assertEquals(200, response.statusCode.value())
        return response.body!!
    }

    private fun brokenTrack(): AudioTrack {
        val track = mock(AudioTrack::class.java)
        `when`(track.info).thenReturn(AudioTrackInfo("title", "author", 1, "id", false, null))
        doThrow(IllegalStateException("cannot encode")).`when`(manager).encodeTrack(any(), any())
        return track
    }

    @Test
    fun trackThatCannotBeEncodedIsAnErrorResult() {
        val result = assertInstanceOf(LoadResult.LoadFailed::class.java, load(brokenTrack()))
        assertEquals("cannot encode", result.data.message)
    }

    @Test
    fun playlistThatCannotBeEncodedIsAnErrorResult() {
        assertInstanceOf(LoadResult.LoadFailed::class.java, load(BasicAudioPlaylist("list", listOf(brokenTrack()), null, false)))
    }

    @Test
    fun noItemIsStillAnEmptyResult() {
        assertInstanceOf(LoadResult.NoMatches::class.java, load(null))
    }
}
