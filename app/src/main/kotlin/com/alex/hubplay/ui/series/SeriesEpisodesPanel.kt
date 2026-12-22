package com.alex.hubplay.ui.series

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.ui.components.BackPill
import com.alex.hubplay.ui.components.SIDEBAR_WIDTH
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.AccentSoft
import com.alex.hubplay.ui.theme.BgBase

/**
 * Temporadas a la izquierda y episodios de la elegida a la derecha. Lo usa
 * también la ficha de una serie de un amigo. Atrás vuelve al hero (antes
 * se salía de la ficha entera).
 */
@Composable
internal fun SeriesEpisodesPanel(
    data:           SeriesData,
    onSelectSeason: (String) -> Unit,
    onPlayEpisode:  (itemId: String, resumePosSec: Long) -> Unit,
    onBack:         () -> Unit,
) {
    BackHandler(onBack = onBack)
    val series = data.series
    // El botón "Episodios" que tenía el foco desaparece al abrir el panel:
    // sin pedirlo, el foco caía en el menú lateral y lo desplegaba.
    val seasonFocus = remember { FocusRequester() }
    val hasSeasons = data.seasons.isNotEmpty()
    LaunchedEffect(hasSeasons) {
        if (!hasSeasons) return@LaunchedEffect
        withFrameNanos { }
        runCatching { seasonFocus.requestFocus() }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Soft backdrop behind the panel — same backdrop, heavily faded
        // toward BgBase so the lists read clearly.
        AsyncImage(
            model              = series?.backdropUrl ?: series?.posterUrl,
            contentDescription = null,
            contentScale       = ContentScale.Crop,
            modifier           = Modifier
                .fillMaxSize()
                .alpha(BACKDROP_ALPHA),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BgBase.copy(alpha = 0.65f)),
        )

        // Back + brand together top-left, same pattern as the Hero so
        // the user sees a consistent header across both views.
        PanelHeader(onBack = onBack, modifier = Modifier.align(Alignment.TopStart).padding(start = SIDEBAR_WIDTH))

        // La franja del menú lateral (TvShell) queda por encima: nada debajo.
        Row(modifier = Modifier.fillMaxSize().padding(start = SIDEBAR_WIDTH, top = 90.dp)) {
            // ── Left rail: series logo/title + meta + season selector ────
            SeasonsRail(data = data, onSelectSeason = onSelectSeason, focus = seasonFocus)

            // ── Right rail: episode list ─────────────────────────────────
            // null = aún cargando; vacía = no hay (o no se pudieron pedir).
            val episodes = data.selectedSeasonId?.let { data.episodesBySeasonId[it] }
            if (episodes.isNullOrEmpty()) {
                NoEpisodes(loading = episodes == null)
            } else {
                LazyColumn(
                    modifier              = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(end = 48.dp, bottom = 24.dp),
                    verticalArrangement   = Arrangement.spacedBy(14.dp),
                ) {
                    items(episodes, key = { it.id }) { ep ->
                        EpisodeRow(
                            episode = ep,
                            onClick = { onPlayEpisode(ep.id, ep.resumePosSec) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoEpisodes(loading: Boolean) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (loading) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        } else {
            Text(
                text  = stringResource(R.string.series_play_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Atrás + marca + "SERIES", arriba a la izquierda como en el hero. */
@Composable
private fun PanelHeader(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier          = modifier
            .padding(start = 24.dp, top = 20.dp)
            .zIndex(1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackPill(onBack = onBack)
        Spacer(Modifier.width(16.dp))
        Image(
            painter            = painterResource(R.drawable.brand_wordmark),
            contentDescription = stringResource(R.string.brand_hubplay),
            modifier           = Modifier.height(28.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text          = stringResource(R.string.series_section_label),
            style         = MaterialTheme.typography.labelMedium,
            color         = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
            fontWeight    = FontWeight.SemiBold,
            letterSpacing = 2.sp,
        )
    }
}

/** Columna izquierda: logo o título, metadatos y selector de temporada. */
@Composable
private fun SeasonsRail(data: SeriesData, onSelectSeason: (String) -> Unit, focus: FocusRequester) {
    val series = data.series
    // El foco inicial va a la temporada abierta (o a la primera).
    val focusedSeasonId = data.selectedSeasonId ?: data.seasons.firstOrNull()?.id
    Column(
        modifier = Modifier
            .width(360.dp)
            .fillMaxHeight()
            .padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        if (!series?.logoUrl.isNullOrBlank()) {
            AsyncImage(
                model              = series.logoUrl,
                contentDescription = series.title,
                contentScale       = ContentScale.Fit,
                modifier           = Modifier
                    .heightIn(min = 60.dp, max = 100.dp)
                    .widthIn(max = 280.dp),
            )
        } else {
            Text(
                text       = series?.title.orEmpty(),
                style      = MaterialTheme.typography.headlineMedium,
                color      = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
                maxLines   = 2,
                overflow   = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.height(10.dp))
        SeriesMetaRow(
            item         = series,
            seasonsCount = data.seasons.size,
            episodeCount = data.episodesBySeasonId.values.sumOf { it.size },
        )

        Spacer(Modifier.height(28.dp))

        // Season selector — render even when there's a single
        // season so the "current selection" feels deliberate
        // and the focus has somewhere to land on first arrival.
        if (data.seasons.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                data.seasons.forEach { season ->
                    val epCount = data.episodesBySeasonId[season.id]?.size
                    SeasonRow(
                        season       = season,
                        episodeCount = epCount,
                        selected     = data.selectedSeasonId == season.id,
                        onClick      = { onSelectSeason(season.id) },
                        modifier     = if (season.id == focusedSeasonId) Modifier.focusRequester(focus) else Modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonRow(
    season:       Content.Season,
    episodeCount: Int?,
    selected:     Boolean,
    onClick:      () -> Unit,
    modifier:     Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue   = if (focused) 1.03f else 1.0f,
        animationSpec = tween(FOCUS_MS),
        label         = "season-row-scale",
    )
    // La 0 son los especiales: su título dice más que "Temporada 0".
    val number   = season.seasonNumber?.takeIf { it > 0 || season.title.isBlank() }
    val label    = number?.let { stringResource(R.string.series_season_format, it) } ?: season.title
    val sublabel = episodeCount?.takeIf { it > 0 }?.let { stringResource(R.string.series_episodes_count, it) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(8.dp))
            .onFocusChanged { focused = it.isFocused }
            .background(
                when {
                    selected -> AccentSoft.copy(alpha = 0.25f)
                    focused  -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    else     -> Color.Transparent
                },
            )
            .then(if (focused) Modifier.border(2.dp, Accent, RoundedCornerShape(8.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text       = label,
            style      = MaterialTheme.typography.bodyLarge,
            color      = if (selected) Accent else MaterialTheme.colorScheme.onBackground,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (sublabel != null) {
            Text(
                text  = sublabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: Content.Episode,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue   = if (focused) 1.03f else 1.0f,
        animationSpec = tween(FOCUS_MS),
        label         = "episode-row-scale",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(10.dp))
            .onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(2.dp, Accent, RoundedCornerShape(10.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment     = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        EpisodeThumb(episode)
        Column(modifier = Modifier.weight(1f).padding(top = 4.dp)) {
            Text(
                text       = episode.title.ifBlank {
                    stringResource(R.string.series_episode_label, episode.episodeNumber?.toString().orEmpty())
                },
                style      = MaterialTheme.typography.titleMedium,
                color      = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold,
                maxLines   = 1,
                overflow   = TextOverflow.Ellipsis,
            )
            episode.overview?.takeIf { it.isNotBlank() }?.let { o ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text     = o,
                    style    = MaterialTheme.typography.bodyMedium,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (episode.durationSec > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text  = stringResource(R.string.series_episode_duration_short, episode.durationSec / SECONDS_PER_MINUTE),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Fotograma con el número encima y por dónde vas (barra, o marca de visto). */
@Composable
private fun EpisodeThumb(episode: Content.Episode) {
    Box(
        modifier = Modifier
            .width(220.dp)
            .aspectRatio(THUMB_ASPECT)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface),
    ) {
        AsyncImage(
            model              = episode.backdropUrl ?: episode.posterUrl,
            contentDescription = episode.title,
            contentScale       = ContentScale.Crop,
            modifier           = Modifier.fillMaxSize(),
        )
        episode.episodeNumber?.let { num ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text       = stringResource(R.string.series_episode_label, num.toString()),
                    style      = MaterialTheme.typography.labelMedium,
                    color      = Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (episode.watched) {
            WatchedBadge(Modifier.align(Alignment.TopEnd).padding(8.dp))
        } else if (episode.progressPct > 0f) {
            LinearProgressIndicator(
                progress   = { episode.progressPct },
                modifier   = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                color      = Accent,
                trackColor = Color.Transparent,
            )
        }
    }
}

@Composable
private fun WatchedBadge(modifier: Modifier = Modifier) {
    Icon(
        imageVector        = Icons.Default.Check,
        contentDescription = stringResource(R.string.series_episode_watched),
        tint               = Color.White,
        modifier           = modifier
            .size(24.dp)
            .background(Accent, CircleShape)
            .padding(4.dp),
    )
}

private const val BACKDROP_ALPHA = 0.18f
private const val THUMB_ASPECT = 16f / 9f
private const val SECONDS_PER_MINUTE = 60
private const val FOCUS_MS = 180
