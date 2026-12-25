package com.alex.hubplay.ui.home

import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.ui.home.components.Tab

/**
 * Lo que Inicio puede hacer al elegir algo. Reproducir y abrir distinguen
 * el tipo (canal, item de un amigo o de nuestro catálogo) en un solo sitio.
 */
@Immutable
class HomeActions(
    val onOpenItem:      (itemId: String, kind: MediaKind) -> Unit,
    val onPlayItem:      (itemId: String, resumePosSec: Long) -> Unit,
    val onPlayChannel:   (channelId: String) -> Unit,
    val onOpenShared:    (Content.Shared) -> Unit,
    val onPlayShared:    (Content.Shared, Long) -> Unit,
    val onNavigateToTab: (Tab) -> Unit,
    val onOpenSettings:  () -> Unit = {},
) {
    fun play(item: Content) {
        when (item) {
            is Content.Shared      -> onPlayShared(item, item.resumePosSec)
            is Content.LiveChannel -> onPlayChannel(item.id)
            is Content.Collection  -> onOpenItem(item.id, item.kind)
            else                   -> onPlayItem(item.id, (item as? Content.Resumable)?.resumePosSec ?: 0L)
        }
    }

    fun open(item: Content) {
        when (item) {
            is Content.Shared      -> onOpenShared(item)
            is Content.LiveChannel -> onPlayChannel(item.id)
            else                   -> onOpenItem(item.id, item.kind)
        }
    }
}
