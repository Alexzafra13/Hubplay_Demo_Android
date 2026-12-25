package com.alex.hubplay.ui.livetv

import com.alex.hubplay.data.LiveChannel
import org.junit.Assert.assertEquals
import org.junit.Test

class PositionPadTest {

    private val channels = listOf("a", "b", "c", "d").map(::channel)

    @Test
    fun `lleva el canal a la posicion escrita, hacia arriba y hacia abajo`() {
        assertEquals("dabc", channels.movedTo("d", 1).ids())
        assertEquals("bcad", channels.movedTo("a", 3).ids())
        assertEquals("abcd", channels.movedTo("b", 2).ids())
    }

    @Test
    fun `pasarse del final lo deja el ultimo`() {
        assertEquals("bcda", channels.movedTo("a", 999).ids())
    }

    @Test
    fun `un canal que ya no esta no cambia nada`() {
        assertEquals("abcd", channels.movedTo("z", 1).ids())
    }

    @Test
    fun `no deja escribir mas cifras que las del total ni empezar por cero`() {
        assertEquals("", "".plusDigit('0', total = 340))
        assertEquals("10", "1".plusDigit('0', total = 340))
        assertEquals("127", "127".plusDigit('5', total = 340))
    }

    private fun List<LiveChannel>.ids() = joinToString("") { it.id }

    private fun channel(id: String) = LiveChannel(
        id = id, name = id, number = 0, groupName = "", category = "", logoUrl = null,
        logoInitials = null, logoBg = null, logoFg = null, libraryId = "l", isActive = true, healthStatus = "ok",
    )
}
