package com.alex.hubplay.data

import androidx.compose.runtime.Immutable
import com.alex.hubplay.data.api.OnlineApi
import com.alex.hubplay.data.api.dto.OnlineAudioTrackDto
import com.alex.hubplay.data.api.dto.OnlineCandidateDto
import com.alex.hubplay.data.api.dto.OnlineEpisodeDto
import com.alex.hubplay.data.api.dto.OnlineListDto
import com.alex.hubplay.data.api.dto.OnlinePlayDto
import com.alex.hubplay.data.api.dto.OnlineProgressDto
import com.alex.hubplay.data.api.dto.OnlineTitleDto
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import retrofit2.HttpException
import java.io.IOException
import java.util.Locale

/**
 * Lo online: catálogos de los add-ons Stremio que el servidor tiene en
 * Admin → Fuentes (Cinemeta, Torrentio, TMDb…). Traduce los DTO a tipos
 * de dominio y absolutiza las imágenes (`/api/v1/addons/image/{key}`).
 */
class OnlineRepository(
    private val api:       OnlineApi,
    /** Cliente con más espera para `/addons/play` (un torrent tarda hasta ~50 s). */
    private val playApi:   OnlineApi,
    private val moshi:     Moshi,
    /** URL del servidor emparejado (sin `/` final); lambda para los tests. */
    private val serverUrl: suspend () -> String,
    /** Idioma de la app (ISO 639-1); lambda para los tests. */
    private val appLang:   () -> String = { Locale.getDefault().language },
) {
    val lang: String get() = appLang()

    /** País de las listas de TMDb que eligió la persona (null = el del servidor). */
    @Volatile var region: String? = null

    suspend fun home(): OnlineHome {
        val dto = api.home(lang, region).data
        val server = serverUrl()
        return OnlineHome(
            rails = dto?.rails.orEmpty().mapNotNull { rail ->
                val items = rail.items.orEmpty().map { it.toDomain(server) }
                items.takeIf { it.isNotEmpty() }?.let { OnlineRail(rail.id, it) }
            },
            lists = dto?.lists.orEmpty().map { it.toDomain() },
        ).also { home -> home.lists.forEach { knownLists[it.key] = it } }
    }

    private val knownLists = java.util.concurrent.ConcurrentHashMap<String, OnlineList>()

    /** Una lista ya vista en [home] ("Ver todo" la recibe por su clave). */
    fun knownList(key: String): OnlineList? = knownLists[key]

    suspend fun listPage(list: OnlineList, skip: Int = 0, limit: Int? = null): OnlinePage {
        val dto = api.list(list.addon, list.type, list.id, skip = skip, limit = limit, lang = lang, region = region).data
        val server = serverUrl()
        return OnlinePage(items = dto?.items.orEmpty().map { it.toDomain(server) }, next = dto?.next)
    }

    suspend fun search(query: String): List<OnlineTitle> {
        val server = serverUrl()
        return api.search(query, lang).data.orEmpty().map { it.toDomain(server) }
    }

    suspend fun meta(type: String, id: String): OnlineMeta? {
        val dto = api.meta(type, id, lang).data ?: return null
        val server = serverUrl()
        val title = dto.title.toDomain(server)
        val trailer = dto.trailer?.takeIf { !it.key.isNullOrBlank() }
        return OnlineMeta(
            title       = title,
            genres      = dto.genres.orEmpty(),
            runtime     = dto.runtime?.takeIf { it.isNotBlank() },
            directors   = dto.director.orEmpty(),
            logoUrl     = image(dto.logoUrl, server),
            trailerKey  = trailer?.key,
            trailerSite = trailer?.site ?: trailer?.let { "YouTube" },
            // Sin id de persona (vienen de TMDb por el servidor): no se abren.
            people      = dto.director.orEmpty().mapIndexed { i, name ->
                Person(id = "online-d$i", name = name, role = ROLE_DIRECTOR)
            } + dto.people.orEmpty().mapIndexed { i, p ->
                Person(
                    id        = "online-$i",
                    name      = p.name,
                    role      = ROLE_ACTOR,
                    character = p.character,
                    imageUrl  = image(p.photoUrl, server),
                )
            }.ifEmpty {
                dto.cast.orEmpty().mapIndexed { i, name -> Person(id = "online-$i", name = name, role = ROLE_ACTOR) }
            },
            related     = dto.related.orEmpty().map { it.toDomain(server) },
            episodes    = dto.episodes.orEmpty().map { it.toDomain(server) },
        )
    }

    suspend fun streams(type: String, id: String, anyLang: Boolean): OnlineStreams {
        val dto = api.streams(type, id, anyLang = if (anyLang) 1 else null).data
        return OnlineStreams(
            candidates      = dto?.candidates.orEmpty().map { it.toDomain() },
            found           = dto?.found ?: 0,
            droppedLanguage = dto?.dropped?.get(DROP_LANGUAGE) ?: 0,
            failedAddons    = dto?.failed.orEmpty().map { it.addon },
            limitedAddons   = dto?.limited.orEmpty().map { it.addon },
        )
    }

    /**
     * Prepara una fuente. Un fallo no es una excepción: es la señal para
     * pasar a la siguiente, con el código del servidor (WRONG_LANGUAGE…).
     */
    suspend fun play(key: String, startSec: Long, anyLang: Boolean, why: String?, audio: Int? = null): OnlinePlayResult =
        try {
            val dto = playApi.play(
                key     = key,
                lang    = lang,
                start   = startSec.takeIf { it > 0 },
                anyLang = if (anyLang) 1 else null,
                why     = why,
                audio   = audio,
            ).data
            dto?.toDomain() ?: OnlinePlayResult.Failed(code = null, message = null)
        } catch (e: HttpException) {
            val err = parseError(e)
            OnlinePlayResult.Failed(code = err?.code, message = err?.message)
        } catch (e: IOException) {
            // Un torrent sin pares puede agotar la espera: la siguiente.
            OnlinePlayResult.Failed(code = null, message = e.message)
        }

    suspend fun stopHls(sessionKey: String) {
        runCatching { api.stopHls(sessionKey) }
    }

    suspend fun continueWatching(): List<OnlineProgress> {
        val server = serverUrl()
        return api.continueWatching().data.orEmpty().map { it.toDomain(server) }
    }

    suspend fun progress(type: String, id: String): OnlineProgress? =
        api.progress(type, id).data?.toDomain(serverUrl())

    suspend fun deleteProgress(type: String, id: String) = api.deleteProgress(type, id)

    /** Dónde guarda el reproductor por dónde va ("Seguir viendo" online). */
    fun progressSink(target: OnlineProgressTarget): OnlineProgressSink = OnlineProgressSink(api, target)

    private val staged = java.util.concurrent.ConcurrentHashMap<String, OnlinePlayRequest>()

    /** Deja la petición para el reproductor; devuelve la clave que va en la ruta. */
    fun stage(request: OnlinePlayRequest): String {
        val token = java.util.UUID.randomUUID().toString()
        if (staged.size > MAX_STAGED) staged.clear()
        staged[token] = request
        return token
    }

    fun staged(token: String): OnlinePlayRequest? = staged[token]

    private fun parseError(e: HttpException): ApiErrorBody? = runCatching {
        val raw = e.response()?.errorBody()?.string() ?: return null
        moshi.adapter(ApiErrorEnvelope::class.java).fromJson(raw)?.error
    }.getOrNull()

    // ─── DTO → dominio ───────────────────────────────────────────────────────

    private fun OnlineTitleDto.toDomain(server: String) = OnlineTitle(
        id          = id,
        type        = type,
        title       = title.orEmpty(),
        year        = year?.takeIf { it > 0 },
        rating      = rating?.toFloatOrNull(),
        overview    = overview?.takeIf { it.isNotBlank() },
        posterUrl   = image(posterUrl, server),
        backdropUrl = image(backdropUrl, server),
        localId     = localId?.takeIf { source == SOURCE_LOCAL && it.isNotBlank() },
        otherLang   = otherLang,
    )

    private fun OnlineEpisodeDto.toDomain(server: String) = OnlineEpisode(
        id       = id,
        season   = season,
        episode  = episode,
        title    = title.orEmpty(),
        overview = overview?.takeIf { it.isNotBlank() },
        thumbUrl = image(thumbUrl, server),
    )

    private fun OnlineProgressDto.toDomain(server: String) = OnlineProgress(
        type         = type,
        titleId      = titleId,
        episodeId    = episodeId?.takeIf { it.isNotBlank() },
        episodeLabel = episodeLabel?.takeIf { it.isNotBlank() },
        title        = title,
        posterPath   = posterUrl,
        backdropPath = backdropUrl,
        posterUrl    = image(posterUrl, server),
        backdropUrl  = image(backdropUrl, server),
        positionSec  = position.toLong(),
        durationSec  = duration.toLong(),
        bingeGroup   = bingeGroup?.takeIf { it.isNotBlank() },
        updatedAt    = epochMillis(updatedAt),
    )

    companion object {
        const val TYPE_MOVIE = "movie"
        const val TYPE_SERIES = "series"
        private const val SOURCE_LOCAL = "local"
        private const val DROP_LANGUAGE = "language"
        private const val MAX_STAGED = 32
        private const val ROLE_DIRECTOR = "director"
        private const val ROLE_ACTOR = "actor"

        fun image(path: String?, server: String): String? {
            if (path.isNullOrBlank()) return null
            if ("://" in path) return path
            if (server.isBlank()) return null
            return server + if (path.startsWith("/")) path else "/$path"
        }
    }
}

private fun OnlineListDto.toDomain() = OnlineList(
    addon         = addon,
    addonName     = addonName.orEmpty(),
    type          = type,
    id            = id,
    name          = name.orEmpty().ifBlank { addonName.orEmpty() },
    paged         = paged,
    defaultHidden = defaultHidden,
    platform      = platform?.takeIf { it.isNotBlank() },
)

private fun OnlineCandidateDto.toDomain() = OnlineCandidate(
    key        = key,
    label      = label.orEmpty(),
    langs      = langs.orEmpty(),
    torrent    = torrent,
    bingeGroup = bingeGroup?.takeIf { it.isNotBlank() },
)

private fun OnlinePlayDto.toDomain() = OnlinePlayResult.Ready(
    url        = url,
    isHls      = mode == "hls",
    durationSec = duration.toLong(),
    startSec   = start.toLong(),
    sequential = sequential,
    audio      = audio.orEmpty().sortedBy { it.index },
    audioIndex = audioIndex,
)

@JsonClass(generateAdapter = true)
internal data class ApiErrorEnvelope(val error: ApiErrorBody? = null)

@JsonClass(generateAdapter = true)
internal data class ApiErrorBody(val code: String? = null, val message: String? = null)

// ─── Dominio ─────────────────────────────────────────────────────────────────

@Immutable
data class OnlineTitle(
    /** "tt0133093", "tmdb:603"… lo que entienden `/addons/meta` y las fuentes. */
    val id:          String,
    /** movie | series. */
    val type:        String,
    val title:       String,
    val year:        Int?    = null,
    val rating:      Float?  = null,
    val overview:    String? = null,
    val posterUrl:   String? = null,
    val backdropUrl: String? = null,
    /** Ya lo tienes en tu biblioteca: la tarjeta abre la ficha local. */
    val localId:     String? = null,
    /** Solo tiene fuentes en otro idioma que los elegidos en el servidor. */
    val otherLang:   Boolean = false,
) {
    val isSeries: Boolean get() = type == OnlineRepository.TYPE_SERIES

    /** Clave única en rails y rejillas (un id de IMDb no se repite entre tipos, pero por si acaso). */
    val key: String get() = "$type:$id"
}

@Immutable
data class OnlineRail(val id: String, val items: List<OnlineTitle>)

/** Una lista de una fuente ("Popular en Netflix", un catálogo de un add-on). */
@Immutable
data class OnlineList(
    val addon:         String,
    val addonName:     String,
    val type:          String,
    val id:            String,
    val name:          String,
    val paged:         Boolean,
    val defaultHidden: Boolean,
    /** Nombre corto si es de una plataforma: "Netflix" ([name] es "Popular en Netflix"). */
    val platform:      String? = null,
) {
    val key: String get() = "$addon/$type/$id"

    /** Las de TMDb (tendencias, cine, plataformas) ya tienen su fila en Inicio. */
    val isTmdb: Boolean get() = addon == TMDB_ADDON

    private companion object {
        const val TMDB_ADDON = "tmdb"
    }
}

@Immutable
data class OnlineHome(val rails: List<OnlineRail>, val lists: List<OnlineList>)

@Immutable
data class OnlinePage(val items: List<OnlineTitle>, val next: Int?)

@Immutable
data class OnlineEpisode(
    val id:       String,
    val season:   Int,
    val episode:  Int,
    val title:    String,
    val overview: String? = null,
    val thumbUrl: String? = null,
)

@Immutable
data class OnlineMeta(
    val title:       OnlineTitle,
    val genres:      List<String> = emptyList(),
    val runtime:     String? = null,
    val directors:   List<String> = emptyList(),
    val logoUrl:     String? = null,
    val trailerKey:  String? = null,
    val trailerSite: String? = null,
    val people:      List<Person> = emptyList(),
    val related:     List<OnlineTitle> = emptyList(),
    val episodes:    List<OnlineEpisode> = emptyList(),
)

@Immutable
data class OnlineCandidate(
    val key:        String,
    val label:      String,
    val langs:      List<String> = emptyList(),
    val torrent:    Boolean = false,
    val bingeGroup: String? = null,
)

@Immutable
data class OnlineStreams(
    val candidates:      List<OnlineCandidate>,
    val found:           Int = 0,
    /** Las que quitó el filtro de idiomas del servidor: con `any_lang` salen. */
    val droppedLanguage: Int = 0,
    val failedAddons:    List<String> = emptyList(),
    val limitedAddons:   List<String> = emptyList(),
)

sealed interface OnlinePlayResult {
    data class Ready(
        /** Ruta en nuestro servidor (`/api/v1/addons/stream/…` o `…/index.m3u8`). */
        val url:         String,
        val isHls:       Boolean,
        /** Duración del fichero (0 = no se sabe). */
        val durationSec: Long = 0L,
        /** Segundo del fichero en el que empieza el HLS (salto con `?start=`). */
        val startSec:    Long = 0L,
        val sequential:  Boolean = false,
        /** Pistas de audio del fichero y la que toca (en directo la pone ExoPlayer). */
        val audio:       List<OnlineAudioTrackDto> = emptyList(),
        val audioIndex:  Int = 0,
    ) : OnlinePlayResult {
        /** Sesión de conversión del servidor, para pararla al salir. */
        val hlsSession: String?
            get() = HLS_SESSION.find(url)?.groupValues?.get(1)
    }

    data class Failed(val code: String?, val message: String?) : OnlinePlayResult {
        val wrongLanguage: Boolean get() = code == "WRONG_LANGUAGE"
    }

    private companion object {
        val HLS_SESSION = Regex("""/api/v1/addons/hls/([^/]+)/""")
    }
}

@Immutable
data class OnlineProgress(
    val type:         String,
    val titleId:      String,
    val episodeId:    String?,
    val episodeLabel: String?,
    val title:        String,
    /** Rutas tal cual (se reenvían al guardar: el servidor solo acepta las suyas). */
    val posterPath:   String?,
    val backdropPath: String?,
    val posterUrl:    String?,
    val backdropUrl:  String?,
    val positionSec:  Long,
    val durationSec:  Long,
    val bingeGroup:   String?,
    /** Última vez que se vio (epoch ms; 0 = no se sabe). */
    val updatedAt:    Long = 0L,
) {
    /** Lo que se reproduce: el episodio en series, si no el título. */
    val playId: String get() = episodeId ?: titleId

    val progressPct: Float
        get() = if (durationSec > 0) (positionSec.toFloat() / durationSec).coerceIn(0f, 1f) else 0f
}

/** Qué se está viendo, para guardarlo en "Seguir viendo" online. */
@Immutable
data class OnlineProgressTarget(
    val type:         String,
    val titleId:      String,
    val episodeId:    String? = null,
    val episodeLabel: String? = null,
    val title:        String,
    val posterPath:   String? = null,
    val backdropPath: String? = null,
)

/** `PUT /me/online/progress`; el servidor quita la película al 92 %. */
class OnlineProgressSink internal constructor(
    private val api:    OnlineApi,
    private val target: OnlineProgressTarget,
) : ProgressSink {
    /** La release que suena: el siguiente episodio prueba antes la misma. */
    @Volatile var bingeGroup: String? = null

    override val label: String get() = "online:${target.type}:${target.episodeId ?: target.titleId}"

    override suspend fun write(positionSec: Long, durationSec: Long, completed: Boolean) {
        api.saveProgress(
            OnlineProgressDto(
                type         = target.type,
                titleId      = target.titleId,
                episodeId    = target.episodeId,
                episodeLabel = target.episodeLabel,
                title        = target.title,
                posterUrl    = target.posterPath,
                backdropUrl  = target.backdropPath,
                position     = (if (completed) durationSec else positionSec).toDouble(),
                duration     = durationSec.toDouble(),
                bingeGroup   = bingeGroup,
            ),
        )
    }

    override suspend fun markPlayed(durationSec: Long) = write(durationSec, durationSec, completed = true)
}

/**
 * Orden de las fuentes como la web (`audioLang.ts`): primero las que
 * citan el idioma de la app, luego "varios", luego las que no dicen
 * nada y al final las de otro idioma; dentro de cada grupo, el orden del
 * servidor (enlaces antes que torrents). [preferBinge]: la release del
 * episodio anterior va delante (mismo idioma y calidad).
 */
fun sortCandidates(candidates: List<OnlineCandidate>, appLang: String, preferBinge: String? = null): List<OnlineCandidate> {
    val want = normalizeLang(appLang)
    fun rank(c: OnlineCandidate): Int = when {
        want.isEmpty()      -> RANK_WANTED
        want in c.langs     -> RANK_WANTED
        "mul" in c.langs    -> RANK_MULTI
        c.langs.isEmpty()   -> RANK_UNKNOWN
        else                -> RANK_OTHER
    }
    val byLang = candidates.withIndex()
        .sortedWith(compareBy<IndexedValue<OnlineCandidate>> { rank(it.value) }.thenBy { it.index })
        .map { it.value }
    if (preferBinge == null) return byLang
    return byLang.sortedByDescending { it.bingeGroup == preferBinge }
}

/** "es", "es-ES", "spa" → "spa" (ISO 639-2, como las fuentes). */
fun normalizeLang(code: String): String {
    val head = code.lowercase(Locale.ROOT).replace('_', '-').substringBefore('-')
    return LANG_ALIASES[head] ?: head
}

private const val RANK_WANTED = 0
private const val RANK_MULTI = 1
private const val RANK_UNKNOWN = 2
private const val RANK_OTHER = 3

private val LANG_ALIASES = mapOf(
    "es" to "spa", "en" to "eng", "fr" to "fre", "fra" to "fre", "de" to "ger", "deu" to "ger",
    "it" to "ita", "pt" to "por", "ja" to "jpn", "ko" to "kor", "zh" to "chi", "zho" to "chi",
    "ar" to "ara", "ru" to "rus", "ro" to "rum", "ron" to "rum", "hi" to "hin",
)

/**
 * Lo que el reproductor necesita para un título online. Viaja en memoria
 * ([OnlineRepository.stage]) y no en la ruta: son muchos campos y los ids
 * llevan `:`.
 */
@Immutable
data class OnlinePlayRequest(
    /** movie | series (el tipo de `/addons/streams`). */
    val type:        String,
    /** La película o el episodio ("tt0903747:1:2"). */
    val streamId:    String,
    val target:      OnlineProgressTarget,
    val resumeSec:   Long = 0L,
    /** Bajo el título en la carga: "T1 · E2" o el año. */
    val subtitle:    String? = null,
    val backdropUrl: String? = null,
    /** La release del episodio anterior: se prueba antes. */
    val preferBinge: String? = null,
    /** Al acabar este episodio, "Seguir viendo" pasa a este (en 0). */
    val nextEpisode: OnlineEpisode? = null,
)
