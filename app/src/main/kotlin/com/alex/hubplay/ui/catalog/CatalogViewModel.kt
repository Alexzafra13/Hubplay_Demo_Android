package com.alex.hubplay.ui.catalog

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.ui.friendlyError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Drives the Películas / Series screens with offset-based pagination.
 *
 * The initial load fetches [PAGE_SIZE] items; scrolling near the bottom
 * of the grid triggers [loadMore] which appends the next page. The grid
 * grows until the backend returns an empty page (end of catalogue) or an
 * error occurs.
 */
class CatalogViewModel(
    private val repository: HomeRepository,
    private val source:     Source,
) : ViewModel() {

    enum class Source { Movies, Series }

    private val type = when (source) {
        Source.Movies -> "movie"
        Source.Series -> "series"
    }

    private val _ui = MutableStateFlow(CatalogUiState(isLoading = true))
    val ui: StateFlow<CatalogUiState> = _ui.asStateFlow()

    private var currentOffset = 0
    private var hasMore = true

    init { load() }

    fun load() {
        currentOffset = 0
        hasMore = true
        _ui.value = CatalogUiState(isLoading = true)
        viewModelScope.launch {
            runCatching {
                repository.fetchCatalogue(
                    type      = type,
                    limit     = PAGE_SIZE,
                    offset    = 0,
                    sortBy    = SORT_BY,
                    sortOrder = SORT_ORDER,
                )
            }.onSuccess { items ->
                currentOffset = items.size
                // Solo una página vacía marca el final: el servidor puede
                // devolver menos de lo pedido (tope de `limit`) sin ser la última.
                hasMore = items.isNotEmpty()
                _ui.value = CatalogUiState(isLoading = false, items = items, canLoadMore = hasMore)
            }.onFailure { err ->
                Log.w(TAG, "load($source) failed", err)
                _ui.value = CatalogUiState(
                    isLoading = false,
                    error = friendlyError(err, "No se pudo cargar el contenido"),
                )
            }
        }
    }

    fun loadMore() {
        if (!hasMore || _ui.value.isLoadingMore || _ui.value.isLoading) return
        _ui.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            runCatching {
                repository.fetchCatalogue(
                    type      = type,
                    limit     = PAGE_SIZE,
                    offset    = currentOffset,
                    sortBy    = SORT_BY,
                    sortOrder = SORT_ORDER,
                )
            }.onSuccess { newItems ->
                currentOffset += newItems.size
                hasMore = newItems.isNotEmpty()
                _ui.update {
                    it.copy(
                        // La rejilla usa `id` como key: un duplicado entre
                        // páginas (ítem que cambia de posición mientras
                        // paginamos) abortaría el proceso.
                        items = (it.items + newItems).distinctBy { item -> item.id },
                        isLoadingMore = false,
                        canLoadMore = hasMore,
                    )
                }
            }.onFailure { err ->
                Log.w(TAG, "loadMore($source, offset=$currentOffset) failed", err)
                _ui.update { it.copy(isLoadingMore = false) }
            }
        }
    }

    companion object {
        private const val TAG = "CatalogViewModel"
        private const val PAGE_SIZE = 120

        // Orden alfabético: el paso rápido (mantener ↑/↓) enseña la letra
        // por la que vas, y eso solo tiene sentido si la rejilla va de la A
        // a la Z. Antes era "añadido recientemente", que ya tiene su rail en
        // Inicio.
        private const val SORT_BY    = "sort_title"
        private const val SORT_ORDER = "asc"

        fun factory(repository: HomeRepository, source: Source) =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return CatalogViewModel(repository, source) as T
                }
            }
    }
}

@androidx.compose.runtime.Immutable
data class CatalogUiState(
    val isLoading:     Boolean         = false,
    val isLoadingMore: Boolean         = false,
    val canLoadMore:   Boolean         = false,
    val items:         List<Content>   = emptyList(),
    val error:         String?         = null,
)
