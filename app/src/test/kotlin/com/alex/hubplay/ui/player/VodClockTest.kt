package com.alex.hubplay.ui.player

import androidx.media3.common.Player
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.lang.reflect.Proxy

/** La barra va en tiempo de película aunque ExoPlayer solo tenga un trozo. */
class VodClockTest {

    private var position = 60_000L
    private var duration = 300_000L
    private val calls = mutableListOf<String>()

    private val exo = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, method, args ->
        when (method.name) {
            "getCurrentPosition"  -> position
            "getBufferedPosition" -> position
            "getDuration"         -> duration
            "seekTo"              -> {
                position = args[0] as Long
                calls += "seek $position"
                null
            }
            else                  -> {
                calls += method.name
                null
            }
        }
    } as Player

    private val converted = VodTimeline(offsetMs = 1_200_000, durationMs = 7_200_000, restartable = true)

    @Test
    fun `position and duration are those of the film`() {
        val clock = VodClock(exo, converted)
        assertThat(clock.positionMs).isEqualTo(1_260_000)
        assertThat(clock.durationMs).isEqualTo(7_200_000)
    }

    @Test
    fun `inside what is converted ExoPlayer jumps`() {
        val clock = VodClock(exo, converted)
        assertThat(clock.seekBy(30_000)).isEqualTo(1_290_000)
        assertThat(calls).containsExactly("seek 90000")
        assertThat(clock.pendingMs).isNull()
    }

    @Test
    fun `outside it the target adds up until the server starts there`() {
        val clock = VodClock(exo, converted)
        clock.seekBy(-90_000)
        clock.seekBy(-30_000)
        assertThat(clock.pendingMs).isEqualTo(1_140_000)
        assertThat(clock.positionMs).isEqualTo(1_140_000)
        assertThat(calls).containsExactly("pause", "pause")

        // Vuelve a lo que ya hay: se salta sin pedir nada y sigue.
        clock.seekBy(90_000)
        assertThat(clock.pendingMs).isNull()
        assertThat(calls.takeLast(2)).containsExactly("play", "seek 30000").inOrder()
    }

    @Test
    fun `a source that cannot restart stays within what there is`() {
        val clock = VodClock(exo, converted.copy(restartable = false))
        assertThat(clock.seekTo(0)).isEqualTo(1_200_000)
        assertThat(clock.pendingMs).isNull()
    }
}
