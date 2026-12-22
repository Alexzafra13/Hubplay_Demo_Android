package com.alex.hubplay.ui.player

import android.media.MediaPlayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.R
import com.alex.hubplay.data.HubTvSlot
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.player.PlayerState
import kotlinx.coroutines.delay

/**
 * ¿Está puesta la cortinilla? Al menos lo que pide [IdentCue.minMs] y hasta
 * que el vídeo está listo o es un hueco. Una vez quitada no
 * vuelve en ese programa: un corte de red no la saca.
 */
@Composable
internal fun rememberIdentOn(screen: HubTvScreen?, state: PlayerState): Boolean {
    // Con un fallo también se quita: el mensaje va en su sitio.
    val videoReady = state.isReady || state.error != null
    val cue = screen?.ident
    val since = remember(cue?.id) { System.nanoTime() }
    var longEnough by remember(cue?.id, cue?.minMs) { mutableStateOf(false) }
    var seen by remember(cue?.id) { mutableStateOf(false) }
    LaunchedEffect(cue?.id, cue?.minMs) {
        if (cue == null) return@LaunchedEffect
        delay(cue.minMs - (System.nanoTime() - since) / NANOS_PER_MS)
        longEnough = true
    }
    LaunchedEffect(cue?.id, screen?.params, videoReady) {
        if (screen?.params != null && videoReady) seen = true
    }
    return cue != null && !(longEnough && (seen || screen.isGap))
}

/**
 * La cortinilla del canal, como en la tele: una línea de luz de su color se
 * abre, el logo sale de ella y le cruza un brillo. Si empieza una cita
 * ("Cine de noche"), la presenta. Suena lo que diga [IdentCue.tune].
 */
@Composable
internal fun HubTvIdentLayer(screen: HubTvScreen?, channel: LiveChannel?, visible: Boolean) {
    AnimatedVisibility(
        visible = visible,
        // De golpe: con fundido se vería lo que había antes.
        enter   = EnterTransition.None,
        exit    = fadeOut(tween(FADE_OUT_MS)),
    ) {
        val cue = screen?.ident ?: return@AnimatedVisibility
        key(cue.id) {
            IdentTune(cue.tune)
            Ident(
                channel = channel,
                slot    = screen.program?.takeUnless { slot -> slot.isGap },
                session = cue.session,
                quick   = cue.tune == null,
            )
        }
    }
}

@Composable
internal fun Ident(channel: LiveChannel?, slot: HubTvSlot?, session: String?, quick: Boolean) {
    val color = remember(channel?.logoBg) { channelColor(channel?.logoBg) }
    val drift by played(DRIFT_MS, easing = LinearOutSlowInEasing)
    val line by played(LINE_MS)
    val rise by played(RISE_MS, delayMs = RISE_DELAY_MS)
    val shine by played(SHINE_MS, delayMs = SHINE_DELAY_MS, easing = FastOutSlowInEasing)
    // Zapeando, el nombre del canal sale en el acto.
    val text by played(if (quick) TEXT_QUICK_MS else TEXT_MS, delayMs = if (quick) 0 else TEXT_DELAY_MS, easing = LinearEasing)
    Box(Modifier.fillMaxSize().background(Color.Black).drawBehind { lights(color, drift) }) {
        // Medio de arriba: el logo sube desde detrás de la línea.
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier         = Modifier
                .fillMaxWidth()
                .fillMaxSize(HALF)
                .align(Alignment.TopCenter)
                .graphicsLayer { clip = true }
                .padding(bottom = 22.dp),
        ) {
            Image(
                painter            = painterResource(R.drawable.hubplaytv_logo),
                contentDescription = channel?.name,
                modifier           = Modifier
                    .height(54.dp)
                    .graphicsLayer {
                        alpha = rise
                        translationY = (1f - rise) * size.height * RISE_FROM
                        // Capa propia: el brillo solo pinta sobre las letras.
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        val glow = size.width * SHINE_WIDTH
                        val x = -glow + (size.width + glow) * shine
                        drawRect(
                            brush     = Brush.horizontalGradient(
                                listOf(Color.Transparent, Color.White, Color.Transparent), startX = x, endX = x + glow,
                            ),
                            blendMode = BlendMode.SrcAtop,
                        )
                    },
            )
        }
        Box(
            Modifier
                .align(Alignment.Center)
                .width(480.dp)
                .height(2.dp)
                .graphicsLayer {
                    alpha = line
                    scaleX = line
                }
                .background(Brush.horizontalGradient(listOf(Color.Transparent, color, Color.White, color, Color.Transparent))),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier            = Modifier
                .fillMaxWidth()
                .fillMaxSize(HALF)
                .align(Alignment.BottomCenter)
                .padding(top = 24.dp, start = 64.dp, end = 64.dp)
                .graphicsLayer { alpha = text },
        ) {
            IdentText(channel, slot, session)
        }
    }
}

@Composable
private fun IdentText(channel: LiveChannel?, slot: HubTvSlot?, session: String?) {
    val sessionName = sessionLabel(session)
    if (sessionName != null) {
        Text(sessionName, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
    } else {
        Text(
            text       = listOfNotNull(channel?.numberLabel, channel?.name).joinToString("  ·  "),
            color      = Color.White.copy(alpha = 0.9f),
            fontSize   = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
    if (slot == null) return
    Text(
        text      = listOf(slot.title, slot.subtitle).filter { it.isNotBlank() }.joinToString(" · "),
        color     = Color.White.copy(alpha = 0.8f),
        fontSize  = 18.sp,
        textAlign = TextAlign.Center,
        maxLines  = 1,
        overflow  = TextOverflow.Ellipsis,
        modifier  = Modifier.padding(top = 8.dp),
    )
}

/** Dos luces del color del canal que se cruzan despacio. */
private fun DrawScope.lights(color: Color, drift: Float) {
    val shift = size.width * (drift - HALF) * LIGHT_TRAVEL
    val radius = size.width * (LIGHT_FROM + LIGHT_GROW * drift)
    fun light(center: Offset, alpha: Float) =
        drawRect(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center, radius))
    light(Offset(size.width * LIGHT_X + shift, size.height * LIGHT_Y), alpha = 0.38f)
    light(Offset(size.width * (1f - LIGHT_X) - shift, size.height * (1f - LIGHT_Y)), alpha = 0.22f)
}

/** De 0 a 1 una vez, al aparecer. */
@Composable
private fun played(ms: Int, delayMs: Int = 0, easing: Easing = SettleEasing): State<Float> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(ms, delayMs, easing)) }
    return progress.asState()
}

/** La sintonía; se corta si la cortinilla se quita antes (zapping, salir). */
@Composable
private fun IdentTune(tune: HubTvTune?) {
    val res = when (tune) {
        HubTvTune.Short -> R.raw.hubtv_ident_short
        HubTvTune.Full -> R.raw.hubtv_ident
        null -> return
    }
    val context = LocalContext.current
    DisposableEffect(res) {
        // null si el aparato no puede con otro audio: va sin música.
        val player: MediaPlayer? = MediaPlayer.create(context, res)
        player?.start()
        onDispose { player?.release() }
    }
}

/** "Cine de noche"… null si no es una cita que conozcamos. */
@Composable
internal fun sessionLabel(session: String?): String? = when (session) {
    "afternoon" -> stringResource(R.string.hubtv_session_afternoon)
    "prime" -> stringResource(R.string.hubtv_session_prime)
    "family" -> stringResource(R.string.hubtv_session_family)
    else -> null
}

/** El color que eligió el admin; sin él, el cian de HubPlay. */
private fun channelColor(hex: String?): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(BrandCyan)

private val BrandCyan = Color(0xFF0DBFFF)
private val SettleEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
private const val NANOS_PER_MS = 1_000_000L
private const val HALF = 0.5f
private const val FADE_OUT_MS = 450
private const val DRIFT_MS = 7_000
private const val LINE_MS = 700
private const val RISE_MS = 900
private const val RISE_DELAY_MS = 350
private const val RISE_FROM = 1.1f
private const val SHINE_MS = 900
private const val SHINE_DELAY_MS = 1_200
private const val TEXT_MS = 600
private const val TEXT_DELAY_MS = 300
private const val TEXT_QUICK_MS = 150
private const val SHINE_WIDTH = 0.33f
private const val LIGHT_X = 0.25f
private const val LIGHT_Y = 0.4f
private const val LIGHT_TRAVEL = 0.24f
private const val LIGHT_FROM = 0.42f
private const val LIGHT_GROW = 0.13f
