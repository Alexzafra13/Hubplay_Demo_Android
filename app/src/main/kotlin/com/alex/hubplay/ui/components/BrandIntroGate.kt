package com.alex.hubplay.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Coordina el arranque: splash del sistema → intro de marca → pantalla.
 *
 * - [splashIconScale]: tamaño del mando que dejó el splash del sistema
 *   respecto al del intro (1 = igual). El intro corre debajo de esa capa, así
 *   que espera a que `MainActivity` avise. En Android TV no llega nunca.
 * - [contentReady]: la primera pantalla ya tiene algo que enseñar. Hasta
 *   entonces el logo tapa la carga (nada de rueda tras el logo).
 * - [covering]: el logo tapa la pantalla. `MainActivity` se traga las teclas
 *   para que un OK impaciente no reproduzca algo que aún no se ve.
 */
object BrandIntroGate {
    private val _splashIconScale = MutableStateFlow<Float?>(null)
    val splashIconScale: StateFlow<Float?> = _splashIconScale

    private val _contentReady = MutableStateFlow(false)
    val contentReady: StateFlow<Boolean> = _contentReady

    /** El intro sale una vez por proceso: volver de segundo plano no lo repite. */
    var played: Boolean = false
        private set

    @Volatile
    var covering: Boolean = false
        private set

    fun onSplashExit(iconScale: Float) {
        _splashIconScale.value = iconScale
    }

    fun onContentReady() {
        _contentReady.value = true
    }

    fun onIntroStart() {
        covering = true
    }

    fun onIntroEnd() {
        covering = false
        played = true
    }
}

/** La primera pantalla la llama con [ready] cuando ya no está cargando. */
@Composable
fun ReportContentReady(ready: Boolean) {
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        // Un fotograma después: con el contenido ya compuesto y colocado.
        withFrameNanos { }
        BrandIntroGate.onContentReady()
    }
}
