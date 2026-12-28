package com.alex.hubplay.ui.collections

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.CollectionDetail
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.ui.components.BackPill
import com.alex.hubplay.ui.components.CenteredSpinner
import com.alex.hubplay.ui.components.ErrorState
import com.alex.hubplay.ui.components.HeroMeta
import com.alex.hubplay.ui.components.SIDEBAR_WIDTH
import com.alex.hubplay.ui.components.StageBackdrop
import com.alex.hubplay.ui.components.StageInfo
import com.alex.hubplay.ui.components.StageName
import com.alex.hubplay.ui.components.StageText
import com.alex.hubplay.ui.home.components.CardStyle
import com.alex.hubplay.ui.home.components.HomeRail

/** Una saga: la película que tiene el foco llena la pantalla y debajo van todas, por orden de estreno. */
@Composable
fun CollectionDetailScreen(
    viewModel: CollectionDetailViewModel,
    onOpenItem: (String, MediaKind) -> Unit,
    onBack:    () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val detail = ui.detail
    val error = ui.error
    when {
        detail != null -> Saga(detail, onOpenItem)
        error != null  -> ErrorBanner(message = error, onRetry = viewModel::load, onBack = onBack)
        else           -> CenteredSpinner()
    }
}

@Composable
private fun Saga(detail: CollectionDetail, onOpenItem: (String, MediaKind) -> Unit) {
    // Al volver de una ficha, en la película que se abrió.
    var focusedId by rememberSaveable { mutableStateOf<String?>(null) }
    val startId = remember { focusedId }
    val current = detail.items.firstOrNull { it.id == focusedId } ?: detail.items.firstOrNull()
    val rail = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rail.requestFocus() }
    }
    Box(Modifier.fillMaxSize()) {
        StageBackdrop(current?.backdropUrl ?: detail.backdropUrl)
        Column(Modifier.fillMaxSize().padding(start = SIDEBAR_WIDTH, bottom = 16.dp)) {
            StageName(detail.name, logoUrl = null, modifier = Modifier.padding(start = EDGE, top = 28.dp))
            StageInfo(current?.let { stageText(it, detail) }, Modifier.weight(1f).padding(start = EDGE, bottom = 6.dp))
            HomeRail(
                title                = pluralStringResource(R.plurals.collection_movie_count, detail.items.size, detail.items.size),
                items                = detail.items,
                style                = CardStyle.PosterCompact,
                onFocused            = { focusedId = it.id },
                onClick              = { onOpenItem(it.id, it.kind) },
                initialFocusedItemId = startId,
                railFocusRequester   = rail,
            )
        }
    }
}

/** Título, "1977 · 121 min · ★ 8,2" y su sinopsis (o la de la saga, si no tiene). */
@Composable
private fun stageText(item: Content, saga: CollectionDetail): StageText {
    val movie = item as? Content.Movie
    val minutes = (movie?.durationSec ?: 0L) / SECONDS_PER_MINUTE
    return StageText(
        id       = item.id,
        title    = item.title,
        meta     = listOfNotNull(
            item.year?.let { HeroMeta(it.toString()) },
            minutes.takeIf { it > 0 }?.let { HeroMeta(stringResource(R.string.series_episode_duration_short, it)) },
            item.rating?.let { HeroMeta("★ ${"%.1f".format(it)}", accent = true) },
            if (movie?.watched == true) HeroMeta(stringResource(R.string.series_episode_watched)) else null,
        ),
        overview = item.overview?.takeIf { it.isNotBlank() } ?: saga.overview,
    )
}

/** El mismo margen que el contenido de las filas. */
private val EDGE = 24.dp
private const val SECONDS_PER_MINUTE = 60

@Composable
private fun ErrorBanner(message: String, onRetry: () -> Unit, onBack: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = 20.dp)) {
            BackPill(onBack = onBack)
        }
        ErrorState(message, onRetry)
    }
}

