package com.alex.hubplay.ui.livetv

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.alex.hubplay.data.AuthState
import com.alex.hubplay.data.EpgProgram
import com.alex.hubplay.data.LiveChannel
import okhttp3.OkHttpClient

private const val AMBIENT_FADE_MS = 500

/** El canal en el que se ha parado el foco, en vídeo. Llega como función: al cambiar solo se recompone esto. */
@Composable
internal fun LiveTvBackdrop(
    channel:      () -> LiveChannel?,
    programOf:    (channelId: String) -> EpgProgram?,
    authState:    AuthState,
    okHttpClient: OkHttpClient,
    modifier:     Modifier = Modifier,
) {
    val shown = channel()
    val art = shown?.let { programOf(it.id) }?.backdropUrl?.takeIf { it.isNotBlank() }
    val ambient = rememberAmbient(imageUrl = art ?: shown?.logoUrl, colorHex = shown?.logoBg)
    Box(modifier = modifier) {
        ChannelPreviewPlayer(
            // HubPlay TV no tiene stream que previsualizar: imagen del programa.
            channel      = shown?.takeUnless { it.isHubTv },
            authState    = authState,
            okHttpClient = okHttpClient,
            modifier     = Modifier.align(Alignment.TopEnd).size(width = 640.dp, height = 360.dp),
            fallback     = { BackdropFallback(shown, art, ambient.behindVideo) },
        )
        AmbientLayer(ambient.image)
    }
}

/** Al cambiar de color, el nuevo aparece encima del anterior. */
@Composable
private fun AmbientLayer(image: ImageBitmap) {
    var settled by remember { mutableStateOf(image) }
    val fade = remember(image) { Animatable(if (image === settled) 1f else 0f) }
    LaunchedEffect(image) {
        fade.animateTo(1f, tween(AMBIENT_FADE_MS))
        settled = image
    }
    if (settled !== image) AmbientImage(settled)
    AmbientImage(image, Modifier.graphicsLayer { alpha = fade.value })
}

@Composable
private fun AmbientImage(image: ImageBitmap, modifier: Modifier = Modifier) {
    Image(bitmap = image, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = modifier.fillMaxSize())
}

/** Mientras el vídeo arranca (o si falla): imagen del programa o logo del canal. */
@Composable
private fun BackdropFallback(channel: LiveChannel?, art: String?, background: Color) {
    Box(modifier = Modifier.fillMaxSize().background(background), contentAlignment = Alignment.Center) {
        if (art != null) {
            AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            AsyncImage(
                model              = channel?.logoUrl,
                contentDescription = null,
                contentScale       = ContentScale.Fit,
                modifier           = Modifier.size(96.dp).clip(RoundedCornerShape(16.dp)),
            )
        }
    }
}
