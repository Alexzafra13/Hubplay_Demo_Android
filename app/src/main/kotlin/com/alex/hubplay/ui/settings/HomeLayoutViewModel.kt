package com.alex.hubplay.ui.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.HomeOnline
import com.alex.hubplay.data.HomeRow
import com.alex.hubplay.data.HomeRowId
import com.alex.hubplay.data.HomeRowsRepository
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.homeRows
import com.alex.hubplay.ui.friendlyError
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Ajustes → Inicio: qué filas salen y en qué orden, por perfil y compartido
 * con la web. Cada cambio se ve al instante y se guarda detrás; si falla,
 * vuelve a lo último guardado.
 */
class HomeLayoutViewModel(
    private val repository: HomeRowsRepository,
    /** Las listas de los add-ons, que también son filas; null si no contestan. */
    private val lists:      suspend () -> List<OnlineList>?,
) : ViewModel() {

    private val _ui = MutableStateFlow(HomeLayoutUiState())
    val ui: StateFlow<HomeLayoutUiState> = _ui.asStateFlow()

    private var saved: List<HomeRow> = emptyList()
    private val saving = Mutex()

    init { load() }

    fun load() {
        _ui.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val online = async { runCatching { lists() }.getOrNull() }
            runCatching { repository.load() }
                .onSuccess { prefs ->
                    val known = online.await()
                    saved = homeRows(prefs.rows, known)
                    _ui.value = HomeLayoutUiState(rows = saved, lists = known, isLoading = false)
                }
                .onFailure { err ->
                    _ui.update { it.copy(isLoading = false, error = friendlyError(err, "No se pudo cargar la configuración")) }
                }
        }
    }

    fun toggle(id: String) = change { rows -> rows.map { if (it.id == id) it.copy(visible = !it.visible) else it } }

    /** Sube (`-1`) o baja (`1`) una fila un puesto; en los extremos no hace nada. */
    fun move(id: String, by: Int) = change { rows ->
        val from = rows.indexOfFirst { it.id == id }
        val to = from + by
        if (from < 0 || to !in rows.indices) rows else rows.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun clearError() = _ui.update { it.copy(error = null) }

    private fun change(transform: (List<HomeRow>) -> List<HomeRow>) {
        val before = _ui.value.rows
        val next = transform(before)
        if (next == before) return
        _ui.update { it.copy(rows = next, error = null) }
        viewModelScope.launch {
            // De uno en uno y saltando los que ya han cambiado: al mover una fila
            // varios puestos solo cuenta el último.
            saving.withLock {
                if (_ui.value.rows != next) return@withLock
                // Salir de la pantalla no corta un guardado a medias.
                runCatching { withContext(NonCancellable) { repository.save(next) } }
                    .onSuccess { saved = next }
                    .onFailure { err -> _ui.update { it.copy(rows = saved, error = friendlyError(err, "No se pudo guardar")) } }
            }
        }
    }

    companion object {
        fun factory(repository: HomeRowsRepository, online: OnlineRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                HomeLayoutViewModel(repository, lists = { online.home().lists }) as T
        }
    }
}

@Immutable
data class HomeLayoutUiState(
    val rows:      List<HomeRow>     = emptyList(),
    /** null = no se sabe qué hay en los add-ons. */
    val lists:     List<OnlineList>? = null,
    val isLoading: Boolean           = true,
    val error:     String?           = null,
) {
    /** La lista de un add-on que es esa fila, si lo es. */
    fun listOf(row: HomeRow): OnlineList? =
        if (row.id.startsWith(HomeRowId.LIST_PREFIX)) HomeOnline(lists = lists).shown(row.id) else null

    /** Cine y Plataformas, sin clave de TMDb en el servidor, no tienen nada que enseñar. */
    fun isEmpty(row: HomeRow): Boolean = lists != null && row.id in NEEDS_LISTS && HomeOnline(lists = lists).shown(row.id) == null

    private companion object {
        val NEEDS_LISTS = setOf(HomeRowId.CINEMA, HomeRowId.PLATFORMS)
    }
}
