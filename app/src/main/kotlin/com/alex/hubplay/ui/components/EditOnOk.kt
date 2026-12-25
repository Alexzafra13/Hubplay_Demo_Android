package com.alex.hubplay.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController

/**
 * Campo de texto para el mando: el teclado sale al pulsar OK y no al pasar
 * por encima con la cruceta, que tapaba media pantalla a quien solo iba de
 * camino. Mientras no se edita, el campo va `readOnly` ([readOnly]).
 */
@Stable
class EditOnOk(
    private val keyboard: SoftwareKeyboardController?,
    private val focus:    FocusManager,
) {
    private var editing by mutableStateOf(false)

    val readOnly: Boolean get() = !editing

    fun modifier(): Modifier = Modifier
        .onFocusChanged { if (!it.isFocused) editing = false }
        .onPreviewKeyEvent { event ->
            when (event.key) {
                Key.DirectionCenter, Key.Enter -> {
                    if (event.type == KeyEventType.KeyUp) edit()
                    true
                }
                // Una sola línea: ↑ y ↓ son para salir, no para el cursor.
                Key.DirectionUp   -> event.type == KeyEventType.KeyDown && focus.moveFocus(FocusDirection.Up)
                Key.DirectionDown -> event.type == KeyEventType.KeyDown && focus.moveFocus(FocusDirection.Down)
                else -> false
            }
        }

    private fun edit() {
        if (editing) keyboard?.show() else editing = true
    }

    fun done() {
        editing = false
        keyboard?.hide()
    }
}

@Composable
fun rememberEditOnOk(): EditOnOk {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    return remember(keyboard, focus) { EditOnOk(keyboard, focus) }
}
