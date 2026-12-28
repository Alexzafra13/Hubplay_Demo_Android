package com.alex.hubplay.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alex.hubplay.R
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase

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
 * Píldora de cristal con icono y texto. Con foco se vuelve blanca y crece un
 * poco. [primary], teñida: la acción principal, como en la web.
 */
@Composable
fun HeroGlassButton(
    label:    String,
    icon:     ImageVector,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
    primary:  Boolean = false,
    enabled:  Boolean = true,
    /** Lo visto (0..1), bajo el texto (Reanudar). */
    progress: Float? = null,
) {
    var focused by remember { mutableStateOf(false) }
    // Se lee al dibujar: el foco no recompone el botón en cada fotograma.
    val focus = animateFloatAsState(if (focused) 1f else 0f, tween(GLASS_FOCUS_MS), label = "glass-btn")
    val ink = { lerp(Color.White, BgBase, focus.value).copy(alpha = if (enabled) 1f else DISABLED_ALPHA) }
    Row(
        modifier = modifier
            .graphicsLayer {
                val s = 1f + (GLASS_FOCUS_SCALE - 1f) * focus.value
                scaleX = s
                scaleY = s
            }
            .height(GLASS_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .glassBar(CircleShape, if (primary && enabled) TintedGlass else BarFill)
            .drawBehind {
                drawRect(Color.White, alpha = focus.value)
                if (progress != null) {
                    val tube = tubeAtBottom(PROGRESS_HEIGHT.toPx(), PROGRESS_INSET.toPx(), PROGRESS_BOTTOM.toPx())
                    liquidBar(
                        tube     = tube,
                        fraction = progress,
                        track    = lerp(ProgressTrack, ProgressTrackFocused, focus.value),
                        whiten   = if (primary) 1f - focus.value else 0f,
                    )
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication        = null,
                enabled           = enabled,
                onClick           = onClick,
            )
            .padding(horizontal = 22.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painter = rememberVectorPainter(icon), contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
        BasicText(
            text     = label,
            style    = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color    = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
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

/** Alto común de píldoras y cápsulas: la fila queda alineada. */
val GLASS_HEIGHT = 52.dp
private val PROGRESS_HEIGHT = 3.dp
private val PROGRESS_INSET = 22.dp
private val PROGRESS_BOTTOM = 6.dp
private val ProgressTrack = Color.White.copy(alpha = 0.24f)
private val ProgressTrackFocused = Color.Black.copy(alpha = 0.16f)
private const val GLASS_FOCUS_MS = 160
private const val GLASS_FOCUS_SCALE = 1.05f
private const val DISABLED_ALPHA = 0.45f
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3600L
