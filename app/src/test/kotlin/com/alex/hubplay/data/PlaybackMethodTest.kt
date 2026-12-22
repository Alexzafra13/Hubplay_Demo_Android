package com.alex.hubplay.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlaybackMethodTest {

    @Test
    fun `the values are the ones the server sends`() {
        // `internal/stream/decision.go`: MethodDirectPlay, MethodDirectStream, MethodTranscode.
        assertThat(PlaybackMethod.from("DirectPlay")).isEqualTo(PlaybackMethod.DirectPlay)
        assertThat(PlaybackMethod.from("DirectStream")).isEqualTo(PlaybackMethod.DirectStream)
        assertThat(PlaybackMethod.from("Transcode")).isEqualTo(PlaybackMethod.Transcode)
        assertThat(PlaybackMethod.from(null)).isNull()
    }
}
