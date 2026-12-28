package com.alex.hubplay.data

import com.alex.hubplay.data.api.dto.CollectionDetailDto
import com.alex.hubplay.data.api.dto.ContinueWatchingEntryDto
import com.alex.hubplay.data.api.dto.ItemDetailDto
import com.alex.hubplay.data.api.dto.ItemSummaryDto
import com.alex.hubplay.data.api.dto.ProgressDto
import com.alex.hubplay.data.api.dto.UserDataDto
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Del JSON del servidor a [Content]: por dónde vas, qué has visto y las imágenes. */
class ContentMappersTest {

    private val server = "https://hub.example"
    private val hour = 3600L * TICKS_PER_SECOND

    @Test
    fun `a half watched episode resumes where it was left`() {
        val episode = episode(UserDataDto(progress = ProgressDto(positionTicks = hour / 4))) as Content.Episode

        assertThat(episode.resumePosSec).isEqualTo(900)
        assertThat(episode.progressPct).isWithin(0.001f).of(0.25f)
        assertThat(episode.watched).isFalse()
    }

    @Test
    fun `a watched episode says so and starts over, although the server keeps the credits position`() {
        val seen = UserDataDto(played = true, progress = ProgressDto(positionTicks = hour * 95 / 100))

        val listed = episode(seen) as Content.Episode
        val detail = ItemDetailDto(id = "e1", type = "episode", durationTicks = hour, userData = seen)
            .toContent(server) as Content.Episode

        for (episode in listOf(listed, detail)) {
            assertThat(episode.watched).isTrue()
            assertThat(episode.resumePosSec).isEqualTo(0)
            assertThat(episode.progressPct).isEqualTo(0f)
        }
    }

    @Test
    fun `images are absolute and sized, remote ones are left alone`() {
        val movie = ItemSummaryDto(
            id = "m1", type = "movie", posterUrl = "/api/v1/images/p", backdropUrl = "https://image.tmdb.org/b.jpg",
        ).toContent(server)

        assertThat(movie.posterUrl).isEqualTo("$server/api/v1/images/p?w=$IMG_W_CARD")
        assertThat(movie.backdropUrl).isEqualTo("https://image.tmdb.org/b.jpg")
    }

    @Test
    fun `continue watching puts the series first and the episode below`() {
        val entry = ContinueWatchingEntryDto(
            id = "e4", type = "episode", title = "La llave", seriesTitle = "Marea", seasonIndex = 2, episodeIndex = 4,
        )

        val item = entry.toResumable(server) as Content.Episode

        assertThat(item.title).isEqualTo("Marea")
        assertThat(item.subtitle).isEqualTo("S2 · E4 · La llave")
        assertThat((entry.copy(title = null).toResumable(server) as Content.Episode).subtitle).isEqualTo("S2 · E4")
        assertThat(entry.copy(type = "audio").toResumable(server)).isNull()
    }

    @Test
    fun `a saga carries what has been watched outside user_data`() {
        val seen = ItemSummaryDto(id = "m1", type = "movie", durationTicks = hour, played = true)
        val halfway = ItemSummaryDto(id = "m2", type = "movie", durationTicks = hour, positionTicks = hour / 2)

        val movies = CollectionDetailDto(id = "c1", name = "Saga", items = listOf(seen, halfway)).toDomain(server).items

        assertThat((movies[0] as Content.Movie).watched).isTrue()
        assertThat((movies[1] as Content.Movie).progressPct).isEqualTo(0.5f)
    }

    private fun episode(userData: UserDataDto) =
        ItemSummaryDto(id = "e1", type = "episode", durationTicks = hour, userData = userData).toContent(server)
}
