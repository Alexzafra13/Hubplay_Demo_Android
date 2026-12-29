package com.alex.hubplay.data

import androidx.compose.runtime.Immutable
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PUT
import retrofit2.http.Path

/** Las imágenes de un título que se pueden cambiar; [wire] es su nombre en el servidor. */
enum class ArtworkKind(val wire: String, internal val previewWidth: Int) {
    Poster("primary", previewWidth = 342),
    Backdrop("backdrop", previewWidth = 780),
    Logo("logo", previewWidth = 500),
}

/** Una imagen que se puede elegir: ya guardada en el servidor ([savedId]) o de TMDb y fanart.tv. */
@Immutable
data class Artwork(
    override val id: String,
    val kind:        ArtworkKind,
    /** Para enseñarla: reducida, la original de un fondo son 4K. */
    val previewUrl:  String,
    val savedId:     String? = null,
    val inUse:       Boolean = false,
    val url:         String  = "",
    val language:    String? = null,
    val width:       Int     = 0,
    val height:      Int     = 0,
) : RailItem

/** Imágenes de un título (`/items/{id}/images`). Pide `can_change_artwork`. */
interface ArtworkSource {
    suspend fun saved(itemId: String): List<Artwork>
    suspend fun available(itemId: String): List<Artwork>

    /** La descarga el servidor y pasa a ser la que se usa; la anterior queda guardada. */
    suspend fun select(itemId: String, artwork: Artwork)
    suspend fun use(itemId: String, savedId: String)
    suspend fun delete(itemId: String, savedId: String)
}

class ArtworkRepository(private val api: ArtworkApi, private val serverUrl: suspend () -> String) : ArtworkSource {

    override suspend fun saved(itemId: String): List<Artwork> {
        val server = serverUrl()
        return api.saved(itemId).data.orEmpty().mapNotNull { dto ->
            val kind = kindOf(dto.type) ?: return@mapNotNull null
            val id = dto.id ?: return@mapNotNull null
            val url = absolutize(dto.path, server, kind.previewWidth) ?: return@mapNotNull null
            Artwork(id = id, kind = kind, previewUrl = url, savedId = id, inUse = dto.isPrimary)
        }.sortedByDescending { it.inUse }
    }

    override suspend fun available(itemId: String): List<Artwork> =
        api.available(itemId).data.orEmpty().mapNotNull { dto ->
            val kind = kindOf(dto.type) ?: return@mapNotNull null
            val url = dto.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Artwork(
                id         = url,
                kind       = kind,
                previewUrl = tmdbPreview(url, kind.previewWidth),
                url        = url,
                language   = dto.language?.takeIf { it.isNotBlank() },
                width      = dto.width,
                height     = dto.height,
            )
        }

    override suspend fun select(itemId: String, artwork: Artwork) =
        api.select(itemId, artwork.kind.wire, SelectImageRequest(artwork.url, artwork.width, artwork.height))

    override suspend fun use(itemId: String, savedId: String) = api.use(itemId, savedId)

    override suspend fun delete(itemId: String, savedId: String) = api.delete(itemId, savedId)

    private fun kindOf(wire: String?) = ArtworkKind.entries.firstOrNull { it.wire == wire }
}

/** TMDb sirve cada imagen en varios anchos; el servidor manda la original. */
internal fun tmdbPreview(url: String, width: Int): String = url.replace("/t/p/original/", "/t/p/w$width/")

interface ArtworkApi {
    @GET("items/{id}/images")
    suspend fun saved(@Path("id") itemId: String): SavedImagesResponse

    @GET("items/{id}/images/available")
    suspend fun available(@Path("id") itemId: String): AvailableImagesResponse

    @PUT("items/{id}/images/{type}/select")
    suspend fun select(@Path("id") itemId: String, @Path("type") type: String, @Body body: SelectImageRequest)

    @PUT("items/{id}/images/{imageId}/primary")
    suspend fun use(@Path("id") itemId: String, @Path("imageId") imageId: String)

    @DELETE("items/{id}/images/{imageId}")
    suspend fun delete(@Path("id") itemId: String, @Path("imageId") imageId: String)
}

@JsonClass(generateAdapter = true)
data class SavedImagesResponse(val data: List<SavedImageDto>? = null)

@JsonClass(generateAdapter = true)
data class SavedImageDto(
    val id:   String? = null,
    val type: String? = null,
    val path: String? = null,
    @Json(name = "is_primary") val isPrimary: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class AvailableImagesResponse(val data: List<AvailableImageDto>? = null)

@JsonClass(generateAdapter = true)
data class AvailableImageDto(
    val url:      String? = null,
    val type:     String? = null,
    val language: String? = null,
    val width:    Int     = 0,
    val height:   Int     = 0,
)

@JsonClass(generateAdapter = true)
data class SelectImageRequest(val url: String, val width: Int, val height: Int)
