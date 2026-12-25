package com.alex.hubplay.ui.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.alex.hubplay.R
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

/**
 * El canal que tiene el foco, en vídeo, al lado de la lista, y debajo
 * [below]. [channel] llega como función y solo se lee aquí: moverse por la
 * lista no la recompone.
 */
@Composable
internal fun ChannelOrderPreview(
    channel:  () -> LiveChannel?,
    video:    ChannelOrderVideo?,
    modifier: Modifier = Modifier,
    below:    @Composable () -> Unit,
) {
    Column(modifier.width(PANEL_WIDTH), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PreviewFrame(channel(), video)
        below()
    }
}

/** Qué canal es y cómo se ordena. */
@Composable
internal fun ChannelOrderHelp(channel: () -> LiveChannel?) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        channel()?.let { PreviewCaption(it) }
        Text(stringResource(R.string.channel_order_help), color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun PreviewFrame(channel: LiveChannel?, video: ChannelOrderVideo?) {
    val frame = Modifier.fillMaxWidth().aspectRatio(VIDEO_RATIO).clip(RoundedCornerShape(12.dp))
    if (video == null) {
        Box(frame) { PreviewLogo(channel) }
        return
    }
    ChannelPreviewPlayer(
        // HubPlay TV no tiene stream que previsualizar: se queda su logo.
        channel      = channel?.takeUnless { it.isHubTv },
        authState    = video.authState,
        okHttpClient = video.okHttpClient,
        modifier     = frame,
        fallback     = { PreviewLogo(channel) },
    )
}

/** Mientras el vídeo arranca, o si el canal no emite. */
@Composable
private fun PreviewLogo(channel: LiveChannel?) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
        AsyncImage(
            model              = channel?.logoUrl,
            contentDescription = null,
            contentScale       = ContentScale.Fit,
            modifier           = Modifier.size(width = 128.dp, height = 72.dp),
        )
    }
}

@Composable
private fun PreviewCaption(channel: LiveChannel) {
    val details = channelDetails(channel)
    Column(Modifier.padding(horizontal = 2.dp)) {
        Text(
            text       = channel.name,
            color      = TextPrimary,
            fontSize   = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines   = 2,
            overflow   = TextOverflow.Ellipsis,
        )
        if (details.isNotEmpty()) {
            Text(details, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val PANEL_WIDTH = 320.dp
private const val VIDEO_RATIO = 16f / 9f
