package com.alex.hubplay.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase

/** [id] fijo: el dibujo cambia (play y pausa) y la gota no debe moverse. [active], en acento (ya en favoritos). */
internal class GlassAction(
    val id:      String,
    val icon:    ImageVector,
    val label:   String,
    val active:  Boolean = false,
    val onClick: () -> Unit,
)

/** Icono suelto en un [LensRow]: sin caja, la gota marca en cuál se está. */
@Composable
internal fun GlassIcon(lens: LiquidLens, action: GlassAction, modifier: Modifier = Modifier, size: Dp = ICON_BOX) {
    val resting = if (action.active) Accent else Color.White
    val color = remember(lens, action.id, resting) { { lerp(resting, BgBase, lens.cover(action.id)) } }
    Box(
        modifier         = modifier
            .lensRow(lens, action.id)
            .size(size)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = action.onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter            = rememberVectorPainter(action.icon),
            tint               = color,
            contentDescription = action.label,
            modifier           = Modifier.size(size * ICON_SHARE),
        )
    }
}

/**
 * Botón de cristal. Con foco no cambia de color: el cristal se enciende, se le
 * marca el canto y crece un poco. [primary], teñido del acento.
 */
@Composable
internal fun GlassButton(
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
    primary:  Boolean = false,
    enabled:  Boolean = true,
    /** Lo visto (0..1), bajo el contenido (Reanudar). */
    progress: Float? = null,
    content:  @Composable RowScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // Se lee al dibujar: el foco no recompone el botón en cada fotograma.
    val focus = animateFloatAsState(if (focused) 1f else 0f, tween(FOCUS_MS), label = "glass-btn")
    Row(
        modifier = modifier
            .graphicsLayer {
                val s = 1f + (FOCUS_SCALE - 1f) * focus.value
                scaleX = s
                scaleY = s
            }
            .height(GLASS_HEIGHT)
            .widthIn(min = GLASS_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .drawBehind {
                drawGlass(if (primary && enabled) TintedGlass else ClearGlass, focus.value)
                if (progress != null) {
                    val tube = tubeAtBottom(3.dp.toPx(), GLASS_CORNER.toPx(), 6.dp.toPx())
                    liquidBar(tube, progress, whiten = if (primary) 1f else 0f)
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication        = null,
                enabled           = enabled,
                onClick           = onClick,
            ),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        content               = content,
    )
}

/** Cuerpo translúcido, luz arriba y canto: todo dentro de la forma, sin recortar. */
private fun DrawScope.drawGlass(glass: GlassTint, focus: Float) {
    val corner = CornerRadius(GLASS_CORNER.toPx())
    drawRoundRect(Brush.verticalGradient(listOf(glass.top, glass.bottom)), cornerRadius = corner)
    if (focus > 0f) drawRoundRect(glass.lit, cornerRadius = corner, alpha = focus)
    drawRoundRect(Sheen, cornerRadius = corner)
    val rim = (1f + focus).dp.toPx()
    drawRoundRect(
        brush        = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.50f + 0.45f * focus), Color.White.copy(alpha = 0.12f + 0.73f * focus)),
        ),
        topLeft      = Offset(rim / 2, rim / 2),
        size         = Size(size.width - rim, size.height - rim),
        cornerRadius = CornerRadius(GLASS_CORNER.toPx() - rim / 2),
        style        = Stroke(rim),
    )
}

/** [lit], lo que se le suma con el foco. */
private class GlassTint(val top: Color, val bottom: Color, val lit: Color)

private val TintedGlass = GlassTint(
    top    = Accent.copy(alpha = 0.58f),
    bottom = Color(0xFF125A96).copy(alpha = 0.66f),
    lit    = Accent.copy(alpha = 0.55f),
)
private val ClearGlass = GlassTint(
    top    = Color(0xFF4A5468).copy(alpha = 0.46f),
    bottom = Color(0xFF1A2030).copy(alpha = 0.56f),
    lit    = Color.White.copy(alpha = 0.20f),
)
private val Sheen = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.20f), 0.45f to Color.Transparent)

/** Alto común de los botones de una fila. */
internal val GLASS_HEIGHT = 52.dp
internal val GLASS_CORNER = 14.dp
private val ICON_BOX = 44.dp
private const val ICON_SHARE = 0.58f
private const val FOCUS_MS = 160
private const val FOCUS_SCALE = 1.05f
