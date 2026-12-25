package com.alex.hubplay.ui.livetv

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.alex.hubplay.R
import com.alex.hubplay.data.EpgProgram
import com.alex.hubplay.data.LiveChannel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Segundos en un minuto y minutos en una hora. */
private const val MINUTE = 60L
private const val HEX_RADIX = 16
private const val RGB_LENGTH = 6
private const val ARGB_LENGTH = 8

/** "#RRGGBB" o "#AARRGGBB" del servidor; null si no es un color. */
internal fun parseHex(s: String?): Color? {
    val hex = s?.trim()?.removePrefix("#").orEmpty()
    val argb = when (hex.length) {
        RGB_LENGTH  -> "ff$hex"
        ARGB_LENGTH -> hex
        else        -> return null
    }
    return argb.toLongOrNull(HEX_RADIX)?.let { Color(it) }
}

internal fun initialsFromName(name: String): String {
    val cleaned = name.trim()
    if (cleaned.isEmpty()) return "TV"
    val tokens = cleaned.split(Regex("\\s+"))
    return if (tokens.size >= 2) {
        "${tokens[0].first()}${tokens[1].first()}".uppercase()
    } else {
        cleaned.take(2).uppercase()
    }
}

/** "Canal 25": lo que se dice de un canal sin guía. */
@Composable
internal fun channelNumberLabel(channel: LiveChannel): String? =
    channel.numberLabel?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.livetv_channel_number, it) }

private val clockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun clock(t: Instant): String = clockFormat.format(t.atZone(ZoneId.systemDefault()))

/** "24 min restantes". */
@Composable
internal fun remainingLabel(program: EpgProgram, now: Instant): String {
    val secondsLeft = program.endTime.epochSecond - now.epochSecond
    if (secondsLeft <= 0L) return stringResource(R.string.livetv_remaining_ending)
    val minutesLeft = (secondsLeft / MINUTE).coerceAtLeast(1L)
    return when {
        minutesLeft < MINUTE -> stringResource(R.string.livetv_remaining_minutes, minutesLeft)
        else              -> stringResource(R.string.livetv_remaining_hours_minutes, minutesLeft / MINUTE, minutesLeft % MINUTE)
    }
}
