package com.nuvio.app.features.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.nuvio.app.features.usenet.UsenetText

private const val MIN_PARTIAL_WORD_LENGTH = 4

/** The episode search of a detail page. A null [query] means the search field is closed. */
internal class EpisodeSearch(
    val query: String?,
    /** The matching episodes of every season, or null while there is nothing to search for. */
    val results: List<MetaVideo>?,
    val onQueryChange: (String?) -> Unit,
)

@Composable
internal fun rememberEpisodeSearch(
    meta: MetaDetails,
    query: String?,
    onQueryChange: (String?) -> Unit,
): EpisodeSearch? {
    if (meta.videos.size <= 1) return null
    val index = remember(meta.videos, meta.type, query != null) {
        if (query != null) EpisodeSearchIndex(meta.groupedEpisodesForDisplay()) else null
    }
    val results = remember(index, query) { query?.let { index?.search(it) } }
    return EpisodeSearch(query, results, onQueryChange)
}

/** Finds episodes by title or number across the seasons of a show. */
internal class EpisodeSearchIndex(episodesBySeason: Map<Int, List<MetaVideo>>) {
    private class Entry(val episode: MetaVideo, val overallNumber: Int?, val text: String)

    private val entries: List<Entry> = buildList {
        var overallNumber = 0
        episodesBySeason.keys.sortedBy(::seasonSortKey).forEach { season ->
            episodesBySeason.getValue(season).forEach { episode ->
                val titles = listOfNotNull(episode.title, episode.originalTitle)
                add(
                    Entry(
                        episode = episode,
                        overallNumber = if (season > SPECIALS_SEASON_NUMBER) ++overallNumber else null,
                        text = titles.joinToString("\n") { it.searchWords().joinToString(" ") },
                    ),
                )
            }
        }
    }

    /**
     * Episodes whose title holds every word of [query]. A lone number also finds the episode with
     * that number in its season or counted from the start of the show. When no title holds every
     * word, the titles that share the most words with [query] are returned instead.
     * Returns null when [query] has nothing to look for.
     */
    fun search(query: String): List<MetaVideo>? {
        // Hunter × Hunter style titles are often typed with an x, which the titles spell as a sign.
        val words = query.searchWords().let { words -> words.filter { it != "x" }.ifEmpty { words } }
        if (words.isEmpty()) return null
        val number = words.singleOrNull()?.toIntOrNull()
        val matches = entries.filter { entry ->
            words.all(entry.text::contains) ||
                number != null && (entry.overallNumber == number || entry.episode.episode == number)
        }
        if (matches.isNotEmpty()) return matches.map(Entry::episode)

        val partialWords = words.filter { it.length >= MIN_PARTIAL_WORD_LENGTH }
        val scores = entries.map { entry -> partialWords.count(entry.text::contains) }
        val best = scores.maxOrNull()?.takeIf { it > 0 } ?: return emptyList()
        return entries.filterIndexed { index, _ -> scores[index] == best }.map(Entry::episode)
    }
}

/** Lowercase words without accents or punctuation, so typed titles match however they are written. */
internal fun String.searchWords(): List<String> =
    UsenetText.decomposed(lowercase())
        .filterNot { it.category == CharCategory.NON_SPACING_MARK || it == '\'' || it == '’' }
        .map { if (it.isLetterOrDigit()) it else ' ' }
        .joinToString("")
        .split(' ')
        .filter(String::isNotEmpty)
