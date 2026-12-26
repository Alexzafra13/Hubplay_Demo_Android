package com.alex.hubplay.ui.player

import androidx.annotation.StringRes
import androidx.media3.common.PlaybackException
import com.alex.hubplay.R

/**
 * Traduce un fallo de ExoPlayer a los grupos que entiende
 * `POST /channels/{id}/playback-failure` (manifest / network / media /
 * timeout / unknown). Con ese aviso el servidor suma el fallo al contador
 * de salud del canal (el mismo que alimenta su sonda): los canales que no
 * arrancan en la TV acaban marcados y el admin los ve en el panel.
 */
object LiveFailure {

    fun kindOf(errorCode: Int?): String = when (errorCode) {
        null -> KIND_UNKNOWN
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_TIMEOUT -> KIND_TIMEOUT
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> KIND_MANIFEST
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> KIND_MEDIA
        else -> when (errorCode) {
            in IO_RANGE       -> KIND_NETWORK
            in DECODING_RANGE -> KIND_MEDIA
            in AUDIO_RANGE    -> KIND_MEDIA
            else              -> KIND_UNKNOWN
        }
    }

    /** El aparato no puede con el fichero (contenedor, códec o salida de audio); la red no cuenta. */
    fun isUndecodable(errorCode: Int?): Boolean =
        errorCode in PARSING_RANGE || errorCode in DECODING_RANGE || errorCode in AUDIO_RANGE

    /** Por qué no se ve el canal, según el código que dio el servidor. */
    @StringRes
    fun messageFor(serverCode: String?): Int = when (serverCode) {
        "UPSTREAM_REJECTED"  -> R.string.player_live_rejected
        "UPSTREAM_NOT_FOUND" -> R.string.player_live_not_found
        "UPSTREAM_TIMEOUT"   -> R.string.player_live_no_answer
        "TRANSMUX_BUSY"      -> R.string.player_live_server_busy
        else                 -> R.string.player_live_unavailable
    }

    const val KIND_MANIFEST = "manifest"
    const val KIND_NETWORK = "network"
    const val KIND_MEDIA = "media"
    const val KIND_TIMEOUT = "timeout"
    const val KIND_UNKNOWN = "unknown"

    /** Familias de `PlaybackException.errorCode` (2xxx red, 3xxx contenedor, 4xxx decodificación, 5xxx audio). */
    private val IO_RANGE = 2000..2999
    private val PARSING_RANGE = 3000..3999
    private val DECODING_RANGE = 4000..4999
    private val AUDIO_RANGE = 5000..5999
}
