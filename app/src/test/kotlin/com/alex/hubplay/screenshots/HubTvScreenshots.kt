package com.alex.hubplay.screenshots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.alex.hubplay.BuildConfig
import com.alex.hubplay.R
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.EpgProgram
import com.alex.hubplay.data.HubTvPremiere
import com.alex.hubplay.data.HubTvSlot
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.ui.livetv.EpgRow
import com.alex.hubplay.ui.livetv.LiveHero
import com.alex.hubplay.ui.player.HubTvGap
import com.alex.hubplay.ui.player.HubTvGraphics
import com.alex.hubplay.ui.player.HubTvScreen
import com.alex.hubplay.ui.player.Ident
import com.alex.hubplay.ui.player.LivePlayerChrome
import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** HubPlay TV: el canal en la lista de TV en directo, la cortinilla, los huecos y el grafismo. */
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

    private val prime = next.copy(session = "prime")
    private val tonight = slot("Mareas del Norte", 215, 330)
    private val green = cine.copy(logoBg = "#22c55e")

    private fun ident(channel: LiveChannel, session: String?, name: String) {
        setTvContent { Ident(channel, if (session != null) prime else film, session, quick = false) }
        settle(2600)
        snap(name)
    }

    @Test
    fun ident() = ident(cine, null, "hubtv_02_ident")

    @Test
    fun identSession() = ident(green, "prime", "hubtv_03_ident_session")

    private fun gap(turnMs: Long, name: String) {
        val screen = HubTvScreen(
            program = film.copy(kind = "filler"), next = prime, isGap = true, promos = listOf(prime, tonight, film),
            gapEndNanos = System.nanoTime() + 12 * 60_000_000_000L,
        )
        setTvContent { HubTvGap(screen, cine.name, chrome = false) }
        settle(turnMs)
        snap(name)
    }

    @Test
    fun gapNext() = gap(2_000, "hubtv_04_gap_next")

    @Test
    fun gapBoard() = gap(27_500, "hubtv_05_gap_board")

    /** Un estreno: título en negro, tráiler en marcha y, al acabar, a lo siguiente. */
    @Test
    fun gapPremiere() {
        val film = HubTvPremiere("Mareas del Norte", LocalDate.of(2026, 12, 25), inTheaters = false, trailerKey = "k1")
        val screen = HubTvScreen(
            program = this.film.copy(kind = "filler"), next = prime, isGap = true, promos = listOf(prime),
            premieres = listOf(film), gapEndNanos = System.nanoTime() + 12 * 60_000_000_000L,
        )
        setTvContent {
            // Donde la app pinta el tráiler: debajo de la pantalla.
            AsyncImage(tonight.backdropUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            HubTvGap(screen, cine.name, chrome = false)
        }
        settle(13_500)
        assertThat(trailerHost.current.value?.videoKey).isEqualTo("k1")
        snap("hubtv_08_premiere_loading")
        compose.runOnUiThread { trailerHost.reportPlaying() }
        settle(2_000)
        snap("hubtv_09_premiere_playing")
        compose.runOnUiThread { trailerHost.reportEnded(graceful = true) }
        settle(2_000)
        assertThat(trailerHost.current.value).isNull()
    }

    @Test
    fun onAir() {
        setTvContent {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(film.backdropUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                HubTvGraphics(HubTvScreen(program = film, next = prime), chrome = false, remainingMs = { 90_000 })
            }
        }
        settle(12_500)
        snap("hubtv_06_on_air")
    }

    @Test
    fun onAirWithChrome() {
        setTvContent {
            Box(Modifier.fillMaxSize()) {
                HubTvGraphics(HubTvScreen(program = film, next = prime), chrome = true, remainingMs = { 90_000 })
                LivePlayerChrome(
                    visible = true, channel = cine, title = cine.name, nowProgram = film.program(),
                    nextProgram = next.program(), nowInstant = now, channelPosition = 1, totalChannels = 40,
                    isFavorite = false,
                )
            }
        }
        settle(12_500)
        snap("hubtv_07_on_air_chrome")
    }
}
