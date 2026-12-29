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
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import com.alex.hubplay.data.Artwork
import com.alex.hubplay.data.ArtworkKind
import com.alex.hubplay.data.ArtworkSource
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.IdentifyCandidate
import com.alex.hubplay.data.TrashSource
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
import kotlinx.coroutines.flow.MutableSharedFlow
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

    /** Identificar: el foco va al primer resultado, y OK aplica el que se ve. */
    @Test
    fun identify() {
        var applied: String? = null
        val editor = object : SampleHomeRepository() {
            override suspend fun fetchCanEditMetadata() = true
            override suspend fun fetchIdentifyCandidates(itemId: String, query: String?, year: Int?) =
                if (year == null) emptyList() else identifyCandidates
            override suspend fun identifyItem(itemId: String, externalId: String) { applied = externalId }
        }
        val vm = DetailViewModel(editor, "m2")
        setTvContent { inShell(Tab.Movies) { DetailScreen(viewModel = vm, onPlay = { _, _ -> }, onBack = {}) } }
        settle(2000)
        focusText("Reproducir")
        vm.tools.openIdentify("La casa del faro", 2019)
        settle(2000)
        assertFocusedCard(identifyCandidates[0].title)
        snap("identify_01")
        press(KEYCODE_DPAD_RIGHT, settleMs = 1200)
        assertFocusedCard(identifyCandidates[1].title)
        snap("identify_02_second")
        // → en la última no se sale de la fila.
        press(KEYCODE_DPAD_RIGHT, times = identifyCandidates.size, settleMs = 400)
        assertFocusedCard(identifyCandidates.last().title)
        press(KEYCODE_DPAD_LEFT, times = identifyCandidates.size - 2, settleMs = 400)
        press(KEYCODE_DPAD_UP, settleMs = 800)
        snap("identify_03_search")
        press(KEYCODE_DPAD_DOWN, settleMs = 800)
        assertFocusedCard(identifyCandidates[1].title)
        press(KEYCODE_DPAD_CENTER, settleMs = 1500)
        assertEquals(identifyCandidates[1].externalId, applied)
        assertEquals(null, vm.tools.state.value.identify)
        vm.tools.openIdentify("Nada", null)
        settle(1500)
        snap("identify_04_empty")
        press(KEYCODE_BACK, settleMs = 800)
        assertEquals(null, vm.tools.state.value.identify)
        snap("identify_05_closed")
        // El foco vuelve a ⋮, no a Reproducir.
        compose.onNode(isFocused()).assert(hasContentDescription("Más opciones"))
    }

    /** ⋮ → Cambiar imágenes: poner una nueva y borrar una guardada, que pregunta antes. */
    @Test
    fun artwork() {
        val source = FakeArtworkSource()
        val editor = object : SampleHomeRepository() {
            override suspend fun fetchCanEditMetadata() = true
            override suspend fun fetchCanChangeArtwork() = true
            override val artwork = source
        }
        val vm = DetailViewModel(editor, "m2")
        setTvContent { inShell(Tab.Movies) { DetailScreen(viewModel = vm, onPlay = { _, _ -> }, onBack = {}) } }
        settle(2000)
        focusText("Reproducir")
        press(KEYCODE_DPAD_RIGHT, times = 6, settleMs = 300)
        compose.onNode(isFocused()).assert(hasContentDescription("Más opciones"))
        snap("tools_01_more")
        press(KEYCODE_DPAD_CENTER, settleMs = 1000)
        snap("tools_02_menu")
        assertFocusedCard("Cambiar imágenes")
        press(KEYCODE_DPAD_CENTER, settleMs = 1500)
        snap("artwork_01_posters")
        press(KEYCODE_DPAD_RIGHT, settleMs = 600)
        press(KEYCODE_DPAD_CENTER, settleMs = 1000)
        snap("artwork_02_saved")
        press(KEYCODE_DPAD_DOWN, settleMs = 400)
        press(KEYCODE_DPAD_CENTER, settleMs = 800)
        snap("artwork_03_delete")
        assertFocusedCard("Cancelar")
        assertEquals(emptyList<String>(), source.calls)
        press(KEYCODE_DPAD_DOWN, settleMs = 400)
        press(KEYCODE_DPAD_CENTER, settleMs = 1000)
        assertEquals(listOf("delete p2"), source.calls)
        press(KEYCODE_DPAD_RIGHT, settleMs = 600)
        press(KEYCODE_DPAD_CENTER, settleMs = 1000)
        assertTrue(source.calls.last().startsWith("select"))
        press(KEYCODE_DPAD_UP, settleMs = 600)
        press(KEYCODE_DPAD_RIGHT, settleMs = 800)
        press(KEYCODE_DPAD_DOWN, settleMs = 800)
        snap("artwork_04_backdrops")
        press(KEYCODE_DPAD_DOWN, settleMs = 800)
        snap("artwork_04b_second_row")
        press(KEYCODE_DPAD_UP, settleMs = 600)
        press(KEYCODE_DPAD_UP, settleMs = 600)
        press(KEYCODE_DPAD_RIGHT, settleMs = 800)
        snap("artwork_05_logos")
        press(KEYCODE_BACK, settleMs = 1000)
        compose.onNode(isFocused()).assert(hasContentDescription("Más opciones"))
    }

    /** Borrar pregunta dos veces, con el foco en Cancelar, y al terminar cierra la ficha. */
    @Test
    fun deleteMovie() {
        val bin = FakeTrash()
        val admin = object : SampleHomeRepository() {
            override suspend fun fetchCanEditMetadata() = true
            override val trash = bin
            override suspend fun fetchItemDetail(itemId: String) =
                (super.fetchItemDetail(itemId) as Content.Movie).copy(sizeBytes = 18_400_000_000)
        }
        var closed = false
        val vm = DetailViewModel(admin, "m2")
        setTvContent { inShell(Tab.Movies) { DetailScreen(viewModel = vm, onPlay = { _, _ -> }, onBack = { closed = true }) } }
        settle(2000)
        focusText("Reproducir")
        press(KEYCODE_DPAD_RIGHT, times = 6, settleMs = 300)
        press(KEYCODE_DPAD_CENTER, settleMs = 800)
        press(KEYCODE_DPAD_DOWN, times = 2, settleMs = 300)
        assertFocusedCard("Borrar película")
        snap("delete_01_menu")
        press(KEYCODE_DPAD_CENTER, settleMs = 800)
        assertFocusedCard("Cancelar")
        snap("delete_02_ask")
        // OK repetido sin mirar: cancela, no borra.
        press(KEYCODE_DPAD_CENTER, settleMs = 800)
        assertFocusedCard("Identificar")
        press(KEYCODE_DPAD_DOWN, times = 2, settleMs = 300)
        press(KEYCODE_DPAD_CENTER, settleMs = 800)
        press(KEYCODE_DPAD_DOWN, settleMs = 300)
        press(KEYCODE_DPAD_CENTER, settleMs = 800)
        assertFocusedCard("Cancelar")
        snap("delete_03_really")
        assertEquals(emptyList<String>(), bin.calls)
        press(KEYCODE_DPAD_DOWN, settleMs = 300)
        press(KEYCODE_DPAD_CENTER, settleMs = 800)
        assertEquals(listOf("m2"), bin.calls)
        assertTrue(closed)
    }

    private class FakeTrash : TrashSource {
        val calls = mutableListOf<String>()
        override val deleted = MutableSharedFlow<String>()
        override suspend fun available() = true
        override suspend fun delete(itemId: String) { calls += itemId }
    }

    private class FakeArtworkSource : ArtworkSource {
        val calls = mutableListOf<String>()
        private var saved = listOf("p1", "p2").map { id ->
            Artwork(id, ArtworkKind.Poster, FakeArtwork.poster(id, "La casa"), savedId = id, inUse = id == "p1")
        }

        override suspend fun saved(itemId: String) = saved
        override suspend fun available(itemId: String) = (1..8).flatMap { i ->
            listOf(
                Artwork("n$i", ArtworkKind.Poster, FakeArtwork.poster("n$i", "La casa"), language = "es", width = 2000, height = 3000),
                Artwork("b$i", ArtworkKind.Backdrop, FakeArtwork.backdrop("b$i"), width = 3840, height = 2160),
                Artwork("l$i", ArtworkKind.Logo, FakeArtwork.logo("La casa"), language = "en", width = 800, height = 310),
            )
        }
        override suspend fun select(itemId: String, artwork: Artwork) { calls += "select ${artwork.id}" }
        override suspend fun use(itemId: String, savedId: String) { calls += "use $savedId" }
        override suspend fun delete(itemId: String, savedId: String) {
            calls += "delete $savedId"
            saved = saved.filter { it.id != savedId }
        }
    }

    private val identifyCandidates = SampleCatalog.movies.take(9).mapIndexed { i, movie ->
        IdentifyCandidate(
            externalId = "tmdb-$i",
            title      = movie.title,
            year       = 1984 + i * 5,
            overview   = "Una farera vuelve a la isla donde creció y encuentra la luz encendida, aunque nadie vive allí. ".repeat(4),
            posterUrl  = movie.posterUrl,
            score      = 1.0,
        )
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
