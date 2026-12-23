package com.alex.hubplay.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

typealias FetchGuide = suspend (channelIds: List<String>, from: Instant, to: Instant) -> Map<String, List<EpgProgram>>

/**
 * La guía de TV por partes: la pantalla dice qué canales enseña ([show]) y se
 * pide solo la que falta o se ha quedado vieja. Entera son varios MB con miles
 * de canales. Va de una petición en una: al pasar rápido por la lista no se
 * acumulan, y la siguiente ya es de lo que se ve en ese momento.
 *
 * Todo en el hilo de [scope] (el principal). [onLoaded] recibe todos los
 * canales pedidos: con la lista vacía, no tienen guía.
 */
class ChannelGuide(
    private val fetch:    FetchGuide,
    private val scope:    CoroutineScope,
    private val now:      () -> Instant = Instant::now,
    private val onLoaded: (Map<String, List<EpgProgram>>) -> Unit,
) {
    private val loadedAt = HashMap<String, Instant>()
    private var shown = emptyList<String>()
    private var job: Job? = null

    /** Llamarlo otra vez con lo mismo renueva lo que ya esté viejo. */
    fun show(channelIds: List<String>) {
        shown = channelIds.distinct()
        if (job?.isActive == true || pending().isEmpty()) return
        job = scope.launch {
            var ok = true
            while (ok && pending().isNotEmpty()) {
                delay(SETTLE_MS)
                ok = load(pending())
            }
        }
    }

    private fun pending(): List<String> {
        val oldest = now().minus(FRESH)
        return shown.filter { id -> loadedAt[id]?.isAfter(oldest) != true }
    }

    private suspend fun load(ids: List<String>): Boolean {
        val at = now()
        return runCatching { if (ids.isEmpty()) emptyMap() else fetch(ids, at.minus(BEHIND), at.plus(AHEAD)) }
            .onSuccess { guide ->
                ids.forEach { loadedAt[it] = at }
                onLoaded(ids.associateWith { guide[it].orEmpty() })
            }
            .onFailure { Log.w(TAG, "guide failed", it) }
            .isSuccess
    }

    private companion object {
        const val TAG = "ChannelGuide"
        const val SETTLE_MS = 100L
        val FRESH: Duration = Duration.ofMinutes(30)

        /** La guía por horas enseña desde la media hora anterior hasta 6 h después. */
        val BEHIND: Duration = Duration.ofHours(1)
        val AHEAD: Duration = Duration.ofHours(7)
    }
}
