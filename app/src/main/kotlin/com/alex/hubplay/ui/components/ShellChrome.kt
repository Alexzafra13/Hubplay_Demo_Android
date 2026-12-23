package com.alex.hubplay.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.FocusRequester

/**
 * Lo que una pantalla dentro de [TvShell] puede pedirle al armazón:
 * - ocultar el menú lateral mientras la ficha está en vista previa del
 *   tráiler (5 s sin tocar el mando), para que el vídeo quede limpio;
 * - a dónde vuelve el foco al salir del menú con → ([contentEntry]).
 */
@Stable
class ShellChrome {
    var hideSidebar by mutableStateOf(false)

    /** Plegado, el menú no pinta fondo: el de la pantalla llega hasta el borde. */
    var clearRail by mutableStateOf(false)

    /** El menú está desplegado (tiene el foco): TV en directo esconde lo que queda debajo. */
    var sidebarExpanded by mutableStateOf(false)
        internal set

    /** La sección activa del menú: pedirle el foco lo abre (Atrás en TV en directo). */
    val menuEntry = FocusRequester()

    /**
     * Dónde aterriza el foco al pulsar → desde el menú. null = búsqueda
     * geométrica normal. Inicio lo usa para volver al rail en el que
     * estabas: con todos los rails compuestos, la búsqueda geométrica
     * encontraba el primero (scrolleado bajo el hero, a la altura del menú).
     * No es estado: se consulta en el momento de salir del menú.
     */
    var contentEntry: (() -> FocusRequester?)? = null
}

/** null fuera de [TvShell] (tests, pantallas sin armazón). */
val LocalShellChrome = staticCompositionLocalOf<ShellChrome?> { null }

/** Oculta el menú lateral de [TvShell] mientras [hidden]; lo devuelve al salir. */
@Composable
fun HideShellSidebar(hidden: Boolean) {
    val chrome = LocalShellChrome.current
    DisposableEffect(chrome, hidden) {
        chrome?.hideSidebar = hidden
        onDispose { chrome?.hideSidebar = false }
    }
}

/** Menú plegado sin fondo mientras la pantalla esté puesta. */
@Composable
fun ClearShellRail() {
    val chrome = LocalShellChrome.current
    DisposableEffect(chrome) {
        chrome?.clearRail = true
        onDispose { chrome?.clearRail = false }
    }
}

/** Registra a dónde vuelve el foco al salir del menú lateral con →. */
@Composable
fun ShellContentEntry(entry: () -> FocusRequester?) {
    val chrome = LocalShellChrome.current
    DisposableEffect(chrome, entry) {
        chrome?.contentEntry = entry
        onDispose { if (chrome?.contentEntry === entry) chrome.contentEntry = null }
    }
}
