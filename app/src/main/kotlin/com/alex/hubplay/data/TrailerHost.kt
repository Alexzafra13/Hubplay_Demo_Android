package com.alex.hubplay.data

import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/** Lo que una pantalla quiere reproducir como trailer de fondo. */
data class TrailerRequest(
    val itemId:   String,
    val videoKey: String,
    val site:     String,
    /** Tiene que haber acabado entonces (`System.nanoTime`): si no cabe entero, no se enseña. */
    val endsByNanos: Long? = null,
)

/**
 * Singleton del trailer hero. Vive a nivel de Activity (provisto vía
 * [LocalTrailerHost]) para que el WebView de [TrailerHostOverlay] sobreviva
 * a la navegación entre Home / Detail / Series — el vídeo sigue sonando
 * mientras la UI alrededor cambia.
 *
 * **Modelo de claims por referencia**: cada pantalla que quiere un trailer
 * llama `activate(...)` al entrar y `deactivate(token)` al salir (vía
 * `DisposableEffect`). El claim más reciente gana. Cuando la lista de
 * claims queda vacía, esperamos 500ms antes de ocultar — eso absorbe el
 * gap durante la transición de navegación: la pantalla saliente libera su
 * claim DESPUÉS de que la entrante haya añadido el suyo, pero si el orden
 * se altera por un frame, la espera evita un parpadeo.
 *
 * Si el nuevo claim activo tiene la MISMA `videoKey` que el actual, no se
 * resetea nada — el WebView sigue reproduciendo el mismo vídeo, sólo cambia
 * el contexto. Si cambia, reseteo `revealed` y `currentTimeSec` para que la
 * próxima carga arranque limpia.
 */
class TrailerHost(private val scope: CoroutineScope) {
    private val claims = linkedMapOf<UUID, TrailerRequest>()
    private var hideJob: Job? = null

    private val _current = mutableStateOf<TrailerRequest?>(null)
    val current: State<TrailerRequest?> = _current

    private val _revealed = mutableStateOf(false)
    val revealed: State<Boolean> = _revealed

    private val _currentTimeSec = mutableStateOf(0L)
    val currentTimeSec: State<Long> = _currentTimeSec

    /** El tráiler pedido ya no se verá más: acabó, falló o no cabía. */
    private val _over = mutableStateOf(false)
    val over: State<Boolean> = _over

    /**
     * `true` cuando el último ocultado fue el tráiler acabando por sí solo
     * (o a punto de acabar). Las pantallas lo usan para elegir la animación
     * de vuelta al backdrop: fundido suave si el vídeo terminó (todavía se
     * está viendo su último segundo, no hay nada feo que tapar) y snap en
     * el resto de casos (cambio de card, navegación, error), donde la
     * WebView de debajo puede estar pintando la end-screen de YouTube.
     */
    private val _fadeOutOnHide = mutableStateOf(false)
    val fadeOutOnHide: State<Boolean> = _fadeOutOnHide

    // Cache de `isEmbeddable` por videoKey. Sin esto, cada cambio de card
    // dispara un GET HTTPS a youtube.com/oembed (~300-800 ms en wifi
    // doméstica + CPU lento). Un trailer no se vuelve no-embeddable
    // entre foco y foco. Se mantiene en memoria toda la sesión.
    private val embeddabilityCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    fun getCachedEmbeddable(videoKey: String): Boolean? = embeddabilityCache[videoKey]
    fun cacheEmbeddable(videoKey: String, value: Boolean) { embeddabilityCache[videoKey] = value }

    /**
     * Activa un claim para este item/key/site. [startAtSec] permite sembrar
     * la posición de arranque cuando la key es NUEVA — útil para entrar a
     * Detail por deep link con `&trailerResume=120`. Si la key ya es la
     * activa (continuidad Home→Detail), startAtSec se ignora porque el
     * `WebView` no se recarga.
     */
    @Synchronized
    fun activate(itemId: String, videoKey: String, site: String, startAtSec: Long = 0L, endsByNanos: Long? = null): UUID {
        val token = UUID.randomUUID()
        claims[token] = TrailerRequest(itemId, videoKey, site, endsByNanos)
        recompute(seedTimeSec = startAtSec)
        return token
    }

    @Synchronized
    fun deactivate(token: UUID) {
        claims.remove(token)
        recompute(seedTimeSec = 0L)
    }

    /**
     * Como [deactivate], pero un tráiler a medias se corta ya si nadie más
     * lo quiere: en un canal de HubPlay TV lo siguiente trae su sonido.
     */
    @Synchronized
    fun release(token: UUID) {
        claims.remove(token)
        // Si está acabando, que le dé tiempo a fundirse.
        recompute(seedTimeSec = 0L, hideAfterMs = if (_fadeOutOnHide.value) TRAILER_END_FADE_MS.toLong() else HIDE_DEBOUNCE_MS)
        if (claims.isEmpty() && !_fadeOutOnHide.value) hideNow()
    }

    /** Llamado desde el JS bridge cuando YouTube reporta progreso real. */
    fun reportPlaying() {
        _fadeOutOnHide.value = false
        _revealed.value = true
    }

    /**
     * Llamado cuando el vídeo termina o falla. Oculta el alpha pero NO
     * toca el claim — la pantalla sigue activa, simplemente el trailer
     * no se ve hasta que se mueva el foco a otro item (key distinta).
     *
     * [graceful] = el tráiler llegó (o está llegando) a su fin de forma
     * natural: las pantallas hacen un fundido de vuelta al backdrop en vez
     * de un corte. `false` para fallos y watchdogs.
     */
    fun reportEnded(graceful: Boolean = false) {
        _fadeOutOnHide.value = graceful
        _revealed.value = false
        _over.value = true
    }

    /** Llamado periódicamente con la posición del vídeo (en segundos). */
    fun reportTime(sec: Long) { _currentTimeSec.value = sec }

    /**
     * Limpia el host AHORA — sin esperar al debounce de 500ms. Usado por
     * HomeScreen cuando el usuario mueve el foco a una card sin trailer:
     * queremos que el WebView del trailer ANTERIOR desaparezca al instante
     * (audio incluido), no que se quede sonando 500ms mientras vemos otra
     * card. NO toca `claims` — si una pantalla activa un claim después,
     * el host vuelve a estado normal.
     */
    @Synchronized
    fun hideNow() {
        hideJob?.cancel()
        hideJob = null
        _current.value = null
        _revealed.value = false
        _fadeOutOnHide.value = false
        _currentTimeSec.value = 0L
    }

    private fun recompute(seedTimeSec: Long, hideAfterMs: Long = HIDE_DEBOUNCE_MS) {
        val newCurrent = claims.values.lastOrNull()
        val prev = _current.value

        if (newCurrent != null) {
            hideJob?.cancel()
            hideJob = null
            if (prev?.videoKey != newCurrent.videoKey) {
                // Key nueva: limpiamos estado de reveal/posición. El
                // seedTimeSec del caller (Detail con resume, normal=0)
                // sobreescribe el reset por defecto.
                _revealed.value = false
                _over.value = false
                _fadeOutOnHide.value = false
                _currentTimeSec.value = seedTimeSec
            }
            _current.value = newCurrent
        } else {
            hideJob?.cancel()
            hideJob = scope.launch {
                delay(hideAfterMs)
                _current.value = null
                _revealed.value = false
                _fadeOutOnHide.value = false
                _currentTimeSec.value = 0L
            }
        }
    }

    companion object {
        private const val HIDE_DEBOUNCE_MS = 500L
    }
}

/** Lo que tarda la imagen en volver sobre un tráiler que acaba; la página avisa 2 s antes del final. */
const val TRAILER_END_FADE_MS = 1_600

val LocalTrailerHost = compositionLocalOf<TrailerHost> {
    error("TrailerHost not provided")
}

/**
 * Mantiene vivo el tráiler que ya suena mientras una ficha carga.
 *
 * Inicio suelta su claim al navegar y el host oculta el tráiler a los
 * [TrailerHost] 500 ms si nadie lo reclama; la ficha solo lo reclama
 * cuando llega el item del servidor. Con una red lenta (> 500 ms) el
 * tráiler se cortaba y volvía a arrancar al cargar: salto feo justo al
 * entrar. Mientras [loading], esto reclama lo que esté sonando (misma
 * key → el WebView ni se entera); al cargar se suelta y manda el claim
 * real de la ficha (o, si el item no tiene tráiler, se oculta como antes).
 */
@androidx.compose.runtime.Composable
fun HoldTrailerWhileLoading(itemId: String, loading: Boolean) {
    val host = LocalTrailerHost.current
    androidx.compose.runtime.DisposableEffect(loading) {
        val playing = host.current.value
        val token = if (loading && playing?.itemId == itemId) {
            host.activate(playing.itemId, playing.videoKey, playing.site)
        } else {
            // El de otro título se quedaba a la vista, sin nada encima, hasta cargar este.
            if (loading) host.hideNow()
            null
        }
        onDispose { token?.let { host.deactivate(it) } }
    }
}
