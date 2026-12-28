package com.alex.hubplay.ui.nav

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.alex.hubplay.ui.collections.CollectionDetailScreen
import com.alex.hubplay.ui.collections.CollectionDetailViewModel
import com.alex.hubplay.ui.detail.DetailScreen
import com.alex.hubplay.ui.detail.DetailViewModel
import com.alex.hubplay.ui.home.components.Tab
import com.alex.hubplay.ui.person.PersonDetailScreen
import com.alex.hubplay.ui.person.PersonDetailViewModel
import com.alex.hubplay.ui.series.SeriesScreen
import com.alex.hubplay.ui.series.SeriesViewModel
import com.alex.hubplay.ui.studio.StudioDetailScreen
import com.alex.hubplay.ui.studio.StudioDetailViewModel

/** Fichas de título, persona, estudio y saga. */
internal fun NavGraphBuilder.titleRoutes(nav: AppNav) {
    detailRoute(nav)
    seriesRoute(nav)
    personRoute(nav)
    studioRoute(nav)
    collectionDetailRoute(nav)
}

/** Película o episodio. */
private fun NavGraphBuilder.detailRoute(nav: AppNav) {
    composable(
        route     = Route.Detail.path,
        arguments = listOf(
            navArgument(Route.Detail.ARG_ITEM_ID) { type = NavType.StringType },
            navArgument(Route.Detail.ARG_TRAILER_RESUME) {
                type = NavType.LongType
                defaultValue = 0L
            },
        ),
    ) { entry ->
        val itemId = entry.arguments?.getString(Route.Detail.ARG_ITEM_ID) ?: return@composable
        val trailerResume = entry.arguments?.getLong(Route.Detail.ARG_TRAILER_RESUME) ?: 0L
        val viewModel = viewModel<DetailViewModel>(
            factory = DetailViewModel.factory(nav.container.homeRepository, itemId),
        )
        nav.Shell(Tab.Movies, padContent = false) {
            DetailScreen(
                viewModel          = viewModel,
                trailerResumeSec   = trailerResume,
                onPlay             = nav::playItem,
                onBack             = nav::back,
                onOpenCollection   = nav::openCollection,
                onOpenPerson       = nav::openPerson,
                onOpenItem         = nav::openItem,
                onOpenStudio       = nav::openStudio,
            )
        }
    }
}

/** Serie. */
private fun NavGraphBuilder.seriesRoute(nav: AppNav) {
    composable(
        route     = Route.Series.path,
        arguments = listOf(
            navArgument(Route.Series.ARG_SERIES_ID) { type = NavType.StringType },
        ),
    ) { entry ->
        val seriesId  = entry.arguments?.getString(Route.Series.ARG_SERIES_ID) ?: return@composable
        val viewModel = viewModel<SeriesViewModel>(
            factory = SeriesViewModel.factory(nav.container.homeRepository, seriesId),
        )
        nav.Shell(Tab.Series, padContent = false) {
            SeriesScreen(
                viewModel        = viewModel,
                onPlayEpisode    = nav::playItem,
                onBack           = nav::back,
                onOpenPerson     = nav::openPerson,
                onOpenItem       = nav::openItem,
                onOpenStudio     = nav::openStudio,
                onOpenCollection = nav::openCollection,
            )
        }
    }
}

/** Persona del reparto. */
private fun NavGraphBuilder.personRoute(nav: AppNav) {
    composable(
        route     = Route.Person.path,
        arguments = listOf(
            navArgument(Route.Person.ARG_PERSON_ID) { type = NavType.StringType },
        ),
    ) { entry ->
        val rawId = entry.arguments?.getString(Route.Person.ARG_PERSON_ID) ?: return@composable
        val personId = decodeArg(rawId).orEmpty()
        val vm = viewModel<PersonDetailViewModel>(
            factory = PersonDetailViewModel.factory(nav.container.homeRepository, personId),
        )
        nav.Shell(null) {
            PersonDetailScreen(
                viewModel  = vm,
                onOpenItem = nav::openItem,
                onBack     = nav::back,
            )
        }
    }
}

/** Estudio. */
private fun NavGraphBuilder.studioRoute(nav: AppNav) {
    composable(
        route     = Route.Studio.path,
        arguments = listOf(
            navArgument(Route.Studio.ARG_STUDIO_SLUG) { type = NavType.StringType },
        ),
    ) { entry ->
        val rawSlug = entry.arguments?.getString(Route.Studio.ARG_STUDIO_SLUG) ?: return@composable
        val slug = decodeArg(rawSlug).orEmpty()
        val vm = viewModel<StudioDetailViewModel>(
            factory = StudioDetailViewModel.factory(nav.container.homeRepository, slug),
        )
        nav.Shell(null) {
            StudioDetailScreen(
                viewModel  = vm,
                onOpenItem = nav::openItem,
                onBack     = nav::back,
            )
        }
    }
}

/** Saga con sus películas. */
private fun NavGraphBuilder.collectionDetailRoute(nav: AppNav) {
    composable(
        route     = Route.CollectionDetail.path,
        arguments = listOf(
            navArgument(Route.CollectionDetail.ARG_COLLECTION_ID) { type = NavType.StringType },
        ),
    ) { entry ->
        val rawId = entry.arguments?.getString(Route.CollectionDetail.ARG_COLLECTION_ID) ?: return@composable
        val collectionId = decodeArg(rawId).orEmpty()
        val vm = viewModel<CollectionDetailViewModel>(
            factory = CollectionDetailViewModel.factory(nav.container.homeRepository, collectionId),
        )
        nav.Shell(Tab.Collections, padContent = false) {
            CollectionDetailScreen(
                viewModel  = vm,
                onOpenItem = nav::openItem,
                onBack     = nav::back,
            )
        }
    }
}
