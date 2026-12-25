package com.alex.hubplay.ui.nav

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.alex.hubplay.ui.settings.DevicesScreen
import com.alex.hubplay.ui.settings.DevicesViewModel
import com.alex.hubplay.ui.settings.HomeLayoutScreen
import com.alex.hubplay.ui.settings.HomeLayoutViewModel
import com.alex.hubplay.ui.settings.SettingsActions
import com.alex.hubplay.ui.settings.SettingsScreen
import com.alex.hubplay.ui.settings.SettingsTarget
import com.alex.hubplay.ui.settings.SettingsViewModel
import com.alex.hubplay.ui.settings.TrustedServersScreen
import com.alex.hubplay.ui.settings.TrustedServersViewModel

/** Ajustes y sus subpantallas. */
internal fun NavGraphBuilder.settingsRoutes(nav: AppNav) {
    settingsRoute(nav)
    homeLayoutRoute(nav)
    devicesRoute(nav)
    trustedServersRoute(nav)
}

/** Ajustes. */
private fun NavGraphBuilder.settingsRoute(nav: AppNav) {
    composable(Route.Settings.path) {
        val vm = viewModel<SettingsViewModel>(
            factory = SettingsViewModel.factory(nav.container.tokenStore, nav.container.crashLogger),
        )
        val forgetServer: () -> Unit = {
            // Wipes BOTH tokens + server URL, then drops back to login.
            nav.container.revokeServerSession()
            nav.container.tokenStore.forgetServerBlocking()
            nav.navController.navigate(Route.Login.path) {
                popUpTo(Route.Home.path) { inclusive = true }
            }
        }
        val changeProfile: () -> Unit = {
            // Drop only the picked-profile flag — bearer + server URL
            // stay so the picker can call /me/profiles + switch the
            // token in-place. Pop Home so back-press from the new
            // session doesn't land on the previous user's content.
            nav.container.tokenStore.clearActiveProfileBlocking()
            nav.navController.navigate(Route.WhoIsWatching.path) {
                popUpTo(Route.Home.path) { inclusive = true }
            }
        }
        nav.Shell(null, settings = true) {
            SettingsScreen(
                viewModel = vm,
                actions   = SettingsActions(
                    onBack                = nav::back,
                    onLogOut              = nav::logOut,
                    onForgetServer        = forgetServer,
                    onChangeProfile       = changeProfile,
                    onReorderChannels     = nav::openChannelOrder,
                    onOpen                = { target -> nav.navController.navigate(target.route.path) },
                ),
            )
        }
    }
}

/** Filas de Inicio: orden y visibilidad, por perfil. */
private fun NavGraphBuilder.homeLayoutRoute(nav: AppNav) {
    composable(Route.HomeLayout.path) {
        val vm = viewModel<HomeLayoutViewModel>(
            factory = HomeLayoutViewModel.factory(nav.container.homeRepository, nav.container.homeRailsStore),
        )
        nav.Shell(null, settings = true) {
            HomeLayoutScreen(
                viewModel = vm,
                onBack    = nav::back,
            )
        }
    }
}

/** Dispositivos conectados. */
private fun NavGraphBuilder.devicesRoute(nav: AppNav) {
    composable(Route.Devices.path) {
        val vm = viewModel<DevicesViewModel>(
            factory = DevicesViewModel.factory(nav.container.hubplayApi, nav.container.tokenStore),
        )
        nav.Shell(null, settings = true) {
            DevicesScreen(viewModel = vm, onBack = nav::back)
        }
    }
}

/** Servidores con certificado aceptado a mano. */
private fun NavGraphBuilder.trustedServersRoute(nav: AppNav) {
    composable(Route.TrustedServers.path) {
        val vm = viewModel<TrustedServersViewModel>(
            factory = TrustedServersViewModel.factory(nav.container.certPinStore),
        )
        nav.Shell(null, settings = true) {
            TrustedServersScreen(
                viewModel = vm,
                onBack    = nav::back,
            )
        }
    }
}

/** Ruta de cada subpantalla de Ajustes. */
private val SettingsTarget.route: Route
    get() = when (this) {
        SettingsTarget.HomeLayout     -> Route.HomeLayout
        SettingsTarget.TrustedServers -> Route.TrustedServers
        SettingsTarget.Devices        -> Route.Devices
    }
