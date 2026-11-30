package com.alex.hubplay.ui.catalog

import org.junit.Assert.assertEquals
import org.junit.Test

class SectionLetterTest {

    @Test
    fun `primera letra en mayuscula`() {
        assertEquals("B", sectionLetter("bumblebee"))
    }

    @Test
    fun `mantiene el articulo como el orden del servidor`() {
        assertEquals("E", sectionLetter("El Señor de los Anillos"))
        assertEquals("T", sectionLetter("The Bourne Identity"))
    }

    @Test
    fun `la clave de orden ignora tildes y mayusculas`() {
        val sorted = listOf("Ágora", "zeta", "Alien").sortedBy { alphabeticalSortKey(it) }
        assertEquals(listOf("Ágora", "Alien", "zeta"), sorted)
    }

    @Test
    fun `sin tildes`() {
        assertEquals("A", sectionLetter("Ágora"))
        assertEquals("O", sectionLetter("  ¡Ónix!"))
    }

    @Test
    fun `numeros y vacios van a almohadilla`() {
        assertEquals("#", sectionLetter("28 días después"))
        assertEquals("#", sectionLetter(""))
        assertEquals("#", sectionLetter("..."))
    }

    @Test
    fun `la letra dominante ignora un titulo fuera de sitio`() {
        val titles = listOf("Chappie", "Deadpool", "Dredd", "The Bourne Identity", "Doctor Strange", "Dune")
        assertEquals("D", dominantLetter(3) { titles.getOrNull(it) })
    }

    @Test
    fun `sin titulos no hay letra`() {
        assertEquals("", dominantLetter(0) { null })
    }
}
