package com.alex.hubplay.ui.series

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.ui.components.HeroMeta
import com.alex.hubplay.ui.components.HeroMetaRow
import com.alex.hubplay.ui.components.LensRow
import com.alex.hubplay.ui.components.LiquidLens
import com.alex.hubplay.ui.components.SIDEBAR_WIDTH
import com.alex.hubplay.ui.components.glassBar
import com.alex.hubplay.ui.components.lensRow
import com.alex.hubplay.ui.home.components.BaseRail
import com.alex.hubplay.ui.home.components.HomeBackdrop
import com.alex.hubplay.ui.home.components.MediaCard
import com.alex.hubplay.ui.home.heroScrim
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary
import kotlinx.coroutines.delay

/**
 * Los episodios de una serie: el que tiene el foco llena la pantalla y debajo
 * van las temporadas y la fila para moverse. Lo usan también las series de un
 * amigo y las online. Atrás vuelve a la ficha.
 */
@Composable
internal fun SeriesEpisodesPanel(
    data:           SeriesData,
    onSelectSeason: (String) -> Unit,
    onPlayEpisode:  (itemId: String, resumePosSec: Long) -> Unit,
    onBack:         () -> Unit,
) {
    BackHandler(onBack = onBack)
    val seasonId = data.selectedSeasonId ?: data.seasons.firstOrNull()?.id
    // null = aún cargando; vacía = no hay (o no se pudieron pedir).
    val episodes = data.episodesBySeasonId[seasonId]
    // Al volver del reproductor, en el que se abrió; si no, el que toca ver.
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val startId = listOf(opened, data.resume.episodeId).firstOrNull { id -> episodes?.any { it.id == id } == true }
    var focusedId by remember(seasonId) { mutableStateOf<String?>(null) }
    val current = episodes?.let { list -> list.firstOrNull { it.id == (focusedId ?: startId) } ?: list.firstOrNull() }

    val focus = rememberPanelFocus(
        seasonId    = seasonId,
        hasEpisodes = !episodes.isNullOrEmpty(),
        hasSeasons  = data.seasons.isNotEmpty(),
    )

    Box(Modifier.fillMaxSize()) {
        EpisodeBackdrop(current, data.series)
        Column(Modifier.fillMaxSize().padding(start = SIDEBAR_WIDTH)) {
            SeriesName(data.series, Modifier.padding(start = EDGE, top = 28.dp))
            EpisodeInfo(current, Modifier.weight(1f).padding(start = EDGE, bottom = 18.dp))
            if (data.seasons.isNotEmpty()) {
                SeasonBar(
                    seasons  = data.seasons,
                    selected = seasonId,
                    count    = episodes?.size ?: 0,
                    focus    = focus,
                    onSelect = {
                        focus.parked = false
                        onSelectSeason(it)
                    },
                )
            }
            Box(Modifier.fillMaxWidth().padding(top = 16.dp).height(RAIL_HEIGHT), contentAlignment = Alignment.TopStart) {
                if (episodes.isNullOrEmpty()) {
                    NoEpisodes(loading = episodes == null, modifier = Modifier.align(Alignment.Center))
                } else {
                    // Cada temporada, su fila: ni el desplazamiento ni el foco de la anterior valen.
                    key(seasonId) {
                        EpisodesRail(episodes, startId, focus, onFocused = { focusedId = it.id }) {
                            opened = it.id
                            onPlayEpisode(it.id, it.resumePosSec)
                        }
                    }
                }
            }
        }
    }
}

private class PanelFocus {
    val seasons = FocusRequester()
    val episodes = FocusRequester()
    val lens = LiquidLens(horizontal = true)

    /** En las temporadas solo porque los episodios no habían llegado. */
    var parked = true
}

/**
 * El foco nace en los episodios. El botón que abrió el panel ya no está: sin
 * pedirlo caía en el menú lateral y lo desplegaba. Mientras cargan espera en las
 * temporadas, y si la temporada cambia sola (al acabar la última) la sigue.
 */
@Composable
private fun rememberPanelFocus(seasonId: String?, hasEpisodes: Boolean, hasSeasons: Boolean): PanelFocus {
    val focus = remember { PanelFocus() }
    LaunchedEffect(seasonId, hasEpisodes, hasSeasons) {
        if (focus.lens.focused && !focus.parked) return@LaunchedEffect
        withFrameNanos { }
        if (hasEpisodes) {
            focus.parked = false
            runCatching { focus.episodes.requestFocus() }
        } else if (hasSeasons) {
            runCatching { focus.seasons.requestFocus() }
        }
    }
    return focus
}

/** La imagen del episodio; se cambia al parar, no por cada uno que se pasa de largo. */
@Composable
private fun EpisodeBackdrop(episode: Content.Episode?, series: Content.Series?) {
    val url = episode?.run { backdropUrl ?: posterUrl } ?: series?.run { backdropUrl ?: posterUrl }
    val shown by produceState(url, url) {
        if (value != url) delay(BACKDROP_REST_MS)
        value = url
    }
    HomeBackdrop(url = shown, alpha = { 1f }, modifier = Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().heroScrim { 1f })
}

@Composable
private fun SeriesName(series: Content.Series?, modifier: Modifier = Modifier) {
    if (series?.logoUrl.isNullOrBlank()) {
        Text(
            text       = series?.title.orEmpty(),
            style      = MaterialTheme.typography.titleLarge,
            color      = TextPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
            modifier   = modifier,
        )
    } else {
        AsyncImage(
            model              = series.logoUrl,
            contentDescription = series.title,
            contentScale       = ContentScale.Fit,
            alignment          = Alignment.CenterStart,
            modifier           = modifier.heightIn(max = 48.dp).widthIn(max = 200.dp),
        )
    }
}

@Composable
private fun EpisodeInfo(episode: Content.Episode?, modifier: Modifier = Modifier) {
    Box(modifier.widthIn(max = 500.dp), contentAlignment = Alignment.BottomStart) {
        if (episode == null) return@Box
        AnimatedContent(
            targetState    = episode,
            contentKey     = { it.id },
            label          = "episode-info",
            // Como en Inicio: lo que sale se quita ya, dos fundidos a la vez pesan.
            transitionSpec = { fadeIn(tween(INFO_FADE_MS)) togetherWith fadeOut(snap()) },
        ) { shown ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text       = shown.title.ifBlank { episodeLabel(shown) },
                    style      = MaterialTheme.typography.headlineLarge,
                    color      = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines   = 2,
                    overflow   = TextOverflow.Ellipsis,
                )
                HeroMetaRow(episodeMeta(shown))
                shown.overview?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text     = it,
                        style    = MaterialTheme.typography.bodyMedium,
                        color    = TextSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun episodeLabel(episode: Content.Episode): String =
    stringResource(R.string.series_episode_label, episode.episodeNumber?.toString().orEmpty())

/** El número, si el título dice algo más que "Episodio 4". */
@Composable
private fun numberIfTitled(episode: Content.Episode): Int? =
    episode.episodeNumber?.takeIf { episode.title.isNotBlank() && episode.title != episodeLabel(episode) }

/** "Episodio 4 · 48 min · Quedan 20 min". */
@Composable
private fun episodeMeta(episode: Content.Episode): List<HeroMeta> {
    val left = (episode.durationSec - episode.resumePosSec) / SECONDS_PER_MINUTE
    return listOfNotNull(
        numberIfTitled(episode)?.let { HeroMeta(episodeLabel(episode)) },
        (episode.durationSec / SECONDS_PER_MINUTE).takeIf { it > 0 }
            ?.let { HeroMeta(stringResource(R.string.series_episode_duration_short, it)) },
        when {
            episode.watched                      -> HeroMeta(stringResource(R.string.series_episode_watched))
            episode.resumePosSec > 0 && left > 0 -> HeroMeta(stringResource(R.string.series_episode_left, left), accent = true)
            else                                 -> null
        },
    )
}

/** Las temporadas en una barra de cristal: pasar por una ya enseña sus episodios. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SeasonBar(
    seasons:  List<Content.Season>,
    selected: String?,
    count:    Int,
    focus:    PanelFocus,
    onSelect: (String) -> Unit,
) {
    val lens = focus.lens
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(selected) { lens.point(selected) }
    Row(
        modifier              = Modifier.padding(start = EDGE, end = EDGE),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier
                .weight(1f, fill = false)
                .glassBar(RoundedCornerShape(BAR_CORNER))
                .focusRequester(focus.seasons)
                .focusProperties { enter = { selectedFocus } }
                .focusGroup()
                .horizontalScroll(rememberScrollState())
                .padding(BAR_INSET),
        ) {
            LensRow(lens, corner = BAR_CORNER - BAR_INSET) {
                seasons.forEach { season ->
                    val isSelected = season.id == selected
                    SeasonTab(
                        season   = season,
                        selected = isSelected,
                        lens     = lens,
                        onClick  = { runCatching { focus.episodes.requestFocus() } },
                        modifier = (if (isSelected) Modifier.focusRequester(selectedFocus) else Modifier)
                            .onFocusChanged { if (it.isFocused && !isSelected) onSelect(season.id) },
                    )
                }
            }
        }
        if (count > 0) {
            Text(
                text  = stringResource(R.string.series_episodes_count, count),
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun SeasonTab(
    season:   Content.Season,
    selected: Boolean,
    lens:     LiquidLens,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
) {
    // La 0 son los especiales: su título dice más que "Temporada 0".
    val number = season.seasonNumber?.takeIf { it > 0 || season.title.isBlank() }
    val resting = if (selected) TextPrimary else TextSecondary
    BasicText(
        text     = number?.let { stringResource(R.string.series_season_format, it) } ?: season.title,
        style    = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        // Se lee al dibujar: oscurece cuando la gota le pasa por debajo.
        color    = { lerp(resting, BgBase, lens.cover(season.id)) },
        maxLines = 1,
        modifier = modifier
            .lensRow(lens, season.id)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun EpisodesRail(
    episodes:  List<Content.Episode>,
    startId:   String?,
    focus:     PanelFocus,
    onFocused: (Content.Episode) -> Unit,
    onClick:   (Content.Episode) -> Unit,
) {
    BaseRail(
        title                = null,
        items                = episodes,
        onFocused            = onFocused,
        initialFocusedItemId = startId,
        railFocusRequester   = focus.episodes,
    ) { episode, onItemFocused, modifier ->
        val title = episode.title.ifBlank { episodeLabel(episode) }
        MediaCard(
            item      = episode,
            slotWidth = CARD_WIDTH,
            caption   = numberIfTitled(episode)?.let { "$it. $title" } ?: title,
            onFocused = { onItemFocused(episode) },
            onClick   = { onClick(episode) },
            // Explícito: con la última tarjeta a la derecha, arriba podía irse al menú.
            modifier  = modifier.focusProperties { up = focus.seasons },
        )
    }
}

@Composable
private fun NoEpisodes(loading: Boolean, modifier: Modifier = Modifier) {
    if (loading) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = modifier)
    } else {
        Text(
            text     = stringResource(R.string.series_play_empty),
            style    = MaterialTheme.typography.bodyLarge,
            color    = TextSecondary,
            modifier = modifier,
        )
    }
}

/** El mismo margen que el contenido de las filas. */
private val EDGE = 24.dp
private val CARD_WIDTH = 216.dp

/** Fijo: con títulos de una o dos líneas, lo de arriba no baila. */
private val RAIL_HEIGHT = 186.dp
private val BAR_CORNER = 21.dp
private val BAR_INSET = 4.dp
private const val INFO_FADE_MS = 220
private const val BACKDROP_REST_MS = 180L
private const val SECONDS_PER_MINUTE = 60
