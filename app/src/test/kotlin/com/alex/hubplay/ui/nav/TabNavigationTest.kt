package com.alex.hubplay.ui.nav

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.alex.hubplay.ui.home.components.Tab
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El menú lateral lleva siempre a la sección que se pulsa. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TabNavigationTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var nav: NavHostController

    @Before
    fun setUp() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Route.Home.path) {
                listOf(Route.Home, Route.Movies, Route.SeriesList, Route.Settings, Route.Devices).forEach { route ->
                    composable(route.path) { }
                }
            }
        }
    }

    private fun go(tab: Tab) = compose.runOnIdle { nav.switchTo(tab) }

    private fun open(route: Route) = compose.runOnIdle { nav.navigate(route.path) }

    private fun assertAt(route: Route) = compose.runOnIdle {
        assertThat(nav.currentDestination?.route).isEqualTo(route.path)
    }

    @Test
    fun `Inicio desde otra seccion lleva a Inicio`() {
        go(Tab.Movies)
        go(Tab.Home)
        assertAt(Route.Home)
        go(Tab.Series)
        go(Tab.Home)
        assertAt(Route.Home)
    }

    @Test
    fun `Inicio desde una pantalla suelta lleva a Inicio`() {
        open(Route.Settings)
        go(Tab.Home)
        assertAt(Route.Home)
        open(Route.Settings)
        go(Tab.Movies)
        go(Tab.Home)
        assertAt(Route.Home)
    }

    @Test
    fun `volver a una seccion conserva por donde ibas`() {
        go(Tab.Movies)
        open(Route.Devices)
        go(Tab.Home)
        go(Tab.Movies)
        assertAt(Route.Devices)
    }
}
