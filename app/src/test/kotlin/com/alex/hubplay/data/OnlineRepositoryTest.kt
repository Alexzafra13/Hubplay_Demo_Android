package com.alex.hubplay.data

import com.alex.hubplay.data.FakeOnlineApi.Companion.candidate
import com.alex.hubplay.data.api.dto.OnlineEpisodeDto
import com.alex.hubplay.data.api.dto.OnlineHomeDto
import com.alex.hubplay.data.api.dto.OnlineListDto
import com.alex.hubplay.data.api.dto.OnlineMetaDto
import com.alex.hubplay.data.api.dto.OnlinePersonDto
import com.alex.hubplay.data.api.dto.OnlineRailDto
import com.alex.hubplay.data.api.dto.OnlineTitleDto
import com.alex.hubplay.data.api.dto.OnlineTrailerDto
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Lo online: del wire de `/home`, `/addons/meta` y `/addons/play` al dominio. */
class OnlineRepositoryTest {

    private val server = "https://hub.example"

    private fun repo(api: FakeOnlineApi, lang: String = "es") =
        OnlineRepository(api, api, Moshi.Builder().build(), { server }, { lang })

    @Test
    fun `home makes images absolute, keeps local ids and drops empty rails`() = runTest {
        val api = FakeOnlineApi(
            home = OnlineHomeDto(
                rails = listOf(
                    OnlineRailDto(
                        id = "trending",
                        items = listOf(
                            OnlineTitleDto(
                                id = "tt1", type = "movie", title = "Matrix", year = 1999,
                                posterUrl = "/api/v1/addons/image/abc", source = "local", localId = "item-9",
                            ),
                            OnlineTitleDto(id = "tt2", type = "series", title = "Dark", source = "online", otherLang = true),
                        ),
                    ),
                    OnlineRailDto(id = "new", items = emptyList()),
                ),
                lists = listOf(
                    OnlineListDto(addon = "h1", addonName = "TMDb", type = "movie", id = "netflix", name = "Popular en Netflix"),
                ),
            ),
        )

        val home = repo(api).home()

        assertThat(home.rails.map { it.id }).containsExactly("trending")
        val (matrix, dark) = home.rails.single().items
        assertThat(matrix.posterUrl).isEqualTo("https://hub.example/api/v1/addons/image/abc")
        assertThat(matrix.localId).isEqualTo("item-9")
        assertThat(dark.localId).isNull()
        assertThat(dark.otherLang).isTrue()
        assertThat(dark.isSeries).isTrue()
        assertThat(home.lists.single().key).isEqualTo("h1/movie/netflix")
        assertThat(repo(api).knownList("h1/movie/netflix")).isNull() // otra instancia: no la vio
    }

    @Test
    fun `meta puts directors before cast and keeps the trailer`() = runTest {
        val api = FakeOnlineApi(
            meta = OnlineMetaDto(
                title = OnlineTitleDto(id = "tt1", type = "series", title = "Dark"),
                trailer = OnlineTrailerDto(site = "YouTube", key = "yt1"),
                people = listOf(OnlinePersonDto(name = "Louis Hofmann", character = "Jonas", photoUrl = "/api/v1/addons/image/p")),
                director = listOf("Baran bo Odar"),
                episodes = listOf(OnlineEpisodeDto(id = "tt1:1:1", season = 1, episode = 1, title = "Secretos")),
            ),
        )

        val meta = repo(api).meta("series", "tt1")!!

        assertThat(meta.trailerKey).isEqualTo("yt1")
        assertThat(meta.people.map { it.role }).containsExactly("director", "actor").inOrder()
        assertThat(meta.people.last().imageUrl).isEqualTo("https://hub.example/api/v1/addons/image/p")
        assertThat(meta.episodes.single().id).isEqualTo("tt1:1:1")
    }

    @Test
    fun `play turns an error body into a failure with its code`() = runTest {
        val api = FakeOnlineApi(plays = mapOf("k1" to "WRONG_LANGUAGE"))

        val result = repo(api).play("k1", startSec = 0, anyLang = false, why = null)

        assertThat(result).isInstanceOf(OnlinePlayResult.Failed::class.java)
        assertThat((result as OnlinePlayResult.Failed).wrongLanguage).isTrue()
    }

    @Test
    fun `hls session key comes from the conversion url only`() {
        val hls = OnlinePlayResult.Ready(url = "/api/v1/addons/hls/abc123/index.m3u8", isHls = true)
        val proxy = OnlinePlayResult.Ready(url = "/api/v1/addons/m3u8/k1/index.m3u8", isHls = true)
        assertThat(hls.hlsSession).isEqualTo("abc123")
        assertThat(proxy.hlsSession).isNull()
    }

    @Test
    fun `candidates in the app language go first, then multi, unknown and other`() {
        val sorted = sortCandidates(
            listOf(
                candidate("eng", "eng").toDomainForTest(),
                candidate("none").toDomainForTest(),
                candidate("mul", "mul").toDomainForTest(),
                candidate("spa", "spa").toDomainForTest(),
            ),
            appLang = "es-ES",
        )
        assertThat(sorted.map { it.key }).containsExactly("spa", "mul", "none", "eng").inOrder()
    }

    @Test
    fun `same release goes first for the next episode`() {
        val sorted = sortCandidates(
            listOf(
                OnlineCandidate("a", "a", listOf("spa"), bingeGroup = "x"),
                OnlineCandidate("b", "b", listOf("eng"), bingeGroup = "y"),
            ),
            appLang = "es",
            preferBinge = "y",
        )
        assertThat(sorted.map { it.key }).containsExactly("b", "a").inOrder()
    }

    @Test
    fun `language codes normalise like the server`() {
        assertThat(normalizeLang("es")).isEqualTo("spa")
        assertThat(normalizeLang("en_US")).isEqualTo("eng")
        assertThat(normalizeLang("spa")).isEqualTo("spa")
    }

    private fun com.alex.hubplay.data.api.dto.OnlineCandidateDto.toDomainForTest() =
        OnlineCandidate(key = key, label = label.orEmpty(), langs = langs.orEmpty())
}
