package com.alex.hubplay.data

import com.google.common.truth.Truth.assertThat
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class JsonCacheTest {

    @get:Rule val folder = TemporaryFolder()

    private var answered = 0

    @get:Rule val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setBody("respuesta ${++answered}")
        }
    }
    private val tokens = Tokens()
    private val client by lazy {
        OkHttpClient.Builder()
            .cache(Cache(folder.newFolder(), 1_000_000))
            .addInterceptor(JsonCache.TagProfile(tokens))
            .addNetworkInterceptor(JsonCache.StoreJson())
            .build()
    }

    private fun request(path: String) = Request.Builder().url(server.url("/api/v1/$path")).build()

    private fun get(path: String): String? = client.newCall(request(path)).execute().use { it.body?.string() }

    private fun saved(path: String): String? =
        client.newCall(JsonCache.savedOnly(request(path))).execute().use { if (it.isSuccessful) it.body?.string() else null }

    @Test
    fun `a normal request always goes to the server and leaves its answer saved`() {
        assertThat(saved("me/home/layout")).isNull()
        assertThat(get("me/home/layout")).isEqualTo("respuesta 1")
        assertThat(saved("me/home/layout")).isEqualTo("respuesta 1")
        assertThat(get("me/home/layout")).isEqualTo("respuesta 2")
        assertThat(saved("me/home/layout")).isEqualTo("respuesta 2")
    }

    @Test
    fun `one profile never sees what another left saved`() {
        get("me/continue-watching")
        tokens.profile = "luis"
        assertThat(saved("me/continue-watching")).isNull()
    }

    @Test
    fun `item details, searches and playback are never saved`() {
        for (path in listOf("items/42", "stream/42/info", "me/sessions", "items/search?q=x")) {
            get(path)
            assertThat(saved(path)).isNull()
        }
    }

    private class Tokens : SessionTokens {
        var profile = "ana"
        override fun snapshotNow() = AuthState(
            isAuthenticated = true, accessToken = "a", refreshToken = "r", serverUrl = null, activeProfileId = profile,
        )
        override fun storeTokensImmediate(access: String, refresh: String) = Unit
        override fun clearImmediate() = Unit
    }
}
