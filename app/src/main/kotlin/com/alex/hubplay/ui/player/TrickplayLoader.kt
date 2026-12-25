package com.alex.hubplay.ui.player

import com.alex.hubplay.data.api.HubplayApi
import com.alex.hubplay.data.attempt
import kotlinx.coroutines.delay
import retrofit2.HttpException

/**
 * Miniaturas de la barra. La primera vez el servidor las genera con ffmpeg
 * (30–90 s) y responde 503 mientras tanto: se reintenta cada [RETRY_MS] unas
 * cuantas veces. Con cualquier otro fallo, null: el reproductor sigue igual.
 */
internal suspend fun HubplayApi.awaitTrickplay(itemId: String): TrickplayInfo? {
    repeat(ATTEMPTS) {
        val result = attempt { getTrickplay(itemId) }
        result.getOrNull()?.let { return TrickplayInfo.from(itemId, it) }
        val pending = (result.exceptionOrNull() as? HttpException)?.code() == HTTP_UNAVAILABLE
        if (!pending) return null
        delay(RETRY_MS)
    }
    return null
}

private const val ATTEMPTS = 10
private const val RETRY_MS = 10_000L
private const val HTTP_UNAVAILABLE = 503
