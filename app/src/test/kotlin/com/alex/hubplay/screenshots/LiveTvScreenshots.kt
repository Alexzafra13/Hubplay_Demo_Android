package com.alex.hubplay.screenshots

import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import com.alex.hubplay.BuildConfig
import com.alex.hubplay.R
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.EpgProgram
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.livetv.LiveTvActions
import com.alex.hubplay.ui.livetv.LiveTvContent
import com.alex.hubplay.ui.livetv.LiveTvShortcuts
import com.alex.hubplay.ui.livetv.LiveTvUiState
import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import org.junit.Test
import java.time.Instant

/** TV en directo: aspecto y recorrido del mando (dónde está el foco tras cada tecla). */
class LiveTvScreenshots : ScreenshotTest() {

    private val now = Instant.parse("2026-12-22T21:10:00Z")
    private val mark = "android.resource://${BuildConfig.APPLICATION_ID}/${R.drawable.brand_mark}"

    private val names = listOf(
        "La 1", "La 2", "Antena 3", "Cuatro", "Telecinco", "laSexta", "Teledeporte", "Canal 24H", "Clan", "BOM Cine",
        "TRECE", "El Toro TV", "Canal Sur", "Navarra TV",
    )

    private fun channel(id: String, name: String, label: String, group: String, logo: String?) = LiveChannel(
        id = id, name = name, number = 1, numberLabel = label, groupName = group, category = "", logoUrl = logo,
        logoInitials = null, logoBg = null, logoFg = null, libraryId = "", isActive = true, healthStatus = "ok",
    )

    private val channels = listOf(channel("hubtv:a", "HubPlay Cine", "0-1", "HubPlay TV", mark)) +
        names.mapIndexed { i, name ->
            val group = if (i < 12) "Generalistas" else "Autonómicas"
            channel("c$i", name, "%02d".format(i + 1), group, if (i % 4 == 3) null else FakeArtwork.channel("c$i", name))
        }

    private fun program(title: String, from: Long, to: Long, description: String = "", art: Boolean = false) = EpgProgram(
        id = title, title = title, description = description, category = "Película",
        startTime = now.plusSeconds(from * 60), endTime = now.plusSeconds(to * 60),
        iconUrl = if (art) FakeArtwork.poster(title, title) else null,
        backdropUrl = if (art) FakeArtwork.backdrop(title) else null,
    )

    private var ui by mutableStateOf(
        LiveTvUiState(
            channels          = channels,
            groups            = listOf("HubPlay TV", "Generalistas", "Autonómicas", "Deportes", "Noticias", "Infantil", "Música"),
            favorites         = setOf("c2", "c4"),
            recentIds         = listOf("c1", "c5"),
            focusedChannelId  = "c1",
            tunedChannelId    = "c1",
            nowEpoch          = now.toEpochMilli(),
            scheduleByChannel = channels.associate { it.id to emptyList<EpgProgram>() } + mapOf(
                "hubtv:a" to listOf(
                    program("Arena Roja", -25, 95, "Un piloto retirado vuelve al desierto para una última carrera.", art = true),
                    program("Código Ámbar", 95, 210),
                ),
                "c0" to listOf(program("Telediario", -10, 35), program("El tiempo", 35, 45)),
                "c2" to listOf(program("El concurso de los viernes por la noche", -50, 20)),
            ),
        ),
    )
    private val played = mutableListOf<String>()
    private var zapList = emptyList<String>()
    private var guideOpened = false

    /** false = hay otra pantalla encima. */
    private var onScreen by mutableStateOf(true)

    private val actions = LiveTvActions(
        onFocusChannel   = { ui = ui.copy(focusedChannelId = it.id) },
        onPlay           = { channel, section ->
            played += channel.id
            zapList = section.map { it.id }
        },
        onToggleFavorite = {
            ui = ui.copy(favorites = if (it.id in ui.favorites) ui.favorites - it.id else ui.favorites + it.id)
        },
    )

    /**
     * Como en la app: primero cargando y luego los canales. (El foco pedido en
     * el primer frame no vale aquí: Robolectric aún está en modo táctil.)
     */
    private fun show(loadingShot: String? = null) {
        val loaded = ui
        ui = LiveTvUiState(isLoading = true)
        setTvContent {
            val saved = rememberSaveableStateHolder()
            if (onScreen) saved.SaveableStateProvider("tv") { Screen() }
        }
        settle(500)
        loadingShot?.let(::snap)
        ui = loaded
        settle(1500)
    }

    @Composable
    private fun Screen() {
        TvShell(selectedTab = Tab.LiveTv, onNavigateToTab = {}, onOpenSettings = {}, padContent = false) {
            LiveTvContent(
                ui, actions, LiveTvShortcuts(onOpenGuide = { guideOpened = true }),
                AuthState(false, null, null, null), OkHttpClient(),
            )
        }
    }

    /** Se va a otra pantalla, pasa [meanwhile] y se vuelve. */
    private fun leaveAndReturn(meanwhile: () -> Unit = {}) {
        onScreen = false
        settle(300)
        meanwhile()
        onScreen = true
        settle(1500)
    }

    private fun assertFocused(text: String) {
        compose.onNode(isFocused() and hasText(text)).assertExists("El foco no está en «$text»")
    }

    @Test
    fun withoutFavoritesEntersOnLastWatchedChannel() {
        ui = ui.copy(favorites = emptySet())
        show()
        assertFocused("La 2")
        snap("livetv_01_entry")
        press(KEYCODE_DPAD_DOWN, times = 2)
        assertFocused("Arena Roja")
        snap("livetv_02_program")
        press(KEYCODE_DPAD_RIGHT)
        snap("livetv_03_next")
        // Sin "a continuación" en los siguientes: → no hace nada y OK abre el canal.
        press(KEYCODE_DPAD_DOWN, times = 2)
        assertFocused("La 2")
        press(KEYCODE_DPAD_RIGHT)
        press(KEYCODE_DPAD_CENTER)
        assertThat(played).containsExactly("c1")
        press(KEYCODE_DPAD_DOWN, times = 14)
        assertFocused("Navarra TV")
        snap("livetv_04_end")
    }

    @Test
    fun loadingKeepsTheMenuClosed() {
        show(loadingShot = "livetv_05_loading")
        assertFocused("El concurso de los viernes por la noche")
    }

    @Test
    fun menuAndBack() {
        ui = ui.copy(favorites = emptySet())
        show()
        press(KEYCODE_DPAD_DOWN)
        assertFocused("laSexta")
        // Atrás abre el menú desde cualquier canal; → devuelve al mismo.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle(600)
        assertFocused("TV en vivo")
        snap("livetv_06_menu")
        press(KEYCODE_DPAD_RIGHT)
        assertFocused("laSexta")
        // Con las flechas, como en Plex: logo, categorías y menú.
        press(KEYCODE_DPAD_LEFT)
        assertFocused("laSexta")
        snap("livetv_07_logo")
        press(KEYCODE_DPAD_LEFT)
        assertFocused("Recientes")
        press(KEYCODE_DPAD_LEFT)
        assertFocused("TV en vivo")
        press(KEYCODE_DPAD_RIGHT)
        assertFocused("Recientes")
        press(KEYCODE_DPAD_RIGHT)
        assertFocused("laSexta")
    }

    @Test
    fun categories() {
        show()
        press(KEYCODE_DPAD_LEFT, times = 2)
        assertFocused("Favoritos")
        press(KEYCODE_DPAD_DOWN, times = 4)
        assertFocused("Autonómicas")
        snap("livetv_08_categories")
        press(KEYCODE_DPAD_RIGHT)
        assertFocused("Canal Sur")
        // Sin esperar a que la lista llegue: se entra igual en la enfocada.
        press(KEYCODE_DPAD_LEFT, times = 2)
        assertFocused("Autonómicas")
        press(KEYCODE_DPAD_UP, times = 4, settleMs = 50)
        assertFocused("Favoritos")
        press(KEYCODE_DPAD_RIGHT)
        assertFocused("El concurso de los viernes por la noche")
    }

    @Test
    fun leftInCategoriesGoesToFavoritesAndThenToTheMenu() {
        show()
        press(KEYCODE_DPAD_LEFT, times = 2)
        press(KEYCODE_DPAD_DOWN, times = 4)
        assertFocused("Autonómicas")
        press(KEYCODE_DPAD_LEFT)
        assertFocused("Favoritos")
        snap("livetv_12_to_favorites")
        press(KEYCODE_DPAD_RIGHT)
        assertFocused("El concurso de los viernes por la noche")
        press(KEYCODE_DPAD_LEFT, times = 3)
        assertFocused("TV en vivo")
    }

    @Test
    fun comesBackToTheChannelBeingWatchedInTheSameSection() {
        show()
        press(KEYCODE_DPAD_CENTER)
        assertThat(zapList).containsExactly("c2", "c4").inOrder()
        // Se zapea al otro favorito, que también está en su grupo.
        leaveAndReturn { ui = ui.copy(tunedChannelId = "c4", focusedChannelId = "c4") }
        assertFocused("Telecinco")
        press(KEYCODE_DPAD_UP)
        assertFocused("El concurso de los viernes por la noche")
        // Quitado de favoritos en el reproductor: se vuelve a él en su grupo.
        press(KEYCODE_DPAD_CENTER)
        leaveAndReturn { ui = ui.copy(tunedChannelId = "c4", focusedChannelId = "c4", favorites = setOf("c2")) }
        assertFocused("Telecinco")
        // Desde otra pestaña se entra de nuevo: en Favoritos.
        leaveAndReturn()
        assertFocused("El concurso de los viernes por la noche")
    }

    @Test
    fun favorites() {
        show()
        assertFocused("El concurso de los viernes por la noche")
        // Quitar los dos (OK largo, y OK en el logo): el foco pasa al de al lado.
        longPress(KEYCODE_DPAD_CENTER)
        assertFocused("Telecinco")
        press(KEYCODE_DPAD_LEFT)
        press(KEYCODE_DPAD_CENTER)
        assertThat(ui.favorites).isEmpty()
        assertFocused("La 2")
        assertThat(played).isEmpty()
        snap("livetv_09_no_favorites")
    }

    @Test
    fun backdropTakesTheProgramColours() {
        ui = ui.copy(favorites = emptySet(), focusedChannelId = "hubtv:a", tunedChannelId = "hubtv:a")
        show()
        assertFocused("Arena Roja")
        snap("livetv_11_art")
    }

    @Test
    fun tabs() {
        show()
        press(KEYCODE_DPAD_UP)
        assertFocused("Canales")
        snap("livetv_10_tabs")
        press(KEYCODE_DPAD_DOWN)
        assertFocused("El concurso de los viernes por la noche")
        press(KEYCODE_DPAD_UP)
        press(KEYCODE_DPAD_RIGHT)
        assertFocused("Guía por horas")
        press(KEYCODE_DPAD_CENTER)
        assertThat(guideOpened).isTrue()
    }
}
