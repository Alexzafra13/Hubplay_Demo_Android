package com.alex.hubplay.player

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaCodecList.REGULAR_CODECS
import android.os.SystemClock
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities

/**
 * Lo que la tele sabe reproducir, en la cabecera con la que el servidor
 * decide si manda el fichero tal cual o lo convierte:
 *
 *     video=h264,hevc; audio=aac,ac3; container=mp4,matroska; hdr=hdr10; channels=6
 *
 * El vídeo sale de los decodificadores del aparato; el audio, de ellos y de
 * lo que la barra o el receptor aceptan por HDMI sin descodificar.
 */
object ClientCapabilities {

    const val HEADER = "X-Hubplay-Client-Capabilities"

    @Volatile private var appContext: Context? = null

    /** Lo que depende de lo enchufado (barra, tele) puede cambiar: caduca. */
    @Volatile private var cached: Pair<Long, String>? = null

    private val decoders: DeviceCaps by lazy { readDecoders() }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun probe(): String {
        val now = SystemClock.elapsedRealtime()
        cached?.takeIf { now - it.first < TTL_MS }?.let { return it.second }
        return header(withOutputs(decoders)).also { cached = now to it }
    }

    private fun readDecoders(): DeviceCaps {
        val video = linkedSetOf<String>()
        val audio = linkedSetOf<String>()
        var dolbyVision = false
        for (info in MediaCodecList(REGULAR_CODECS).codecInfos.filter { !it.isEncoder }) {
            for (mime in info.supportedTypes) {
                AUDIO_MIMES[mime]?.let { audio += it }
                if (mime == MIME_DOLBY_VISION) dolbyVision = true
                val codec = VIDEO_MIMES[mime] ?: continue
                // HEVC y AV1 son sobre todo 4K: si el aparato no llega,
                // mejor que el servidor busque o convierta.
                if (codec !in UHD_CODECS || info.decodes4k(mime)) video += codec
            }
        }
        return DeviceCaps(video = video, audio = audio, dolbyVision = dolbyVision)
    }

    private fun MediaCodecInfo.decodes4k(mime: String): Boolean =
        getCapabilitiesForType(mime).videoCapabilities?.isSizeSupported(UHD_WIDTH, UHD_HEIGHT) == true

    @OptIn(UnstableApi::class)
    private fun withOutputs(base: DeviceCaps): DeviceCaps {
        val context = appContext ?: return base
        val sink = AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, null)
        val devices = context.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        val channels = devices.maxOfOrNull { it.channelCounts.maxOrNull() ?: 0 } ?: 0
        return base.copy(
            audio    = base.audio + PASSTHROUGH.filterKeys(sink::supportsEncoding).values,
            hdr      = displayHdr(context).filterTo(linkedSetOf()) { it != HDR_DOVI || base.dolbyVision },
            channels = if (channels >= SURROUND) SURROUND else STEREO,
        )
    }

    private fun displayHdr(context: Context): List<String> {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)

        @Suppress("DEPRECATION") // la alternativa (Display.Mode) es API 34; minSdk 26
        val types = display?.hdrCapabilities?.supportedHdrTypes ?: return emptyList()
        return types.toList().mapNotNull(HDR_TYPES::get)
    }

    /** Los nombres son los de ffprobe, que es lo que compara el servidor. */
    internal fun header(caps: DeviceCaps): String = listOf(
        "video" to caps.video,
        "audio" to caps.audio,
        "container" to CONTAINERS,
        "hdr" to caps.hdr,
    ).filter { it.second.isNotEmpty() }
        .joinToString("; ", postfix = "; channels=${caps.channels}") { (key, values) -> "$key=${values.joinToString(",")}" }

    internal data class DeviceCaps(
        val video:       Set<String>,
        val audio:       Set<String>,
        val hdr:         Set<String> = emptySet(),
        val channels:    Int = STEREO,
        val dolbyVision: Boolean = false,
    )

    private const val TTL_MS = 60_000L
    private const val UHD_WIDTH = 3840
    private const val UHD_HEIGHT = 2160
    private const val STEREO = 2
    private const val SURROUND = 6
    private const val HDR_DOVI = "dovi"
    private const val MIME_DOLBY_VISION = "video/dolby-vision"

    private val UHD_CODECS = setOf("hevc", "av1")

    /** Lo que ExoPlayer abre sin ayuda; "matroska" es el MKV. */
    private val CONTAINERS = listOf("mp4", "mov", "mkv", "matroska", "webm", "mpegts")

    private val VIDEO_MIMES = mapOf(
        "video/avc"           to "h264",
        "video/hevc"          to "hevc",
        "video/x-vnd.on2.vp8" to "vp8",
        "video/x-vnd.on2.vp9" to "vp9",
        "video/av01"          to "av1",
    )

    private val AUDIO_MIMES = mapOf(
        "audio/mp4a-latm" to "aac",
        "audio/mpeg"      to "mp3",
        "audio/ac3"       to "ac3",
        "audio/eac3"      to "eac3",
        "audio/vnd.dts"   to "dts",
        "audio/true-hd"   to "truehd",
        "audio/opus"      to "opus",
        "audio/flac"      to "flac",
        "audio/vorbis"    to "vorbis",
    )

    private val PASSTHROUGH = mapOf(
        C.ENCODING_AC3           to "ac3",
        C.ENCODING_E_AC3         to "eac3",
        C.ENCODING_DTS           to "dts",
        C.ENCODING_DOLBY_TRUEHD  to "truehd",
    )

    private val HDR_TYPES = mapOf(
        Display.HdrCapabilities.HDR_TYPE_HDR10        to "hdr10",
        Display.HdrCapabilities.HDR_TYPE_HLG          to "hlg",
        Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION to HDR_DOVI,
    )
}
