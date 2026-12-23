package com.alex.hubplay.data

/** Cómo sirve el servidor un fichero (`method` de `/stream/{id}/info` y `strategy` de un amigo). */
enum class PlaybackMethod(private val wireName: String) {
    /** El fichero tal cual, por `/stream/{id}/direct`. */
    DirectPlay("DirectPlay"),

    /** HLS sin recodificar el vídeo. */
    DirectStream("DirectStream"),
    Transcode("Transcode");

    companion object {
        fun from(value: String?): PlaybackMethod? = entries.firstOrNull { it.wireName == value }
    }
}
