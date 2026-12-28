package com.alex.hubplay.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoTintTest {

    private fun colorOf(argb: Long): FloatArray =
        FloatArray(3).also { VideoTint(4, 2, IntArray(8) { argb.toInt() }).color(0.7f, 0.5f, it) }

    @Test
    fun `text stays readable over a white scene`() {
        assertThat(colorOf(0xFFFFFFFF).max()).isLessThan(0.36f)
    }

    @Test
    fun `keeps the hue of the scene`() {
        val (red, green, blue) = colorOf(0xFFC04020)
        assertThat(red).isGreaterThan(green * 2)
        assertThat(green).isGreaterThan(blue)
    }

    @Test
    fun `the same paused frame is not a new one`() {
        val frame = VideoTint(1, 1, intArrayOf(7))
        assertThat(frame.sameAs(VideoTint(1, 1, intArrayOf(7)))).isTrue()
        assertThat(frame.sameAs(VideoTint(1, 1, intArrayOf(8)))).isFalse()
    }
}
