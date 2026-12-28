package com.alex.hubplay.screenshots

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import com.alex.hubplay.ui.catalog.CatalogScreen
import com.alex.hubplay.ui.catalog.CatalogViewModel
import com.alex.hubplay.ui.catalog.PortraitCatalogCard
import com.alex.hubplay.ui.collections.CollectionDetailScreen
import com.alex.hubplay.ui.collections.CollectionDetailViewModel
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.detail.DetailScreen
import com.alex.hubplay.ui.detail.DetailViewModel
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.person.PersonDetailScreen
import com.alex.hubplay.ui.person.PersonDetailViewModel
import com.alex.hubplay.ui.series.SeriesScreen
import com.alex.hubplay.ui.series.SeriesViewModel
import com.alex.hubplay.ui.studio.StudioDetailScreen
import com.alex.hubplay.ui.studio.StudioDetailViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ficha, serie, catálogo y buscar con la biblioteca de [SampleCatalog]. */
class ScreensScreenshots : ScreenshotTest() {

    private val repo = SampleHomeRepository()

    /** Como en HubplayNavGraph: las fichas van dentro de TvShell sin padding. */
    @Composable
    private fun inShell(tab: Tab, content: @Composable () -> Unit) {
        TvShell(selectedTab = tab, onNavigateToTab = {}, onOpenSettings = {}, padContent = false) { content() }
    }

    @Test
    fun detail() {
        val vm = DetailViewModel(repo, "m2")
        setTvContent { inShell(Tab.Movies) { DetailScreen(viewModel = vm, onPlay = { _, _ -> }, onBack = {}) } }
        settle(2500)
        snap("detail_01")
        // En la TV el foco nace en Reproducir (el foco inicial no se simula).
        focusText("Reproducir")
        snap("detail_02_play")
        press(KEYCODE_DPAD_DOWN, settleMs = 1500)
        snap("detail_03_down2")
        press(KEYCODE_DPAD_DOWN, settleMs = 1500)
        snap("detail_04_down3")
        press(KEYCODE_DPAD_DOWN, settleMs = 1500)
        snap("detail_05_down4")
    }

    /** Película a medias: Reanudar con barra, "Desde el principio" y el nombre de cada acción redonda. */
    @Test
    fun detailResume() {
        val vm = DetailViewModel(repo, "m8")
        setTvContent { inShell(Tab.Movies) { DetailScreen(viewModel = vm, onPlay = { _, _ -> }, onBack = {}) } }
        settle(2500)
        focusText("Reanudar 1:05:06")
        snap("detail_08_resume")
        press(KEYCODE_DPAD_RIGHT, settleMs = 600)
        snap("detail_09_from_start")
        press(KEYCODE_DPAD_RIGHT, settleMs = 600)
        snap("detail_10_favorite")
        press(KEYCODE_DPAD_RIGHT, settleMs = 600)
        snap("detail_11_watched")
        // "Ver más": panel lateral con sinopsis, créditos y ficha técnica.
        focusText("Ver más")
        snap("detail_12_more_focus")
        press(KEYCODE_DPAD_CENTER, settleMs = 800)
        snap("detail_13_expanded")
        press(KEYCODE_BACK, settleMs = 800)
        snap("detail_14_collapsed_back")
    }

    /** Vista previa: tráiler sonando y 5 s sin tocar → solo carátula, sin menú. */
    @Test
    fun detailPreview() {
        val vm = DetailViewModel(repo, "m2")
        setTvContent { inShell(Tab.Movies) { DetailScreen(viewModel = vm, onPlay = { _, _ -> }, onBack = {}) } }
        settle(2000)
        focusText("Reproducir")
        val home = logoBounds()
        compose.runOnUiThread {
            trailerHost.activate(itemId = "m2", videoKey = "fake", site = "YouTube")
            trailerHost.reportPlaying()
        }
        settle(6500)
        snap("detail_06_preview")
        // El logo, en la esquina de abajo a la izquierda y no donde estaba.
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val corner = logoBounds()
        assertTrue("logo en $corner", corner.bottom > screen.height * 0.9f && corner.left < home.left)
        press(KEYCODE_DPAD_DOWN, settleMs = 1200)
        assertEquals(home, logoBounds())
        snap("detail_07_preview_woken")
    }

    /** Al volver de otra película, el foco sigue en la tarjeta que se abrió. */
    @Test
    fun detailReturnsToOpenedCard() {
        val vm = DetailViewModel(repo, "m2")
        var away by mutableStateOf(false)
        setTvContent {
            val states = rememberSaveableStateHolder()
            if (!away) {
                states.SaveableStateProvider("ficha") {
                    inShell(Tab.Movies) {
                        DetailScreen(viewModel = vm, onPlay = { _, _ -> }, onBack = {}, onOpenPerson = { away = true })
                    }
                }
            }
        }
        settle(2000)
        focusText("Reproducir")
        press(KEYCODE_DPAD_DOWN, settleMs = 1500)
        press(KEYCODE_DPAD_RIGHT, settleMs = 800)
        press(KEYCODE_DPAD_RIGHT, settleMs = 800)
        val before = focusedBounds()
        press(KEYCODE_DPAD_CENTER, settleMs = 800)
        assertTrue(away)
        compose.runOnUiThread { away = false }
        settle(1500)
        snap("detail_15_back_to_card")
        assertEquals(before, focusedBounds())
    }

    private fun focusedBounds() = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot

    /** Mismo nombre que el fondo, que va antes, y que carteles sin asomar. */
    private fun logoBounds() = compose.onAllNodesWithContentDescription("Arena roja", ignoreCase = true)
        .fetchSemanticsNodes().map { it.boundsInRoot }.last { !it.isEmpty }

    @Test
    fun series() {
        val vm = SeriesViewModel(repo, "s1")
        setTvContent { inShell(Tab.Series) { SeriesScreen(viewModel = vm, onPlayEpisode = { _, _ -> }, onBack = {}) } }
        settle(2500)
        snap("series_01")
        focusText("Seguir T2·E4")
        snap("series_02_play")
        press(KEYCODE_DPAD_DOWN, settleMs = 1500)
        snap("series_03_down2")
        press(KEYCODE_DPAD_DOWN, settleMs = 1500)
        snap("series_04_down3")
        press(KEYCODE_DPAD_DOWN, settleMs = 1500)
        snap("series_05_down4")
    }

    /** El panel se abre en el episodio que toca; arriba, las temporadas cambian la fila al pasar. */
    @Test
    fun seriesEpisodes() {
        val vm = SeriesViewModel(repo, "s1")
        setTvContent { inShell(Tab.Series) { SeriesScreen(viewModel = vm, onPlayEpisode = { _, _ -> }, onBack = {}) } }
        settle(2500)
        focusText("Episodios")
        press(KEYCODE_DPAD_RIGHT)
        press(KEYCODE_DPAD_CENTER, settleMs = 1500)
        snap("series_06_episodes")
        assertFocusedCard("4. ")
        press(KEYCODE_DPAD_UP, settleMs = 1200)
        assertFocusedCard("Temporada 2")
        press(KEYCODE_DPAD_LEFT, settleMs = 1200)
        assertFocusedCard("Temporada 1")
        snap("series_07_season")
        press(KEYCODE_DPAD_DOWN, settleMs = 1200)
        assertFocusedCard("1. ")
        snap("series_08_other_season")
    }

    /** Una saga: al cambiar de película cambia la pantalla; al volver, en la que se abrió. */
    @Test
    fun saga() {
        val vm = CollectionDetailViewModel(repo, "c1")
        var away by mutableStateOf(false)
        setTvContent {
            val screens = rememberSaveableStateHolder()
            if (!away) {
                screens.SaveableStateProvider("saga") {
                    inShell(Tab.Collections) { CollectionDetailScreen(viewModel = vm, onOpenItem = { _, _ -> }, onBack = {}) }
                }
            }
        }
        settle(2500)
        press(KEYCODE_DPAD_RIGHT, times = 2, settleMs = 1200)
        val opened = SampleCatalog.movies[2].title
        assertFocusedCard(opened)
        snap("saga_01")
        away = true
        settle(300)
        away = false
        settle(1500)
        assertFocusedCard(opened)
    }

    /** Un estudio: la fila con el foco sube a su sitio y, al volver de una ficha, en la que se abrió. */
    @Test
    fun studio() {
        val vm = StudioDetailViewModel(repo, "estudios-brisa")
        var away by mutableStateOf(false)
        setTvContent {
            val screens = rememberSaveableStateHolder()
            if (!away) {
                screens.SaveableStateProvider("studio") {
                    inShell(Tab.Movies) { StudioDetailScreen(viewModel = vm, onOpenItem = { _, _ -> }) }
                }
            }
        }
        settle(2500)
        assertFocusedCard(SampleCatalog.movies[0].title)
        snap("studio_01")
        press(KEYCODE_DPAD_DOWN, settleMs = 1200)
        press(KEYCODE_DPAD_RIGHT, settleMs = 1200)
        val opened = (SampleCatalog.movies + SampleCatalog.shows)[9].title
        assertFocusedCard(opened)
        snap("studio_02_second_row")
        away = true
        settle(300)
        away = false
        settle(1500)
        assertFocusedCard(opened)
    }

    @Test
    fun person() {
        val vm = PersonDetailViewModel(repo, "p1")
        setTvContent { inShell(Tab.Movies) { PersonDetailScreen(viewModel = vm, onOpenItem = { _, _ -> }) } }
        settle(2500)
        assertFocusedCard(SampleCatalog.movies[0].title)
        snap("person_01")
    }

    @Test
    fun catalog() {
        val vm = CatalogViewModel(repo, CatalogViewModel.Source.Movies)
        setTvContent {
            val ui by vm.ui.collectAsState()
            CatalogScreen(
                selectedTab = Tab.Movies,
                title = "Películas",
                items = ui.items,
                isLoading = ui.isLoading,
                isLoadingMore = ui.isLoadingMore,
                canLoadMore = ui.canLoadMore,
                error = ui.error,
                onRetry = {},
                onTabSelected = {},
                cardContent = { item -> PortraitCatalogCard(item) { _, _ -> } },
            )
        }
        settle(2000)
        snap("catalog_01")
        press(KEYCODE_DPAD_DOWN)
        press(KEYCODE_DPAD_RIGHT)
        snap("catalog_02_focus")
    }
}
