package com.alex.hubplay.ui.livetv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AmbientHuesTest {

    private val red = 0xFFCC1010.toInt()
    private val blue = 0xFF1030CC.toInt()
    private val white = 0xFFFFFFFF.toInt()

    private fun image(vararg parts: Pair<Int, Int>) =
        parts.flatMap { (color, count) -> List(count) { color } }.toIntArray()

    @Test
    fun `gana el color que mas pesa y el segundo es otro distinto`() {
        val hues = ambientHues(image(blue to 60, red to 30, white to 200))!!
        assertThat(hues.main).isWithin(2f).of(230f)
        assertThat(hues.second).isWithin(2f).of(0f)
    }

    @Test
    fun `con un solo color el segundo es un vecino`() {
        val hues = ambientHues(image(red to 50))!!
        assertThat(hues.main).isWithin(1f).of(0f)
        assertThat(hues.second).isWithin(1f).of(332f)
    }

    @Test
    fun `gris, blanco, transparente o vacia no dan color`() {
        assertThat(ambientHues(image(white to 50, 0xFF808080.toInt() to 50))).isNull()
        assertThat(ambientHues(image(0x00CC1010 to 50))).isNull()
        assertThat(ambientHues(IntArray(0))).isNull()
    }
}
