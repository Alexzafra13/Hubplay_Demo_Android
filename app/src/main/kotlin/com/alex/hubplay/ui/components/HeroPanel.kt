@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)

package com.alex.hubplay.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.ui.theme.Accent

// ─── Hero ───────────────────────────────────────────────────────────────────

/** Requesters del hero: Reproducir (foco inicial) y ⋮. */
internal class HeroFocus(
    val play:     FocusRequester,
    val menu:     FocusRequester,
    /** "Ver más": el foco vuelve aquí al cerrar el panel de información. */
    val more:     FocusRequester,
)

/**
 * Hero "de cine" (2026-11-29): sin carátula, todo en una columna abajo a la
 * izquierda sobre el fondo a pantalla completa — logo, datos e insignias,
 * géneros, sinopsis, dirección y reparto, y los botones en fila. Al entrar,
 * los bloques aparecen escalonados de abajo arriba ([heroEntrance]). En la
 * vista previa del tráiler se desvanece todo menos el logo, que baja encogido
 * a la esquina de abajo a la izquierda.
 */
@Composable
internal fun HeroPanel(
    config:          HeroDetailConfig,
    focus:           HeroFocus,
    previewProgress: () -> Float,
    expanded:        Boolean,
    onExpand:        (Boolean) -> Unit,
) {
    val item = config.item
    val entrance = remember(item.id) { Animatable(0f) }
    LaunchedEffect(item.id) {
        entrance.animateTo(1f, tween(ENTRANCE_MS, easing = LinearEasing))
    }
    val progress: () -> Float = { entrance.value }
    // "Ver más" desplegado: velo más oscuro sobre el fondo para leer a gusto.
    val veil by animateFloatAsState(if (expanded) EXPANDED_VEIL_ALPHA else 0f, tween(EXPAND_MS), label = "hero-veil")
    BackHandler(enabled = expanded) { onExpand(false) }

    Box(modifier = Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = veil)) }) {
        AnimatedContent(
            targetState    = expanded,
            transitionSpec = {
                (fadeIn(tween(EXPAND_MS)) + slideInVertically(tween(EXPAND_MS)) { it / EXPAND_SLIDE_DIV }) togetherWith
                    fadeOut(tween(EXPAND_MS / 2))
            },
            modifier       = Modifier
                .align(Alignment.BottomStart)
                .padding(start = HERO_CONTENT_START, end = 24.dp, bottom = HERO_BOTTOM_INSET),
            label          = "hero-expand",
        ) { open ->
            if (open) {
                ExpandedHero(config = config, onCollapse = { onExpand(false) })
            } else {
                CollapsedHero(config, focus, progress, previewProgress, onMore = { onExpand(true) })
            }
        }
    }
}

/** El hero de siempre: logo, meta, sinopsis corta, "Ver más" y botones. */
@Composable
private fun CollapsedHero(
    config:          HeroDetailConfig,
    focus:           HeroFocus,
    progress:        () -> Float,
    previewProgress: () -> Float,
    onMore:          () -> Unit,
) {
    val item = config.item
    // Lo que hay bajo el logo: transparente sigue ocupando sitio, así que el
    // logo tiene que bajar eso (y el margen de debajo) para llegar a la esquina.
    var below by remember { mutableIntStateOf(0) }
    Column(modifier = Modifier.fillMaxWidth(HERO_CONTENT_WIDTH_FRACTION)) {
        HeroTitle(
            item     = item,
            modifier = Modifier
                .heroEntrance(progress, step = 0)
                .graphicsLayer {
                    val preview = previewProgress()
                    val scale = 1f - (1f - PREVIEW_LOGO_SCALE) * preview
                    transformOrigin = TransformOrigin(0f, 1f)
                    scaleX = scale
                    scaleY = scale
                    translationX = -PREVIEW_LOGO_LEFT.toPx() * preview
                    translationY = (below + PREVIEW_LOGO_DROP.toPx()) * preview
                },
        )
        Column(
            modifier = Modifier
                .onSizeChanged { below = it.height }
                .graphicsLayer {
                    alpha = 1f - previewProgress()
                    // Con capa aparte se recortaba lo que asoma del ancho del
                    // texto: los últimos botones salían de golpe al final.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        ) {
            Spacer(Modifier.height(18.dp))
            MetaAndBadges(config = config, modifier = Modifier.heroEntrance(progress, step = 1))
            GenresLine(item = item, modifier = Modifier.heroEntrance(progress, step = 1))
            val overview = item.overview?.takeIf { it.isNotBlank() }
            val tagline = item.tagline()?.takeIf { overview == null || !overview.startsWith(it) }
            if (tagline != null || overview != null) {
                Spacer(Modifier.height(14.dp))
                Column(modifier = Modifier.heroEntrance(progress, step = 2)) {
                    tagline?.let { Tagline(it) }
                    overview?.let { OverviewText(text = it) }
                }
            }
            if (overview != null || item.hasExtraInfo()) {
                MoreLink(
                    expanded = false,
                    onClick  = onMore,
                    modifier = Modifier.leftOpensMenu().focusRequester(focus.more).heroEntrance(progress, step = 3),
                )
            }
            Spacer(Modifier.height(26.dp))
            ActionsRow(config = config, focus = focus, modifier = Modifier.leftOpensMenu().heroEntrance(progress, step = 4))
        }
    }
}

/**
 * "Ver más" desplegado en el sitio: título pequeño y meta arriba, sinopsis
 * entera y ficha técnica en dos columnas, y "Ver menos" (con el foco) para
 * plegar. Atrás también pliega.
 */
@Composable
private fun ExpandedHero(config: HeroDetailConfig, onCollapse: () -> Unit) {
    val item = config.item
    val lessFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { lessFocus.requestFocus() }
    }
    Column(modifier = Modifier.fillMaxWidth().padding(end = 40.dp)) {
        HeroTitle(item = item, compact = true)
        Spacer(Modifier.height(12.dp))
        MetaAndBadges(config = config)
        GenresLine(item = item)
        Spacer(Modifier.height(22.dp))
        ExpandedInfo(item = item)
        MoreLink(
            expanded = true,
            onClick  = onCollapse,
            modifier = Modifier.padding(top = 18.dp).focusRequester(lessFocus),
        )
    }
}

/**
 * Entrada escalonada: cada bloque ([step] 0..4) sube unos dp y aparece, un
 * poco después del anterior. Se lee en la fase de dibujo: no recompone.
 */
private fun Modifier.heroEntrance(progress: () -> Float, step: Int): Modifier = graphicsLayer {
    val local = ((progress() - step * ENTRANCE_STAGGER) / ENTRANCE_BLOCK).coerceIn(0f, 1f)
    val eased = FastOutSlowInEasing.transform(local)
    alpha = eased
    compositingStrategy = CompositingStrategy.ModulateAlpha
    translationY = (1f - eased) * ENTRANCE_RISE.toPx()
}

/** Logo del título (alineado a la izquierda) o, sin logo, el título en grande. */
@Composable
private fun HeroTitle(item: Content, modifier: Modifier = Modifier, compact: Boolean = false) {
    if (!item.logoUrl.isNullOrBlank()) {
        AsyncImage(
            model              = item.logoUrl,
            contentDescription = item.title,
            contentScale       = ContentScale.Fit,
            alignment          = Alignment.BottomStart,
            modifier           = modifier
                .heightIn(max = if (compact) LOGO_COMPACT_HEIGHT else LOGO_MAX_HEIGHT)
                .widthIn(max = if (compact) LOGO_COMPACT_WIDTH else LOGO_MAX_WIDTH),
        )
    } else {
        Text(
            text       = item.title,
            style      = if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displayMedium,
            color      = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold,
            maxLines   = 2,
            overflow   = TextOverflow.Ellipsis,
            modifier   = modifier,
        )
    }
}

/** Nota · año · duración (de la pantalla) y, a continuación, las insignias técnicas. */
@Composable
private fun MetaAndBadges(config: HeroDetailConfig, modifier: Modifier = Modifier) {
    val badges = (config.item as? Content.Movie)?.mediaBadges.orEmpty()
    // Sin tope a la derecha: con "Termina a las…" y cuatro insignias no cabe
    // en el ancho del texto y la última se partía; a la derecha hay aire.
    Row(
        modifier              = modifier.wrapContentWidth(Alignment.Start, unbounded = true),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        config.header.meta()
        badges.forEach { MediaBadge(it) }
    }
}

@Composable
private fun MediaBadge(text: String) {
    Text(
        text       = text,
        style      = MaterialTheme.typography.labelSmall,
        color      = MaterialTheme.colorScheme.onBackground,
        fontWeight = FontWeight.SemiBold,
        maxLines   = 1,
        softWrap   = false,
        modifier   = Modifier
            .border(1.dp, Color.White.copy(alpha = BADGE_BORDER_ALPHA), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun GenresLine(item: Content, modifier: Modifier = Modifier) {
    val genres = item.genres.take(MAX_GENRES)
    if (genres.isEmpty()) return
    Text(
        text     = genres.joinToString(META_SEPARATOR),
        style    = MaterialTheme.typography.bodyMedium,
        color    = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(top = 8.dp),
    )
}

/** Eslogan de la película/serie (lo que el servidor llama `tagline`). */
private fun Content.tagline(): String? = when (this) {
    is Content.Movie, is Content.Series -> subtitle?.trim()?.takeIf { it.isNotEmpty() }
    else -> null
}

@Composable
private fun Tagline(text: String) {
    Text(
        text       = text,
        style      = MaterialTheme.typography.bodyMedium,
        color      = MaterialTheme.colorScheme.onBackground,
        fontStyle  = FontStyle.Italic,
        fontWeight = FontWeight.Medium,
        maxLines   = 1,
        overflow   = TextOverflow.Ellipsis,
        modifier   = Modifier.padding(bottom = 6.dp),
    )
}

/** Sinopsis recortada a [OVERVIEW_MAX_LINES]: entera, en el panel de "Ver más". */
@Composable
private fun OverviewText(text: String) {
    Text(
        text     = text,
        style    = MaterialTheme.typography.bodyMedium,
        color    = MaterialTheme.colorScheme.onBackground.copy(alpha = OVERVIEW_ALPHA),
        maxLines = OVERVIEW_MAX_LINES,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Línea de metadatos del hero ("TMDB 8,4 · 2019 · 99 min · Terror") en UN solo
 * `Text`: cada dato como composable propio eran hasta nueve nodos de texto
 * que medir y dibujar en el primer frame de la ficha en el TV box.
 * [HeroMeta.accent] pinta el dato en acento y seminegrita (la nota).
 */
class HeroMeta(val text: String, val accent: Boolean = false, val tmdb: Boolean = false)

/** La nota de TMDb, con su logo delante. */
internal fun tmdbRating(rating: Float) = HeroMeta("%.1f".format(rating), accent = true, tmdb = true)

private const val TMDB_LOGO = "tmdb"
private val TmdbLogo = mapOf(
    TMDB_LOGO to InlineTextContent(Placeholder(25.sp, 18.sp, PlaceholderVerticalAlign.TextCenter)) {
        Image(painterResource(R.drawable.tmdb_logo), contentDescription = null, modifier = Modifier.fillMaxSize())
    },
)

@Composable
fun HeroMetaRow(parts: List<HeroMeta>, modifier: Modifier = Modifier) {
    if (parts.isEmpty()) return
    val accent    = SpanStyle(color = Accent, fontWeight = FontWeight.SemiBold)
    val separator = SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val line = buildAnnotatedString {
        parts.forEachIndexed { index, part ->
            if (index > 0) withStyle(separator) { append(META_SEPARATOR) }
            if (part.tmdb) {
                appendInlineContent(TMDB_LOGO, "TMDB")
                append("  ")
            }
            if (part.accent) withStyle(accent) { append(part.text) } else append(part.text)
        }
    }
    Text(
        text     = line,
        inlineContent = TmdbLogo,
        style    = MaterialTheme.typography.bodyMedium,
        color    = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** El bloque póster | info ocupa este ancho del hero. */
private const val HERO_CONTENT_WIDTH_FRACTION = 0.58f

/** Líneas de sinopsis en el hero; "Ver más" la despliega. */
private const val OVERVIEW_MAX_LINES = 3

/** El contenido empieza tras el menú lateral colapsado más el margen de Inicio. */
internal val HERO_CONTENT_START = 24.dp

/** Separador entre datos de [HeroMetaRow]. */
private const val META_SEPARATOR = "  ·  "

/** Vista previa: el logo se encoge y va a la esquina, ya sin menú lateral a su lado. */
private const val PREVIEW_LOGO_SCALE = 0.6f
private val PREVIEW_LOGO_LEFT = 32.dp
private val PREVIEW_LOGO_DROP = 16.dp

/** Hero de cine: aire bajo el bloque, tamaño del logo y del botón principal. */
private val HERO_BOTTOM_INSET = 56.dp
private val LOGO_MAX_HEIGHT = 140.dp
private val LOGO_MAX_WIDTH = 520.dp
private val LOGO_COMPACT_HEIGHT = 70.dp
private val LOGO_COMPACT_WIDTH = 320.dp
private const val EXPAND_MS = 320
private const val EXPAND_SLIDE_DIV = 12
private const val EXPANDED_VEIL_ALPHA = 0.55f

/** Entrada escalonada: duración total, desfase entre bloques, lo que dura cada uno y lo que sube. */
private const val ENTRANCE_MS = 900
private const val ENTRANCE_STAGGER = 0.1f
private const val ENTRANCE_BLOCK = 0.55f
private val ENTRANCE_RISE = 18.dp

/** Insignias técnicas, géneros, dirección y reparto. */
private const val BADGE_BORDER_ALPHA = 0.55f
private const val MAX_GENRES = 3
private const val OVERVIEW_ALPHA = 0.85f
