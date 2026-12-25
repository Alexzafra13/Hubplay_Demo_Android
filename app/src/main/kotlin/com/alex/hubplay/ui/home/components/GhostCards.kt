package com.alex.hubplay.ui.home.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Carátulas fantasma que laten mientras llega una lista, en lugar de "Cargando…". */
@Composable
internal fun GhostCards() {
    val pulse = ghostPulse()
    val width = railCardWidth(CardStyle.PosterCompact)
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier              = Modifier.padding(start = RailContentPadding),
    ) {
        repeat(CARDS) {
            Box(
                modifier = Modifier
                    .width(width)
                    .height(RAIL_CARD_HEIGHT)
                    .graphicsLayer { alpha = pulse.value }
                    .background(Color.White, RoundedCornerShape(8.dp)),
            )
        }
    }
}

/** El latido; se lee al dibujar para no recomponer en cada frame. */
@Composable
internal fun ghostPulse(): State<Float> = rememberInfiniteTransition(label = "ghost").animateFloat(
    initialValue  = ALPHA_MIN,
    targetValue   = ALPHA_MAX,
    animationSpec = infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse),
    label         = "ghost-alpha",
)

private const val CARDS = 9
private const val PULSE_MS = 900
private const val ALPHA_MIN = 0.04f
private const val ALPHA_MAX = 0.10f
