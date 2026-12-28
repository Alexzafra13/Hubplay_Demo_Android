package com.alex.hubplay.screenshots

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isFocused
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.FakeOnlineApi
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.api.dto.OnlineEpisodeDto
import com.alex.hubplay.data.api.dto.OnlineHomeDto
import com.alex.hubplay.data.api.dto.OnlineListDto
import com.alex.hubplay.data.api.dto.OnlineMetaDto
import com.alex.hubplay.data.api.dto.OnlinePersonDto
import com.alex.hubplay.data.api.dto.OnlineProgressDto
import com.alex.hubplay.data.api.dto.OnlineRailDto
import com.alex.hubplay.data.api.dto.OnlineTitleDto
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.explore.ExploreActions
import com.alex.hubplay.ui.explore.ExploreScreen
import com.alex.hubplay.ui.explore.ExploreViewModel
import com.alex.hubplay.ui.explore.OnlineDetailScreen
import com.alex.hubplay.ui.explore.OnlineDetailViewModel
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.search.SearchHit
import com.alex.hubplay.ui.search.SearchScreen
import com.alex.hubplay.ui.search.SearchSources
import com.alex.hubplay.ui.search.SearchViewModel
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Explorar (lo online de los add-ons) y su ficha. */
class OnlineScreenshots : ScreenshotTest() {

    private fun title(id: String, name: String, year: Int, type: String = "movie", local: Boolean = false, other: Boolean = false) =
        OnlineTitleDto(
            id = id, type = type, title = name, year = year,
            overview = "Un título de los catálogos online del servidor. La sinopsis llega traducida por TMDb.",
            posterUrl = FakeArtwork.poster(id, name), backdropUrl = FakeArtwork.backdrop(id),
            source = if (local) "local" else "online", localId = if (local) "item-$id" else null, otherLang = other,
        )

    private val trending = listOf(
        title("tt1", "Horizonte", 2024), title("tt2", "La isla", 2023, local = true), title("tt3", "Ecos", 2022, other = true),
        title("tt4", "Tormenta", 2024), title("tt5", "Noche cerrada", 2021), title("tt6", "Raíces", 2020),
        title("tt7", "Vértigo azul", 2024),
    )
    private val netflix = listOf(
        title("tt20", "Oscuro", 2017, "series"), title("tt21", "Frontera", 2022, "series"), title("tt22", "Marea", 2020),
        title("tt23", "Cumbres", 2023), title("tt24", "Plata", 2019, "series"),
    )

    private val api = FakeOnlineApi(
        home = OnlineHomeDto(
            rails = listOf(OnlineRailDto("trending", trending)),
            lists = listOf(
                OnlineListDto(addon = "tmdb", addonName = "TMDb", type = "all", id = "netflix", name = "Popular en Netflix"),
                OnlineListDto(addon = "c1", addonName = "Cinemeta", type = "movie", id = "top", name = "Populares", paged = true),
            ),
        ),
        lists = mapOf("netflix" to netflix, "top" to trending.reversed()),
        continueWatching = listOf(
            OnlineProgressDto(
                type = "series", titleId = "tt20", episodeId = "tt20:1:2", episodeLabel = "T1 · E2", title = "Oscuro",
                posterUrl = FakeArtwork.poster("tt20", "Oscuro"), position = 1200.0, duration = 3000.0,
            ),
        ),
        meta = OnlineMetaDto(
            title = title("tt20", "Oscuro", 2017, "series"),
            genres = listOf("Drama", "Misterio", "Ciencia ficción"),
            runtime = "60 min",
            director = listOf("Baran bo Odar"),
            people = listOf(
                OnlinePersonDto("Louis Hofmann", "Jonas", FakeArtwork.avatar("p1")),
                OnlinePersonDto("Lisa Vicari", "Martha", FakeArtwork.avatar("p2")),
            ),
            related = netflix.drop(1),
            logoUrl = FakeArtwork.logo("Oscuro"),
            episodes = (1..2).flatMap { s ->
                (1..6).map { e ->
                    OnlineEpisodeDto(
                        id = "tt20:$s:$e", season = s, episode = e, title = "Episodio $e",
                        thumbUrl = FakeArtwork.still("e$s$e"),
                    )
                }
            },
        ),
    )

    private val repo = OnlineRepository(api, api, Moshi.Builder().build(), { "https://hub.example" }, { "es" })

    @Test
    fun explore() {
        val vm = ExploreViewModel(repo)
        setTvContent {
            ExploreScreen(
                viewModel = vm,
                actions   = ExploreActions(
                    onOpenTitle   = {},
                    onResume      = {},
                    onOpenList    = {},
                    onSearch      = {},
                    onTabSelected = {},
                    onSettings    = {},
                ),
            )
        }
        settle(2500)
        press(KEYCODE_DPAD_DOWN) // menú lateral
        press(KEYCODE_DPAD_RIGHT, settleMs = 1200)
        snap("online_01_explore")
        press(KEYCODE_DPAD_DOWN, times = 2, settleMs = 1200)
        snap("online_02_sources")
        press(KEYCODE_DPAD_UP, times = 5, settleMs = 800)
        snap("online_05_search_button")
        assertFocusedCard("Buscar")
    }

    /** Todo a la vez, con el mando: teclado, resultados y vuelta al teclado con Atrás. */
    @Test
    fun search() {
        val vm = SearchViewModel(
            SearchSources(
                library  = { SampleCatalog.movies.drop(1).take(3) },
                online   = repo::search,
                friends  = { listOf(mareas) },
                channels = { listOf(channel("c1", "La 1"), channel("c2", "La 2"), channel("c3", "Antena 3")) },
                popular  = { repo.home().rails },
            ),
        )
        var opened: SearchHit? = null
        setTvContent { SearchScreen(viewModel = vm, onTabSelected = {}, onOpen = { opened = it }) }
        settle(2500)
        press(KEYCODE_DPAD_RIGHT) // salir del modo táctil
        focusText("g")
        snap("search_01_popular")
        press(KEYCODE_DPAD_CENTER, times = 2, settleMs = 100)
        assertEquals("gg", vm.ui.value.query)
        compose.runOnUiThread { vm.onQueryChange("la") }
        settle(3000)
        snap("search_02_results")
        press(KEYCODE_DPAD_UP, times = 3, settleMs = 500)
        assertFocusedCard("Arena Roja")
        snap("search_04_first_row")
        press(KEYCODE_DPAD_DOWN, settleMs = 1200)
        compose.onNode(isFocused()).assertTextContains("La 1")
        snap("search_03_second_row")
        press(KEYCODE_DPAD_CENTER, settleMs = 300)
        assertNotNull(opened)
        press(KEYCODE_BACK, settleMs = 600)
        press(KEYCODE_DPAD_CENTER, settleMs = 100)
        assertEquals(3, vm.ui.value.query.length)
    }

    private val mareas =
        Content.Shared("f1", "Mareas", posterUrl = FakeArtwork.poster("f1", "Mareas"), peerId = "p", peerName = "Ana")

    private fun channel(id: String, name: String) = LiveChannel(
        id = id, name = name, number = 1, groupName = "Generalistas", category = "general", logoUrl = null,
        logoInitials = null, logoBg = "#22406B", logoFg = "#FFFFFF", libraryId = "l", isActive = true, healthStatus = "ok",
    )

    @Test
    fun seriesDetail() {
        val vm = OnlineDetailViewModel(repo, "series", "tt20")
        setTvContent {
            TvShell(selectedTab = Tab.Explore, onNavigateToTab = {}, onOpenSettings = {}, padContent = false) {
                OnlineDetailScreen(viewModel = vm, onPlay = {}, onOpenTitle = {}, onBack = {})
            }
        }
        settle(2500)
        focusText("Episodios")
        snap("online_03_detail")
        press(KEYCODE_DPAD_RIGHT)
        press(KEYCODE_DPAD_CENTER, settleMs = 1500)
        snap("online_04_episodes")
    }
}
