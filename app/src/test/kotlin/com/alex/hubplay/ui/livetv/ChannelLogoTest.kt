package com.alex.hubplay.ui.livetv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** El recorte y el color de la casilla de los logos. */
class ChannelLogoTest {

    @Test
    fun `a logo with its own background gives it to the cell and loses its margins`() {
        assertThat(look(WHITE, RED)).isEqualTo(LogoLook(6, 8, 14, 12, WHITE))
    }

    @Test
    fun `a transparent logo gets a light cell only if it is dark`() {
        assertThat(look(CLEAR, NAVY)).isEqualTo(LogoLook(6, 8, 14, 12, LIGHT_GREY))
        assertThat(look(CLEAR, WHITE).background).isEqualTo(0)
        assertThat(look(CLEAR, RED).background).isEqualTo(0)
    }

    @Test
    fun `a photo is kept whole`() {
        val photo = IntArray(SIDE * SIDE) { if (it % SIDE < SIDE / 2) NAVY else RED }
        val look = logoLook(photo, SIDE, SIDE)
        assertThat(look.isPhoto).isTrue()
        assertThat(look.right - look.left).isEqualTo(SIDE)
    }

    @Test
    fun `an empty image does not break it`() {
        assertThat(logoLook(IntArray(SIDE * SIDE), SIDE, SIDE)).isEqualTo(LogoLook(0, 0, SIDE, SIDE, 0))
        assertThat(logoLook(intArrayOf(WHITE), 1, 1).right).isEqualTo(1)
    }

    /** Un rectángulo de 8×4 en medio del fondo. */
    private fun look(background: Int, ink: Int): LogoLook {
        val pixels = IntArray(SIDE * SIDE) { if (it % SIDE in 6..13 && it / SIDE in 8..11) ink else background }
        return logoLook(pixels, SIDE, SIDE)
    }

    private companion object {
        const val SIDE = 20
        const val CLEAR = 0
        const val WHITE = 0xFFFFFFFF.toInt()
        const val RED = 0xFFF04438.toInt()
        const val NAVY = 0xFF00385A.toInt()
        const val LIGHT_GREY = 0xFFF2F2F2.toInt()
    }
}
