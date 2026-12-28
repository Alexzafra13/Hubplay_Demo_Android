package com.alex.hubplay.ui.nav

/**
 * Type-safe route enum used by both the NavGraph definition and the
 * code that does `navController.navigate(...)`. Strings live in one
 * place so a typo can't desync them.
 *
 * Routes that take args expose typed `route(...)` builders so call
 * sites can't misformat them.
 */
sealed class Route(val path: String) {
    data object Login   : Route("login")
    data object WhoIsWatching : Route("who-is-watching")
    data object Home    : Route("home")
    data object Movies  : Route("movies")
    data object SeriesList : Route("series-list")
    data object LiveTv  : Route("live-tv")
    data object Search  : Route("search")

    /** El mismo buscador, abierto desde Explorar: solo lo online. */
    data object OnlineSearch : Route("online-search")
    data object Settings: Route("settings")
    data object ChannelOrder: Route("channel-order")
    data object HomeLayout : Route("home-layout")
    data object TrustedServers: Route("trusted-servers")
    data object Devices : Route("devices")
    data object Collections : Route("collections")
    data object Shared : Route("shared")
    data object Explore : Route("explore")

    /** Ficha de un título online (`movie`/`series` + id del add-on: "tt0133093", "tmdb:603"). */
    data object OnlineDetail : Route("online/{type}/{onlineId}") {
        const val ARG_TYPE = "type"
        const val ARG_ID   = "onlineId"
        fun route(type: String, id: String): String = "online/${enc(type)}/${enc(id)}"
    }

    /** "Ver todo" de una lista de una fuente. */
    data object OnlineList : Route("online-list/{listKey}") {
        const val ARG_KEY = "listKey"
        fun route(listKey: String): String = "online-list/${enc(listKey)}"
    }

    /** Reproductor de un título online; la petición se deja en memoria ([com.alex.hubplay.data.OnlineRepository.stage]). */
    data object OnlinePlayer : Route("online-player/{token}") {
        const val ARG_TOKEN = "token"
        fun route(token: String): String = "online-player/${enc(token)}"
    }

    /** Ficha de un item que comparte un servidor amigo (federación). */
    data object SharedDetail : Route("shared/{peerId}/{itemId}?library={libraryId}") {
        const val ARG_PEER_ID = "peerId"
        const val ARG_ITEM_ID = "itemId"
        const val ARG_LIBRARY_ID = "libraryId"
        fun route(peerId: String, itemId: String, libraryId: String?): String =
            "shared/${enc(peerId)}/${enc(itemId)}?library=${enc(libraryId.orEmpty())}"
    }

    /** Collection detail — saga hero + member movies in release order. */
    data object CollectionDetail : Route("collections/{collectionId}") {
        const val ARG_COLLECTION_ID = "collectionId"
        fun route(collectionId: String): String =
            "collections/${java.net.URLEncoder.encode(collectionId, "UTF-8")}"
    }

    /** Item detail / browse-then-play surface (movies). */
    data object Detail : Route("detail/{itemId}?trailerResume={trailerResumeSec}") {
        const val ARG_ITEM_ID = "itemId"
        const val ARG_TRAILER_RESUME = "trailerResumeSec"
        fun route(itemId: String, trailerResumeSec: Long = 0L): String =
            "detail/$itemId?trailerResume=$trailerResumeSec"
    }

    /** Series detail — seasons + episodes + resume resolver. */
    data object Series : Route("series/{seriesId}") {
        const val ARG_SERIES_ID = "seriesId"
        fun route(seriesId: String): String = "series/$seriesId"
    }

    /** Person detail — profile + filmography (tap-through from cast row). */
    data object Person : Route("person/{personId}") {
        const val ARG_PERSON_ID = "personId"
        fun route(personId: String): String =
            "person/${java.net.URLEncoder.encode(personId, "UTF-8")}"
    }

    /** Studio / network detail — profile + catalogue (tap-through from chip). */
    data object Studio : Route("studio/{studioSlug}") {
        const val ARG_STUDIO_SLUG = "studioSlug"
        fun route(slug: String): String =
            "studio/${java.net.URLEncoder.encode(slug, "UTF-8")}"
    }

    data object Player : Route("player/{itemId}?resume={resumePosSec}&live={live}&peer={peerId}") {
        const val ARG_ITEM_ID = "itemId"
        const val ARG_RESUME  = "resumePosSec"
        const val ARG_LIVE    = "live"
        const val ARG_PEER_ID = "peerId"

        /**
         * [live] = la navegación sabe que es un canal (se ahorra dos
         * peticiones al arrancar); [peerId] = item de un servidor amigo.
         */
        fun route(itemId: String, resumePosSec: Long = 0L, live: Boolean = false, peerId: String? = null): String =
            "player/$itemId?resume=$resumePosSec&live=$live" + (peerId?.let { "&peer=${enc(it)}" } ?: "")
    }
}

private fun enc(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")
