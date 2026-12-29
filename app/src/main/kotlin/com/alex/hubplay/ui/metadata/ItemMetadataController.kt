package com.alex.hubplay.ui.metadata

import com.alex.hubplay.data.HomeRepository
import com.alex.hubplay.data.IdentifyCandidate
import com.alex.hubplay.ui.friendlyError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

/** Diálogo "Identificar" abierto, con su búsqueda. */
@androidx.compose.runtime.Immutable
data class IdentifyState(
    val query:      String                  = "",
    val year:       Int?                    = null,
    val candidates: List<IdentifyCandidate> = emptyList(),
    val loading:    Boolean                 = false,
    val applying:   Boolean                 = false,
    val error:      String?                 = null,
)

/** Estado de las herramientas de metadatos de una ficha (Detalle / Series). */
@androidx.compose.runtime.Immutable
data class MetadataToolsState(
    /** El usuario puede editar metadatos (admin o `can_edit_metadata`). */
    val canEditMetadata: Boolean        = false,
    /** El usuario puede cambiar carátula, fondo y logo. */
    val canChangeArtwork: Boolean       = false,
    /** El usuario puede mandar películas a la papelera. */
    val canDelete:       Boolean        = false,
    /** Se ha borrado: la ficha se cierra. */
    val deleted:         Boolean        = false,
    /** Menú ⋮ de la ficha. */
    val menuOpen:        Boolean        = false,
    /** "Cambiar imágenes" abierto. `null` = cerrado. */
    val artwork:         ArtworkState?  = null,
    /** Diálogo "Identificar" abierto. `null` = cerrado. */
    val identify:        IdentifyState? = null,
    /** Aviso transitorio (Toast). La pantalla lo limpia al mostrarlo. */
    val notice:          String?        = null,
) {
    /** Hay algo que ofrecer en ⋮. */
    val hasMenu: Boolean get() = canEditMetadata || canChangeArtwork

    /** Hay algo abierto encima de la ficha. */
    val isOpen: Boolean get() = menuOpen || identify != null || artwork != null
}

/**
 * Permiso de metadatos + "Actualizar metadatos" + "Identificar" contra
 * TMDb para un item. Lo comparten los ViewModels de Detalle y Series
 * (mismo diálogo, mismos endpoints); [onItemChanged] recarga la ficha
 * cuando el servidor ha reescrito los metadatos.
 */
class ItemMetadataController(
    private val scope:         CoroutineScope,
    private val repository:    HomeRepository,
    private val itemId:        String,
    private val onItemChanged: () -> Unit,
) {
    private val _state = MutableStateFlow(MetadataToolsState())
    val state: StateFlow<MetadataToolsState> = _state.asStateFlow()

    val artwork: ArtworkController? =
        repository.artwork?.let { ArtworkController(scope, it, itemId, _state, onItemChanged) }

    fun openMenu() = _state.update { it.copy(menuOpen = true) }

    fun closeMenu() = _state.update { it.copy(menuOpen = false) }

    /** Falla en silencio: sin permiso confirmado, ⋮ no se enseña. */
    fun loadPermissions() {
        scope.launch {
            runCatching { repository.fetchCanEditMetadata() }
                .onSuccess { can -> _state.update { it.copy(canEditMetadata = can) } }
            repository.trash?.let { trash ->
                runCatching { trash.available() }.onSuccess { can -> _state.update { it.copy(canDelete = can) } }
            }
            if (artwork == null) return@launch
            runCatching { repository.fetchCanChangeArtwork() }
                .onSuccess { can -> _state.update { it.copy(canChangeArtwork = can) } }
        }
    }

    fun refreshMetadata() {
        closeMenu()
        scope.launch {
            runCatching { repository.refreshItemMetadata(itemId) }
                .onSuccess {
                    _state.update { it.copy(notice = "Metadatos actualizados") }
                    onItemChanged()
                }
                .onFailure { err ->
                    _state.update { it.copy(notice = friendlyError(err, "No se pudieron actualizar los metadatos")) }
                }
        }
    }

    /** Manda la película a la papelera del servidor. La pantalla ya lo ha preguntado dos veces. */
    fun delete() {
        val trash = repository.trash ?: return
        if (!_state.value.menuOpen) return // ya se ha pedido
        closeMenu()
        scope.launch {
            runCatching { trash.delete(itemId) }
                .onSuccess { _state.update { it.copy(deleted = true, notice = "Película enviada a la papelera") } }
                .onFailure { err ->
                    val readOnly = (err as? HttpException)?.code() == HTTP_CONFLICT
                    _state.update {
                        it.copy(
                            notice = if (readOnly) {
                                "El servidor no puede mover el archivo: su carpeta es de solo lectura o se está usando"
                            } else {
                                friendlyError(err, "No se pudo borrar la película")
                            },
                        )
                    }
                }
        }
    }

    /** Abre el diálogo sembrado con el título y año actuales del item. */
    fun openIdentify(title: String, year: Int?) = searchCandidates(query = identifyQuery(title), year = year)

    fun searchCandidates(query: String, year: Int?) {
        _state.update { it.copy(menuOpen = false, identify = IdentifyState(query = query, year = year, loading = true)) }
        scope.launch {
            runCatching { repository.fetchIdentifyCandidates(itemId, query, year) }
                .onSuccess { list -> updateIdentify { it.copy(candidates = list, loading = false) } }
                .onFailure { err ->
                    updateIdentify { it.copy(loading = false, error = friendlyError(err, "No se pudo buscar en TMDb")) }
                }
        }
    }

    fun applyIdentify(externalId: String) {
        updateIdentify { it.copy(applying = true, error = null) }
        scope.launch {
            runCatching { repository.identifyItem(itemId, externalId) }
                .onSuccess {
                    _state.update { it.copy(identify = null, notice = "Ficha actualizada") }
                    onItemChanged()
                }
                .onFailure { err ->
                    updateIdentify { it.copy(applying = false, error = friendlyError(err, "No se pudo aplicar")) }
                }
        }
    }

    fun closeIdentify() { _state.update { it.copy(identify = null) } }

    fun clearNotice() { _state.update { it.copy(notice = null) } }

    private fun updateIdentify(transform: (IdentifyState) -> IdentifyState) {
        _state.update { st -> st.identify?.let { st.copy(identify = transform(it)) } ?: st }
    }
}

/**
 * Título con el que se siembra la búsqueda en TMDb. Un item sin identificar
 * suele llevar el año del nombre de carpeta ("The Mandalorian (2019)",
 * "Bumblebee - 2018"); TMDb no encuentra nada con ese sufijo y el año ya
 * va en su propio campo. Solo se quita si va entre paréntesis/corchetes o
 * tras un guion: un número suelto puede ser parte del título ("Blade
 * Runner 2049"). Si al quitarlo no queda nada, se deja tal cual.
 */
fun identifyQuery(title: String): String =
    title.replace(TRAILING_YEAR, "").trim().ifEmpty { title.trim() }

private const val HTTP_CONFLICT = 409

private val TRAILING_YEAR = Regex("""\s*(\((19|20)\d{2}\)|\[(19|20)\d{2}]|[\-–:]\s*(19|20)\d{2})\s*$""")
