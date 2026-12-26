package com.alex.hubplay.ui.player

import androidx.media3.common.PlaybackException
import com.alex.hubplay.R
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Fallos de ExoPlayer → grupos de `POST /channels/{id}/playback-failure`. */
class LiveFailureTest {

    @Test
    fun `network, timeout, manifest and decoder errors land in their bucket`() {
        assertThat(LiveFailure.kindOf(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)).isEqualTo("network")
        assertThat(LiveFailure.kindOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)).isEqualTo("network")
        assertThat(LiveFailure.kindOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)).isEqualTo("timeout")
        assertThat(LiveFailure.kindOf(PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED)).isEqualTo("manifest")
        assertThat(LiveFailure.kindOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)).isEqualTo("media")
        assertThat(LiveFailure.kindOf(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)).isEqualTo("media")
    }

    @Test
    fun `only what the device cannot decode asks the server to convert`() {
        assertThat(LiveFailure.isUndecodable(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)).isTrue()
        assertThat(LiveFailure.isUndecodable(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)).isTrue()
        assertThat(LiveFailure.isUndecodable(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)).isTrue()
        assertThat(LiveFailure.isUndecodable(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)).isFalse()
        assertThat(LiveFailure.isUndecodable(null)).isFalse()
    }

    @Test
    fun `each server code has its own message and the rest use the general one`() {
        assertThat(LiveFailure.messageFor("UPSTREAM_REJECTED")).isEqualTo(R.string.player_live_rejected)
        assertThat(LiveFailure.messageFor("UPSTREAM_NOT_FOUND")).isEqualTo(R.string.player_live_not_found)
        assertThat(LiveFailure.messageFor("UPSTREAM_TIMEOUT")).isEqualTo(R.string.player_live_no_answer)
        assertThat(LiveFailure.messageFor("TRANSMUX_BUSY")).isEqualTo(R.string.player_live_server_busy)
        assertThat(LiveFailure.messageFor("UPSTREAM_ERROR")).isEqualTo(R.string.player_live_unavailable)
        assertThat(LiveFailure.messageFor(null)).isEqualTo(R.string.player_live_unavailable)
    }

    @Test
    fun `anything else is unknown, which the server always accepts`() {
        assertThat(LiveFailure.kindOf(null)).isEqualTo("unknown")
        assertThat(LiveFailure.kindOf(PlaybackException.ERROR_CODE_UNSPECIFIED)).isEqualTo("unknown")
        assertThat(LiveFailure.kindOf(PlaybackException.ERROR_CODE_DRM_UNSPECIFIED)).isEqualTo("unknown")
    }
}
