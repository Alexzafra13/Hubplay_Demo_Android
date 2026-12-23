package com.alex.hubplay.data

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Lo que pasa en el reproductor y la lista de TV tiene que saber al volver. */
sealed interface LiveTvEvent {
    /** Canal puesto, también al zapear. */
    data class Playing(val channelId: String) : LiveTvEvent

    /** Se ha visto un rato: cuenta para Recientes. */
    data class Watched(val channelId: String) : LiveTvEvent
    data class Favorite(val channelId: String, val on: Boolean) : LiveTvEvent
}

/** Une la lista de TV y el reproductor, que son pantallas distintas. */
class LiveTvSession {
    // Sin repetir lo último: a quien llega después (otro perfil) no le toca.
    private val _events =
        MutableSharedFlow<LiveTvEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<LiveTvEvent> = _events.asSharedFlow()

    fun send(event: LiveTvEvent) {
        _events.tryEmit(event)
    }

    private var zapList: List<String>? = null

    /** El próximo canal se abre desde esta sección: ↑/↓ se quedan en ella. */
    fun zapThrough(channelIds: List<String>) {
        zapList = channelIds
    }

    /** La sección, una sola vez; null = todos los canales (abierto desde Inicio o la guía). */
    fun takeZapList(): List<String>? = zapList.also { zapList = null }
}
