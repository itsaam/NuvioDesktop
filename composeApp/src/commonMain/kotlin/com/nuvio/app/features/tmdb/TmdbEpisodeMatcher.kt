package com.nuvio.app.features.tmdb

import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.details.searchWords
import kotlin.math.abs
import kotlin.time.Instant

/**
 * Pairs the addon's episodes with TMDB's, whose seasons can be numbered another way.
 *
 * Anime seasons on TMDB may count on from the previous one or be split elsewhere, so TMDB S2E68 can
 * be the show's 68th episode while the addon's S2E68 is its 126th. Seasons numbered alike are paired
 * by number. In the others a number only counts when the title or the air date agrees. Failing that,
 * the episode is the one that aired that day, or the one at the same place in the whole show.
 */
internal fun matchTmdbEpisodes(
    videos: List<MetaVideo>,
    episodes: Map<Pair<Int, Int>, TmdbEpisodeEnrichment>,
): Map<MetaVideo, TmdbEpisodeEnrichment> {
    val addon = videos.mapNotNull { video ->
        val season = video.season ?: return@mapNotNull null
        val episode = video.episode ?: return@mapNotNull null
        NumberedVideo(video, season to episode)
    }
    val renumbered = renumberedSeasons(addon.map(NumberedVideo::key), episodes.keys)
    val matches = mutableMapOf<MetaVideo, TmdbEpisodeEnrichment>()
    val claimed = mutableSetOf<Pair<Int, Int>>()
    val pending = mutableListOf<NumberedVideo>()
    addon.forEach { entry ->
        val sameNumber = episodes[entry.key]
        when {
            entry.key.first !in renumbered -> sameNumber?.let { matches[entry.video] = it }
            sameNumber != null && entry.video.isSameEpisode(sameNumber) -> matches[entry.video] = sameNumber
            else -> {
                pending += entry
                return@forEach
            }
        }
        claimed += entry.key
    }
    if (pending.isEmpty()) return matches

    val regular = episodes.filterKeys { (season, _) -> season > 0 }
    val addonOrder = addon.map(NumberedVideo::key).positions()
    val tmdbOrder = regular.keys.positions()
    val byDay = regular.filterKeys { it !in claimed }.entries.groupBy { it.value.airDate?.epochDay() }
    val byDate = pending.mapNotNull { entry -> byDay.airedWith(entry.video)?.let { entry to it } }
        .filter { (entry, match) ->
            // Dates that all run late would point at the next episode, further off than the number.
            val place = addonOrder.getValue(entry.key)
            val sameNumber = tmdbOrder[entry.key]
            sameNumber == null || entry.video.hasTitleOf(match.value) ||
                abs(tmdbOrder.getValue(match.key) - place) < abs(sameNumber - place)
        }
        .groupBy { (_, match) -> match.key }
        .values.mapNotNull { it.singleOrNull() }
    byDate.forEach { (entry, match) -> matches[entry.video] = match.value }

    val provenSeasons = byDate.mapTo(mutableSetOf()) { (entry, _) -> entry.key.first }
    val tmdbKeys = tmdbOrder.keys.toList()
    pending.filter { it.video !in matches }.forEach { entry ->
        val match = when {
            // Nothing shows that the numbers are wrong, so keep pairing by them.
            entry.key.first !in provenSeasons && entry.key in episodes -> episodes[entry.key]
            addonOrder.size == tmdbOrder.size -> episodes[tmdbKeys[addonOrder.getValue(entry.key)]]
                ?.takeUnless { entry.video.airedOnAnotherDay(it) }
            else -> null
        }
        if (match != null) matches[entry.video] = match
    }
    return matches
}

/** Each regular episode's place in the whole show, in order. */
private fun Collection<Pair<Int, Int>>.positions(): Map<Pair<Int, Int>, Int> =
    filter { (season, _) -> season > 0 }.distinct()
        .sortedWith(compareBy({ it.first }, { it.second }))
        .withIndex().associate { (index, key) -> key to index }

private class NumberedVideo(val video: MetaVideo, val key: Pair<Int, Int>)

/** Regular seasons that start at another number on TMDB, or follow one with another episode count. */
private fun renumberedSeasons(addon: List<Pair<Int, Int>>, tmdb: Set<Pair<Int, Int>>): Set<Int> {
    val addonSeasons = addon.toSet().groupBy({ it.first }, { it.second })
    val tmdbSeasons = tmdb.groupBy({ it.first }, { it.second })
    var shifted = false
    return (addonSeasons.keys + tmdbSeasons.keys).filter { it > 0 }.sorted().filterTo(mutableSetOf()) { season ->
        val addonEpisodes = addonSeasons[season].orEmpty()
        val tmdbEpisodes = tmdbSeasons[season].orEmpty()
        val renumbered = shifted || addonEpisodes.minOrNull() != tmdbEpisodes.minOrNull()
        shifted = shifted || addonEpisodes.size != tmdbEpisodes.size
        renumbered
    }
}

/** The TMDB episode that aired the same day as [video], or a day apart across time zones. */
private fun Map<Long?, List<Map.Entry<Pair<Int, Int>, TmdbEpisodeEnrichment>>>.airedWith(
    video: MetaVideo,
): Map.Entry<Pair<Int, Int>, TmdbEpisodeEnrichment>? {
    val day = video.released?.epochDay() ?: return null
    return listOf(listOf(day), listOf(day - 1, day + 1)).firstNotNullOfOrNull { days ->
        val candidates = days.flatMap { this[it].orEmpty() }
        candidates.singleOrNull { video.hasTitleOf(it.value) } ?: candidates.singleOrNull()
    }
}

private fun MetaVideo.isSameEpisode(episode: TmdbEpisodeEnrichment): Boolean {
    if (hasTitleOf(episode)) return true
    val released = released?.epochDay() ?: return false
    val aired = episode.airDate?.epochDay() ?: return false
    return abs(released - aired) <= 1
}

private fun MetaVideo.airedOnAnotherDay(episode: TmdbEpisodeEnrichment): Boolean {
    val released = released?.epochDay() ?: return false
    val aired = episode.airDate?.epochDay() ?: return false
    return abs(released - aired) > 1
}

private fun MetaVideo.hasTitleOf(episode: TmdbEpisodeEnrichment): Boolean {
    val words = title.titleWords()
    return words.isNotEmpty() && words.any { word -> word.toIntOrNull() == null && word !in GENERIC_WORDS } &&
        words == episode.title.orEmpty().titleWords()
}

private fun String.titleWords(): List<String> = searchWords().filterNot { it == "x" }

private fun String.epochDay(): Long? =
    runCatching { Instant.parse("${take(10)}T00:00:00Z").toEpochMilliseconds() / 86_400_000L }.getOrNull()

private val GENERIC_WORDS = setOf("episode", "ep", "e")
