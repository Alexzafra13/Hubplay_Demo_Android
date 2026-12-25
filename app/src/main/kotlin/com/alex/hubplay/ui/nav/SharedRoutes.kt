package com.alex.hubplay.ui.nav

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.shared.SharedDetailScreen
import com.alex.hubplay.ui.shared.SharedDetailViewModel
import com.alex.hubplay.ui.shared.SharedScreen
import com.alex.hubplay.ui.shared.SharedTarget
import com.alex.hubplay.ui.shared.SharedViewModel

/** Compartido contigo (federación). */
internal fun NavGraphBuilder.sharedRoutes(nav: AppNav) {
    sharedRoute(nav)
    sharedDetailRoute(nav)
}

/** Lo que comparten tus amigos. */
private fun NavGraphBuilder.sharedRoute(nav: AppNav) {
    composable(Route.Shared.path) {
        val vm = viewModel<SharedViewModel>(
            factory = SharedViewModel.factory(nav.container.peersRepository),
        )
        SharedScreen(
            viewModel     = vm,
            onOpenItem    = nav::openShared,
            onResume      = { item -> nav.playShared(item, item.resumePosSec) },
            onTabSelected = nav::navigateToTab,
            onSettings    = nav::openSettings,
        )
    }
}

/** Ficha de un título de un amigo. */
private fun NavGraphBuilder.sharedDetailRoute(nav: AppNav) {
    composable(
        route     = Route.SharedDetail.path,
        arguments = listOf(
            navArgument(Route.SharedDetail.ARG_PEER_ID) { type = NavType.StringType },
            navArgument(Route.SharedDetail.ARG_ITEM_ID) { type = NavType.StringType },
            navArgument(Route.SharedDetail.ARG_LIBRARY_ID) {
                type = NavType.StringType
                defaultValue = ""
            },
        ),
    ) { entry ->
        val target = sharedTargetOf(entry.arguments) ?: return@composable
        val vm = viewModel<SharedDetailViewModel>(
            factory = SharedDetailViewModel.factory(nav.container.peersRepository, target),
        )
        nav.Shell(Tab.Shared, padContent = false) {
            SharedDetailScreen(
                viewModel = vm,
                onPlay    = nav::playShared,
                onBack    = nav::back,
            )
        }
    }
}

private fun sharedTargetOf(args: android.os.Bundle?): SharedTarget? {
    val peerId = decodeArg(args?.getString(Route.SharedDetail.ARG_PEER_ID)) ?: return null
    val itemId = decodeArg(args?.getString(Route.SharedDetail.ARG_ITEM_ID)) ?: return null
    val library = decodeArg(args?.getString(Route.SharedDetail.ARG_LIBRARY_ID))?.takeIf { it.isNotBlank() }
    return SharedTarget(peerId = peerId, itemId = itemId, libraryId = library)
}
