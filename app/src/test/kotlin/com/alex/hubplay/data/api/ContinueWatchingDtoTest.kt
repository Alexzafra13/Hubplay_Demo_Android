package com.alex.hubplay.data.api

import com.alex.hubplay.data.api.dto.ContinueWatchingResponse
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWatchingDtoTest {

    private val moshi = Moshi.Builder().add(NullToEmptyListAdapterFactory()).build()

    @Test
    fun `episodio de continuar viendo trae temporada y episodio`() {
        // Réplica del wire de /me/continue-watching (progress.go): el
        // servidor manda season_number / episode_number. La app leía
        // season_index / episode_index y la tarjeta salía sin "S1 · E3".
        val json = """
            {"data":[{"id":"ep1","type":"episode","title":"Piloto",
              "position_ticks":100,"duration_ticks":1000,
              "series_id":"s1","series_title":"Serie",
              "season_number":1,"episode_number":3}]}
        """.trimIndent()

        val entry = moshi.adapter(ContinueWatchingResponse::class.java).fromJson(json)!!.data!!.single()
        assertEquals(1, entry.seasonIndex)
        assertEquals(3, entry.episodeIndex)
    }

    @Test
    fun `continuar viendo trae el año de la película y el de la serie`() {
        // El servidor manda `year` en películas y `series_year` en episodios.
        val json = """
            {"data":[
              {"id":"m1","type":"movie","title":"Dune","year":2021},
              {"id":"ep1","type":"episode","title":"Piloto","series_year":2017}]}
        """.trimIndent()

        val (movie, episode) = moshi.adapter(ContinueWatchingResponse::class.java).fromJson(json)!!.data!!
        assertEquals(2021, movie.year)
        assertEquals(2017, episode.seriesYear)
    }
}
