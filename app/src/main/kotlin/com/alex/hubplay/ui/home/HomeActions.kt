package com.alex.hubplay.ui.home

import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.data.OnlineList
import com.alex.hubplay.data.OnlineProgress
import com.alex.hubplay.ui.home.components.Tab

/**
 * Lo que Inicio puede hacer al elegir algo. Reproducir y abrir distinguen
 * el tipo (canal, item de un amigo, título online o de nuestro catálogo) en
 * un solo sitio, para el hero y para los rails.
 */
@Immutable
class HomeActions(
    val onOpenItem:      (itemId: String, kind: MediaKind) -> Unit,
    val onPlayItem:      (itemId: String, resumePosSec: Long) -> Unit,
    val onPlayChannel:   (channelId: String) -> Unit,
    val shared:          SharedActions,
    val online:          OnlineActions,
    val onNavigateToTab: (Tab) -> Unit,
    val onOpenSettings:  () -> Unit = {},
) {
    /** Items de un amigo. */
    @Immutable
    class SharedActions(
        val onOpen: (Content.Shared) -> Unit,
        val onPlay: (Content.Shared, Long) -> Unit,
    )

    /** Títulos y listas de los add-ons. */
    @Immutable
    class OnlineActions(
        val onOpen:     (type: String, id: String) -> Unit,
        val onResume:   (OnlineProgress) -> Unit,
        /** "Ver todo" de una lista. */
        val onOpenList: (OnlineList) -> Unit,
    )

    fun play(item: Content) {
        when (item) {
            is Content.Shared      -> shared.onPlay(item, item.resumePosSec)
            is Content.Online      -> item.progress?.let(online.onResume) ?: open(item)
            is Content.LiveChannel -> onPlayChannel(item.id)
            else                   -> onPlayItem(item.id, (item as? Content.Resumable)?.resumePosSec ?: 0L)
        }
    }

    fun open(item: Content) {
        when (item) {
            is Content.Shared      -> shared.onOpen(item)
            is Content.Online      -> online.onOpen(item.onlineType, item.onlineId)
            is Content.LiveChannel -> onPlayChannel(item.id)
            else                   -> onOpenItem(item.id, item.kind)
        }
    }
}

/** Lo que una fila de Inicio necesita de la pantalla. */
internal class SectionEvents(
    val actions:       HomeActions,
    val onCardFocused: (Content) -> Unit,
    /** Mantener OK, en las filas que lo admiten (Seguir viendo). */
    val onLongSelect:  (Content) -> Unit,
    val onChoose:      (OnlineList) -> Unit,
)
