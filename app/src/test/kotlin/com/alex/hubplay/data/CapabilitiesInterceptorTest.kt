package com.alex.hubplay.data

import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

class CapabilitiesInterceptorTest {

    private fun sent(path: String): String? {
        var seen: String? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(CapabilitiesInterceptor("X-Caps") { "video=hevc" })
            .addInterceptor { chain ->
                seen = chain.request().header("X-Caps")
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body("".toResponseBody()).build()
            }
            .build()
        client.newCall(Request.Builder().url("http://hub$path").build()).execute().close()
        return seen
    }

    @Test
    fun `the HLS lists and the online sources carry what the TV can play`() {
        assertThat(sent("/api/v1/stream/i1/master.m3u8")).isEqualTo("video=hevc")
        assertThat(sent("/api/v1/addons/play/k?start=10")).isEqualTo("video=hevc")
        assertThat(sent("/api/v1/addons/streams/movie/tt1")).isEqualTo("video=hevc")
        assertThat(sent("/api/v1/items/i1")).isNull()
    }
}
