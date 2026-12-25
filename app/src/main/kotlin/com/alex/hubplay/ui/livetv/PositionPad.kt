package com.alex.hubplay.ui.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.hubplay.R
import com.alex.hubplay.ui.theme.Accent
import com.alex.hubplay.ui.theme.BgBase
import com.alex.hubplay.ui.theme.TextPrimary
import com.alex.hubplay.ui.theme.TextSecondary

/** El número pulsado en un mando que los tenga; null con cualquier otra tecla. */
internal fun KeyEvent.digitOrNull(): Char? =
    utf16CodePoint.toChar().takeIf { type == KeyEventType.KeyDown && it in '0'..'9' }

/** Añade una cifra sin pasar de las que tiene [total]; el cero no abre número. */
internal fun String.plusDigit(digit: Char, total: Int): String =
    if (length >= total.toString().length || (isEmpty() && digit == '0')) this else this + digit

/**
 * Teclado para escribir a qué posición va un canal. El foco no sale de aquí
 * hasta [onPlace] o [onCancel] (Atrás). Con los números del mando se escribe
 * igual y el foco pasa a "Mover", para que OK confirme.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PositionPad(
    channelName: String,
    total:       Int,
    firstDigit:  Char?,
    onPlace:     (Int) -> Unit,
    onCancel:    () -> Unit,
) {
    var digits by remember { mutableStateOf(firstDigit?.let { "".plusDigit(it, total) }.orEmpty()) }
    val firstKey = remember { FocusRequester() }
    val moveKey = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { (if (firstDigit == null) firstKey else moveKey).requestFocus() }
    }
    Column(
        modifier = Modifier
            .onPreviewKeyEvent { event ->
                val digit = event.digitOrNull()
                val back = event.key == Key.Back && event.type == KeyEventType.KeyDown
                if (digit != null) {
                    digits = digits.plusDigit(digit, total)
                    moveKey.requestFocus()
                }
                if (back) onCancel()
                back || digit != null
            }
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(KEY_GAP),
    ) {
        PadHeader(channelName, digits, total)
        DigitRows(firstKey) { digits = digits.plusDigit(it, total) }
        Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
            PadKey(stringResource(R.string.channel_order_erase), Modifier.weight(1f)) { digits = digits.dropLast(1) }
            PadKey(stringResource(R.string.channel_order_place), Modifier.weight(1f).focusRequester(moveKey)) {
                digits.toIntOrNull()?.let(onPlace)
            }
        }
    }
}

@Composable
private fun PadHeader(channelName: String, digits: String, total: Int) {
    Text(
        text     = stringResource(R.string.channel_order_place_title, channelName),
        color    = TextPrimary,
        fontSize = 14.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(digits.ifEmpty { "–" }, color = Accent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.channel_order_place_total, total), color = TextSecondary, fontSize = 13.sp)
    }
}

@Composable
private fun DigitRows(firstKey: FocusRequester, onDigit: (Char) -> Unit) {
    DIGIT_ROWS.forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
            row.forEach { digit ->
                val focus = if (digit == '1') Modifier.focusRequester(firstKey) else Modifier
                PadKey(digit.toString(), Modifier.weight(1f).then(focus)) { onDigit(digit) }
            }
        }
    }
}

@Composable
private fun PadKey(label: String, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.08f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (focused) BgBase else TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

private val DIGIT_ROWS = listOf("12345", "67890")
private val KEY_GAP = 6.dp
