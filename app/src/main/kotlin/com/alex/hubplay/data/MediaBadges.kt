package com.alex.hubplay.data

import com.alex.hubplay.data.api.dto.MediaStreamDto

/**
 * Insignias técnicas de la ficha a partir de las pistas del fichero, en el
 * orden en que se leen: resolución ("4K" / "HD"), canales de audio ("7.1" /
 * "5.1"), formato de audio ("Dolby" / "DTS") y "CC" si hay subtítulos. Lo
 * que no se sabe no sale (mejor ninguna insignia que una equivocada).
 */
fun mediaBadges(streams: List<MediaStreamDto>): List<String> = buildList {
    val video = streams.firstOrNull { it.streamType.equals("video", ignoreCase = true) }
    resolutionBadge(video?.width, video?.height)?.let(::add)

    val audios = streams.filter { it.streamType.equals("audio", ignoreCase = true) }
    val mainAudio = audios.firstOrNull { it.isDefault } ?: audios.maxByOrNull { it.channels ?: 0 }
    channelsBadge(mainAudio)?.let(::add)
    audioFormatBadge(mainAudio?.codec)?.let(::add)

    if (streams.any { it.streamType.equals("subtitle", ignoreCase = true) }) add("CC")
}

/** Idiomas distintos de las pistas de un tipo ("audio" / "subtitle"), en el orden del fichero. */
fun streamLanguages(streams: List<MediaStreamDto>, type: String): List<String> =
    streams.asSequence()
        .filter { it.streamType.equals(type, ignoreCase = true) }
        .mapNotNull { it.language?.trim()?.lowercase()?.takeIf { l -> l.isNotEmpty() && l != "und" } }
        .distinct()
        .toList()

private fun resolutionBadge(width: Int?, height: Int?): String? {
    val w = width ?: 0
    val h = height ?: 0
    return when {
        w >= UHD_MIN_WIDTH || h >= UHD_MIN_HEIGHT -> "4K"
        w >= HD_MIN_WIDTH || h >= HD_MIN_HEIGHT   -> "HD"
        else                                      -> null
    }
}

private fun channelsBadge(audio: MediaStreamDto?): String? {
    audio ?: return null
    audio.channelLayout?.let { layout ->
        Regex("""\d\.\d""").find(layout)?.value?.let { return it.takeIf { v -> v != "2.0" && v != "1.0" } }
    }
    return when (audio.channels ?: 0) {
        in SEVEN_ONE_CHANNELS..Int.MAX_VALUE -> "7.1"
        in FIVE_ONE_CHANNELS until SEVEN_ONE_CHANNELS -> "5.1"
        else -> null
    }
}

private fun audioFormatBadge(codec: String?): String? {
    val c = codec?.lowercase() ?: return null
    return when {
        c.startsWith("dts")                                   -> "DTS"
        c == "truehd" || c == "eac3" || c == "ac3" || c == "mlp" -> "Dolby"
        else                                                   -> null
    }
}

private const val UHD_MIN_WIDTH  = 3200
private const val UHD_MIN_HEIGHT = 2000
private const val HD_MIN_WIDTH   = 1200
private const val HD_MIN_HEIGHT  = 700
private const val FIVE_ONE_CHANNELS  = 6
private const val SEVEN_ONE_CHANNELS = 8
