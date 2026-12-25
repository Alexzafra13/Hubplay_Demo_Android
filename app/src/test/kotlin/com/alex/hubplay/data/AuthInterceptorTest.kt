package com.alex.hubplay.data

import com.alex.hubplay.data.api.AuthApi
import com.alex.hubplay.data.api.dto.AuthToken
import com.alex.hubplay.data.api.dto.AuthTokenEnvelopeDto
import com.alex.hubplay.data.api.dto.RefreshRequest
import com.google.common.truth.Truth.assertThat
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

/** Renovar la sesión: cuándo se repite la petición y cuándo se cierra de verdad. */
class AuthInterceptorTest {

    private val server = MockWebServer()
    private val tokens = FakeTokens()

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `an expired token is renewed and the request repeated`() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody("ok"))

        val body = call { AuthTokenEnvelopeDto(AuthToken("new", "refresh2")) }

        assertThat(body).isEqualTo("ok")
        assertThat(server.takeRequest().getHeader("Authorization")).isEqualTo("Bearer old")
        assertThat(server.takeRequest().getHeader("Authorization")).isEqualTo("Bearer new")
        assertThat(tokens.state.refreshToken).isEqualTo("refresh2")
    }

    @Test
    fun `a server that is restarting does not close the session`() {
        for (failure in listOf(IOException("connection refused"), httpError(503))) {
            server.enqueue(MockResponse().setResponseCode(401))

            assertThrows(IOException::class.java) { call { throw failure } }

            assertThat(tokens.state.refreshToken).isEqualTo("refresh")
        }
    }

    @Test
    fun `a rejected refresh closes the session`() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("no"))

        assertThat(call { throw httpError(401) }).isEqualTo("no")

        assertThat(tokens.state.accessToken).isNull()
    }

    @Test
    fun `a wrong PIN is sent only once and keeps the session`() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"code":"INVALID_CREDENTIALS"}}"""))

        call { error("must not refresh") }

        assertThat(server.requestCount).isEqualTo(1)
        assertThat(tokens.state.accessToken).isEqualTo("old")
    }

    private fun call(refresh: () -> AuthTokenEnvelopeDto): String? {
        val api = object : AuthApi by unused() {
            override suspend fun refresh(body: RefreshRequest) = refresh()
        }
        val client = OkHttpClient.Builder().addInterceptor(AuthInterceptor(tokens, api)).build()
        return client.newCall(Request.Builder().url(server.url("/api/v1/me")).build()).execute().use { it.body?.string() }
    }

    private fun httpError(code: Int) =
        HttpException(Response.error<Unit>(code, "".toResponseBody("text/plain".toMediaType())))

    private class FakeTokens : SessionTokens {
        var state = AuthState(isAuthenticated = true, serverUrl = null, accessToken = "old", refreshToken = "refresh")
        override fun snapshotNow() = state
        override fun storeTokensImmediate(access: String, refresh: String) {
            state = state.copy(accessToken = access, refreshToken = refresh)
        }
        override fun clearImmediate() {
            state = state.copy(accessToken = null, refreshToken = null)
        }
    }
}
