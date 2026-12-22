package com.alex.hubplay.ui.player

import com.alex.hubplay.data.FakeOnlineApi
import com.alex.hubplay.data.FakeOnlineApi.Companion.candidate
import com.alex.hubplay.data.OnlineEpisode
import com.alex.hubplay.data.OnlinePlayRequest
import com.alex.hubplay.data.OnlineProgressTarget
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.api.dto.OnlineAudioTrackDto
import com.alex.hubplay.data.api.dto.OnlinePlayDto
import com.alex.hubplay.data.api.dto.OnlineStreamsDto
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.net.SocketTimeoutException

/**
 * El reproductor online prueba fuentes como la web: en orden de idioma,
 * la siguiente si una falla y, sin ninguna en tu idioma, las de otros.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OnlinePlaybackTest {

    private val request = OnlinePlayRequest(
        type      = "movie",
        streamId  = "tt1",
        target    = OnlineProgressTarget(type = "movie", titleId = "tt1", title = "Matrix"),
        resumeSec = 600,
    )

    private fun TestScope.playback(api: FakeOnlineApi, req: OnlinePlayRequest = request): OnlinePlayback {
        val repo = OnlineRepository(api, api, Moshi.Builder().build(), { "https://hub" }, { "es" })
        return OnlinePlayback(repo, req, TestScope(UnconfinedTestDispatcher(testScheduler)))
    }

    @Test
    fun `skips failing sources and starts the first that works, Spanish first`() = runTest {
        val api = FakeOnlineApi(
            streams = mapOf(
                false to OnlineStreamsDto(
                    candidates = listOf(candidate("eng", "eng"), candidate("spa1", "spa"), candidate("spa2", "spa")),
                    found      = 3,
                ),
            ),
            plays = mapOf("spa2" to OnlinePlayDto(mode = "direct", url = "/api/v1/addons/stream/spa2")),
        )
        val tried = mutableListOf<Int>()

        val outcome = playback(api).start { i, _ -> tried += i }

        assertThat(api.playCalls.map { it.key }).containsExactly("spa1", "spa2").inOrder()
        assertThat(api.playCalls.last().why).isEqualTo("caida")
        assertThat(tried).containsExactly(0, 1).inOrder()
        val play = outcome as OnlinePlayback.Outcome.Play
        // Directo: el salto al punto guardado lo hace ExoPlayer.
        assertThat(play.params.resumePosSec).isEqualTo(600)
        assertThat(play.params.isHls).isFalse()
        assertThat(play.otherLanguage).isFalse()
    }

    @Test
    fun `with remux the server starts at the jump and the offset keeps movie time`() = runTest {
        val api = FakeOnlineApi(
            streams = mapOf(false to OnlineStreamsDto(candidates = listOf(candidate("k", "spa")), found = 1)),
            plays = mapOf("k" to OnlinePlayDto(mode = "hls", url = "/api/v1/addons/hls/s1/index.m3u8", duration = 7200.0, start = 596.0)),
        )
        val pb = playback(api)

        val play = pb.start { _, _ -> } as OnlinePlayback.Outcome.Play

        assertThat(api.playCalls.single().start).isEqualTo(600)
        assertThat(play.params.resumePosSec).isEqualTo(0)
        assertThat(pb.offsetSec).isEqualTo(596)
        assertThat(pb.knownDurationSec).isEqualTo(7200)

        // Fallo en ExoPlayer a los 30 s: se para la conversión y sigue desde 626 s.
        pb.failover(30) { _, _ -> }
        assertThat(api.stopped).containsExactly("s1")
    }

    @Test
    fun `wrong language everywhere retries with any_lang and says so`() = runTest {
        val api = FakeOnlineApi(
            streams = mapOf(
                false to OnlineStreamsDto(candidates = listOf(candidate("a", "spa")), found = 2),
                true to OnlineStreamsDto(candidates = listOf(candidate("a", "spa"), candidate("b", "eng")), found = 2),
            ),
            plays = mapOf("a" to "WRONG_LANGUAGE", "b" to OnlinePlayDto(mode = "direct", url = "/x")),
        )

        val play = playback(api).start { _, _ -> } as OnlinePlayback.Outcome.Play

        assertThat(api.streamCalls).containsExactly(false, true).inOrder()
        assertThat(api.playCalls.last().anyLang).isTrue()
        assertThat(play.otherLanguage).isTrue()
    }

    @Test
    fun `no candidates at all is reported as nothing found`() = runTest {
        val api = FakeOnlineApi(streams = mapOf(false to OnlineStreamsDto(candidates = emptyList(), found = 0)))

        val outcome = playback(api).start { _, _ -> }

        assertThat(outcome).isEqualTo(OnlinePlayback.Outcome.Exhausted(nothingFound = true))
    }

    @Test
    fun `finishing an episode saves the next one at zero with the same release`() = runTest {
        val api = FakeOnlineApi(
            streams = mapOf(false to OnlineStreamsDto(candidates = listOf(candidate("k", "spa", binge = "rel-1")), found = 1)),
            plays = mapOf("k" to OnlinePlayDto(mode = "direct", url = "/x")),
        )
        val episode = request.copy(
            type        = "series",
            streamId    = "tt9:1:1",
            target      = OnlineProgressTarget(type = "series", titleId = "tt9", episodeId = "tt9:1:1", title = "Dark"),
            nextEpisode = OnlineEpisode(id = "tt9:1:2", season = 1, episode = 2, title = "Mentiras"),
        )
        val pb = playback(api, episode)
        pb.start { _, _ -> }

        assertThat(pb.saveNextIfFinished(positionSec = 100, durationSec = 3000)).isFalse()
        assertThat(pb.saveNextIfFinished(positionSec = 2900, durationSec = 3000)).isTrue()

        val saved = api.saved.single()
        assertThat(saved.episodeId).isEqualTo("tt9:1:2")
        assertThat(saved.episodeLabel).isEqualTo("T1 · E2")
        assertThat(saved.position).isEqualTo(0.0)
        assertThat(saved.bingeGroup).isEqualTo("rel-1")
    }

    private val tracks = listOf(
        OnlineAudioTrackDto(index = 0, language = "eng", codec = "eac3", channels = 6),
        OnlineAudioTrackDto(index = 1, language = "spa", codec = "ac3", channels = 6),
    )

    @Test
    fun `a jump outside what is converted restarts the same source keeping the chosen audio`() = runTest {
        val api = FakeOnlineApi(
            streams = mapOf(false to OnlineStreamsDto(candidates = listOf(candidate("k", "spa"), candidate("z", "spa")), found = 2)),
            plays = mapOf(
                "k" to OnlinePlayDto("hls", "/api/v1/addons/hls/s1/index.m3u8", tracks, audioIndex = 1, duration = 7200.0, start = 596.0),
                "z" to OnlinePlayDto(mode = "direct", url = "/z"),
            ),
        )
        val pb = playback(api)
        val first = pb.start { _, _ -> } as OnlinePlayback.Outcome.Play
        assertThat(first.timeline).isEqualTo(VodTimeline(offsetMs = 596_000, durationMs = 7_200_000, restartable = true))
        assertThat(first.audio.map { it.label }).containsExactly("Inglés · 5.1 · EAC3", "Español · 5.1 · AC3").inOrder()
        assertThat(first.audioIndex).isEqualTo(1)
        assertThat(first.sources).containsExactly("k", "z").inOrder()

        pb.changeAudio(0, positionSec = 700) { _, _ -> }
        pb.restart(positionSec = 3000) { _, _ -> }
        assertThat(api.playCalls.drop(1).map { listOf(it.key, it.start, it.audio) })
            .containsExactly(listOf("k", 700L, 0), listOf("k", 3000L, 0)).inOrder()
        assertThat(api.stopped).containsExactly("s1", "s1")

        // Otra fuente: sus pistas son otras, no se arrastra la elegida.
        val other = pb.switchTo(1, positionSec = 3100) { _, _ -> } as OnlinePlayback.Outcome.Play
        assertThat(api.playCalls.last().audio).isNull()
        assertThat(other.source).isEqualTo(1)
        assertThat(other.params.resumePosSec).isEqualTo(3100)
        assertThat(other.timeline.restartable).isFalse()
    }

    @Test
    fun `leaving a torrent played as is frees it on the server`() = runTest {
        val api = FakeOnlineApi(
            streams = mapOf(false to OnlineStreamsDto(candidates = listOf(candidate("t", "spa", torrent = true)), found = 1)),
            plays = mapOf("t" to OnlinePlayDto(mode = "direct", url = "/t")),
        )
        val pb = playback(api)
        pb.start { _, _ -> }
        pb.stopSession()
        assertThat(api.stopped).containsExactly("t")
    }

    @Test
    fun `a source that times out is skipped`() = runTest {
        val api = FakeOnlineApi(
            streams = mapOf(false to OnlineStreamsDto(candidates = listOf(candidate("a", "spa"), candidate("b", "spa")), found = 2)),
            plays = mapOf("a" to SocketTimeoutException("timeout"), "b" to OnlinePlayDto(mode = "direct", url = "/b")),
        )
        assertThat(playback(api).start { _, _ -> }).isInstanceOf(OnlinePlayback.Outcome.Play::class.java)
    }
}
