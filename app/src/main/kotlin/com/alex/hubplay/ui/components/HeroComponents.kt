package com.alex.hubplay.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.AccentHover
import com.alex.hubplay.ui.theme.OnAccent

/**
 * Shared hero-surface bits used by both DetailScreen (movies) and
 * SeriesScreen. Keeping them in one place keeps the two surfaces
 * visually consistent — the back pill, the focus visuals, and the
 * Netflix-style "fill width" pill button all behave identically.
 */

/**
 * Floating back button with the Accent border + scale visual that the
 * rest of the TV-focus surfaces use. Pass alignment / padding via the
 * `modifier` parameter at the call site.
 */
@Composable
fun BackPill(
    onBack:   () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue   = if (focused) 1.08f else 1.0f,
        animationSpec = tween(180),
        label         = "back-pill-scale",
    )
    IconButton(
        onClick  = onBack,
        modifier = modifier
            .scale(scale)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(2.dp, Accent, CircleShape) else Modifier),
    ) {
        Icon(
            imageVector        = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.action_back),
            tint               = Color.White,
        )
    }
}

/**
 * Netflix-style hero CTA pill. Two variants:
 *  - `primary = true`  → bright white background, dark text (the
 *    "Reanudar / Reproducir" main action). Optionally takes a
 *    [focusRequester] so the host screen can grant it initial focus.
 *  - `primary = false` → subdued surface-variant fill (secondary
 *    actions like "Episodios" or "Mi lista").
 *
 * Focus visual: 1.04 scale + Accent border. The caller is responsible
 * for sizing — pass `Modifier.fillMaxWidth(0.62f)` for a vertical stack,
 * `Modifier.width(170.dp)` to match a poster width, etc.
 */
@Composable
fun HeroCtaButton(
    label:          String,
    icon:           ImageVector,
    primary:        Boolean,
    enabled:        Boolean = true,
    onClick:        () -> Unit,
    /** Para pedirle el foco, pasar `Modifier.focusRequester(...)` aquí. */
    modifier:       Modifier = Modifier,
    /** Lo visto (0..1): barra fina en el borde inferior del botón (Reanudar). */
    progress:       Float? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue   = if (focused) 1.04f else 1.0f,
        animationSpec = tween(180),
        label         = "cta-scale",
    )

    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        primary  -> Color.White
        else     -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        primary  -> OnAccent
        else     -> MaterialTheme.colorScheme.onBackground
    }

    Row(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(8.dp))
            .onFocusChanged { focused = it.isFocused }
            .background(bg)
            .then(if (progress != null) Modifier.progressStripe(progress) else Modifier)
            .then(
                if (focused) Modifier.border(2.dp, Accent, RoundedCornerShape(8.dp))
                else Modifier,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = fg)
        Text(
            text       = label,
            style      = MaterialTheme.typography.titleMedium,
            color      = fg,
            fontWeight = FontWeight.SemiBold,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
        )
    }
}

/** Barra de progreso de 4 dp pegada al borde inferior (pista + lo visto). */
private fun Modifier.progressStripe(progress: Float): Modifier = drawWithContent {
    drawContent()
    val h = PROGRESS_STRIPE_HEIGHT.toPx()
    val top = size.height - h
    drawRect(color = Color.Black.copy(alpha = PROGRESS_TRACK_ALPHA), topLeft = Offset(0f, top), size = Size(size.width, h))
    drawRect(color = Accent, topLeft = Offset(0f, top), size = Size(size.width * progress.coerceIn(0f, 1f), h))
}

private val PROGRESS_STRIPE_HEIGHT = 4.dp
private const val PROGRESS_TRACK_ALPHA = 0.18f

/**
 * Round icon-only button — used for the "more options" 3-dots affordance
 * on the detail screen, and any other secondary single-icon action.
 * Focus visual matches BackPill / HeroCtaButton so it sits naturally in
 * a row with them.
 */
@Composable
fun HeroIconButton(
    icon:               ImageVector,
    contentDescription: String,
    onClick:            () -> Unit,
    enabled:            Boolean = true,
    modifier:           Modifier = Modifier,
    size:               androidx.compose.ui.unit.Dp = ICON_BUTTON_SIZE,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue   = if (focused) 1.08f else 1.0f,
        animationSpec = tween(180),
        label         = "icon-btn-scale",
    )
    // Box + clickable en vez de material3.IconButton: sin ripple ni tamaño
    // mínimo interactivo (el foco ya se ve por el borde). Son tres o cuatro
    // por ficha y cada IconButton costaba ~4 ms de composición en el TV box.
    Box(
        modifier         = modifier
            .scale(scale)
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
            .onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(2.dp, Accent, CircleShape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector        = icon,
            contentDescription = contentDescription,
            tint               = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** Mismo tamaño que el IconButton de Material 3 al que sustituye. */
private val ICON_BUTTON_SIZE = 48.dp

// ─── Botones de la ficha (estilo "cristal") ─────────────────────────────────
//
// Sin foco: blanco translúcido con un filo fino, contenido blanco. Con foco:
// blanco sólido, contenido oscuro y un poco más grande (como Google TV /
// Apple TV). Un solo `focusProgress` anima fondo, color y escala a la vez.

/** Píldora de texto + icono de la ficha (Reproducir, Desde el principio, Episodios). */
@Composable
fun HeroGlassButton(
    label:    String,
    icon:     ImageVector,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
    enabled:  Boolean = true,
    /** Lo visto (0..1): barra fina en el borde inferior (Reanudar). */
    progress: Float? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, tween(GLASS_FOCUS_MS), label = "glass-btn")
    val fg = lerp(Color.White, GlassFocusedContent, f).copy(alpha = if (enabled) 1f else DISABLED_ALPHA)
    val shape = RoundedCornerShape(GLASS_CORNER)
    Row(
        modifier = modifier
            .graphicsLayer {
                val s = 1f + (GLASS_FOCUS_SCALE - 1f) * f
                scaleX = s
                scaleY = s
            }
            .height(GLASS_HEIGHT)
            .clip(shape)
            .onFocusChanged { focused = it.isFocused }
            .background(lerp(GlassFill, Color.White, f))
            .border(1.dp, GlassEdge.copy(alpha = GlassEdge.alpha * (1f - f)), shape)
            .then(if (progress != null) Modifier.glassProgress(progress, f) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(26.dp))
        Text(
            text       = label,
            style      = MaterialTheme.typography.titleMedium,
            color      = fg,
            fontWeight = FontWeight.SemiBold,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Acción redonda de la ficha (favorito, visto, metadatos) con su nombre
 * debajo, que solo aparece con el foco. El nombre se sale del ancho del
 * círculo hacia los lados sin empujar a los vecinos.
 */
@Composable
fun HeroRoundAction(
    icon:     ImageVector,
    label:    String,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
    /** Icono "encendido" (favorito ya marcado, visto): se pinta en acento. */
    active:   Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, tween(GLASS_FOCUS_MS), label = "glass-round")
    val rest = if (active) Accent else Color.White
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = modifier
                .graphicsLayer {
                    val s = 1f + (GLASS_ROUND_FOCUS_SCALE - 1f) * f
                    scaleX = s
                    scaleY = s
                }
                .size(GLASS_HEIGHT)
                .clip(CircleShape)
                .onFocusChanged { focused = it.isFocused }
                .background(lerp(GlassFill, Color.White, f))
                .border(1.dp, GlassEdge.copy(alpha = GlassEdge.alpha * (1f - f)), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector        = icon,
                contentDescription = label,
                tint               = lerp(rest, if (active) AccentHover else GlassFocusedContent, f),
                modifier           = Modifier.size(24.dp),
            )
        }
        Box(modifier = Modifier.width(GLASS_HEIGHT).height(GLASS_LABEL_HEIGHT), contentAlignment = Alignment.BottomCenter) {
            Text(
                text     = label,
                style    = MaterialTheme.typography.labelMedium,
                color    = Color.White,
                maxLines = 1,
                modifier = Modifier
                    .wrapContentWidth(Alignment.CenterHorizontally, unbounded = true)
                    .graphicsLayer { alpha = f },
            )
        }
    }
}

/** Barra de lo visto pegada abajo; con foco se oscurece para leerse sobre el blanco. */
private fun Modifier.glassProgress(progress: Float, focus: Float): Modifier = drawWithContent {
    drawContent()
    val h = PROGRESS_STRIPE_HEIGHT.toPx()
    val top = size.height - h
    val track = lerp(Color.White.copy(alpha = GLASS_TRACK_ALPHA), Color.Black.copy(alpha = PROGRESS_TRACK_ALPHA), focus)
    drawRect(color = track, topLeft = Offset(0f, top), size = Size(size.width, h))
    drawRect(color = Accent, topLeft = Offset(0f, top), size = Size(size.width * progress.coerceIn(0f, 1f), h))
}

/** "Reanudar 12:34" o, pasada la hora, "Reanudar 1:15:12". */
@Composable
fun resumeLabel(resumeSec: Long): String {
    val h = resumeSec / SECONDS_PER_HOUR
    val m = resumeSec % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val s = resumeSec % SECONDS_PER_MINUTE
    return if (h > 0) {
        stringResource(R.string.detail_resume_hours_format, h, m, s)
    } else {
        stringResource(R.string.detail_resume_format, m, s)
    }
}

/** Alto común de píldoras y círculos: la fila queda alineada. */
val GLASS_HEIGHT = 52.dp
private val GLASS_CORNER = 10.dp
private val GLASS_LABEL_HEIGHT = 26.dp
private val GlassFill = Color.White.copy(alpha = 0.14f)
private val GlassEdge = Color.White.copy(alpha = 0.16f)
private val GlassFocusedContent = Color(0xFF0B0F17)
private const val GLASS_FOCUS_MS = 160
private const val GLASS_FOCUS_SCALE = 1.05f
private const val GLASS_ROUND_FOCUS_SCALE = 1.1f
private const val GLASS_TRACK_ALPHA = 0.22f
private const val DISABLED_ALPHA = 0.45f
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3600L
