package com.alex.hubplay.ui.search

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.alex.hubplay.R
import com.alex.hubplay.data.Content
import com.alex.hubplay.data.LiveChannel
import com.alex.hubplay.data.MediaKind
import com.alex.hubplay.data.OnlineRail
import com.alex.hubplay.data.OnlineTitle
import com.alex.hubplay.data.RailItem
import com.alex.hubplay.ui.explore.toContent
import java.text.Normalizer

enum class SearchOrigin { Library, Online, Friend }

/** Un resultado. [online], solo en los de internet: es lo que hay que abrir. */
@Immutable
class SearchHit(val content: Content, val origin: SearchOrigin, val online: OnlineTitle? = null) : RailItem {
    // Un amigo puede tener el mismo id que algo propio.
    override val id: String = "$origin:${(content as? Content.Shared)?.peerId.orEmpty()}:${content.id}"
}

enum class SearchGroup(@StringRes val title: Int) {
    Movies(R.string.nav_tab_movies),
    Series(R.string.nav_tab_series),
    Channels(R.string.search_channels),
    Episodes(R.string.series_episodes_action),
    Trending(R.string.explore_rail_trending),
    New(R.string.explore_rail_new),
    Top(R.string.explore_rail_top),
}

@Immutable
class SearchSection(val group: SearchGroup, val hits: List<SearchHit>)

/** Lo que ha ido contestando cada sitio. */
internal data class Found(
    val query:    String,
    val library:  List<Content>             = emptyList(),
    val online:   List<OnlineTitle>         = emptyList(),
    val friends:  List<Content.Shared>      = emptyList(),
    val channels: List<Content.LiveChannel> = emptyList(),
) {
    /**
     * Películas, series, canales y episodios; delante, los grupos con algo que
     * empieza por lo escrito ("la 1" enseña primero el canal). En cada uno, lo
     * propio, lo de internet y lo de los amigos.
     */
    fun sections(): List<SearchSection> {
        val owned = library.mapTo(HashSet()) { it.id }
        val hits = library.map { SearchHit(it, SearchOrigin.Library) } +
            online.filter { it.localId !in owned }.map { it.toHit() } +
            friends.map { SearchHit(it, SearchOrigin.Friend) } +
            channels.map { SearchHit(it, SearchOrigin.Library) }
        val start = searchable(query)
        return hits.groupBy { groupOf(it.content) }
            .map { (group, inGroup) -> SearchSection(group, inGroup.distinctBy { it.id }) }
            .sortedWith(
                compareBy({ s -> s.hits.none { searchable(it.content.title).startsWith(start) } }, { it.group }),
            )
    }
}

internal fun popularSections(rails: List<OnlineRail>): List<SearchSection> = rails.map { rail ->
    val group = when (rail.id) {
        "new" -> SearchGroup.New
        "top" -> SearchGroup.Top
        else  -> SearchGroup.Trending
    }
    SearchSection(group, rail.items.map { it.toHit() })
}.distinctBy { it.group }

private fun OnlineTitle.toHit() =
    SearchHit(toContent(), if (localId != null) SearchOrigin.Library else SearchOrigin.Online, online = this)

private fun groupOf(content: Content): SearchGroup =
    when (if (content is Content.Shared) content.remoteKind else content.kind) {
        MediaKind.Series, MediaKind.Season -> SearchGroup.Series
        MediaKind.Episode                  -> SearchGroup.Episodes
        MediaKind.LiveChannel              -> SearchGroup.Channels
        else                               -> SearchGroup.Movies
    }

/** Los canales con el nombre ya preparado: una lista IPTV trae miles y se mira en cada letra. */
internal class ChannelIndex(channels: List<LiveChannel>) {
    private val named = channels.map { searchable(it.name) to it }

    /** Primero los que empiezan así. */
    fun find(query: String): List<Content.LiveChannel> {
        val text = searchable(query)
        return named.filter { (name, _) -> text in name }
            .sortedBy { (name, _) -> !name.startsWith(text) }
            .take(MAX_CHANNELS)
            .map { (_, channel) -> channel.toContent() }
    }

    private fun LiveChannel.toContent() = Content.LiveChannel(
        id           = id,
        title        = name,
        subtitle     = groupName,
        logoUrl      = logoUrl,
        logoInitials = logoInitials,
        logoBg       = logoBg,
        logoFg       = logoFg,
    )
}

/** Sin acentos ni mayúsculas: con el mando nadie pone tildes. */
internal fun searchable(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()

private val ACCENTS = Regex("\\p{Mn}+")
private const val MAX_CHANNELS = 40
