package com.alex.hubplay.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelNamesTest {

    @Test
    fun `quita calidad entre parentesis`() {
        assertEquals("12TV Alicante", cleanChannelName("12TV Alicante (720p)"))
        assertEquals("La 1", cleanChannelName("La 1 (1080p)"))
        assertEquals("Canal Sur", cleanChannelName("Canal Sur (HD)"))
        assertEquals("Movistar", cleanChannelName("Movistar (4K)"))
    }

    @Test
    fun `quita etiquetas entre corchetes`() {
        assertEquals("3Cat Exclusiu 1", cleanChannelName("3Cat Exclusiu 1 (1080p) [Geo-blocked]"))
        assertEquals("Telecinco", cleanChannelName("Telecinco [Not 24/7]"))
    }

    @Test
    fun `no toca nombres limpios ni parentesis con sentido`() {
        assertEquals("28 kanala", cleanChannelName("28 kanala"))
        assertEquals("Canal 24h (Noticias)", cleanChannelName("Canal 24h (Noticias)"))
    }

    @Test
    fun `quita el codigo del pais propio y deja el de los demas`() {
        assertEquals("MOVISTAR ESTRENOS ᴴᴰ", cleanChannelName("ES: MOVISTAR ESTRENOS ᴴᴰ", "ES"))
        assertEquals("UK: BBC One", cleanChannelName("UK: BBC One", "ES"))
        assertEquals("ES:", cleanChannelName("ES:", "ES"))
    }

    @Test
    fun `grupos sin codigo ni letras voladas, salvo que dos queden iguales`() {
        val labels = mapOf(
            "ES| ATRES PLAYER ᴿᴬᵂ" to "ATRES PLAYER",
            "ES| 24/7 ESPAÑA ⱽᴵᴾ" to "24/7 ESPAÑA",
            "ES| MAX PPV" to "MAX PPV",
            "ES| MAX PPV ⁽ᴮᴷ⁾" to "MAX PPV ⁽ᴮᴷ⁾",
            "ES| DAZN EXCLUSIVE ᴴᴰ/" to "DAZN EXCLUSIVE",
            "ES| PRIME ᴿᴬᵂ ⁶⁰ᶠ" to "PRIME",
            "AR| ARGENTINA" to "AR| ARGENTINA",
        )
        assertEquals(labels, groupLabels(labels.keys.toList(), "ES"))
        assertEquals(listOf(false, true, false), listOf("ES| CINE", "8K| SPORT", "Cine").map { isForeignGroup(it, "ES") })
    }

    @Test
    fun `reconoce los titulos metidos entre los canales`() {
        val titles = listOf("#### CABEL TV SPORTS ᴿᴬᵂ ####", "=== ES ===", "## CINE ##", "-----")
        val channels = listOf("La 1", "#0", "ES: #VAMOS", "Canal +", "24/7 Los Simpson", "...y acción")
        assertEquals(titles, (titles + channels).filter(::isSeparatorName))
    }

    @Test
    fun `si solo habia etiquetas devuelve el crudo`() {
        assertEquals("[Geo-blocked]", cleanChannelName("[Geo-blocked]"))
    }
}
