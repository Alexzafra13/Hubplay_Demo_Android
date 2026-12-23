package com.alex.hubplay.ui.player

import androidx.media3.common.PlaybackException
import com.alex.hubplay.data.FakeHubTvApi
import com.alex.hubplay.data.FakeOnlineApi
import com.alex.hubplay.data.FakePeersApi
import com.alex.hubplay.data.HubTvRepository
import com.alex.hubplay.data.LiveTvRepository
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.PeersRepository
import com.alex.hubplay.data.PlaybackMethod
import com.alex.hubplay.data.StreamSessions
import com.alex.hubplay.data.api.dto.ItemDetailDto
import com.alex.hubplay.data.api.dto.ItemDetailResponse
import com.alex.hubplay.data.api.dto.StreamInfoDto
import com.alex.hubplay.data.api.dto.StreamInfoResponse
import com.alex.hubplay.data.fakeHubplayApi
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Test

/** Un título propio: el fichero tal cual si el aparato puede, y si no, convertido por el servidor. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    private val stopped = mutableListOf<String>()

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `what the server calls DirectPlay is played straight from the file`() = runTest {
        val ui = play("DirectPlay").ui.first { it.startParams != null }

        assertThat(ui.startParams?.streamUrl).isEqualTo("/api/v1/stream/m1/direct")
        assertThat(ui.startParams?.isHls).isFalse()
        assertThat(ui.startParams?.resumePosSec).isEqualTo(90)
        assertThat(ui.streamMethod).isEqualTo(PlaybackMethod.DirectPlay)
    }

    @Test
    fun `the rest goes through HLS`() = runTest {
        val ui = play("Transcode").ui.first { it.startParams != null }

        assertThat(ui.startParams?.isHls).isTrue()
        assertThat(ui.startParams?.streamUrl).contains("/stream/m1/master.m3u8")
    }

    @Test
    fun `a file the device cannot open goes on through HLS from the same point`() = runTest {
        val vm = play("DirectPlay")
        vm.ui.first { it.startParams != null }

        vm.onVodPlayerError(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, positionMs = 600_000)

        val params = vm.ui.value.startParams
        assertThat(params?.isHls).isTrue()
        assertThat(params?.resumePosSec).isEqualTo(600)
    }

    @Test
    fun `a network cut keeps playing the file`() = runTest {
        val vm = play("DirectPlay")
        vm.ui.first { it.startParams != null }

        vm.onVodPlayerError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, positionMs = 600_000)

        assertThat(vm.ui.value.startParams?.isHls).isFalse()
    }

    @Test
    fun `choosing a quality converts even a file the device can open`() = runTest {
        val vm = play("DirectPlay")
        vm.ui.first { it.startParams != null }

        vm.selectQuality("720p", positionSec = 600)

        assertThat(vm.ui.value.startParams?.streamUrl).isEqualTo("/api/v1/stream/m1/master.m3u8?quality=720p")
        assertThat(vm.ui.value.startParams?.resumePosSec).isEqualTo(600)
        assertThat(vm.ui.value.streamMethod).isEqualTo(PlaybackMethod.Transcode)

        vm.selectQuality(null, positionSec = 700)

        assertThat(vm.ui.value.startParams?.streamUrl).isEqualTo("/api/v1/stream/m1/direct")
        assertThat(vm.ui.value.startParams?.resumePosSec).isEqualTo(700)
        runCurrent()
        assertThat(stopped).containsExactly("m1")
    }

    private fun TestScope.play(method: String): PlayerViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val api = fakeHubplayApi { name, _ ->
            when (name) {
                "getItem"       -> ItemDetailResponse(ItemDetailDto(id = "m1", type = "movie", title = "Dune"))
                "getStreamInfo" -> StreamInfoResponse(StreamInfoDto(method = method, profiles = listOf("1080p", "720p")))
                "stopStreamSession" -> Unit.also { stopped += "m1" }
                else            -> error("no esperado: $name")
            }
        }
        val online = FakeOnlineApi()
        val hubTv = HubTvRepository(FakeHubTvApi()) { SERVER }
        val deps = PlayerDeps(
            api             = api,
            liveTvRepo      = LiveTvRepository(api, hubTv) { SERVER },
            sessions        = StreamSessions(api, backgroundScope),
            peers           = PeersRepository(FakePeersApi()) { SERVER },
            online          = OnlineRepository(online, online, Moshi.Builder().build(), { SERVER }),
            hubTv           = hubTv,
            backgroundScope = backgroundScope,
        ).apply { capabilities = { "caps" } }
        return PlayerViewModel(deps, PlayerRequest("m1", resumePosSec = 90))
    }

    private companion object {
        const val SERVER = "https://hub.example"
    }
}
