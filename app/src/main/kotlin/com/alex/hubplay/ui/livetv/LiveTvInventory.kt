package com.alex.hubplay.ui.livetv

import android.util.Log
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.LiveTvRepository
import com.alex.hubplay.data.attempt
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Todo lo que hace falta para pintar la lista de canales (la guía va aparte). */
internal data class LiveTvInventory(
    val channels:  List<LiveChannel> = emptyList(),
    val groups:    List<String>      = emptyList(),
    val favorites: Set<String>       = emptySet(),
    val recentIds: List<String>      = emptyList(),
)

/**
 * Canales, favoritos y recientes, todo a la vez. Los canales llegan
 * ya con el orden y los ocultos del usuario: no se reordenan aquí, y por eso
 * la otra tele de la casa los ve igual.
 */
internal suspend fun LiveTvRepository.fetchInventory(): LiveTvInventory = coroutineScope {
    val hubTvDef     = async { fetchHubTvChannels() }
    val channelsDef  = async { fetchAllChannels() }
    val favoritesDef = async { fetchFavoriteIds() }
    // Sin recientes solo falta ese filtro: no debe tumbar la pantalla.
    val recentsDef   = async {
        attempt { fetchRecentChannelIds() }
            .onFailure { Log.w("LiveTvInventory", "recientes: ${it.message}") }
            .getOrDefault(emptyList())
    }

    val channels = hubTvDef.await() + channelsDef.await().map { it.copy(groupName = normalizeGroup(it.groupName)) }
    LiveTvInventory(
        channels  = channels,
        // Salen de los propios canales: pedirlos aparte era una petición más
        // por lista, y traía categorías sin ningún canal a la vista.
        groups    = channels.map { it.groupName }.filter { it.isNotBlank() }.distinct(),
        favorites = favoritesDef.await(),
        recentIds = recentsDef.await(),
    )
}

/**
 * Visible spelling of a raw group name as it arrives from the
 * backend. Handles the two common shapes:
 *   - "Comedy;Public" → "Comedy" (XMLTV semicolon-joined)
 *   - "comedy"        → "Comedy" (title-cased)
 *   - "" / null       → ""       (filtered upstream)
 *
 * Title-casing is intentionally simple — non-ASCII letters keep
 * their first-letter uppercase, which is fine for Spanish /
 * Catalan / English alike.
 */
internal fun normalizeGroup(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val first = raw.split(';').firstOrNull()?.trim().orEmpty()
    if (first.isEmpty()) return ""
    return first.replaceFirstChar { c ->
        if (c.isLowerCase()) c.titlecase() else c.toString()
    }
}
