package com.alex.hubplay.ui.livetv

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.alex.hubplay.data.LiveChannel
import kotlinx.coroutines.flow.distinctUntilChanged

/** Avisa de qué canales hay a la vista en [list], para pedir su guía. */
@Composable
internal fun ShownChannels(list: LazyListState, channels: List<LiveChannel>, onShow: (List<String>) -> Unit) {
    val show by rememberUpdatedState(onShow)
    LaunchedEffect(list, channels) {
        snapshotFlow {
            val visible = list.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) IntRange.EMPTY else guideRows(visible.first().index, visible.last().index, channels.size)
        }.distinctUntilChanged().collect { range ->
            if (!range.isEmpty()) show(channels.slice(range).map { it.id })
        }
    }
}

/** Las filas cuya guía se pide: las visibles y las de al lado, de [PAGE] en [PAGE] para no pedir en cada paso. */
internal fun guideRows(first: Int, last: Int, size: Int): IntRange {
    val from = (first - MARGIN).coerceAtLeast(0) / PAGE * PAGE
    val to = ((last + MARGIN) / PAGE + 1) * PAGE
    return from until to.coerceAtMost(size)
}

private const val PAGE = 20
private const val MARGIN = 8
