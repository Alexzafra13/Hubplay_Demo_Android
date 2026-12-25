package com.alex.hubplay.ui.player

import androidx.lifecycle.ViewModelStore
import androidx.media3.common.PlaybackException
import com.alex.hubplay.data.FakeHubTvApi
import com.alex.hubplay.data.FakeOnlineApi
import com.alex.hubplay.data.FakePeersApi
import com.alex.hubplay.data.HubTvRepository
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.LiveTvRepository
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.PeersRepository
import com.alex.hubplay.data.PlaybackMethod
import com.alex.hubplay.data.StreamSessions
import com.alex.hubplay.data.api.HubplayApi
import com.alex.hubplay.data.api.dto.ChannelDto
import com.alex.hubplay.data.api.dto.ChannelsResponse
import com.alex.hubplay.data.api.dto.FavoriteIdsResponse
import com.alex.hubplay.data.api.dto.ItemDetailDto
import com.alex.hubplay.data.api.dto.ItemDetailResponse
import com.alex.hubplay.data.api.dto.StreamInfoDto
import com.alex.hubplay.data.api.dto.StreamInfoResponse
import com.alex.hubplay.data.api.dto.WatchBeaconResponse
import com.alex.hubplay.data.fakeHubplayApi
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
    private val store = ViewModelStore()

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
    fun `a file without an index resumes through HLS where it was`() = runTest {
        val vm = play("DirectPlay")
        vm.ui.first { it.startParams != null }

        vm.convertFrom(positionSec = 90)

        val params = vm.ui.value.startParams
        assertThat(params?.isHls).isTrue()
        assertThat(params?.resumePosSec).isEqualTo(90)

        // Ya convertido no se vuelve a pedir.
        vm.convertFrom(positionSec = 5)
        assertThat(vm.ui.value.startParams).isEqualTo(params)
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

    @Test
    fun `zapping stays in the section, and only what is watched for a while counts as recent`() = runTest {
        val watched = mutableListOf<Any?>()
        val api = fakeHubplayApi { name, args ->
            when (name) {
                "listAllChannels"        -> ChannelsResponse(listOf("a", "b", "c", "d").map(::channelDto))
                "listFavoriteChannelIds" -> FavoriteIdsResponse(listOf("d", "b"))
                "recordChannelWatch"     -> {
                    watched += args.first()
                    WatchBeaconResponse()
                }
                else                     -> error("no esperado: $name")
            }
        }
        val vm = player(api, PlayerRequest("b", live = true), section = listOf("b", "d", "a"))
        runCurrent()
        vm.live.surfChannel(+1)
        assertThat(vm.ui.value.liveChannel?.id).isEqualTo("d")
        advanceTimeBy(3_000)
        vm.live.surfChannel(+1)
        assertThat(vm.ui.value.liveChannel?.id).isEqualTo("a")
        advanceTimeBy(9_000)
        assertThat(watched).isEmpty()
        advanceTimeBy(2_000)
        assertThat(watched).containsExactly("a")
        // Fin de la sección: se queda.
        vm.live.surfChannel(+1)
        assertThat(vm.ui.value.liveChannel?.id).isEqualTo("a")
        // Al salir se para su reloj; si no, la prueba no acaba nunca.
        store.clear()
    }

    @Test
    fun `without a usable section it zaps through every channel`() {
        val all = listOf("a", "b", "c").map { liveChannel(it) }
        assertThat(zapChannels(all, null, "b")).isEqualTo(all)
        assertThat(zapChannels(all, listOf("b"), "b")).isEqualTo(all)
        assertThat(zapChannels(all, listOf("a", "c"), "b")).isEqualTo(all)
        assertThat(zapChannels(all, listOf("c", "gone", "b"), "b").map { it.id }).containsExactly("c", "b").inOrder()
    }

    private fun channelDto(id: String) = ChannelDto(id = id, name = id, number = 1)

    private fun liveChannel(id: String) = LiveChannel(
        id = id, name = id, number = 1, groupName = "", category = "", logoUrl = null, logoInitials = null,
        logoBg = null, logoFg = null, libraryId = "", isActive = true, healthStatus = "ok",
    )

    private fun TestScope.play(method: String): PlayerViewModel {
        val api = fakeHubplayApi { name, _ ->
            when (name) {
                "getItem"       -> ItemDetailResponse(ItemDetailDto(id = "m1", type = "movie", title = "Dune"))
                "getStreamInfo" -> StreamInfoResponse(StreamInfoDto(method = method, profiles = listOf("1080p", "720p")))
                "stopStreamSession" -> Unit.also { stopped += "m1" }
                else            -> error("no esperado: $name")
            }
        }
        return player(api, PlayerRequest("m1", resumePosSec = 90))
    }

    private fun TestScope.player(api: HubplayApi, request: PlayerRequest, section: List<String>? = null): PlayerViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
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
        section?.let(deps.liveTvRepo.session::zapThrough)
        return PlayerViewModel(deps, request).also { store.put("player", it) }
    }

    private companion object {
        const val SERVER = "https://hub.example"
    }
}
