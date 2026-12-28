package com.alex.hubplay.ui.search

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.OnlineRail
import com.alex.hubplay.data.OnlineTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dónde se busca. Cada sitio va por su cuenta: el que tarda o falla no estorba a los demás. */
class SearchSources(
    val library:  suspend (String) -> List<Content>        = { emptyList() },
    val online:   suspend (String) -> List<OnlineTitle>    = { emptyList() },
    val friends:  suspend (String) -> List<Content.Shared> = { emptyList() },
    /** Todos los canales: se piden una vez y se filtran aquí. */
    val channels: suspend () -> List<LiveChannel>          = { emptyList() },
    /** Lo que se enseña antes de escribir. */
    val popular:  suspend () -> List<OnlineRail>           = { emptyList() },
)

/** Un solo buscador: biblioteca, online, amigos y canales. Cada parte aparece según llega. */
class SearchViewModel(
    private val sources: SearchSources,
    /** Donde se filtran los canales, que pueden ser miles. */
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val _ui = MutableStateFlow(SearchUiState())
    val ui: StateFlow<SearchUiState> = _ui.asStateFlow()

    private var searching: Job? = null
    private var channels: ChannelIndex? = null

    init {
        viewModelScope.launch {
            val rails = attempt("popular") { sources.popular() }.orEmpty()
            _ui.update { it.copy(popular = popularSections(rails)) }
        }
    }

    fun onQueryChange(text: String) {
        searching?.cancel()
        val query = text.trim()
        if (query.length < MIN_QUERY_LEN) {
            _ui.update { it.copy(query = text, found = null, isSearching = false, failed = false) }
            return
        }
        _ui.update { it.copy(query = text, isSearching = true) }
        searching = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            search(query)
        }
    }

    private suspend fun search(query: String) {
        // Lo de antes sigue a la vista hasta que llega la primera parte.
        var found = Found(query)
        var failures = 0
        fun show(next: Found) {
            found = next
            _ui.update { it.copy(found = next.sections(), failed = false) }
        }
        fun failed() { failures++ }
        coroutineScope {
            part({ sources.library(query) }, ::failed) { show(found.copy(library = it)) }
            part({ matchingChannels(query) }, ::failed) { show(found.copy(channels = it)) }
            part({ sources.friends(query) }, ::failed) { show(found.copy(friends = it)) }
            part({
                // Pregunta a cada add-on: solo cuando de verdad se ha parado de escribir.
                delay(ONLINE_EXTRA_MS)
                sources.online(query)
            }, ::failed) { show(found.copy(online = it)) }
        }
        _ui.update { it.copy(isSearching = false, failed = failures > 0 && it.found.isNullOrEmpty()) }
    }

    private fun <T> CoroutineScope.part(load: suspend () -> List<T>, onFail: () -> Unit, show: (List<T>) -> Unit) {
        launch {
            val items = attempt("search", load)
            if (items == null) onFail() else show(items)
        }
    }

    private suspend fun matchingChannels(query: String): List<Content.LiveChannel> {
        val index = channels ?: sources.channels().let { all ->
            withContext(compute) { ChannelIndex(all) }.also { channels = it }
        }
        return withContext(compute) { index.find(query) }
    }

    /** null si falla; cancelar no es fallar. */
    private suspend fun <T> attempt(what: String, load: suspend () -> T): T? =
        runCatching { load() }
            .onFailure {
                if (it is CancellationException) throw it
                Log.d(TAG, "$what: ${it.message}")
            }
            .getOrNull()

    companion object {
        private const val TAG = "SearchViewModel"
        private const val DEBOUNCE_MS = 300L
        private const val ONLINE_EXTRA_MS = 300L
        private const val MIN_QUERY_LEN = 2

        fun factory(sources: SearchSources) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SearchViewModel(sources) as T
        }
    }
}

@Immutable
data class SearchUiState(
    val query:       String              = "",
    /** null = sin buscar; vacía = no hay nada con ese texto. */
    val found:       List<SearchSection>? = null,
    val popular:     List<SearchSection> = emptyList(),
    /** Aún falta por contestar alguna parte. */
    val isSearching: Boolean             = false,
    val failed:      Boolean             = false,
)
