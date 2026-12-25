package com.nuvio.app.features.tmdb

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class TmdbEpisodeMatcherTest {
    // The addon restarts each season (58, 78 and 12 episodes); the show airs weekly from 2 October 2011.
    private val addon = addonShow(58, 78, 12)

    @Test
    fun `seasons that count on from the previous one follow the air date`() {
        val tmdb = tmdbShow(58, 78, 12, continuous = true, title = { "Épisode n° $it" })

        assertShowMatches(tmdb)
        assertEquals("Épisode n° 126", matchTmdbEpisodes(addon, tmdb)[addon[125]]?.title)
        assertEquals(2 to 68, addon[125].season to addon[125].episode)
    }

    @Test
    fun `seasons split elsewhere follow the air date`() {
        assertShowMatches(tmdbShow(62, 74, 12, continuous = true))
        assertShowMatches(tmdbShow(62, 74, 12, continuous = false))
    }

    @Test
    fun `without dates the place in the whole show is used once the numbers are wrong`() {
        val undated = addon.map { if (it.episode!! % 5 == 0) it.copy(released = null) else it }

        val matches = matchTmdbEpisodes(undated, tmdbShow(58, 78, 12, continuous = true, title = { "Titre $it" }))

        assertEquals((1..148).map { "Titre $it" }, undated.map { matches[it]?.title })
    }

    @Test
    fun `an episode without a match keeps the addon's details`() {
        val tmdb = tmdbShow(58, 78, 12, continuous = true, title = { "Titre $it" }).filterValues { it.title != "Titre 126" }

        assertNull(matchTmdbEpisodes(addon, tmdb)[addon[125]])
    }

    @Test
    fun `seasons numbered alike keep their numbers whatever the dates`() {
        val rerun = addon.map { it.copy(released = "2019-06-21T00:00:00.000Z") }
        val tmdb = tmdbShow(58, 78, 12, continuous = false, title = { "Titre $it" })

        val matches = matchTmdbEpisodes(rerun, tmdb)

        assertEquals((1..148).map { "Titre $it" }, rerun.map { matches[it]?.title })
    }

    @Test
    fun `a delayed release is not taken for the next episode`() {
        // The addon merges a two-part pilot and dates every episode a week late.
        val late = addonShow(9, 10, firstWeek = 2)
        val tmdb = tmdbShow(10, 10, continuous = false, title = { "Titre $it" })

        val matches = matchTmdbEpisodes(late, tmdb)

        assertEquals((11..20).map { "Titre $it" }, late.filter { it.season == 2 }.map { matches[it]?.title })
    }

    @Test
    fun `specials keep their numbers and never stand in for an episode`() {
        val special = MetaVideo(id = "s", title = "Special", released = date(125), season = 0, episode = 1)
        val tmdb = tmdbShow(58, 78, 12, continuous = true) +
            ((0 to 1) to episode("Recap", date(125))) + ((0 to 2) to episode("Extra", date(126)))

        val matches = matchTmdbEpisodes(addon + special, tmdb)

        assertEquals("Recap", matches[special]?.title)
        assertEquals("Title 126", matches[addon[125]]?.title)
    }

    @Test
    fun `applyEnrichment describes the episode that plays`() {
        val meta = MetaDetails(id = "tt1", type = "series", name = "Show", videos = addon)

        val video = TmdbMetadataService.applyEnrichment(
            meta = meta,
            enrichment = null,
            episodeMap = tmdbShow(58, 78, 12, continuous = true, title = { "Titre $it" }),
            settings = TmdbSettings(enabled = true),
        ).videos[125]

        assertEquals("tt1:2:68", video.id)
        assertEquals("Titre 126", video.title)
        assertEquals("Title 126", video.originalTitle)
        assertEquals("Overview Titre 126", video.overview)
        assertEquals("still-Titre 126", video.thumbnail)
        assertEquals("season-2", video.seasonPoster)
    }

    private fun assertShowMatches(tmdb: Map<Pair<Int, Int>, TmdbEpisodeEnrichment>) {
        val matches = matchTmdbEpisodes(addon, tmdb)
        val airDates = addon.map { matches[it]?.airDate }
        assertEquals(addon.map { it.released?.take(10) }, airDates.map { it?.take(10) })
    }

    private fun addonShow(vararg seasons: Int, firstWeek: Int = 0): List<MetaVideo> {
        var overall = 0
        return seasons.flatMapIndexed { index, count ->
            (1..count).map { number ->
                overall++
                MetaVideo(
                    id = "tt1:${index + 1}:$number",
                    title = "Title $overall",
                    released = "${date(overall - 1 + firstWeek)}T00:00:00.000Z",
                    season = index + 1,
                    episode = number,
                )
            }
        }
    }

    private fun tmdbShow(
        vararg seasons: Int,
        continuous: Boolean,
        title: (Int) -> String = { "Title $it" },
    ): Map<Pair<Int, Int>, TmdbEpisodeEnrichment> {
        var overall = 0
        return seasons.flatMapIndexed { index, count ->
            (1..count).map { number ->
                overall++
                (index + 1 to if (continuous) overall else number) to
                    episode(title(overall), date(overall - 1), "season-${index + 1}")
            }
        }.toMap()
    }

    private fun episode(title: String, airDate: String, seasonPoster: String? = null) = TmdbEpisodeEnrichment(
        title = title,
        overview = "Overview $title",
        thumbnail = "still-$title",
        seasonPoster = seasonPoster,
        airDate = airDate,
        runtimeMinutes = 24,
    )

    private fun date(week: Int): String =
        Instant.fromEpochSeconds(1_317_513_600L + week * 7 * 86_400L).toString().take(10)
}
