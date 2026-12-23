package com.alex.hubplay.ui.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.R
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.cleanGroupName
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextPrimary

/** Pestañas de arriba: esta pantalla, la guía por horas y reordenar. */
@Composable
internal fun LiveTvTabs(
    first:     FocusRequester,
    onEnter:   () -> Unit,
    shortcuts: LiveTvShortcuts,
    onFocus:   () -> Unit,
    modifier:  Modifier = Modifier,
) {
    Row(modifier = modifier.background(LiveShade, CircleShape).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LiveTab(stringResource(R.string.livetv_tab_channels), selected = true, onFocus, onEnter, Modifier.focusRequester(first))
        LiveTab(stringResource(R.string.livetv_guide_chip), selected = false, onFocus, shortcuts.onOpenGuide)
        LiveTab(stringResource(R.string.livetv_reorder), selected = false, onFocus, shortcuts.onReorderChannels)
    }
}

@Composable
private fun LiveTab(
    label:    String,
    selected: Boolean,
    onFocus:  () -> Unit,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .height(26.dp)
            .livePill(focused, selected)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text       = label,
            color      = if (focused) BgBase else Color.White,
            fontSize   = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines   = 1,
        )
    }
}

/** La ficha de la celda enfocada: el programa, o el canal si no hay guía o se está en su logo. */
@Composable
internal fun LiveTvDetail(channel: LiveChannel, row: LiveRowState, modifier: Modifier = Modifier) {
    val program = when (row.column) {
        LiveColumn.Logo -> null
        LiveColumn.Next -> row.next
        else            -> row.now
    }
    val place = if (program != null) channel.name else cleanGroupName(channel.groupName)
    val channelLine = listOfNotNull(channel.numberLabel, place)
    val noGuide = stringResource(R.string.livetv_epg_no_guide_short)
    val meta = when {
        program == null       -> channelLine + if (row.now == null && !row.isLoading) noGuide else ""
        program === row.next  -> channelLine + "${clock(program.startTime)} – ${clock(program.endTime)}" + program.category
        else                  -> channelLine + remainingLabel(program, row.time) + program.category
    }
    val favoriteHint = if (row.isFavorite) R.string.livetv_favorite_remove_hint else R.string.livetv_favorite_add_hint
    val description = when {
        program != null                                       -> program.description
        row.column == LiveColumn.Logo && !channel.isHubTv     -> stringResource(favoriteHint)
        else                                                  -> ""
    }
    Column(modifier = modifier.width(DETAIL_WIDTH), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text       = program?.title ?: channel.name,
            color      = TextPrimary,
            fontSize   = 30.sp,
            lineHeight = 35.sp,
            fontWeight = FontWeight.Bold,
            maxLines   = 2,
            overflow   = TextOverflow.Ellipsis,
        )
        Text(
            text       = meta.filter { it.isNotBlank() }.joinToString("  ·  "),
            color      = TextPrimary,
            fontSize   = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis,
        )
        if (description.isNotBlank()) {
            Text(
                text       = description,
                color      = Color.White.copy(alpha = 0.85f),
                fontSize   = 13.sp,
                lineHeight = 18.sp,
                maxLines   = 2,
                overflow   = TextOverflow.Ellipsis,
            )
        }
    }
}

private val DETAIL_WIDTH = 410.dp
