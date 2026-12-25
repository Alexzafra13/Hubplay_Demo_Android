package com.alex.hubplay.ui.home

import android.util.Log
import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.data.attempt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class TrailerInfo(
    val itemId: String,
    val key:    String,
    val site:   String,
)

/** El tráiler de lo que tiene el foco en Inicio, preguntado una vez por título. */
internal class HomeTrailers(private val repository: HomeRepository) {

    private val _info = MutableStateFlow<TrailerInfo?>(null)
    val info: StateFlow<TrailerInfo?> = _info.asStateFlow()

    /** Lo ya preguntado; con valor null, que no tiene. */
    private val known = mutableMapOf<String, TrailerInfo?>()

    suspend fun show(item: Content?) {
        // Solo películas y series tienen. Los de un amigo no tienen ficha en
        // nuestro servidor (`/items/{id}` daría 404).
        if (item !is Content.Movie && item !is Content.Series) {
            _info.value = null
            return
        }
        if (item.id !in known) {
            _info.value = null
            attempt { repository.fetchItemDetail(item.id).trailer() }
                .onSuccess { known[item.id] = it }
                // Un corte no dice que no tenga: se vuelve a pedir al enfocarla.
                .onFailure { Log.w("HomeTrailers", "${item.id}: ${it.message}") }
        }
        _info.value = known[item.id]
    }

    private fun Content.trailer(): TrailerInfo? {
        val (key, site) = when (this) {
            is Content.Movie  -> trailerKey to trailerSite
            is Content.Series -> trailerKey to trailerSite
            else              -> null to null
        }
        return if (key != null && site != null) TrailerInfo(id, key, site) else null
    }
}
