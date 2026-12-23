package com.alex.hubplay.data

import android.util.Log
import androidx.compose.runtime.Immutable
import com.alex.hubplay.BuildConfig
import com.alex.hubplay.R
import com.alex.hubplay.data.api.HubTvApi
import com.alex.hubplay.data.api.dto.HubTvChannelDto
import com.alex.hubplay.data.api.dto.HubTvSlotDto
import com.alex.hubplay.data.api.dto.HubTvTrailerDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * HubPlay TV: los canales hechos con la biblioteca del servidor, con la
 * misma forma que los IPTV ([LiveChannel], [EpgProgram]) para que la lista,
 * la guía y el zapping los traten igual. Su id lleva [HUBTV_PREFIX] delante:
 * no tienen stream propio, se ve el fichero que toca (ver [now]).
 */
class HubTvRepository(
    private val api:       HubTvApi,
    private val serverUrl: suspend () -> String,
) {
    /** Vacío si el servidor aún no trae HubPlay TV: los IPTV salen igual. */
    suspend fun channels(): List<LiveChannel> = try {
        api.channels().data.map { it.toDomain() }
    } catch (e: CancellationException) {
        throw e
    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
        Log.w(TAG, "hubtv channels: ${e.message}")
        emptyList()
    }

    /** Guía por canal; el que falle sale sin guía, sin tumbar a los demás. */
    suspend fun schedule(channelIds: List<String>, from: Instant, to: Instant): Map<String, List<EpgProgram>> =
        coroutineScope {
            val server = serverUrl()
            channelIds.map { id ->
                async {
                    val slots = runCatching { api.guide(rawId(id), from.toString(), to.toString()).data }
                        .onFailure { Log.w(TAG, "hubtv guide: ${it.message}") }
                        .getOrDefault(emptyList())
                    id to toPrograms(id, slots.map { it.toDomain(server) })
                }
            }.awaitAll().toMap()
        }

    suspend fun now(channelId: String): HubTvNow {
        val server = serverUrl()
        val dto = api.now(rawId(channelId)).data
        return HubTvNow(
            now       = dto.now.toDomain(server),
            offsetSec = dto.offsetS.toLong(),
            next      = dto.next?.toDomain(server),
            promos    = dto.promos.map { it.toDomain(server) },
        )
    }

    /** Estrenos para los huecos; vacío si el canal no los lleva o fallan. */
    suspend fun premieres(channelId: String, lang: String): List<HubTvPremiere> = try {
        api.premieres(rawId(channelId), lang).data.mapNotNull { dto ->
            dto.trailer.youTubeKey()?.let { HubTvPremiere(dto.title, LocalDate.parse(dto.releaseDate), dto.inTheaters, it) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
        Log.w(TAG, "hubtv premieres: ${e.message}")
        emptyList()
    }

    private fun HubTvTrailerDto.youTubeKey(): String? = key.takeIf { site == "YouTube" }

    private fun rawId(id: String) = id.removePrefix(HUBTV_PREFIX)

    private fun HubTvChannelDto.toDomain() = LiveChannel(
        id           = HUBTV_PREFIX + id,
        name         = name,
        number       = number,
        // Como en la web: delante del 1 de los IPTV.
        numberLabel  = "0-$number",
        groupName    = GROUP,
        category     = "entertainment",
        logoUrl      = LOGO,
        logoInitials = "TV",
        logoBg       = color,
        logoFg       = "#ffffff",
        libraryId    = "",
        isActive     = true,
        healthStatus = "ok",
    )

    /** El hueco sale como "Continuidad" y dice qué viene después. */
    private fun toPrograms(channelId: String, slots: List<HubTvSlot>): List<EpgProgram> =
        slots.mapIndexed { i, s ->
            EpgProgram(
                id          = "$channelId:${s.start}",
                title       = if (s.isGap) "Continuidad" else s.title,
                description = if (s.isGap) slots.getOrNull(i + 1)?.title.orEmpty() else s.subtitle,
                category    = when (s.kind) {
                    KIND_MOVIE -> "Película"
                    KIND_EPISODE -> "Serie"
                    else -> ""
                },
                startTime   = s.start,
                endTime     = s.end,
                iconUrl     = s.posterUrl ?: s.backdropUrl,
                backdropUrl = s.backdropUrl,
            )
        }

    private fun HubTvSlotDto.toDomain(server: String) = HubTvSlot(
        // El servidor manda su hora local con desfase ("+01:00").
        start       = OffsetDateTime.parse(start).toInstant(),
        end         = OffsetDateTime.parse(end).toInstant(),
        kind        = kind,
        itemId      = itemId.orEmpty(),
        title       = title.orEmpty(),
        subtitle    = subtitle.orEmpty(),
        posterUrl   = imageUrl(posterUrl, server, IMG_W_POSTER),
        backdropUrl = imageUrl(backdropUrl, server, IMG_W_BACKDROP),
        logoUrl     = imageUrl(logoUrl, server, IMG_W_LOGO),
        session     = session,
        trailerKey  = trailer?.youTubeKey(),
    )

    /** Al ancho que se pinta: el fondo original puede venir en 4K. */
    private fun imageUrl(path: String?, server: String, width: Int): String? = when {
        path.isNullOrBlank()    -> null
        path.startsWith("http") -> path
        else                    -> "$server$path?w=$width"
    }

    private companion object {
        const val TAG = "HubTvRepository"
        const val GROUP = "HubPlay TV"
        const val KIND_EPISODE = "episode"
        const val IMG_W_POSTER = 400
        const val IMG_W_BACKDROP = 1280
        const val IMG_W_LOGO = 640

        /** El mando de HubPlay, que ya va en la app. */
        val LOGO = "android.resource://${BuildConfig.APPLICATION_ID}/${R.drawable.brand_mark}"
    }
}

const val HUBTV_PREFIX = "hubtv:"
private const val KIND_MOVIE = "movie"

fun isHubTv(channelId: String): Boolean = channelId.startsWith(HUBTV_PREFIX)

/** Una película de estreno, con su tráiler en YouTube. */
@Immutable
data class HubTvPremiere(
    val title:       String,
    val releaseDate: LocalDate,
    val inTheaters:  Boolean,
    val trailerKey:  String,
)

/** Lo que echa un canal ahora, por qué segundo va y lo siguiente. */
@Immutable
data class HubTvNow(
    val now:       HubTvSlot,
    val offsetSec: Long,
    val next:      HubTvSlot?,
    val promos:    List<HubTvSlot> = emptyList(),
)

@Immutable
data class HubTvSlot(
    val start:       Instant,
    val end:         Instant,
    val kind:        String,
    val itemId:      String,
    val title:       String,
    val subtitle:    String,
    val posterUrl:   String?,
    val backdropUrl: String?,
    val logoUrl:     String?,
    /** La cita del canal que abre ("prime": cine de noche). */
    val session:     String? = null,
    /** Su tráiler en YouTube (solo en las promos). */
    val trailerKey:  String? = null,
) {
    val isMovie: Boolean get() = kind == KIND_MOVIE

    /** Lo que se emite; en una película, hasta que empiezan los créditos. */
    val lengthMs: Long get() = Duration.between(start, end).toMillis()

    /** Hueco entre programas: no hay nada que reproducir. */
    val isGap: Boolean get() = itemId.isEmpty()
}
