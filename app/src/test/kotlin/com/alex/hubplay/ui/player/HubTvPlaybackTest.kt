package com.alex.hubplay.ui.player

import com.alex.hubplay.data.FakeHubTvApi
import com.alex.hubplay.data.HubTvRepository
import com.alex.hubplay.data.HubTvSlot
import com.alex.hubplay.data.StreamSessions
import com.alex.hubplay.data.api.dto.HubTvNowDto
import com.alex.hubplay.data.api.dto.ItemDetailDto
import com.alex.hubplay.data.api.dto.ItemDetailResponse
import com.alex.hubplay.data.api.dto.MediaStreamDto
import com.alex.hubplay.data.api.dto.StreamInfoDto
import com.alex.hubplay.data.api.dto.StreamInfoResponse
import com.alex.hubplay.data.fakeHubplayApi
import com.alex.hubplay.data.gap
import com.alex.hubplay.data.movie
import com.alex.hubplay.data.premiere
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

/** Un canal de HubPlay TV: entrar a mitad, encadenar, esperar en los huecos y soltar el servidor. */
@OptIn(ExperimentalCoroutinesApi::class)
class HubTvPlaybackTest {

    private val film = movie("m1", "2026-12-22T22:00:00Z", "2026-12-23T00:00:00Z")
    private val late = movie("m2", "2026-12-23T00:00:00Z", "2026-12-23T02:00:00Z")
    private val screens = mutableListOf<HubTvScreen>()
    private val stopped = mutableListOf<String>()
    private var method = "DirectPlay"
    private var tracks = emptyList<MediaStreamDto>()
    private var nanos = 0L

    private fun TestScope.playback(api: FakeHubTvApi): HubTvPlayback {
        val hubplay = fakeHubplayApi { name, args ->
            when (name) {
                // La ficha tarda 3 s en llegar.
                "getItem" -> {
                    nanos += 3_000_000_000L
                    ItemDetailResponse(ItemDetailDto(id = args[0] as String, mediaStreams = tracks))
                }
                "getStreamInfo" -> StreamInfoResponse(StreamInfoDto(method = method))
                "stopStreamSession" -> stopped.add(args[0] as String).let { }
                else -> error("no esperado: $name")
            }
        }
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        return HubTvPlayback(
            sources      = HubTvPlayback.Sources(hubplay, HubTvRepository(api) { "http://hub" }, StreamSessions(hubplay, scope)),
            scope        = scope,
            capabilities = { "caps" },
            language     = { "es" },
            nanoTime     = { nanos },
        ) { screens += it }
    }

    @Test
    fun `joins mid-programme, counting what the server took to answer`() = runTest {
        val api = FakeHubTvApi(nows = listOf(HubTvNowDto(film, offsetS = 1800.0, next = late)))

        playback(api).tune("hubtv:a")

        assertThat(api.asked).containsExactly("a")
        val last = screens.last()
        assertThat(last.params?.streamUrl).isEqualTo("/api/v1/stream/m1/direct")
        assertThat(last.params?.resumePosSec).isEqualTo(1803)
        assertThat(last.next?.itemId).isEqualTo("m2")
    }

    @Test
    fun `asks for the audio track in the app language`() = runTest {
        method = "Transcode"
        tracks = listOf(
            MediaStreamDto(streamIndex = 1, streamType = "audio", language = "eng", isDefault = true),
            MediaStreamDto(streamIndex = 2, streamType = "audio", language = "spa"),
        )

        playback(FakeHubTvApi(nows = listOf(HubTvNowDto(film)))).tune("hubtv:a")

        assertThat(screens.last().params?.streamUrl).isEqualTo("/api/v1/stream/m1/master.m3u8?audio=1")
        assertThat(screens.last().params?.isHls).isTrue()
    }

    @Test
    fun `a gap has no video and the next programme starts on time`() = runTest {
        val hole = gap("2026-12-22T21:50:00Z", "2026-12-22T22:00:00Z")
        val api = FakeHubTvApi(nows = listOf(HubTvNowDto(hole, offsetS = 540.0, next = film), HubTvNowDto(film)))
        playback(api).tune("hubtv:a")

        assertThat(screens.last().isGap).isTrue()
        assertThat(screens.last().next?.itemId).isEqualTo("m1")
        advanceTimeBy(59_000)
        assertThat(screens.last().params).isNull()
        advanceTimeBy(2_000)
        assertThat(screens.last().params?.streamUrl).contains("m1")
    }

    @Test
    fun `when a programme ends the next one follows and the server is released`() = runTest {
        val api = FakeHubTvApi(nows = listOf(HubTvNowDto(film, offsetS = 7000.0), HubTvNowDto(late)))
        val playback = playback(api)
        playback.tune("hubtv:a")

        playback.onFinished()

        assertThat(stopped).containsExactly("m1")
        assertThat(screens.last().params?.streamUrl).contains("m2")
    }

    @Test
    fun `a file shorter than its slot waits instead of replaying its end`() = runTest {
        val nows = listOf(HubTvNowDto(film, 7000.0), HubTvNowDto(film, 7190.0, late), HubTvNowDto(late))
        val api = FakeHubTvApi(nows = nows)
        val playback = playback(api)
        playback.tune("hubtv:a")

        playback.onFinished()

        assertThat(screens.last().isGap).isTrue()
        advanceTimeBy(11_000)
        assertThat(screens.last().params?.streamUrl).contains("m2")
    }

    @Test
    fun `cut at the credits, a little late, the next film starts from the beginning`() = runTest {
        val api = FakeHubTvApi(nows = listOf(HubTvNowDto(film, offsetS = 7000.0), HubTvNowDto(late, offsetS = 6.0)))
        val playback = playback(api)
        playback.tune("hubtv:a")
        assertThat(screens.last().program?.lengthMs).isEqualTo(7_200_000L)

        playback.onFinished()
        // El fichero seguía: su final natural ya no cuenta.
        playback.onFinished()

        assertThat(api.asked).hasSize(2)
        assertThat(screens.last().params?.streamUrl).contains("m2")
        assertThat(screens.last().params?.resumePosSec).isEqualTo(0)
    }

    @Test
    fun `the next film is announced half an hour before`() {
        assertThat(announcesNext(31 * 60_000L)).isFalse()
        assertThat(announcesNext(29 * 60_000L)).isTrue()
        assertThat(announcesNext(0)).isFalse()
    }

    @Test
    fun `trailers end before the gap does, and before a session is presented`() {
        val plain = HubTvScreen(isGap = true, gapEndNanos = 60_000_000_000L)
        val slot = HubTvSlot(Instant.EPOCH, Instant.EPOCH, "movie", "m1", "", "", null, null, null, session = "prime")

        assertThat(plain.trailersEndNanos).isEqualTo(60_000_000_000L)
        assertThat(plain.copy(next = slot).trailersEndNanos).isEqualTo(51_000_000_000L)
    }

    @Test
    fun `channels passed by while zapping fast are never requested`() = runTest {
        val api = FakeHubTvApi(nows = listOf(HubTvNowDto(film)))
        val playback = playback(api)

        playback.tune("hubtv:a", settleMs = 400)
        playback.tune("hubtv:b", settleMs = 400)
        playback.tune("hubtv:c", settleMs = 400)
        advanceTimeBy(500)

        assertThat(api.asked).containsExactly("c")
    }

    @Test
    fun `tuning in is silent and between programmes the short tune plays`() = runTest {
        val api = FakeHubTvApi(nows = listOf(HubTvNowDto(film, offsetS = 7000.0), HubTvNowDto(late)))
        val playback = playback(api)
        playback.tune("hubtv:a")
        val entry = screens.last().ident
        assertThat(entry?.tune).isNull()

        playback.onFinished()

        assertThat(screens.last().ident?.tune).isEqualTo(HubTvTune.Short)
        assertThat(screens.last().ident?.id).isNotEqualTo(entry?.id)
    }

    @Test
    fun `a gap before a session ends with the full tune, then the film without another`() = runTest {
        val hole = gap("2026-12-22T21:50:00Z", "2026-12-22T22:00:00Z")
        val prime = film.copy(session = "prime")
        val waiting = HubTvNowDto(hole, 540.0, prime, promos = listOf(prime, late))
        val api = FakeHubTvApi(nows = listOf(waiting, HubTvNowDto(prime)))
        playback(api).tune("hubtv:a")
        assertThat(screens.last().promos.map { it.itemId }).containsExactly("m1", "m2").inOrder()

        advanceTimeBy(50_900)
        assertThat(screens.last().isGap).isTrue()
        advanceTimeBy(200)

        val presenting = screens.last()
        assertThat(presenting.isGap).isFalse()
        assertThat(presenting.ident?.tune).isEqualTo(HubTvTune.Full)
        assertThat(presenting.ident?.session).isEqualTo("prime")
        advanceTimeBy(10_000)
        assertThat(screens.last().params?.streamUrl).contains("m1")
        assertThat(screens.last().ident?.id).isEqualTo(presenting.ident?.id)
    }

    @Test
    fun `tuning in with seconds left of the gap goes straight to the film`() = runTest {
        val hole = gap("2026-12-22T21:50:00Z", "2026-12-22T22:00:00Z")
        val prime = film.copy(session = "prime")
        val api = FakeHubTvApi(nows = listOf(HubTvNowDto(hole, 596.0, prime), HubTvNowDto(prime)))
        playback(api).tune("hubtv:a")
        advanceTimeBy(5_000)

        assertThat(screens.last().ident?.tune).isEqualTo(HubTvTune.Short)
        // La cita se presenta igual, con tiempo para leerla.
        assertThat(screens.last().ident?.session).isEqualTo("prime")
        assertThat(screens.last().ident?.minMs).isEqualTo(5_000)
    }

    @Test
    fun `premieres join a gap with time for a trailer, not a short one`() = runTest {
        val hole = gap("2026-12-22T21:50:00Z", "2026-12-22T22:00:00Z")
        val films = listOf(premiere("Uno"))
        playback(FakeHubTvApi(nows = listOf(HubTvNowDto(hole, 300.0, film), HubTvNowDto(film)), premieres = films)).tune("hubtv:a")
        assertThat(screens.last().premieres.map { it.title }).containsExactly("Uno")

        playback(FakeHubTvApi(nows = listOf(HubTvNowDto(hole, 540.0, film), HubTvNowDto(film)), premieres = films)).tune("hubtv:a")
        assertThat(screens.last().isGap).isTrue()
        assertThat(screens.last().premieres).isEmpty()
    }

    @Test
    fun `half way through a session it is no longer presented`() = runTest {
        playback(FakeHubTvApi(nows = listOf(HubTvNowDto(film.copy(session = "prime"), offsetS = 1800.0)))).tune("hubtv:a")

        assertThat(screens.last().ident?.session).isNull()
    }

    @Test
    fun `chained programmes start from the beginning, tuning in does not`() = runTest {
        val api = FakeHubTvApi(nows = listOf(HubTvNowDto(film, offsetS = 5.0), HubTvNowDto(late, offsetS = 4.0)))
        val playback = playback(api)
        playback.tune("hubtv:a")
        assertThat(screens.last().params?.resumePosSec).isEqualTo(8)

        playback.onFinished()

        assertThat(screens.last().params?.resumePosSec).isEqualTo(0)
    }

    @Test
    fun `a failed tune says so and retry recovers`() = runTest {
        val playback = playback(FakeHubTvApi(nows = listOf(null, HubTvNowDto(film))))
        playback.tune("hubtv:a")
        assertThat(screens.last().failed).isTrue()

        playback.retry()
        runCurrent()

        assertThat(screens.last().params).isNotNull()
    }

    @Test
    fun `without signal it comes back on its own`() = runTest {
        val api = FakeHubTvApi(nows = listOf(null, null, HubTvNowDto(film)))
        playback(api).tune("hubtv:a")
        assertThat(screens.last().failed).isTrue()

        advanceTimeBy(3_100)
        assertThat(api.asked).hasSize(2)
        assertThat(screens.last().failed).isTrue()
        advanceTimeBy(5_100)

        assertThat(screens.last().params?.streamUrl).contains("m1")
    }

    @Test
    fun `a video cut reconnects where the channel is by then`() = runTest {
        val api = FakeHubTvApi(nows = listOf(HubTvNowDto(film, offsetS = 100.0), HubTvNowDto(film, offsetS = 400.0)))
        val playback = playback(api)
        playback.tune("hubtv:a")

        playback.onVideoFailed()

        assertThat(screens.last().failed).isTrue()
        assertThat(stopped).containsExactly("m1")
        advanceTimeBy(3_100)
        assertThat(screens.last().params?.resumePosSec).isEqualTo(403)
    }

    @Test
    fun `a programme that always fails becomes a gap, and is tried again later`() = runTest {
        val on = HubTvNowDto(film, offsetS = 100.0, next = late.copy(session = "prime"))
        val api = FakeHubTvApi(nows = listOf(on))
        val playback = playback(api)
        playback.tune("hubtv:a")
        playback.onVideoFailed()
        advanceTimeBy(3_100)
        playback.onVideoFailed()
        advanceTimeBy(5_100)

        playback.onVideoFailed()

        assertThat(screens.last().isGap).isTrue()
        assertThat(screens.last().promos.map { it.itemId }).containsExactly("m2")
        advanceTimeBy(299_000)
        // Lo que viene es otro intento, no la cita: no se presenta.
        assertThat(screens.last().isGap).isTrue()
        advanceTimeBy(2_000)
        assertThat(screens.last().params?.streamUrl).contains("m1")
    }

    @Test
    fun `a file the device cannot decode comes back converted by the server`() = runTest {
        val playback = playback(FakeHubTvApi(nows = listOf(HubTvNowDto(film, offsetS = 100.0))))
        playback.tune("hubtv:a")
        assertThat(screens.last().params?.isHls).isFalse()

        playback.onVideoFailed(undecodable = true)
        advanceTimeBy(3_100)

        assertThat(screens.last().params?.isHls).isTrue()
    }

    @Test
    fun `cuts with video in between never write the programme off`() = runTest {
        val playback = playback(FakeHubTvApi(nows = listOf(HubTvNowDto(film, offsetS = 100.0))))
        playback.tune("hubtv:a")
        repeat(4) {
            playback.onVideoPlaying()
            playback.onVideoFailed()
            advanceTimeBy(3_100)
        }

        assertThat(screens.last().params).isNotNull()
    }

    @Test
    fun `hidden it stops everything and coming back joins what is on`() = runTest {
        val api = FakeHubTvApi(nows = listOf(HubTvNowDto(film, offsetS = 100.0), HubTvNowDto(late, offsetS = 60.0)))
        val playback = playback(api)
        playback.tune("hubtv:a")

        playback.pause()
        advanceTimeBy(600_000)

        assertThat(stopped).containsExactly("m1")
        assertThat(screens.last().params).isNull()
        assertThat(api.asked).hasSize(1)
        playback.resume()
        assertThat(screens.last().params?.streamUrl).contains("m2")
    }
}
