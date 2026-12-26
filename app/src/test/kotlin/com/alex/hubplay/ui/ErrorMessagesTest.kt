package com.alex.hubplay.ui

import com.google.common.truth.Truth.assertThat
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class ErrorMessagesTest {

    private fun messageFor(code: Int) =
        friendlyError(HttpException(Response.error<Unit>(code, "".toResponseBody())), "respaldo")

    @Test
    fun `sin sesión, sin permiso y servidor ocupado son avisos distintos`() {
        assertThat(messageFor(401)).contains("sesión ha caducado")
        assertThat(messageFor(403)).contains("No tienes permiso")
        assertThat(messageFor(429)).contains("ocupado")
        assertThat(messageFor(503)).contains("ocupado")
    }

    @Test
    fun `el resto de fallos del servidor y lo que no se conoce`() {
        assertThat(messageFor(500)).contains("El servidor tuvo un problema")
        assertThat(messageFor(404)).isEqualTo("respaldo")
    }
}
