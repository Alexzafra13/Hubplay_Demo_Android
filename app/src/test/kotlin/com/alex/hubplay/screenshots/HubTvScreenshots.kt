package com.alex.hubplay.screenshots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.alex.hubplay.BuildConfig
import com.alex.hubplay.R
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.EpgProgram
import com.alex.hubplay.data.HubTvSlot
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.ui.livetv.EpgRow
import com.alex.hubplay.ui.livetv.LiveHero
import com.alex.hubplay.ui.player.HubTvCover
import com.alex.hubplay.ui.player.HubTvScreen
import com.alex.hubplay.ui.player.LivePlayerChrome
import okhttp3.OkHttpClient
import org.junit.Test
import java.time.Instant

/** HubPlay TV: el canal en la lista de TV en directo, sintonizando y en un hueco. */
class HubTvScreenshots : ScreenshotTest() {

    private val now = Instant.parse("2026-12-22T21:10:00Z")

    private fun channel(id: String, name: String, number: Int, label: String, logo: String?) = LiveChannel(
        id = id, name = name, number = number, numberLabel = label, groupName = "HubPlay TV", category = "",
        logoUrl = logo, logoInitials = "TV", logoBg = null, logoFg = null, libraryId = "", isActive = true,
        healthStatus = "ok",
    )

    private val mark = "android.resource://${BuildConfig.APPLICATION_ID}/${R.drawable.brand_mark}"
    private val cine = channel("hubtv:a", "HubPlay Cine", 1, "0-1", mark)
    private val la1 = channel("c1", "La 1", 1, "01", FakeArtwork.channel("la1", "La 1"))

    private fun slot(title: String, start: Long, end: Long) = HubTvSlot(
        start = now.plusSeconds(start * 60), end = now.plusSeconds(end * 60), kind = "movie", itemId = title,
        title = title, subtitle = "", posterUrl = FakeArtwork.poster(title, title),
        backdropUrl = FakeArtwork.backdrop(title), logoUrl = FakeArtwork.logo(title),
    )

    private val film = slot("Arena Roja", -25, 95)
    private val next = slot("Código Ámbar", 95, 210)

    private fun HubTvSlot.program() = EpgProgram(
        id = title, title = title, description = "", category = "Película", startTime = start, endTime = end,
        iconUrl = posterUrl, backdropUrl = backdropUrl,
    )

    @Composable
    private fun player(screen: HubTvScreen, chrome: Boolean) {
        Box(Modifier.fillMaxSize()) {
            HubTvCover(screen = screen, isPlaying = false)
            LivePlayerChrome(
                visible = chrome, channel = cine, title = cine.name, nowProgram = film.program(),
                nextProgram = next.program(), nowInstant = now, channelPosition = 1, totalChannels = 40,
                isFavorite = false,
            )
        }
    }

    @Test
    fun list() {
        setTvContent {
            Column {
                LiveHero(
                    channel = cine, nowProgram = film.program(), nextProgram = next.program(), nowInstant = now,
                    authState = AuthState(false, null, null, null), okHttpClient = OkHttpClient(),
                )
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(cine, la1).forEach { ch ->
                        EpgRow(
                            channel = ch, programs = listOf(film.program(), next.program()), now = now,
                            isFavorite = false, onFocused = {}, onPlay = {}, onToggleFavorite = {},
                        )
                    }
                }
            }
        }
        settle(2000)
        snap("hubtv_01_list")
    }

    @Test
    fun tuning() {
        setTvContent { player(HubTvScreen(program = film, next = next), chrome = true) }
        settle(1500)
        snap("hubtv_02_tuning")
    }

    @Test
    fun gap() {
        setTvContent { player(HubTvScreen(program = film, next = next, isGap = true), chrome = false) }
        settle(1500)
        snap("hubtv_03_gap")
    }
}
