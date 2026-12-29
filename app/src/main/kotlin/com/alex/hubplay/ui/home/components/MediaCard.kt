package com.alex.hubplay.ui.home.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.ui.components.liquidBar
import com.alex.hubplay.ui.components.tubeAtBottom
import com.alex.hubplay.ui.theme.BgCard
import com.alex.hubplay.ui.theme.BgElevated
import com.alex.hubplay.ui.theme.TextMuted
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

/** Estilos de tarjeta. `aspect` es ancho/alto; el alto se deriva del ancho
 *  del slot, así el mismo estilo sirve con anchos distintos.
 *  - [PosterCompact]: carátula estrecha para los rails de Inicio, donde
 *    hero reducido + rail entero deben caber en 540dp. */
enum class CardStyle(val aspect: Float, val defaultWidth: Dp) {
    Landscape(16f / 9f, 240.dp),
    Portrait(2f / 3f, 150.dp),
    PosterCompact(2f / 3f, 130.dp),
    ;

    val isPortrait: Boolean get() = aspect < 1f
}

/** Escala del artwork enfocado — el "pop" que hace viva la rejilla en
 *  D-pad. 1.07 realza sin invadir a las vecinas. */
private const val FOCUSED_SCALE = 1.07f
private const val FOCUS_IN_MS   = 200
private const val FOCUS_OUT_MS  = 160
private val CARD_CORNER  = 8.dp
private val FOCUS_BORDER = 3.dp

/** Alto reservado bajo el artwork para el título (2 líneas) + aire.
 *  Constante pública para que los rails de Home dimensionen sus filas. */
val CARD_CAPTION_HEIGHT = 40.dp

/** Alto del artwork de las carátulas 2:3 de los rails de Inicio (era 180 dp). */
val RAIL_CARD_HEIGHT = 150.dp

/** Alto de las cards 16:9 de Inicio (Continuar viendo, canales): a 150 dp
 *  salían de 267 dp de ancho y dominaban la pantalla frente a las carátulas. */
val LANDSCAPE_RAIL_CARD_HEIGHT = 110.dp

/** Ancho de una card de rail de Inicio para el [style] dado. */
fun railCardWidth(style: CardStyle): androidx.compose.ui.unit.Dp =
    (if (style.isPortrait) RAIL_CARD_HEIGHT else LANDSCAPE_RAIL_CARD_HEIGHT) * style.aspect

/**
 * Tarjeta de contenido (rails de Home, rejillas de catálogo, sagas).
 *
 * Diseño: artwork con esquinas suaves y, DEBAJO, el título siempre
 * visible (apagado en reposo, primario al enfocar). Una biblioteca sin
 * carátulas (TMDb aún sin configurar, ficheros sin identificar) sigue
 * siendo navegable y legible — antes las tarjetas eran rectángulos
 * negros sobre negro y solo la enfocada mostraba el nombre.
 *
 * Sin artwork, el hueco no queda vacío: degradado de superficie con la
 * inicial del título en grande, el mismo recurso que usa la web.
 */
@Composable
fun MediaCard(
    item:         Content,
    onFocused:    (Content) -> Unit,
    onClick:      (Content) -> Unit,
    style:        CardStyle = CardStyle.Landscape,
    slotWidth:    Dp        = style.defaultWidth,
    extras:       CardExtras = NoCardExtras,
    modifier:     Modifier  = Modifier,
) {
    // Solo Movie + Episode (Resumable) llevan progreso; series y canales no.
    val progressPct = (item as? Content.Resumable)?.progressPct ?: 0f

    var focused by remember { mutableStateOf(false) }

    val cardHeight = slotWidth / style.aspect
    val imageUrl = if (style.isPortrait) {
        item.posterUrl ?: item.backdropUrl
    } else {
        item.backdropUrl ?: item.posterUrl
    }

    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(CARD_CORNER)

    // Un único progreso de foco 0→1 mueve a la vez la escala y el borde (que
    // antes aparecía de golpe mientras la tarjeta aún crecía). Curva de
    // salida rápida y frenada suave, como Google TV; se lee solo en la fase
    // de dibujo, así enfocar no recompone la tarjeta en cada frame.
    // Sin sombra animada: `shadow(elevation)` re-rasteriza en cada frame y en
    // GPUs de TV box (Mali) se notaba como tirones al mover el foco.
    val focusProgress = animateFloatAsState(
        targetValue   = if (focused) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (focused) FOCUS_IN_MS else FOCUS_OUT_MS,
            easing         = FastOutSlowInEasing,
        ),
        label = "card-focus",
    )

    Column(
        modifier = modifier
            // zIndex > vecinas para que realce + sombra pinten ENCIMA.
            .zIndex(if (focused) 1f else 0f)
            .width(slotWidth)
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) onFocused(item)
            }
            .clickable(
                interactionSource = interactionSource,
                indication        = null,
                onClick           = { onClick(item) },
            ),
    ) {
        Box(
            modifier = Modifier
                // Escala leída en la fase de dibujo: animarla no recompone.
                .graphicsLayer {
                    val scale = 1f + (FOCUSED_SCALE - 1f) * focusProgress.value
                    scaleX = scale
                    scaleY = scale
                }
                .fillMaxWidth()
                .height(cardHeight)
                .clip(shape)
                .focusBorder { focusProgress.value },
        ) {
            // El placeholder solo mientras no hay imagen: con 8-10 cards
            // por rail, pintar degradado + inicial DEBAJO de cada imagen
            // opaca era media pantalla de overdraw en cada frame.
            var loaded by remember(imageUrl) { mutableStateOf(false) }
            if (!loaded) ArtworkPlaceholder(title = item.title)
            if (imageUrl != null) {
                AsyncImage(
                    model              = imageUrl,
                    contentDescription = item.title,
                    contentScale       = ContentScale.Crop,
                    onSuccess          = { loaded = true },
                    modifier           = Modifier.fillMaxSize(),
                )
            }
            WatchState(watched = (item as? Content.Episode)?.watched == true, progressPct = progressPct)
            (item as? Content.Collection)?.subtitle?.let { CountBadge(text = it) }
            extras.mark?.let { OriginMark(it) }
            if (LocalSharedBadge.current) {
                (item as? Content.Shared)?.peerName?.takeIf { it.isNotBlank() }?.let { SharedBadge(peerName = it) }
            }
        }

        CardCaption(
            title   = extras.caption ?: item.displayTitle,
            code    = if (extras.caption == null) captionCode(item) else null,
            focused = focused,
        )
    }
}

/** Lo que solo llevan algunas tarjetas: otro texto debajo, o de dónde viene (en Buscar). */
@Immutable
class CardExtras(val caption: String? = null, val mark: CardMark? = null)

@Immutable
class CardMark(val icon: ImageVector, val tint: Color, val label: String)

private val NoCardExtras = CardExtras()

@Composable
private fun BoxScope.OriginMark(mark: CardMark) {
    Box(
        contentAlignment = Alignment.Center,
        modifier         = Modifier
            .align(Alignment.TopStart)
            .padding(6.dp)
            .size(20.dp)
            .background(Color.Black.copy(alpha = 0.6f), CircleShape),
    ) { Icon(mark.icon, contentDescription = mark.label, tint = mark.tint, modifier = Modifier.size(12.dp)) }
}

/** Borde blanco de foco que entra con la escala (alpha = progreso 0..1). */
internal fun Modifier.focusBorder(progress: () -> Float): Modifier = drawWithContent {
    drawContent()
    val p = progress()
    if (p > 0f) {
        val stroke = FOCUS_BORDER.toPx()
        drawRoundRect(
            color        = Color.White.copy(alpha = p),
            topLeft      = Offset(stroke / 2, stroke / 2),
            size         = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(CARD_CORNER.toPx() - stroke / 2),
            style        = Stroke(width = stroke),
        )
    }
}

/**
 * Título bajo el artwork: apagado en reposo, primario y SemiBold al enfocar.
 * En episodios añade el código ("T3 · E1") apagado: en Continuar viendo y
 * A continuación el título es la serie y dos capítulos se confundían.
 */
@Composable
private fun CardCaption(title: String, code: String?, focused: Boolean) {
    Spacer(Modifier.height(8.dp))
    val text = if (code == null) {
        AnnotatedString(title)
    } else {
        buildAnnotatedString {
            append(title)
            withStyle(SpanStyle(color = TextMuted, fontWeight = FontWeight.Medium)) { append("  $code") }
        }
    }
    Text(
        text       = text,
        color      = if (focused) TextPrimary else TextSecondary,
        style      = MaterialTheme.typography.labelLarge,
        fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
        maxLines   = if (code == null) 2 else 1,
        overflow   = TextOverflow.Ellipsis,
        modifier   = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
    )
}

/**
 * Fondo para tarjetas sin artwork: degradado de superficie + inicial
 * del título. Se pinta siempre debajo de la imagen, así también cubre
 * el instante de carga y los fallos de red sin parpadeo a negro.
 */
@Composable
private fun BoxScope.ArtworkPlaceholder(title: String) {
    val initial = title.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "·"
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(
                Brush.verticalGradient(
                    0f to BgElevated,
                    1f to BgCard,
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text       = initial,
            color      = TextMuted,
            style      = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Barra de lo visto, separada del canto: pegada a él la tapaba el borde de foco. */
@Composable
private fun BoxScope.ProgressStripe(progressPct: Float) {
    Box(
        modifier = Modifier.matchParentSize().drawBehind {
            liquidBar(tubeAtBottom(4.dp.toPx(), 8.dp.toPx(), 8.dp.toPx()), progressPct, track = StripeTrack)
        },
    )
}

/** Oscura: sobre un fotograma claro, una pista blanca no se vería. */
private val StripeTrack = Color.Black.copy(alpha = 0.5f)

@Composable
private fun captionCode(item: Content): String? = when (item) {
    is Content.Episode -> episodeCode(item)
    is Content.Shared  -> sharedEpisodeCode(item)
    else               -> null
}

/** Visto, o por dónde vas. */
@Composable
private fun BoxScope.WatchState(watched: Boolean, progressPct: Float) {
    if (watched) {
        WatchedBadge()
    } else if (progressPct > 0f) {
        ProgressStripe(progressPct = progressPct)
    }
}

@Composable
private fun BoxScope.WatchedBadge() {
    Icon(
        imageVector        = Icons.Default.Check,
        contentDescription = stringResource(R.string.series_episode_watched),
        tint               = Color.White,
        modifier           = Modifier
            .align(Alignment.TopEnd)
            .padding(8.dp)
            .size(20.dp)
            .background(Color.Black.copy(alpha = SHARED_BADGE_ALPHA), CircleShape)
            .padding(3.dp),
    )
}

/** Píldora "5 películas" abajo a la derecha en las carátulas de colección. */
@Composable
private fun BoxScope.CountBadge(text: String) {
    Text(
        text     = text,
        color    = Color.White,
        style    = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(6.dp)
            .background(Color.Black.copy(alpha = SHARED_BADGE_ALPHA), CircleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/**
 * Píldora "● Pedro" arriba a la izquierda en los items que comparte un
 * servidor amigo: de un vistazo se sabe de quién es (igual que la web).
 */
@Composable
private fun BoxScope.SharedBadge(peerName: String) {
    androidx.compose.foundation.layout.Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(6.dp)
            .background(Color.Black.copy(alpha = SHARED_BADGE_ALPHA), CircleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(SharedOnline),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text     = peerName,
            color    = Color.White,
            style    = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = SharedBadgeMaxWidth),
        )
    }
}

/**
 * Si las tarjetas de items de amigos llevan la píldora con su nombre. Sí en
 * rails que mezclan amigos (Inicio, "Seguir viendo"); no en el rail de UNA
 * biblioteca, cuyo título ya dice de quién es.
 */
val LocalSharedBadge: androidx.compose.runtime.ProvidableCompositionLocal<Boolean> =
    androidx.compose.runtime.staticCompositionLocalOf { true }

private const val SHARED_BADGE_ALPHA = 0.65f
private val SharedBadgeMaxWidth = 90.dp

/** Verde "en línea" de la web (emerald-400). */
private val SharedOnline = Color(0xFF34D399)
