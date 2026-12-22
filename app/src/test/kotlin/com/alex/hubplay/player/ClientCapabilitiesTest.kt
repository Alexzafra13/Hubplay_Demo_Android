package com.alex.hubplay.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** El formato que entiende el servidor (`stream.ParseCapabilitiesHeader`). */
class ClientCapabilitiesTest {

    @Test
    fun `the header is written as the server reads it`() {
        val caps = ClientCapabilities.DeviceCaps(
            video    = linkedSetOf("h264", "hevc"),
            audio    = linkedSetOf("aac", "eac3"),
            hdr      = linkedSetOf("hdr10", "dovi"),
            channels = 6,
        )
        assertThat(ClientCapabilities.header(caps)).isEqualTo(
            "video=h264,hevc; audio=aac,eac3; container=mp4,mov,mkv,matroska,webm,mpegts; hdr=hdr10,dovi; channels=6",
        )
    }

    @Test
    fun `without HDR it is not mentioned`() {
        val caps = ClientCapabilities.DeviceCaps(video = setOf("h264"), audio = setOf("aac"))
        assertThat(ClientCapabilities.header(caps))
            .isEqualTo("video=h264; audio=aac; container=mp4,mov,mkv,matroska,webm,mpegts; channels=2")
    }
}
