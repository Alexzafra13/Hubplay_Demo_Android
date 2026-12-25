package com.alex.hubplay

import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider
import com.alex.hubplay.data.AppContainer
import com.alex.hubplay.ui.HubplayApp
import com.alex.hubplay.ui.components.BrandIntroGate
import com.alex.hubplay.ui.theme.HubPlayTheme

/**
 * Single-Activity host. All navigation lives inside Compose
 * (see [com.alex.hubplay.ui.nav.HubplayNavGraph]) — there are no
 * fragments, no extra Activities. This keeps lifecycle reasoning simple
 * and matches the patterns in Now in Android / official Compose samples.
 *
 * Two activity-level concerns live here instead of inside Compose:
 *
 *   1. **Idle screensaver**: every key / touch event is funneled
 *      through `idleController.onInteraction()`. Doing this at the
 *      dispatch layer (not Compose's onPreviewKeyEvent) means we catch
 *      input regardless of which composable currently owns focus —
 *      including events the focused composable consumes.
 *
 *      When the screensaver is showing we CONSUME the dismissing event
 *      so the first wake-up press doesn't double-fire as a navigation
 *      action on the underlying screen (otherwise pressing D-pad ↓ to
 *      dismiss would also scroll the home rails).
 */
class MainActivity : ComponentActivity() {

    private lateinit var container: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        // Install the splash screen BEFORE super.onCreate so the
        // SplashScreen library can hook into Activity lifecycle to
        // bridge the launch theme to the post-splash theme (declared
        // in styles.xml as `postSplashScreenTheme`). Skipping this
        // would leave the launch theme stuck through Compose's first
        // frame, flashing the splash bg.
        val splash = installSplashScreen()
        splash.setOnExitAnimationListener(::handOffToIntro)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        container = (application as HubplayApp).container

        setContent {
            HubPlayTheme {
                HubplayApp(container = container)
            }
        }
    }

    /**
     * El intro pinta el mando justo donde lo dejó el sistema: se le dice con
     * qué tamaño quedó y se quita el splash dos fotogramas después, cuando el
     * del intro ya está debajo. En Android TV el sistema no llama aquí (quita
     * su ventana al primer fotograma nuestro); el intro cuenta con ello.
     */
    private fun handOffToIntro(splash: SplashScreenViewProvider) {
        val iconPx = runCatching { splash.iconView.width }.getOrDefault(0)
        val expectedPx = SPLASH_ICON_DP * resources.displayMetrics.density
        BrandIntroGate.onSplashExit(iconScale = if (iconPx > 0) iconPx / expectedPx else 1f)
        splash.view.postOnAnimation { splash.view.postOnAnimation(splash::remove) }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Defensive: framework can dispatch a stray event during very
        // early lifecycle (config change race, intent re-dispatch) before
        // onCreate has run. `lateinit` would throw — just fall through.
        if (!::container.isInitialized) return super.dispatchKeyEvent(event)
        val wasIdle = container.idleController.state.value.isIdle
        container.idleController.onInteraction()
        // Consume the wake-up press so the underlying screen doesn't
        // also act on it. Only the DOWN edge — letting UP through avoids
        // stuck-modifier states on hardware keyboards.
        if (wasIdle && event.action == KeyEvent.ACTION_DOWN) return true
        // Con el logo delante, las teclas no llegan a la pantalla que tapa.
        if (BrandIntroGate.covering && event.keyCode in CONTENT_KEYS) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!::container.isInitialized) return super.dispatchTouchEvent(event)
        val wasIdle = container.idleController.state.value.isIdle
        container.idleController.onInteraction()
        if (wasIdle && event.action == MotionEvent.ACTION_DOWN) return true
        return super.dispatchTouchEvent(event)
    }

    private companion object {
        /** Lado con el que el sistema pinta el icono del splash (sin fondo propio). */
        const val SPLASH_ICON_DP = 288f

        val CONTENT_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A,
        )
    }
}
