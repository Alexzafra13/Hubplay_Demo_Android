package com.alex.hubplay.ui.home.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

/** Fundido de entrada del título/meta del hero al cambiar de item. */
private const val HERO_FADE_IN_MS = 260

private const val SECONDS_PER_MINUTE = 60

/**
 * Título y datos de lo que tiene el foco. La sinopsis se queda para la ficha:
 * aquí manda el fondo (o el tráiler).
 */
@Composable
fun HeroInfo(item: Content?, modifier: Modifier = Modifier, tmdbRating: Boolean = true) {
    if (item == null) return
    Box(
        modifier         = modifier.padding(start = 24.dp, end = 32.dp, bottom = 8.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        AnimatedContent(
            targetState    = item,
            contentKey     = { it.id },
            label          = "hero-info",
            // Solo entra con fundido; lo saliente desaparece al instante. Cada
            // contenido en fundido es una capa del tamaño del hero: con dos a
            // la vez el GPU del TV box no llegaba a 60 fps.
            transitionSpec = { fadeIn(tween(HERO_FADE_IN_MS)) togetherWith fadeOut(snap()) },
            modifier       = Modifier.widthIn(max = 504.dp),
        ) { shown ->
            Column {
                HeroTitle(shown)
                Spacer(Modifier.height(10.dp))
                HeroMetaRow(shown, tmdbRating)
            }
        }
    }
}

/**
 * Logo del item o, si no hay o no carga (los de canales IPTV dan 404 a
 * menudo), el título en grande. Antes un logo roto dejaba el hero sin nada.
 */
@Composable
private fun HeroTitle(item: Content) {
    var logoFailed by remember(item.id) { mutableStateOf(false) }
    if (!item.logoUrl.isNullOrBlank() && !logoFailed) {
        AsyncImage(
            model = item.logoUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Fit,
            onState = { if (it is AsyncImagePainter.State.Error) logoFailed = true },
            modifier = Modifier
                .heightIn(min = 48.dp, max = 90.dp)
                .widthIn(max = 400.dp),
        )
    } else {
        Text(
            text = item.displayTitle,
            style = MaterialTheme.typography.displayLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 52.sp,
        )
    }
}

/** "T2 · E4 Título · Drama · 48 min · 2021 · TMDB 8.1", con lo que haya. Sin [tmdbRating] la nota va con ★. */
@Composable
private fun HeroMetaRow(item: Content, tmdbRating: Boolean) {
    // Episodio: el título del hero es la serie; sin esta línea no se sabía
    // qué capítulo se iba a reproducir.
    val episode = when (item) {
        is Content.Episode -> episodeLine(item)
        is Content.Shared  -> sharedEpisodeLine(item)
        else               -> null
    }
    // Solo películas y episodios tienen duración.
    val minutes = ((item as? Content.Resumable)?.durationSec ?: 0L) / SECONDS_PER_MINUTE
    val parts = listOfNotNull(
        episode?.let { MetaPart(it, TextPrimary, FontWeight.SemiBold) },
        item.genres.firstOrNull()?.let { MetaPart(it) },
        minutes.takeIf { it > 0 }?.let { MetaPart("$it min") },
        item.year?.let { MetaPart(it.toString()) },
        item.rating?.let {
            val rating = "%.1f".format(it)
            MetaPart(if (tmdbRating) rating else "★ $rating", Accent, FontWeight.SemiBold, tmdb = tmdbRating)
        },
    )
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        parts.forEachIndexed { index, part ->
            if (index > 0) MetaText(MetaPart("·"), Modifier.padding(horizontal = 2.dp))
            if (part.tmdb) Image(painterResource(R.drawable.tmdb_logo), contentDescription = "TMDB", modifier = Modifier.height(18.dp))
            MetaText(part)
        }
    }
}

private class MetaPart(
    val text:   String,
    val color:  Color = TextSecondary,
    val weight: FontWeight? = null,
    /** Con el logo de TMDb delante. */
    val tmdb:   Boolean = false,
)

@Composable
private fun MetaText(part: MetaPart, modifier: Modifier = Modifier) {
    Text(
        text       = part.text,
        style      = MaterialTheme.typography.bodyMedium,
        color      = part.color,
        fontWeight = part.weight,
        maxLines   = 1,
        overflow   = TextOverflow.Ellipsis,
        modifier   = modifier,
    )
}
