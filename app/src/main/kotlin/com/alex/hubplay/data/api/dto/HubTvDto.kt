package com.alex.hubplay.data.api.dto

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** `/hubtv/channels`: los canales hechos con la biblioteca del servidor. */
@JsonClass(generateAdapter = true)
data class HubTvChannelsResponse(val data: List<HubTvChannelDto> = emptyList())

@JsonClass(generateAdapter = true)
data class HubTvChannelDto(
    val id:     String,
    val name:   String = "",
    val number: Int = 0,
    val color:  String? = null,
)

@JsonClass(generateAdapter = true)
data class HubTvGuideResponse(val data: List<HubTvSlotDto> = emptyList())

@JsonClass(generateAdapter = true)
data class HubTvNowResponse(val data: HubTvNowDto)

/** Qué echan, por qué segundo va y qué viene después. */
@JsonClass(generateAdapter = true)
data class HubTvNowDto(
    val now:                            HubTvSlotDto,
    @Json(name = "offset_s") val offsetS: Double = 0.0,
    val next:                           HubTvSlotDto? = null,
    /** Solo en los huecos: lo que se anuncia, lo siguiente lo primero. */
    val promos:                         List<HubTvSlotDto> = emptyList(),
)

/** Un programa: `movie`, `episode` o `filler` (el hueco hasta lo siguiente). */
@JsonClass(generateAdapter = true)
data class HubTvSlotDto(
    val start:                                   String,
    val end:                                     String,
    val kind:                                    String,
    @Json(name = "item_id")      val itemId:      String? = null,
    val title:                                   String? = null,
    val subtitle:                                String? = null,
    @Json(name = "poster_url")   val posterUrl:   String? = null,
    @Json(name = "backdrop_url") val backdropUrl: String? = null,
    @Json(name = "logo_url")     val logoUrl:     String? = null,
    /** La cita del canal que abre: `afternoon`, `prime` o `family`. */
    val session:                                 String? = null,
)
