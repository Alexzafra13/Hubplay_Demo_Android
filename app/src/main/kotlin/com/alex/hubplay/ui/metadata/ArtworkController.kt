package com.alex.hubplay.ui.metadata

import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.Artwork
import com.alex.hubplay.data.ArtworkKind
import com.alex.hubplay.data.ArtworkSource
import com.alex.hubplay.ui.friendlyError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** "Cambiar imágenes" abierto. */
@Immutable
data class ArtworkState(
    val kind:      ArtworkKind   = ArtworkKind.Poster,
    val saved:     List<Artwork> = emptyList(),
    val available: List<Artwork> = emptyList(),
    val loading:   Boolean       = true,
    /** Guardando un cambio: no se acepta otro. */
    val busy:      Boolean       = false,
    val error:     String?       = null,
) {
    /** Las del tipo elegido: la que se usa, las guardadas y las demás. */
    val shown: List<Artwork> = (saved + available).filter { it.kind == kind }
}

/** Imágenes de un título. Escribe en el estado de [ItemMetadataController]. */
class ArtworkController(
    private val scope:         CoroutineScope,
    private val source:        ArtworkSource,
    private val itemId:        String,
    private val state:         MutableStateFlow<MetadataToolsState>,
    private val onItemChanged: () -> Unit,
) {
    fun open() {
        state.update { it.copy(menuOpen = false, artwork = ArtworkState()) }
        scope.launch {
            runCatching {
                coroutineScope {
                    val saved = async { source.saved(itemId) }
                    val available = async { source.available(itemId) }
                    saved.await() to available.await()
                }
            }
                .onSuccess { (saved, available) ->
                    updateArtwork { it.copy(saved = saved, available = available, loading = false) }
                }
                .onFailure { err ->
                    updateArtwork { it.copy(loading = false, error = friendlyError(err, "No se pudieron cargar las imágenes")) }
                }
        }
    }

    fun show(kind: ArtworkKind) = updateArtwork { it.copy(kind = kind) }

    fun close() = state.update { it.copy(artwork = null) }

    fun use(artwork: Artwork) = change("Imagen cambiada") {
        val saved = artwork.savedId
        if (saved == null) source.select(itemId, artwork) else source.use(itemId, saved)
    }

    /** La que se está usando no se borra: el título se quedaría sin imagen. */
    fun delete(artwork: Artwork) {
        val saved = artwork.savedId ?: return
        if (artwork.inUse) return
        change("Imagen borrada") { source.delete(itemId, saved) }
    }

    private fun change(done: String, action: suspend () -> Unit) {
        val now = state.value.artwork ?: return
        if (now.busy) return
        updateArtwork { it.copy(busy = true) }
        scope.launch {
            runCatching {
                action()
                source.saved(itemId)
            }
                .onSuccess { saved ->
                    updateArtwork { it.copy(saved = saved, busy = false) }
                    state.update { it.copy(notice = done) }
                    onItemChanged()
                }
                .onFailure { err ->
                    updateArtwork { it.copy(busy = false) }
                    state.update { it.copy(notice = friendlyError(err, "No se pudo cambiar la imagen")) }
                }
        }
    }

    private fun updateArtwork(transform: (ArtworkState) -> ArtworkState) =
        state.update { st -> st.artwork?.let { st.copy(artwork = transform(it)) } ?: st }
}
