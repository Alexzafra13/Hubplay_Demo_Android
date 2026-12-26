package com.alex.hubplay.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ServerErrorCodeTest {

    @Test
    fun `lee el código del sobre de error del servidor`() {
        val body = """{"error":{"code":"UPSTREAM_REJECTED","message":"the provider rejected the connection"}}"""
        assertThat(serverErrorCodeIn(body)).isEqualTo("UPSTREAM_REJECTED")
    }

    @Test
    fun `sin sobre no hay código`() {
        assertThat(serverErrorCodeIn("")).isNull()
        assertThat(serverErrorCodeIn("upstream error")).isNull()
        assertThat(serverErrorCodeIn("<html>502 Bad Gateway</html>")).isNull()
    }
}
