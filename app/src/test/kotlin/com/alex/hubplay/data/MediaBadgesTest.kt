package com.alex.hubplay.data

import com.alex.hubplay.data.api.dto.MediaStreamDto
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaBadgesTest {

    private fun video(w: Int?, h: Int?) = MediaStreamDto(streamType = "video", codec = "hevc", width = w, height = h)
    private fun audio(codec: String, channels: Int?, default: Boolean = false, layout: String? = null) =
        MediaStreamDto(streamType = "audio", codec = codec, channels = channels, isDefault = default, channelLayout = layout)
    private val subs = MediaStreamDto(streamType = "subtitle", codec = "subrip")

    @Test
    fun `peli 4K con Dolby 5_1 y subtitulos`() {
        val badges = mediaBadges(listOf(video(3840, 1600), audio("eac3", 6, default = true), subs))
        assertEquals(listOf("4K", "5.1", "Dolby", "CC"), badges)
    }

    @Test
    fun `peli HD estereo sin subtitulos solo dice HD`() {
        assertEquals(listOf("HD"), mediaBadges(listOf(video(1920, 800), audio("aac", 2))))
    }

    @Test
    fun `el layout del servidor manda sobre los canales`() {
        assertEquals(listOf("7.1", "DTS"), mediaBadges(listOf(audio("dts", 6, layout = "7.1(wide)"))))
    }

    @Test
    fun `usa la pista de audio por defecto aunque haya otra con mas canales`() {
        val badges = mediaBadges(listOf(audio("aac", 2, default = true), audio("truehd", 8)))
        assertEquals(emptyList<String>(), badges)
    }

    @Test
    fun `sin pistas no hay insignias`() {
        assertEquals(emptyList<String>(), mediaBadges(emptyList()))
    }
}
