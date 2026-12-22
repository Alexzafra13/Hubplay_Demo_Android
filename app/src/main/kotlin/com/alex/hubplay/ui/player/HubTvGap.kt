package com.alex.hubplay.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.HubTvSlot
import com.alex.hubplay.ui.player.HubTvGapPlan.GapItem
import kotlinx.coroutines.delay
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * El hueco antes de un programa que empieza en punto: van pasando lo que
 * viene, las películas de más tarde y el cartel de la noche. No pide nada
 * al servidor.
 */
@Composable
internal fun HubTvGap(screen: HubTvScreen?, channelName: String) {
    if (screen?.isGap != true) return
    val items = remember(screen.promos) { HubTvGapPlan.items(screen.promos) }
    var turn by remember(screen.program?.start) { mutableIntStateOf(0) }
    LaunchedEffect(turn, items) {
        delay(if (items.getOrNull(turn % items.size.coerceAtLeast(1)) is GapItem.Board) BOARD_MS else CARD_MS)
        // Con una sola cosa que enseñar no hay a qué pasar.
        if (items.size > 1) turn++
    }
    Crossfade(turn, Modifier.fillMaxSize().background(Color.Black), tween(CROSSFADE_MS), label = "hubtv-gap") { shown ->
        when (val item = items.getOrNull(shown % items.size.coerceAtLeast(1))) {
            is GapItem.Promo -> PromoCard(item, screen.gapEndNanos)
            is GapItem.Board -> TonightBoard(item, channelName)
            null -> Unit
        }
    }
}

@Composable
private fun PromoCard(item: GapItem.Promo, gapEndNanos: Long) {
    val slot = item.slot
    Box(Modifier.fillMaxSize()) {
        MovingBackdrop(slot.backdropUrl, alpha = 0.7f)
        Box(Modifier.fillMaxSize().background(CardScrim))
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier            = Modifier.align(Alignment.CenterStart).padding(start = 56.dp).widthIn(max = 460.dp),
        ) {
            Label(promoLabel(item))
            TitleMark(slot, maxHeight = 96.dp, maxWidth = 320.dp, fontSize = 40.sp)
            if (slot.subtitle.isNotBlank()) {
                Text(
                    text     = slot.subtitle,
                    color    = Color.White.copy(alpha = 0.8f),
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(clockOf(slot), color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Bold)
                if (item.first) MinutesLeft(gapEndNanos, Modifier.padding(bottom = 10.dp))
            }
        }
    }
}

@Composable
private fun MinutesLeft(gapEndNanos: Long, modifier: Modifier) {
    var minutes by remember(gapEndNanos) { mutableIntStateOf(minutesTo(gapEndNanos)) }
    LaunchedEffect(gapEndNanos) {
        while (true) {
            delay(TICK_MS)
            minutes = minutesTo(gapEndNanos)
        }
    }
    if (minutes <= 0) return
    Text(
        text     = pluralStringResource(R.plurals.hubtv_in_minutes, minutes, minutes),
        color    = Color.White.copy(alpha = 0.7f),
        fontSize = 16.sp,
        modifier = modifier,
    )
}

private fun minutesTo(nanos: Long): Int = Math.ceil((nanos - System.nanoTime()) / NANOS_PER_MINUTE).toInt()

/** "Esta noche en HubPlay Cine": las películas que vienen, cada una en su franja. */
@Composable
private fun TonightBoard(item: GapItem.Board, channelName: String) {
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            item.slots.forEachIndexed { i, slot -> BoardPanel(slot, i) }
        }
        Text(
            text       = stringResource(if (item.tonight) R.string.hubtv_tonight_on else R.string.hubtv_next_on, channelName),
            color      = Color.White,
            fontSize   = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier   = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)))
                .padding(start = 32.dp, end = 32.dp, top = 28.dp, bottom = 48.dp),
        )
    }
}

@Composable
private fun RowScope.BoardPanel(slot: HubTvSlot, index: Int) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, tween(PANEL_MS, PANEL_DELAY_MS + index * PANEL_STAGGER_MS, LinearOutSlowInEasing))
    }
    Box(
        Modifier.weight(1f).fillMaxHeight().graphicsLayer {
            alpha = enter.value
            translationY = (1f - enter.value) * size.height * PANEL_RISE
            clip = true
        },
    ) {
        MovingBackdrop(slot.backdropUrl ?: slot.posterUrl, alpha = 1f)
        Box(Modifier.fillMaxSize().background(PanelScrim))
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier            = Modifier.align(Alignment.BottomStart).padding(28.dp),
        ) {
            sessionLabel(slot.session)?.let { Label(it) }
            TitleMark(slot, maxHeight = 56.dp, maxWidth = 200.dp, fontSize = 22.sp)
            Text(clockOf(slot), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** La imagen, acercándose despacio (solo en la capa: no recompone). */
@Composable
private fun MovingBackdrop(url: String?, alpha: Float) {
    val zoom = remember { Animatable(ZOOM_FROM) }
    LaunchedEffect(Unit) { zoom.animateTo(ZOOM_TO, tween(BOARD_MS.toInt() + CROSSFADE_MS, easing = LinearEasing)) }
    AsyncImage(
        model              = url,
        contentDescription = null,
        contentScale       = ContentScale.Crop,
        alpha              = alpha,
        modifier           = Modifier.fillMaxSize().graphicsLayer {
            scaleX = zoom.value
            scaleY = zoom.value
        },
    )
}

@Composable
internal fun Label(text: String) {
    Text(
        text          = text.uppercase(),
        color         = Color.White.copy(alpha = 0.85f),
        fontSize      = 12.sp,
        fontWeight    = FontWeight.Bold,
        letterSpacing = 2.sp,
    )
}

/** El logo de la película o la serie; si no tiene, su nombre. */
@Composable
internal fun TitleMark(slot: HubTvSlot, maxHeight: Dp, maxWidth: Dp, fontSize: TextUnit, alignment: Alignment = Alignment.CenterStart) {
    if (slot.logoUrl != null) {
        AsyncImage(
            model              = slot.logoUrl,
            contentDescription = slot.title,
            contentScale       = ContentScale.Fit,
            alignment          = alignment,
            modifier           = Modifier.height(maxHeight).widthIn(max = maxWidth),
        )
    } else {
        Text(
            text       = slot.title,
            color      = Color.White,
            fontSize   = fontSize,
            lineHeight = fontSize * LINE_HEIGHT,
            fontWeight = FontWeight.Bold,
            maxLines   = 2,
            overflow   = TextOverflow.Ellipsis,
            modifier   = Modifier.widthIn(max = maxWidth),
        )
    }
}

/** "A continuación · Cine de noche"; más tarde, solo el nombre de la cita. */
@Composable
private fun promoLabel(item: GapItem.Promo): String {
    val session = sessionLabel(item.slot.session)
    return when {
        item.first -> listOfNotNull(stringResource(R.string.hubtv_next), session).joinToString(" · ")
        session != null -> session
        HubTvGapPlan.isNight(item.slot) -> stringResource(R.string.hubtv_tonight)
        else -> stringResource(R.string.hubtv_later)
    }
}

internal fun clockOf(slot: HubTvSlot): String = slot.start.atZone(ZoneId.systemDefault()).format(CLOCK)

/** Sombras para que el texto se lea sobre cualquier imagen. */
private val CardScrim = Brush.horizontalGradient(
    listOf(Color.Black.copy(alpha = 0.9f), Color.Black.copy(alpha = 0.5f), Color.Transparent),
)
private val PanelScrim = Brush.verticalGradient(
    listOf(Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.3f), Color.Black.copy(alpha = 0.9f)),
)

private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private const val CARD_MS = 12_000L
private const val BOARD_MS = 14_000L
private const val CROSSFADE_MS = 700
private const val TICK_MS = 1_000L
private const val NANOS_PER_MINUTE = 60e9
private const val PANEL_MS = 900
private const val PANEL_DELAY_MS = 150
private const val PANEL_STAGGER_MS = 200
private const val PANEL_RISE = 0.08f
private const val ZOOM_FROM = 1.03f
private const val ZOOM_TO = 1.12f
private const val LINE_HEIGHT = 1.15f
