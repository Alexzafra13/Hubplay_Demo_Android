package com.alex.hubplay.ui.metadata

import com.alex.hubplay.data.Artwork
import com.alex.hubplay.data.ArtworkKind
import com.alex.hubplay.data.ArtworkSource
import com.alex.hubplay.data.tmdbPreview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkControllerTest {

    private val used = Artwork("a", ArtworkKind.Poster, "a", savedId = "a", inUse = true)
    private val old = Artwork("b", ArtworkKind.Poster, "b", savedId = "b")
    private val new = Artwork("c", ArtworkKind.Poster, "c", url = "c")
    private val logo = Artwork("d", ArtworkKind.Logo, "d", url = "d")
    private val calls = mutableListOf<String>()
    private var failing = false
    private var reloads = 0
    private val state = MutableStateFlow(MetadataToolsState(menuOpen = true))

    private val source = object : ArtworkSource {
        override suspend fun saved(itemId: String) = listOf(used, old)
        override suspend fun available(itemId: String) = listOf(new, logo)
        override suspend fun select(itemId: String, artwork: Artwork) = call("select ${artwork.url}")
        override suspend fun use(itemId: String, savedId: String) = call("use $savedId")
        override suspend fun delete(itemId: String, savedId: String) = call("delete $savedId")
        private fun call(what: String) {
            check(!failing)
            calls += what
        }
    }
    private val controller = ArtworkController(
        scope         = CoroutineScope(UnconfinedTestDispatcher()),
        source        = source,
        itemId        = "m1",
        state         = state,
        onItemChanged = { reloads++ },
    )

    @Test
    fun `abre con las de cada tipo y cierra el menu`() {
        controller.open()
        assertFalse(state.value.menuOpen)
        assertEquals(listOf(used, old, new), state.value.artwork?.shown)
        controller.show(ArtworkKind.Logo)
        assertEquals(listOf(logo), state.value.artwork?.shown)
        controller.close()
        assertNull(state.value.artwork)
    }

    @Test
    fun `una nueva se descarga y una guardada solo se pone`() {
        controller.open()
        controller.use(new)
        controller.use(old)
        assertEquals(listOf("select c", "use b"), calls)
        assertEquals(2, reloads)
    }

    @Test
    fun `solo borra guardadas que no se usan`() {
        controller.open()
        controller.delete(used)
        controller.delete(new)
        assertTrue(calls.isEmpty())
        controller.delete(old)
        assertEquals(listOf("delete b"), calls)
    }

    @Test
    fun `si falla avisa y deja seguir`() {
        controller.open()
        failing = true
        controller.use(new)
        assertEquals(false, state.value.artwork?.busy)
        assertTrue(state.value.notice != null)
        assertEquals(0, reloads)
    }

    @Test
    fun `las de TMDb se piden reducidas y las demas tal cual`() {
        assertEquals("https://image.tmdb.org/t/p/w342/x.jpg", tmdbPreview("https://image.tmdb.org/t/p/original/x.jpg", 342))
        assertEquals("https://assets.fanart.tv/x.png", tmdbPreview("https://assets.fanart.tv/x.png", 342))
    }
}
