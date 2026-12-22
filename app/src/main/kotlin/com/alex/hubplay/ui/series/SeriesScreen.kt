package com.alex.hubplay.ui.series

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.HoldTrailerWhileLoading
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.ui.components.HeroActions
import com.alex.hubplay.ui.components.HeroCta
import com.alex.hubplay.ui.components.HeroCtas
import com.alex.hubplay.ui.components.HeroDetailConfig
import com.alex.hubplay.ui.components.HeroDetailScaffold
import com.alex.hubplay.ui.components.HeroHeader
import com.alex.hubplay.ui.components.HeroMeta
import com.alex.hubplay.ui.components.HeroMetaRow
import com.alex.hubplay.ui.components.HeroNav
import com.alex.hubplay.ui.components.HeroRails
import com.alex.hubplay.ui.components.HeroToggles
import com.alex.hubplay.ui.components.IdentifyOverlay
import com.alex.hubplay.ui.metadata.MetadataToolsState

/**
 * Series detail surface — Netflix-style two-view flow:
 *
 *   1. SeriesHeroFull (initial)  → fullscreen cinematic landing with
 *      backdrop, brand mark, logo/title, info, synopsis and two
 *      vertical CTAs (Reproducir + Episodios).
 *   2. SeriesEpisodesPanel (after Episodios) → split layout with the
 *      seasons/sections selector on the left and a vertical episode
 *      list on the right.
 *
 * The hero ↔ episodes toggle lives entirely in this Composable so we
 * don't burn a new nav route on what is really one screen with two
 * presentations of the same data.
 */
@Composable
fun SeriesScreen(
    viewModel:     SeriesViewModel,
    onPlayEpisode: (itemId: String, resumePosSec: Long) -> Unit,
    onBack:        () -> Unit,
    onOpenPerson:  (personId: String) -> Unit = {},
    onOpenItem:    (itemId: String, kind: MediaKind) -> Unit = { _, _ -> },
    onOpenStudio:  (studioSlug: String) -> Unit = {},
    onOpenCollection: (collectionId: String) -> Unit = {},
) {
    val ui by viewModel.ui.collectAsState()
    val tools by viewModel.toolsState.collectAsState()
    // Saveable: al volver del reproductor se sigue en la lista de episodios.
    var showEpisodes by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(Unit) { viewModel.refresh() }

    LaunchedEffect(tools.notice) {
        val notice = tools.notice ?: return@LaunchedEffect
        Toast.makeText(context, notice, Toast.LENGTH_SHORT).show()
        viewModel.tools.clearNotice()
    }

    HoldTrailerWhileLoading(loading = ui.data?.series == null && ui.error == null)

    Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
        val data = ui.data
        when {
            ui.isLoading && data == null -> CenteredSpinner()
            ui.error != null             -> ErrorBanner(
                message = ui.error!!,
                onRetry = viewModel::load,
            )
            data != null                 -> {
                if (showEpisodes) {
                    SeriesEpisodesPanel(
                        data           = data,
                        onSelectSeason = viewModel::selectSeason,
                        onPlayEpisode  = onPlayEpisode,
                        onBack         = { showEpisodes = false },
                    )
                } else {
                    SeriesHero(
                        data      = data,
                        related   = ui.related,
                        tools     = tools,
                        viewModel = viewModel,
                        callbacks = SeriesHeroCallbacks(
                            onPlayEpisode  = onPlayEpisode,
                            onShowEpisodes = { showEpisodes = true },
                            onBack         = onBack,
                        ),
                        nav       = remember(onOpenCollection, onOpenStudio, onOpenPerson, onOpenItem) {
                            HeroNav(
                                onOpenCollection = onOpenCollection,
                                onOpenStudio     = onOpenStudio,
                                onOpenPerson     = onOpenPerson,
                                onOpenItem       = onOpenItem,
                            )
                        },
                    )
                }
                tools.identify?.let { state ->
                    IdentifyOverlay(
                        state     = state,
                        onSearch  = viewModel.tools::searchCandidates,
                        onPick    = viewModel.tools::applyIdentify,
                        onRefresh = {
                            viewModel.tools.closeIdentify()
                            viewModel.tools.refreshMetadata()
                        },
                        onDismiss = viewModel.tools::closeIdentify,
                    )
                }
            }
        }
    }
}

/** Callbacks del hero de serie que no son navegación a otra ficha. */
@Immutable
private class SeriesHeroCallbacks(
    val onPlayEpisode:  (String, Long) -> Unit,
    val onShowEpisodes: () -> Unit,
    val onBack:         () -> Unit,
)

/**
 * Hero de serie sobre la ficha compartida ([HeroDetailScaffold]): mismo
 * póster + Reproducir + Episodios + iconos, sinopsis con "Ver más",
 * reparto y "más como esto", vista previa con el tráiler. Sin toggle de
 * visto (marcar una serie entera no tiene endpoint dedicado).
 */
@Composable
private fun SeriesHero(
    data:      SeriesData,
    related:   List<Content>,
    tools:     MetadataToolsState,
    viewModel: SeriesViewModel,
    callbacks: SeriesHeroCallbacks,
    nav:       HeroNav,
) {
    val series = data.series ?: return
    val resume = data.resume
    val config = HeroDetailConfig(
        item    = series,
        header  = HeroHeader(
            sectionLabel = stringResource(R.string.series_section_label),
            meta         = {
                SeriesMetaRow(
                    item         = series,
                    seasonsCount = data.seasons.size,
                    episodeCount = data.episodesBySeasonId.values.sumOf { it.size },
                )
            },
        ),
        ctas    = HeroCtas(
            play = HeroCta(
                label   = resume.playLabel ?: stringResource(R.string.series_play_empty),
                icon    = Icons.Default.PlayArrow,
                enabled = resume.episodeId != null,
                onClick = { resume.episodeId?.let { callbacks.onPlayEpisode(it, resume.resumeSec) } },
            ),
            secondary = HeroCta(
                label   = stringResource(R.string.series_episodes_action),
                icon    = Icons.Default.VideoLibrary,
                onClick = callbacks.onShowEpisodes,
            ),
        ),
        toggles = HeroToggles(showWatched = false, canEditMetadata = tools.canEditMetadata),
        actions = HeroActions(
            onBack           = callbacks.onBack,
            onToggleFavorite = viewModel::toggleFavorite,
            onToggleWatched  = null,
            onIdentify       = { viewModel.tools.openIdentify(series.title, series.year) },
        ),
        nav     = nav,
    )
    HeroDetailScaffold(
        config     = config,
        rails      = HeroRails(people = series.people, related = related),
        dialogOpen = tools.identify != null,
    )
}

/**
 * Inline metadata strip. Shows `year · {N temporadas | N episodios} ·
 * ★ rating`. Picks "temporadas" when the series has more than
 * one season (then a generic episode count would be ambiguous — which
 * season?) and "episodios" when it's a one-season series (where the
 * count IS meaningful).
 *
 * Sin géneros: en la ficha van en su propia línea y en el panel estrecho de
 * episodios no caben.
 */
@Composable
internal fun SeriesMetaRow(
    item:         Content.Series?,
    seasonsCount: Int,
    episodeCount: Int,
) {
    if (item == null) return
    val countLabel: String? = when {
        seasonsCount > 1                      -> stringResource(R.string.series_seasons_count, seasonsCount)
        seasonsCount == 1 && episodeCount > 0 -> stringResource(R.string.series_episodes_count, episodeCount)
        else                                  -> null
    }
    // Un solo Text (ver HeroMetaRow): cada dato como nodo propio pesaba en
    // el primer frame de la ficha.
    val parts = buildList {
        item.year?.let { add(HeroMeta(it.toString())) }
        countLabel?.let { add(HeroMeta(it)) }
        item.rating?.let { add(HeroMeta("★ ${"%.1f".format(it)}", accent = true)) }
    }
    HeroMetaRow(parts)
}

// ─── Shared bits ────────────────────────────────────────────────────────────

@Composable
private fun CenteredSpinner() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ErrorBanner(message: String, onRetry: () -> Unit) {
    Column(
        modifier              = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement   = Arrangement.Center,
        horizontalAlignment   = Alignment.CenterHorizontally,
    ) {
        Text(
            text      = message,
            style     = MaterialTheme.typography.bodyLarge,
            color     = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
    }
}

