package com.alex.hubplay.screenshots

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import com.alex.hubplay.data.CertPinStore
import com.alex.hubplay.data.OPTIONAL_HOME_RAILS
import com.alex.hubplay.data.api.dto.HomeSectionDto
import com.alex.hubplay.data.homeRailTitle
import com.alex.hubplay.ui.components.TvShell
import com.alex.hubplay.ui.settings.CrashLogActions
import com.alex.hubplay.ui.settings.Device
import com.alex.hubplay.ui.settings.DevicesContent
import com.alex.hubplay.ui.settings.DevicesUiState
import com.alex.hubplay.ui.settings.HomeLayoutScreen
import com.alex.hubplay.ui.settings.HomeLayoutViewModel
import com.alex.hubplay.ui.settings.SettingsActions
import com.alex.hubplay.ui.settings.SettingsContent
import com.alex.hubplay.ui.settings.SettingsTarget
import com.alex.hubplay.ui.settings.SettingsUiState
import com.alex.hubplay.ui.settings.TrustedServersContent
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

/** Ajustes y sus subpantallas, recorridos con el mando. */
class SettingsScreenshots : ScreenshotTest() {

    @Composable
    private fun inShell(content: @Composable () -> Unit) {
        TvShell(selectedTab = null, onNavigateToTab = {}, onOpenSettings = {}, settingsSelected = true) { content() }
    }

    private fun assertFocus(label: String) {
        compose.onNode(hasText(label, substring = true) and hasClickAction()).assertIsFocused()
    }

    @Test
    fun settings() {
        var logOuts = 0
        val opened = mutableListOf<SettingsTarget>()
        setTvContent {
            inShell {
                SettingsContent(
                    ui      = SettingsUiState("http://192.168.1.100:8097", appVersion = "0.2.0", activeProfileName = "Lucía Prado"),
                    actions = SettingsActions(
                        onLogOut          = { logOuts++ },
                        onForgetServer    = {},
                        onChangeProfile   = {},
                        onReorderChannels = {},
                        onOpen            = { opened += it },
                    ),
                    log     = CrashLogActions(onView = {}, onClear = {}),
                )
            }
        }
        settle(2000)
        focusText("Cuenta")
        snap("settings_01_account")

        press(KEYCODE_DPAD_RIGHT)
        assertFocus("Cambiar de perfil")
        press(KEYCODE_DPAD_DOWN, settleMs = 100)
        snap("settings_02_lens_travelling")
        settle(600)
        assertFocus("Cerrar sesión")

        // Un OK solo pregunta; al irse el foco se olvida.
        press(KEYCODE_DPAD_CENTER)
        snap("settings_03_confirm")
        assertThat(logOuts).isEqualTo(0)
        press(KEYCODE_DPAD_UP)
        press(KEYCODE_DPAD_DOWN)
        press(KEYCODE_DPAD_CENTER)
        assertThat(logOuts).isEqualTo(0)
        press(KEYCODE_DPAD_CENTER)
        assertThat(logOuts).isEqualTo(1)

        // Atrás y ← vuelven al apartado, no a otra fila del menú.
        press(KEYCODE_DPAD_LEFT)
        assertFocus("Cuenta")
        press(KEYCODE_DPAD_DOWN)
        snap("settings_04_home")
        press(KEYCODE_DPAD_CENTER)
        assertFocus("Filas de Inicio")
        press(KEYCODE_DPAD_CENTER)
        assertThat(opened).containsExactly(SettingsTarget.HomeLayout)
        press(KEYCODE_BACK)
        assertFocus("Inicio y canales")

        press(KEYCODE_DPAD_DOWN)
        snap("settings_05_security")
        press(KEYCODE_DPAD_DOWN, times = 2)
        assertFocus("Acerca de")
        snap("settings_06_about")
    }

    @Test
    fun homeLayout() {
        val repo = object : SampleHomeRepository() {
            override suspend fun fetchHomeSections() = listOf(
                HomeSectionDto("a", "continue_watching"),
                HomeSectionDto("b", "latest_in_library", libraryName = "Películas"),
                HomeSectionDto("c", "latest_in_library", visible = false, libraryName = "Series"),
                HomeSectionDto("d", "live_now"),
            )
        }
        val vm = HomeLayoutViewModel(repo)
        setTvContent { inShell { HomeLayoutScreen(vm, onBack = {}) } }
        settle(2000)
        focusText("Continuar viendo")
        press(KEYCODE_DPAD_DOWN)
        snap("settings_07_home_rows")

        // Hasta la última, que empieza fuera de la vista.
        press(KEYCODE_DPAD_DOWN, times = 12, settleMs = 300)
        val last = homeRailTitle(OPTIONAL_HOME_RAILS.last(), null)
        assertFocus(last)
        compose.onNode(hasText(last) and hasClickAction()).assertIsDisplayed()
        snap("settings_10_home_rows_end")
    }

    @Test
    fun devices() {
        val now = Instant.parse("2026-12-27T15:00:00Z")
        val revoked = mutableListOf<Device>()
        val tv = Device("1", "Mi TV del salón", "192.168.1.136", now, current = true, linked = true)
        val phone = Device("2", "iPhone de Lucía", "192.168.1.40", now, current = false, linked = false)
        setTvContent {
            inShell {
                DevicesContent(
                    ui       = DevicesUiState(devices = listOf(tv, phone)),
                    onRetry  = {},
                    onRevoke = { revoked += it },
                    onBack   = {},
                )
            }
        }
        settle(2000)
        focusText("iPhone de Lucía")
        snap("settings_08_devices")
        press(KEYCODE_DPAD_CENTER, times = 2)
        assertThat(revoked).containsExactly(phone)
    }

    @Test
    fun trustedServers() {
        val pin = CertPinStore.Pin(
            host        = "casa.example.org",
            fingerprint = "AB:CD:".repeat(15) + "AB:CD",
            derBase64   = "",
            subject     = "",
            issuer      = "",
            notBefore   = 0,
            notAfter    = 0,
            addedAt     = 1_766_000_000_000,
        )
        setTvContent { inShell { TrustedServersContent(listOf(pin), onForget = {}, onBack = {}) } }
        settle(2000)
        focusText("casa.example.org")
        snap("settings_09_trusted")
    }
}
