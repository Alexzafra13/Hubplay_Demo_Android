package com.alex.hubplay.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.HubTvSlot
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Lo que tapa el vídeo de un canal de HubPlay TV mientras no hay nada que
 * ver: sintonizando (el programa que viene) o en un hueco (qué echan
 * después y a qué hora). Se funde en cuanto el vídeo se mueve, y un corte
 * de red a mitad de programa no la vuelve a sacar.
 */
@Composable
internal fun HubTvCover(screen: HubTvScreen?, isPlaying: Boolean) {
    var seen by remember(screen?.params) { mutableStateOf(false) }
    LaunchedEffect(screen?.params, isPlaying) {
        if (screen?.params != null && isPlaying) seen = true
    }
    AnimatedVisibility(
        visible = screen != null && !seen,
        // De golpe: con fundido se vería lo que había antes.
        enter   = EnterTransition.None,
        exit    = fadeOut(tween(FADE_MS)),
    ) {
        // Al irse a un canal IPTV `screen` es null: se funde en negro.
        CoverContent(screen ?: HubTvScreen())
    }
}

@Composable
private fun CoverContent(screen: HubTvScreen) {
    val shown = if (screen.isGap) screen.next else screen.program
    Box(
        modifier         = Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model              = shown?.backdropUrl,
            contentDescription = null,
            contentScale       = ContentScale.Crop,
            alpha              = BACKDROP_ALPHA,
            modifier           = Modifier.fillMaxSize(),
        )
        // Por encima del centro: abajo está el rótulo del canal al zapear.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier            = Modifier.offset(y = (-60).dp).widthIn(max = 640.dp),
        ) {
            if (screen.isGap && shown != null) {
                Text(
                    text  = stringResource(R.string.hubtv_next_at, shown.start.atZone(ZoneId.systemDefault()).format(TIME)),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = LABEL_ALPHA),
                )
            }
            ProgramName(shown)
            if (!screen.isGap && !screen.failed) {
                LoadingShimmerLine(Modifier.padding(top = 24.dp).width(160.dp).height(3.dp))
            }
        }
    }
}

/** El logo del título, o su nombre si no tiene. */
@Composable
private fun ProgramName(slot: HubTvSlot?) {
    if (slot == null) return
    if (slot.logoUrl != null) {
        AsyncImage(
            model              = slot.logoUrl,
            contentDescription = slot.title,
            contentScale       = ContentScale.Fit,
            modifier           = Modifier.padding(top = 16.dp).width(320.dp).height(120.dp),
        )
    } else {
        Text(
            text       = slot.title,
            style      = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color      = Color.White,
            textAlign  = TextAlign.Center,
            maxLines   = 2,
            overflow   = TextOverflow.Ellipsis,
            modifier   = Modifier.padding(top = 12.dp),
        )
    }
    if (slot.subtitle.isNotBlank()) {
        Text(
            text      = slot.subtitle,
            style     = MaterialTheme.typography.bodyLarge,
            color     = Color.White.copy(alpha = LABEL_ALPHA),
            textAlign = TextAlign.Center,
            maxLines  = 1,
            overflow  = TextOverflow.Ellipsis,
            modifier  = Modifier.padding(top = 8.dp),
        )
    }
}

private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private const val FADE_MS = 450
private const val BACKDROP_ALPHA = 0.35f
private const val LABEL_ALPHA = 0.8f
