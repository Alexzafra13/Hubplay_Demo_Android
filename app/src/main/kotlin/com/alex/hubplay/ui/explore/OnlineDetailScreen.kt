package com.alex.hubplay.ui.explore

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.OnlineMeta
import com.alex.hubplay.data.OnlinePlayRequest
import com.alex.hubplay.data.OnlineTitle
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
import com.alex.hubplay.ui.components.resumeLabel
import com.alex.hubplay.ui.series.SeriesEpisodesPanel

/**
 * Ficha de un título online, con el mismo hero que las fichas propias
 * ([HeroDetailScaffold]): fondo, logo, tráiler de TMDb en el idioma de la
 * app, reparto con foto y relacionadas. Una serie abre el panel de
 * temporadas y episodios de las series propias.
 */
@Composable
fun OnlineDetailScreen(
    viewModel:   OnlineDetailViewModel,
    onPlay:      (OnlinePlayRequest) -> Unit,
    onOpenTitle: (OnlineTitle) -> Unit,
    onBack:      () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    LaunchedEffect(Unit) { viewModel.refreshProgress() }

    val meta = ui.meta
    when {
        ui.isLoading && meta == null -> Centered { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
        meta == null                 -> Note(stringResource(R.string.online_not_found))
        meta.title.isSeries          -> OnlineSeriesDetail(ui, meta, viewModel, onPlay, onOpenTitle, onBack)
        else                         -> {
            val resume = ui.movieResumeSec
            val playLabel = if (resume > 0) resumeLabel(resume) else stringResource(R.string.online_play)
            OnlineHero(
                meta        = meta,
                ctas        = HeroCtas(
                    play      = HeroCta(playLabel, Icons.Default.PlayArrow, onClick = {
                        viewModel.movieRequest(resume)?.let(onPlay)
                    }),
                    secondary = HeroCta(stringResource(R.string.online_from_start), Icons.Default.Replay, onClick = {
                        viewModel.movieRequest(0L)?.let(onPlay)
                    }).takeIf { resume > 0 },
                ),
                onOpenTitle = onOpenTitle,
                onBack      = onBack,
            )
        }
    }
}

@Composable
private fun OnlineSeriesDetail(
    ui:          OnlineDetailUiState,
    meta:        OnlineMeta,
    viewModel:   OnlineDetailViewModel,
    onPlay:      (OnlinePlayRequest) -> Unit,
    onOpenTitle: (OnlineTitle) -> Unit,
    onBack:      () -> Unit,
) {
    var showEpisodes by rememberSaveable { mutableStateOf(false) }
    val specials = stringResource(R.string.online_specials)
    val seasonFormat = stringResource(R.string.online_season)
    val data = remember(ui, specials, seasonFormat) {
        ui.seriesData { n -> if (n == 0) specials else seasonFormat.format(n) }
    } ?: return
    val playEpisode: (String, Long) -> Unit = { id, resume -> viewModel.episodeRequest(id, resume)?.let(onPlay) }
    if (showEpisodes) {
        SeriesEpisodesPanel(
            data           = data,
            onSelectSeason = viewModel::selectSeason,
            onPlayEpisode  = playEpisode,
            onBack         = { showEpisodes = false },
        )
        return
    }
    val resume = data.resume
    OnlineHero(
        meta        = meta,
        ctas        = HeroCtas(
            play      = HeroCta(
                label   = resume.playLabel ?: stringResource(R.string.online_no_episodes),
                icon    = Icons.Default.PlayArrow,
                enabled = resume.episodeId != null,
                onClick = { resume.episodeId?.let { playEpisode(it, resume.resumeSec) } },
            ),
            secondary = HeroCta(
                label   = stringResource(R.string.online_episodes),
                icon    = Icons.Default.VideoLibrary,
                onClick = { showEpisodes = true },
            ).takeIf { data.seasons.isNotEmpty() },
        ),
        onOpenTitle = onOpenTitle,
        onBack      = onBack,
    )
}

@Composable
private fun OnlineHero(
    meta:        OnlineMeta,
    ctas:        HeroCtas,
    onOpenTitle: (OnlineTitle) -> Unit,
    onBack:      () -> Unit,
) {
    val local = stringResource(R.string.online_badge_local)
    val other = stringResource(R.string.online_badge_other_lang)
    val item = remember(meta) { meta.asContent() }
    val related = remember(meta, local, other) { meta.related.map { it.toContent(badgeOf(it, local, other)) } }
    val relatedByKey = remember(meta) { meta.related.associateBy { it.key } }
    val config = HeroDetailConfig(
        item    = item,
        header  = HeroHeader(sectionLabel = stringResource(R.string.online_section), meta = { OnlineMetaRow(meta) }),
        ctas    = ctas,
        toggles = HeroToggles(showWatched = false, canEditMetadata = false, showFavorite = false),
        actions = HeroActions(
            onBack           = onBack,
            onToggleFavorite = {},
            onToggleWatched  = null,
            onIdentify       = {},
        ),
        nav     = HeroNav(
            onOpenCollection = {},
            onOpenStudio     = {},
            // El reparto online no tiene ficha de persona.
            onOpenPerson     = {},
            onOpenItem       = { key, _ -> relatedByKey[key]?.let(onOpenTitle) },
        ),
    )
    HeroDetailScaffold(config = config, rails = HeroRails(people = meta.people, related = related))
}

/** `2023 · Película · 130 min · Otro idioma` (los géneros los pinta el hero debajo). */
@Composable
private fun OnlineMetaRow(meta: OnlineMeta) {
    val t = meta.title
    val kind = stringResource(if (t.isSeries) R.string.online_series else R.string.online_movie)
    val otherLang = stringResource(R.string.online_other_lang_note)
    val parts = buildList {
        t.year?.let { add(HeroMeta(it.toString())) }
        add(HeroMeta(kind))
        meta.runtime?.let { add(HeroMeta(it)) }
        if (t.otherLang) add(HeroMeta(otherLang, accent = true))
    }
    HeroMetaRow(parts)
}

/** La ficha con la forma de las propias: tráiler, logo, reparto y dirección. */
private fun OnlineMeta.asContent(): Content {
    val t = title
    return if (t.isSeries) {
        Content.Series(
            id          = t.key,
            title       = t.title,
            posterUrl   = t.posterUrl,
            backdropUrl = t.backdropUrl ?: t.posterUrl,
            logoUrl     = logoUrl,
            overview    = t.overview,
            genres      = genres,
            rating      = t.rating,
            year        = t.year,
            trailerKey  = trailerKey,
            trailerSite = trailerSite,
            people      = people,
        )
    } else {
        Content.Movie(
            id          = t.key,
            title       = t.title,
            posterUrl   = t.posterUrl,
            backdropUrl = t.backdropUrl ?: t.posterUrl,
            logoUrl     = logoUrl,
            overview    = t.overview,
            genres      = genres,
            rating      = t.rating,
            year        = t.year,
            trailerKey  = trailerKey,
            trailerSite = trailerSite,
            people      = people,
        )
    }
}
