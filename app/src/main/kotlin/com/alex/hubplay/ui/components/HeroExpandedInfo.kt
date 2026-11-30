package com.alex.hubplay.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.Person
import com.alex.hubplay.ui.player.TrackOptions
import com.alex.hubplay.ui.theme.TextSecondary

/**
 * "Ver más" desplegado en la propia ficha: a la izquierda el eslogan y la
 * sinopsis entera; a la derecha la ficha técnica en bloques (dirección,
 * guion, reparto, estudio, formato, audio y subtítulos). Lo que no tiene
 * datos no sale. Solo texto: el reparto navegable está en el rail de abajo.
 */
@Composable
internal fun ExpandedInfo(item: Content, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        Column(modifier = Modifier.weight(SYNOPSIS_WEIGHT)) {
            val tagline = item.subtitle?.trim()?.takeIf { it.isNotEmpty() && (item is Content.Movie || item is Content.Series) }
            tagline?.let {
                Text(
                    text       = it,
                    style      = MaterialTheme.typography.titleMedium,
                    color      = Color.White,
                    fontStyle  = FontStyle.Italic,
                    fontWeight = FontWeight.Medium,
                    modifier   = Modifier.padding(bottom = 10.dp),
                )
            }
            item.overview?.trim()?.takeIf { it.isNotEmpty() }?.let {
                Text(
                    text     = it,
                    style    = MaterialTheme.typography.bodyLarge,
                    color    = Color.White.copy(alpha = SYNOPSIS_ALPHA),
                    maxLines = SYNOPSIS_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // Reparto a todo el ancho (es lo más largo) y el resto en dos columnas:
        // en una sola columna no cabía en los 540 dp de la tele.
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val (cast, rest) = infoBlocks(item).partition { it.first == castLabel() }
            cast.forEach { (label, value) -> InfoBlock(label, value) }
            rest.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    pair.forEach { (label, value) -> InfoBlock(label, value, Modifier.weight(1f)) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Pares etiqueta → valor de la ficha técnica, en orden de lectura. */
@Composable
private fun infoBlocks(item: Content): List<Pair<String, String>> {
    val people = (item as? Content.Movie)?.people ?: (item as? Content.Series)?.people.orEmpty()
    val movie = item as? Content.Movie
    val studio = movie?.studioName ?: (item as? Content.Series)?.studioName
    return listOf(
        stringResource(R.string.detail_credit_director) to people.names("director"),
        stringResource(R.string.detail_credit_writer) to people.names("writer"),
        stringResource(R.string.detail_credit_cast) to people.names("actor", MAX_CAST),
        stringResource(R.string.detail_info_studio) to studio.orEmpty(),
        stringResource(R.string.detail_info_format) to movie?.mediaBadges.orEmpty().joinToString("  ·  "),
        stringResource(R.string.detail_credit_audio) to languageNames(movie?.audioLanguages).joinToString(", "),
        stringResource(R.string.detail_credit_subtitles) to languageNames(movie?.subtitleLanguages).joinToString(", "),
    ).filter { it.second.isNotBlank() }
}

private fun List<Person>.names(role: String, max: Int = MAX_CREW): String =
    filter { it.role == role }.map { it.name }.distinct().take(max).joinToString(", ")

@Composable
private fun castLabel(): String = stringResource(R.string.detail_credit_cast)

@Composable
private fun InfoBlock(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text       = label.uppercase(),
            style      = MaterialTheme.typography.labelMedium,
            color      = TextSecondary,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text     = value,
            style    = MaterialTheme.typography.bodyMedium,
            color    = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** ¿Hay ficha técnica que desplegar además de la sinopsis visible? */
internal fun Content.hasExtraInfo(): Boolean {
    val people = (this as? Content.Movie)?.people ?: (this as? Content.Series)?.people.orEmpty()
    val movie = this as? Content.Movie
    return people.isNotEmpty() ||
        !movie?.audioLanguages.isNullOrEmpty() ||
        !movie?.subtitleLanguages.isNullOrEmpty() ||
        !(movie?.studioName ?: (this as? Content.Series)?.studioName).isNullOrBlank()
}

internal fun languageNames(tags: List<String>?): List<String> =
    tags.orEmpty().mapNotNull { TrackOptions.languageName(it) }.distinct()

private const val SYNOPSIS_WEIGHT = 1.2f
private const val SYNOPSIS_ALPHA = 0.9f
private const val SYNOPSIS_MAX_LINES = 11
private const val MAX_CAST = 8
private const val MAX_CREW = 3
