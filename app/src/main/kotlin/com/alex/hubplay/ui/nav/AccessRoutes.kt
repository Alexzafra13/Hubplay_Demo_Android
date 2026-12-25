package com.alex.hubplay.ui.nav

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.alex.hubplay.ui.login.LoginScreen
import com.alex.hubplay.ui.login.LoginViewModel
import com.alex.hubplay.ui.whoiswatching.WhoIsWatchingScreen
import com.alex.hubplay.ui.whoiswatching.WhoIsWatchingViewModel

/** Entrar: emparejar la tele y elegir perfil. */
internal fun NavGraphBuilder.accessRoutes(nav: AppNav) {
    loginRoute(nav)
    whoIsWatchingRoute(nav)
}

/** Emparejar con un servidor. */
private fun NavGraphBuilder.loginRoute(nav: AppNav) {
    composable(Route.Login.path) {
        val viewModel = viewModel<LoginViewModel>(
            factory = LoginViewModel.factory(
                nav.container.deviceCodeRepository,
                nav.container.lanDiscovery,
                nav.container.certChallengeBus,
            ),
        )
        LoginScreen(
            viewModel = viewModel,
            onAuthenticated = {
                // Always land on the WhoIsWatching gateway. The
                // screen itself auto-skips to Home when the tree
                // has ≤ 1 profile, so solo accounts never see the
                // picker.
                nav.navController.navigate(Route.WhoIsWatching.path) {
                    popUpTo(Route.Login.path) { inclusive = true }
                }
            },
        )
    }
}

/** Quién está viendo; con un solo perfil se salta sola. */
private fun NavGraphBuilder.whoIsWatchingRoute(nav: AppNav) {
    composable(Route.WhoIsWatching.path) {
        val vm = viewModel<WhoIsWatchingViewModel>(
            factory = WhoIsWatchingViewModel.factory(nav.container.profileRepository),
        )
        WhoIsWatchingScreen(
            viewModel       = vm,
            onNavigateHome  = {
                nav.navController.navigate(Route.Home.path) {
                    popUpTo(Route.WhoIsWatching.path) { inclusive = true }
                }
            },
            onSignOut       = {
                // Wipe bearer + refresh + active-profile flag and
                // drop the user back on Login. Mirrors the logOut
                // closure defined further down for the Home-side
                // screens, but pops the picker off the back stack
                // so back-press doesn't bounce them right back in.
                nav.container.revokeServerSession()
                nav.container.tokenStore.clearBlocking()
                nav.navController.navigate(Route.Login.path) {
                    popUpTo(Route.WhoIsWatching.path) { inclusive = true }
                }
            },
        )
    }
}
