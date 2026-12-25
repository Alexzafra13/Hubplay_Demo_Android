package com.alex.hubplay.screenshots

import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.activity.compose.setContent
import com.alex.hubplay.data.FakePreferences
import com.alex.hubplay.data.HomeRowId
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.home.HomeFeed
import com.alex.hubplay.ui.home.HomeScreen
import com.alex.hubplay.ui.home.HomeViewModel
import com.alex.hubplay.ui.settings.HomeLayoutScreen
import com.alex.hubplay.ui.settings.HomeLayoutViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Test

class HomeScreenshots : ScreenshotTest() {

    /** Inicio con el foco en la primera tarjeta de la primera fila. */
    private fun showHome(prefs: FakePreferences = FakePreferences()): HomeViewModel {
        val feed = HomeFeed(SampleHomeRepository(), prefs.repository, online = SampleOnline.repository())
        val vm = HomeViewModel(feed, emptyFlow())
        setTvContent { HomeScreen(viewModel = vm, actions = sampleHomeActions(), profileName = "Alex") }
        settle(2500)
        // En la TV el foco nace ahí; aquí se llega a mano.
        press(KEYCODE_DPAD_DOWN) // menú lateral
        press(KEYCODE_DPAD_RIGHT, settleMs = 1200)
        return vm
    }

    private fun HomeViewModel.continueIds() = ui.value.data.continueSources.all.map { it.id }

    /**
     * Regresión: un item de Seguir viendo que desaparece (SSE desde otro
     * dispositivo, o "Quitar") mientras el foco está en OTRO rail. El
     * focusRestorer del rail lo tenía fijado y al desmontar Inicio Compose
     * abortaba con "Release should only be called once".
     */
    @Test
    fun railItemRemovedWhileFocusElsewhere() {
        val vm = showHome()
        press(KEYCODE_DPAD_DOWN, settleMs = 1200) // En directo
        compose.runOnUiThread { vm.removeFromContinueWatching(vm.ui.value.data.continueSources.all.first()) }
        settle(1500)
        snap("home_14_removed_elsewhere")
        // Desmontar Inicio (como al navegar a otra pantalla).
        compose.runOnUiThread { compose.activity.setContent { } }
        settle(500)
    }

    /** Mantener OK en Seguir viendo → "¿Quitar de Seguir viendo?" con el foco en Cancelar. */
    @Test
    fun removeFromContinue() {
        val vm = showHome()
        val before = vm.continueIds()
        assertThat(focusedText()).contains("Oscuro")
        longPress(KEYCODE_DPAD_CENTER)
        assertThat(focusedText()).isEqualTo("Cancelar")
        snap("home_11_remove_continue")
        press(KEYCODE_DPAD_RIGHT) // a "Quitar"
        snap("home_12_remove_confirm_focus")
        press(KEYCODE_DPAD_CENTER, settleMs = 1500)
        snap("home_13_removed")
        assertThat(vm.continueIds()).isEqualTo(before.drop(1))
    }

    /** Las filas de siempre, de arriba abajo. */
    @Test
    fun home() {
        showHome()
        snap("home_01_continue")
        press(KEYCODE_DPAD_UP) // encima no hay nada: ni se mueve ni salta al menú
        assertThat(focusedText()).contains("Oscuro")
        press(KEYCODE_DPAD_RIGHT, times = 2, settleMs = 1500)
        snap("home_02_continue_moved")
        val firstCards = mapOf(
            "live" to "Canal Uno", "recent" to "El Último Faro", "recommended" to "Órbita Cero",
            "trending" to "Horizonte", "cinema" to "Tormenta", "platforms" to "Raíces",
        )
        firstCards.entries.forEachIndexed { i, (row, card) ->
            press(KEYCODE_DPAD_DOWN, settleMs = 1200)
            snap("home_0${i + 3}_$row")
            assertThat(focusedText()).contains(card)
        }
    }

    /** Los botones de una fila: ↑ desde las tarjetas, OK elige y la fila cambia. */
    @Test
    fun choosePlatform() {
        val vm = showHome(FakePreferences.only(HomeRowId.RECENT, HomeRowId.PLATFORMS))
        press(KEYCODE_DPAD_DOWN, settleMs = 1200)
        press(KEYCODE_DPAD_UP) // a los botones, no a la fila de encima
        assertThat(focusedText()).isEqualTo("Netflix")
        press(KEYCODE_DPAD_RIGHT)
        snap("home_15_platform_focused")
        press(KEYCODE_DPAD_CENTER, settleMs = 1500)
        snap("home_16_platform_chosen")
        assertThat(vm.ui.value.sections.last().list?.platform).isEqualTo("Prime Video")
        press(KEYCODE_DPAD_RIGHT, times = 7)
        snap("home_17_platforms_scrolled")
    }

    /** Una lista vacía no se lleva la fila: se puede elegir otra. */
    @Test
    fun chooseEmptyList() {
        val vm = showHome(FakePreferences.only(HomeRowId.CINEMA, HomeRowId.RECENT))
        press(KEYCODE_DPAD_UP)
        assertThat(focusedText()).isEqualTo("En cartelera")
        press(KEYCODE_DPAD_UP) // no escapa al menú
        assertThat(focusedText()).isEqualTo("En cartelera")
        press(KEYCODE_DPAD_RIGHT)
        press(KEYCODE_DPAD_CENTER, settleMs = 1500)
        snap("home_18_empty_list")
        assertThat(vm.ui.value.sections.first().list?.id).isEqualTo("upcoming")
        press(KEYCODE_DPAD_DOWN, settleMs = 1200)
        press(KEYCODE_DPAD_UP, settleMs = 1200) // vuelve a los botones: no hay tarjetas
        snap("home_19_empty_list_again")
        assertThat(focusedText()).isEqualTo("Próximos estrenos")
    }

    /** Ajustes → Inicio: mostrar, ocultar y mover filas. */
    @Test
    fun rowsSettings() {
        val prefs = FakePreferences()
        val online = SampleOnline.repository()
        val vm = HomeLayoutViewModel(prefs.repository) { online.home().lists }
        setTvContent {
            TvShell(selectedTab = null, onNavigateToTab = {}, onOpenSettings = {}, settingsSelected = true) {
                HomeLayoutScreen(viewModel = vm, onBack = {})
            }
        }
        settle(2500)
        focusText("En directo ahora")
        press(KEYCODE_DPAD_CENTER)
        snap("home_20_settings_hidden")
        press(KEYCODE_DPAD_RIGHT) // ↑
        press(KEYCODE_DPAD_RIGHT) // ↓
        press(KEYCODE_DPAD_CENTER, times = 2)
        snap("home_21_settings_moved")
        val rows = vm.ui.value.rows
        assertThat(rows.indexOfFirst { it.id == HomeRowId.LIVE }).isEqualTo(3)
        assertThat(rows[3].visible).isFalse()
        assertThat(prefs.stored["home.rows"]).contains("""{"id":"live","visible":false},{"id":"trending"""")
    }
}
