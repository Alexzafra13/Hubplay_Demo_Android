package com.alex.hubplay.ui.player

import android.text.format.DateFormat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.HubTvPremiere
import com.alex.hubplay.data.HubTvSlot
import com.alex.hubplay.data.LocalTrailerHost
import com.alex.hubplay.data.TrailerHost
import com.alex.hubplay.ui.components.trailerBackdropAlphaSpec
import com.alex.hubplay.ui.player.HubTvGapPlan.GapItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * El hueco antes de un programa que empieza en punto: van pasando lo que
 * viene, las películas de más tarde, estrenos de cine y el cartel de la
 * noche. El tráiler se pinta en la raíz de la app (`TrailerHostOverlay`),
 * por debajo: las tarjetas lo tapan hasta que hay imagen.
 */
@Composable
internal fun HubTvGap(screen: HubTvScreen?, channelName: String, chrome: Boolean) {
    val start = screen?.takeIf { it.isGap }?.program?.start ?: return
    val latest by rememberUpdatedState(screen)
    var turn by remember(start) { mutableStateOf(gapTurn(0, screen, start)) }
    // Lo que se ve queda fijado al empezar; null si no lleva o no se pudo ver.
    var trailer by remember(turn) { mutableStateOf(turn.item?.trailerKey) }
    val host = LocalTrailerHost.current
    DisposableEffect(turn, trailer) {
        val token = trailer?.let { host.activate(TRAILER_OWNER, it, "YouTube") }
        onDispose { token?.let(host::release) }
    }
    LaunchedEffect(turn) {
        if (trailer != null) {
            val seen = host.playThrough()
            if (seen || turn.item is GapItem.Premiere) {
                turn = followingTurn(turn, latest, start) ?: turn
                return@LaunchedEffect
            }
            trailer = null
        }
        // Con una sola cosa que enseñar, se queda.
        while (true) {
            delay(if (turn.item is GapItem.Board) BOARD_MS else CARD_MS)
            turn = followingTurn(turn, latest, start) ?: continue
        }
    }

    val playing = trailer != null && host.revealed.value && host.current.value?.videoKey == trailer
    val cover by animateFloatAsState(
        targetValue   = if (playing) 0f else 1f,
        animationSpec = trailerBackdropAlphaSpec(playing, host.fadeOutOnHide.value),
        label         = "hubtv-gap-cover",
    )
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = cover }.background(Color.Black)) {
        Crossfade(turn, Modifier.fillMaxSize(), tween(CROSSFADE_MS), label = "hubtv-gap") { shown ->
            when (val item = shown.item) {
                is GapItem.Promo -> PromoCard(item, screen.gapEndNanos)
                is GapItem.Premiere -> PremiereCard(item.film)
                is GapItem.Board -> TonightBoard(item, channelName)
                null -> Unit
            }
        }
    }
    ChannelBug(shade = playing)
    TrailerBanner(turn.item, visible = playing && !chrome)
}

/** Una vuelta del hueco: cada una es distinta aunque enseñe lo mismo. */
private data class GapTurn(val number: Int, val item: GapItem?)

private fun gapTurn(number: Int, screen: HubTvScreen, start: Instant): GapTurn {
    val leftMs = (screen.gapEndNanos - System.nanoTime()) / NANOS_PER_MS
    val fits = leftMs >= HubTvGapPlan.MIN_TRAILER_MS
    return GapTurn(number, HubTvGapPlan.item(number, screen.promos, screen.premieres, start, fits))
}

private fun followingTurn(turn: GapTurn, screen: HubTvScreen, start: Instant): GapTurn? =
    HubTvGapPlan.following(turn.number, turn.item) { gapTurn(it, screen, start).item }?.let { gapTurn(it, screen, start) }

/** Espera a que el tráiler acabe; false si no llegó a arrancar. */
private suspend fun TrailerHost.playThrough(): Boolean {
    withTimeoutOrNull(TRAILER_START_MS) { snapshotFlow { revealed.value }.first { it } } ?: return false
    withTimeoutOrNull(TRAILER_MAX_MS) { snapshotFlow { revealed.value }.first { !it } }
    return true
}

/** Con el tráiler en marcha, de qué es: arriba a la derecha, como lo que viene. */
@Composable
private fun TrailerBanner(item: GapItem?, visible: Boolean) {
    Box(Modifier.fillMaxSize()) {
        val corner = Modifier.align(Alignment.TopEnd)
        when (item) {
            is GapItem.Promo ->
                NextBanner(promoLabel(item), item.slot.title, item.slot.logoUrl, clockOf(item.slot), visible, corner)
            is GapItem.Premiere ->
                NextBanner(premiereLabel(item.film), item.film.title, null, premiereDate(item.film), visible, corner)
            else -> Unit
        }
    }
}

/** Hasta que arranca su tráiler, el título sobre negro, como en el cine. */
@Composable
private fun PremiereCard(film: HubTvPremiere) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        modifier            = Modifier.fillMaxSize().padding(horizontal = 80.dp),
    ) {
        Label(premiereLabel(film))
        Text(film.title, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

@Composable
private fun premiereLabel(film: HubTvPremiere): String =
    stringResource(if (film.inTheaters) R.string.hubtv_in_theaters else R.string.hubtv_coming_soon)

/** "25 de diciembre"; ya en cines, la fecha no dice nada. */
private fun premiereDate(film: HubTvPremiere): String? {
    if (film.inTheaters) return null
    val locale = Locale.getDefault()
    return film.releaseDate.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMMM"), locale))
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
            TitleMark(slot.title, slot.logoUrl, maxHeight = 96.dp, maxWidth = 320.dp, fontSize = 40.sp)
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
                // Debajo del logo del canal.
                .padding(start = 32.dp, end = 32.dp, top = 58.dp, bottom = 48.dp),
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
            TitleMark(slot.title, slot.logoUrl, maxHeight = 56.dp, maxWidth = 200.dp, fontSize = 22.sp)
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
internal fun TitleMark(
    title:     String,
    logoUrl:   String?,
    maxHeight: Dp,
    maxWidth:  Dp,
    fontSize:  TextUnit,
    alignment: Alignment.Horizontal = Alignment.Start,
) {
    if (logoUrl != null) {
        AsyncImage(
            model              = logoUrl,
            contentDescription = title,
            contentScale       = ContentScale.Fit,
            alignment          = BiasAlignment(if (alignment == Alignment.End) 1f else -1f, 0f),
            modifier           = Modifier.height(maxHeight).widthIn(max = maxWidth),
        )
    } else {
        Text(
            text       = title,
            color      = Color.White,
            textAlign  = if (alignment == Alignment.End) TextAlign.End else TextAlign.Start,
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
private const val TRAILER_OWNER = "hubtv"
private const val TRAILER_START_MS = 8_000L

/** Uno largo se corta: es un anuncio. */
private const val TRAILER_MAX_MS = 180_000L
private const val NANOS_PER_MS = 1_000_000L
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
