package com.alex.hubplay.ui.nav

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.alex.hubplay.ui.player.PlayerRequest
import com.alex.hubplay.ui.player.PlayerScreen
import com.alex.hubplay.ui.player.PlayerViewModel

/** Reproductor: catálogo propio, TV o un amigo. */
internal fun NavGraphBuilder.playerRoute(nav: AppNav) {
    composable(
        route     = Route.Player.path,
        arguments = listOf(
            navArgument(Route.Player.ARG_ITEM_ID) { type = NavType.StringType },
            navArgument(Route.Player.ARG_RESUME)  {
                type = NavType.LongType
                defaultValue = 0L
            },
            navArgument(Route.Player.ARG_LIVE) {
                type = NavType.BoolType
                defaultValue = false
            },
            navArgument(Route.Player.ARG_PEER_ID) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
        ),
    ) { entry ->
        val request = playerRequestOf(entry.arguments) ?: return@composable
        val viewModel = viewModel<PlayerViewModel>(
            factory = PlayerViewModel.factory(nav.container.playerDeps, request),
        )
        PlayerScreen(
            viewModel      = viewModel,
            authState      = nav.authState(),
            okHttpClient   = nav.container.http.main,
            idleController = nav.container.idleController,
            onBack         = nav::back,
        )
    }
}

private fun playerRequestOf(args: android.os.Bundle?): PlayerRequest? {
    val itemId = args?.getString(Route.Player.ARG_ITEM_ID) ?: return null
    return PlayerRequest(
        itemId       = itemId,
        resumePosSec = args.getLong(Route.Player.ARG_RESUME),
        live         = args.getBoolean(Route.Player.ARG_LIVE),
        peerId       = decodeArg(args.getString(Route.Player.ARG_PEER_ID)),
    )
}
