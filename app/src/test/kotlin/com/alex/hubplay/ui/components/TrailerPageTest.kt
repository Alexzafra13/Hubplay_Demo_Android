package com.alex.hubplay.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerPageTest {

    /** Con youtube-nocookie, YouTube dejaba de mandar vídeo a los ~40 s. */
    @Test
    fun `el trailer se pide a youtube y no a nocookie`() {
        val html = trailerHtml("abc123", startAtSec = 12, limitSec = null)

        assertTrue(html.contains("https://www.youtube.com/embed/abc123?"))
        assertTrue(html.contains("&start=12"))
        assertFalse(html.contains("src=\"https://www.youtube-nocookie.com"))
    }

    /** Si aun así corta, se reanuda ese mismo tráiler. */
    @Test
    fun `la pagina sabe que trailer reanudar`() {
        val html = trailerHtml("abc123", startAtSec = 0, limitSec = 90)

        assertTrue(html.contains("window.trailerKey = \"abc123\""))
        assertTrue(html.contains("send('loadVideoById', [window.trailerKey, lastTime])"))
    }
}
