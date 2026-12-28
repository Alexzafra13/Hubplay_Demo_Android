package com.alex.hubplay.ui.whoiswatching

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AvatarColorTest {

    /** La mitad de los nombres dan un hash negativo: con él la app se cerraba. */
    @Test
    fun `cualquier nombre da un color`() {
        val names = listOf("", "Ana", "Alex", "Lucía", "Peque", "Invitado", "a", "b", "c", "d")
        assertThat(names.map(::avatarColorFor).toSet().size).isGreaterThan(1)
    }
}
