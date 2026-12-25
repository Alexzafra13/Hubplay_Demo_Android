package com.alex.hubplay.ui.home.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.alex.hubplay.R
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

/** "Ver todo" al final de la fila, del tamaño de una carátula. */
@Composable
internal fun SeeAllCard(onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(
        targetValue   = if (focused) 1f else 0f,
        animationSpec = tween(FOCUS_MS, easing = FastOutSlowInEasing),
        label         = "see-all-focus",
    )
    val shape = RoundedCornerShape(8.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier            = Modifier
            .zIndex(if (focused) 1f else 0f)
            .width(railCardWidth(CardStyle.PosterCompact))
            .height(RAIL_CARD_HEIGHT)
            .graphicsLayer {
                val scale = 1f + (SEE_ALL_SCALE - 1f) * progress
                scaleX = scale
                scaleY = scale
            }
            .background(Color.White.copy(alpha = BG_IDLE + (BG_FOCUS - BG_IDLE) * progress), shape)
            .border(3.dp, Color.White.copy(alpha = progress), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication        = null,
                onClick           = onClick,
            ),
    ) {
        Icon(
            imageVector        = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint               = if (focused) TextPrimary else TextSecondary,
            modifier           = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text       = stringResource(R.string.explore_see_all),
            style      = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color      = if (focused) TextPrimary else TextSecondary,
        )
    }
}

private const val FOCUS_MS = 180
private const val SEE_ALL_SCALE = 1.07f
private const val BG_IDLE = 0.12f
private const val BG_FOCUS = 0.16f
