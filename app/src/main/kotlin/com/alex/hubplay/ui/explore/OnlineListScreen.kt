package com.alex.hubplay.ui.explore

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alex.hubplay.R
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlineRepository
import com.alex.hubplay.data.OnlineTitle
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.MediaCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** "Ver todo" de una lista de una fuente: páginas mientras el add-on dé más. */
class OnlineListViewModel(
    private val repository: OnlineRepository,
    private val list:       OnlineList?,
) : ViewModel() {

    private val _ui = MutableStateFlow(OnlineListUiState(title = list?.name.orEmpty(), isLoading = list != null))
    val ui: StateFlow<OnlineListUiState> = _ui.asStateFlow()

    private var next: Int? = 0

    init { loadMore() }

    fun loadMore() {
        val l = list ?: return
        val skip = next ?: return
        if (_ui.value.isLoadingMore) return
        _ui.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            runCatching { repository.listPage(l, skip = skip) }
                .onSuccess { page ->
                    next = page.next
                    _ui.update {
                        it.copy(items = (it.items + page.items).distinctBy { t -> t.key }, isLoading = false, isLoadingMore = false)
                    }
                }
                .onFailure { err ->
                    Log.w(TAG, "list ${l.key} skip=$skip failed: ${err.message}")
                    next = null
                    _ui.update { it.copy(isLoading = false, isLoadingMore = false) }
                }
        }
    }

    companion object {
        private const val TAG = "OnlineListViewModel"

        fun factory(repository: OnlineRepository, listKey: String) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                OnlineListViewModel(repository, repository.knownList(listKey)) as T
        }
    }
}

@Immutable
data class OnlineListUiState(
    val title:         String,
    val items:         List<OnlineTitle> = emptyList(),
    val isLoading:     Boolean = false,
    val isLoadingMore: Boolean = false,
)

@Composable
private fun TitleGrid(items: List<OnlineTitle>, onOpen: (OnlineTitle) -> Unit, onNearEnd: () -> Unit) {
    val local = stringResource(R.string.online_badge_local)
    val other = stringResource(R.string.online_badge_other_lang)
    val cards = remember(items, local, other) {
        items.distinctBy { it.key }.map { it to it.toContent(badgeOf(it, local, other)) }
    }
    LazyVerticalGrid(
        columns               = GridCells.Adaptive(minSize = 150.dp),
        contentPadding        = PaddingValues(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement   = Arrangement.spacedBy(14.dp),
        modifier              = Modifier.fillMaxSize(),
    ) {
        items(cards, key = { it.first.key }) { (title, card) ->
            if (title.key == cards.lastOrNull()?.first?.key) {
                LaunchedEffect(title.key) { onNearEnd() }
            }
            MediaCard(item = card, style = CardStyle.Portrait, onFocused = {}, onClick = { onOpen(title) })
        }
    }
}

@Composable
fun OnlineListScreen(viewModel: OnlineListViewModel, onOpenTitle: (OnlineTitle) -> Unit) {
    val ui by viewModel.ui.collectAsState()
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text       = ui.title,
            style      = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color      = MaterialTheme.colorScheme.onBackground,
            modifier   = Modifier.padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 8.dp),
        )
        when {
            ui.isLoading       -> Centered { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
            ui.items.isEmpty() -> Note(stringResource(R.string.explore_list_empty))
            else               -> TitleGrid(ui.items, onOpenTitle, onNearEnd = viewModel::loadMore)
        }
    }
}
