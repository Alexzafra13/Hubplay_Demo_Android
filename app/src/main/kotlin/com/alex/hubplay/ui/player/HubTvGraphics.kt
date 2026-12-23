package com.alex.hubplay.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.R
import kotlinx.coroutines.delay

/** Todo lo de HubPlay TV entre el vídeo y los mandos ([chrome] = a la vista). */
@Composable
internal fun HubTvLayers(ui: PlayerUiState, identOn: Boolean, chrome: Boolean, positionMs: () -> Long) {
    HubTvGap(ui.hubTv, channelName = ui.title.orEmpty(), chrome = chrome)
    HubTvIdentLayer(ui.hubTv, ui.liveChannel, visible = identOn)
    ui.hubTv?.takeIf { it.params != null && !identOn }?.let { screen ->
        HubTvGraphics(screen, chrome, remainingMs = { (screen.program?.lengthMs ?: 0L) - positionMs() })
    }
}

/**
 * El grafismo sobre el programa: el logo arriba a la izquierda y, en la
 * última media hora, la película que viene arriba a la derecha. Con los
 * mandos a la vista el aviso se aparta (ahí va el reloj).
 */
@Composable
internal fun HubTvGraphics(screen: HubTvScreen, chrome: Boolean, remainingMs: () -> Long) {
    val next = screen.next?.takeIf { it.isMovie }
    var announce by remember(screen.params) { mutableStateOf(false) }
    LaunchedEffect(screen.params) {
        // Recién entrado no se anuncia nada todavía.
        delay(SETTLE_MS)
        while (true) {
            announce = announcesNext(remainingMs())
            delay(TICK_MS)
        }
    }
    ChannelBug(shade = true)
    if (next != null) {
        Box(Modifier.fillMaxSize()) {
            NextBanner(
                label    = stringResource(R.string.hubtv_next),
                title    = next.title,
                logoUrl  = next.logoUrl,
                whenText = clockOf(next),
                visible  = announce && !chrome,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }
}

/** ¿Se anuncia ya la película que viene? */
internal fun announcesNext(remainingMs: Long): Boolean = remainingMs in 1..NEXT_MS

/** La mosca: el logo del canal, arriba a la izquierda. [shade]: sobre un vídeo, que puede ser claro. */
@Composable
internal fun ChannelBug(shade: Boolean) {
    val corner = Modifier.size(width = 230.dp, height = 110.dp)
    Box(if (shade) corner.cornerShade(right = false) else corner) {
        Image(
            painter            = painterResource(R.drawable.hubplaytv_logo),
            contentDescription = null,
            alpha              = BUG_ALPHA,
            modifier           = Modifier.padding(start = 32.dp, top = 26.dp).height(20.dp),
        )
    }
}

/** Arriba a la derecha: qué es, su título y cuándo. */
@Composable
internal fun NextBanner(
    label:    String,
    title:    String,
    logoUrl:  String?,
    whenText: String?,
    visible:  Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible  = visible,
        enter    = fadeIn(tween(BANNER_MS)) + slideInHorizontally(tween(BANNER_MS)) { it / SLIDE_FRACTION },
        exit     = fadeOut(tween(BANNER_MS)) + slideOutHorizontally(tween(BANNER_MS)) { it / SLIDE_FRACTION },
        modifier = modifier,
    ) {
        Box {
            // Sombra en la esquina: sobre un vídeo claro no se leía.
            Box(Modifier.size(width = 380.dp, height = 220.dp).cornerShade(right = true))
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier            = Modifier.align(Alignment.TopEnd).padding(end = 32.dp, top = 26.dp),
            ) {
                Label(label)
                TitleMark(
                    title     = title,
                    logoUrl   = logoUrl,
                    maxHeight = 44.dp,
                    maxWidth  = if (logoUrl != null) 170.dp else 260.dp,
                    fontSize  = 20.sp,
                    alignment = Alignment.End,
                )
                if (whenText != null) Text(whenText, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Oscurece una esquina de arriba, en elipse, hasta desaparecer. */
private fun Modifier.cornerShade(right: Boolean) = drawBehind {
    val corner = Offset(if (right) size.width else 0f, 0f)
    scale(scaleX = 1f, scaleY = size.height / size.width, pivot = corner) {
        drawCircle(
            brush  = Brush.radialGradient(ShadeColors, center = corner, radius = size.width),
            radius = size.width,
            center = corner,
        )
    }
}

private val ShadeColors = listOf(Color.Black.copy(alpha = 0.6f), Color.Black.copy(alpha = 0.35f), Color.Transparent)
private const val BUG_ALPHA = 0.8f
private const val SETTLE_MS = 10_000L
private const val NEXT_MS = 30 * 60_000L
private const val TICK_MS = 1_000L
private const val BANNER_MS = 700
private const val SLIDE_FRACTION = 8
