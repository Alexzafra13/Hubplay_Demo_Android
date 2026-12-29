package com.alex.hubplay.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.ui.home.components.HomeBackdrop
import com.alex.hubplay.ui.home.heroScrim
import com.alex.hubplay.ui.theme.TextPrimary
import kotlinx.coroutines.delay

// Episodios de una serie, sagas, estudios y personas se ven igual: lo que tiene el
// foco llena la pantalla y la fila para moverse va debajo.

/** El fondo; se cambia al parar, no por cada tarjeta que se pasa de largo. */
@Composable
internal fun StageBackdrop(url: String?) {
    val shown by produceState(url, url) {
        if (value != url) delay(BACKDROP_REST_MS)
        value = url
    }
    HomeBackdrop(url = shown, alpha = { 1f }, modifier = Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().heroScrim { 1f })
}

/** A qué pertenece lo que se ve: el logo de la serie, o su nombre. */
@Composable
internal fun StageName(title: String, logoUrl: String?, modifier: Modifier = Modifier) {
    if (logoUrl.isNullOrBlank()) {
        Text(
            text       = title,
            style      = MaterialTheme.typography.titleLarge,
            color      = TextPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
            modifier   = modifier,
        )
    } else {
        AsyncImage(
            model              = logoUrl,
            contentDescription = title,
            contentScale       = ContentScale.Fit,
            alignment          = Alignment.CenterStart,
            modifier           = modifier.heightIn(max = 48.dp).widthIn(max = 200.dp),
        )
    }
}

internal class StageText(val id: String, val title: String, val meta: List<HeroMeta>, val overview: String?)

/** Título, "1977 · 121 min · TMDB 8,2" y su sinopsis (o [fallback], si no tiene). */
@Composable
internal fun stageText(item: Content, fallback: String? = null): StageText {
    val movie = item as? Content.Movie
    val minutes = (movie?.durationSec ?: 0L) / SECONDS_PER_MINUTE
    return StageText(
        id       = item.id,
        title    = item.title,
        meta     = listOfNotNull(
            item.year?.let { HeroMeta(it.toString()) },
            minutes.takeIf { it > 0 }?.let { HeroMeta(stringResource(R.string.series_episode_duration_short, it)) },
            item.rating?.let(::tmdbRating),
            if (movie?.watched == true) HeroMeta(stringResource(R.string.series_episode_watched)) else null,
        ),
        overview = item.overview?.takeIf { it.isNotBlank() } ?: fallback,
    )
}

@Composable
internal fun StageInfo(
    text:          StageText?,
    modifier:      Modifier = Modifier,
    alignment:     Alignment = Alignment.BottomStart,
    overviewLines: Int = 3,
) {
    Box(modifier.widthIn(max = 500.dp), contentAlignment = alignment) {
        if (text == null) return@Box
        AnimatedContent(
            targetState    = text,
            contentKey     = { it.id },
            label          = "stage-info",
            // Como en Inicio: lo que sale se quita ya, dos fundidos a la vez pesan.
            transitionSpec = { fadeIn(tween(INFO_FADE_MS)) togetherWith fadeOut(snap()) },
        ) { shown ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text       = shown.title,
                    style      = MaterialTheme.typography.headlineLarge,
                    color      = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines   = 2,
                    overflow   = TextOverflow.Ellipsis,
                )
                HeroMetaRow(shown.meta)
                if (!shown.overview.isNullOrBlank()) {
                    Text(
                        text     = shown.overview,
                        style    = MaterialTheme.typography.bodyMedium,
                        color    = TextPrimary.copy(alpha = OVERVIEW_ALPHA),
                        maxLines = overviewLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Se lee sobre cualquier imagen; el gris de siempre se perdía en las claras. */
private const val OVERVIEW_ALPHA = 0.82f
private const val SECONDS_PER_MINUTE = 60
private const val INFO_FADE_MS = 220
private const val BACKDROP_REST_MS = 180L
