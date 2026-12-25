package com.nuvio.app.features.details

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EpisodeSearchTest {
    private val departure = episode(1, 1, "Departure × and × Friends")
    private val test = episode(1, 2, "Test × of × Tests")
    private val restart = episode(2, 1, "A × Shocking × Tragedy")
    private val anger = episode(3, 1, "Anger × and × Light")
    private val reunion = episode(3, 2, "L’été des retrouvailles", originalTitle = "Reunion × and × Understanding")
    private val special = episode(0, 1, "Phantom Rouge")
    private val index = EpisodeSearchIndex(
        listOf(special, departure, test, restart, anger, reunion).groupBy { normalizeSeasonNumber(it.season) },
    )

    @Test
    fun titlesMatchInEverySeasonHoweverTheSignsAreTyped() {
        for (query in listOf("anger light", "Anger x and x Light", "ANGER × AND × LIGHT", "  ang lig ")) {
            assertEquals(listOf(anger), index.search(query), query)
        }
        assertEquals(listOf(special), index.search("phantom"))
    }

    @Test
    fun accentsApostrophesAndTheUntranslatedTitleMatch() {
        assertEquals(listOf(reunion), index.search("l'ete"))
        assertEquals(listOf(reunion), index.search("été"))
        assertEquals(listOf(reunion), index.search("reunion"))
    }

    @Test
    fun aMisheardWordStillFindsTheClosestTitle() {
        assertEquals(listOf(anger), index.search("Hunger X Light"))
        assertEquals(emptyList(), index.search("and nothing"))
    }

    @Test
    fun aNumberMatchesTheSeasonAndTheWholeShow() {
        assertEquals(listOf(departure, restart, anger, special), index.search("1"))
        assertEquals(listOf(anger), index.search("4"))
        assertEquals(emptyList(), index.search("131"))
    }

    @Test
    fun resultsFollowTheViewingOrder() {
        assertEquals(listOf(departure, anger, reunion), index.search("and"))
    }

    @Test
    fun nothingTypedIsNotASearch() {
        assertNull(index.search(""))
        assertNull(index.search(" × "))
    }

    private fun episode(season: Int, number: Int, title: String, originalTitle: String? = null) = MetaVideo(
        id = "show:$season:$number",
        title = title,
        season = season,
        episode = number,
        originalTitle = originalTitle,
    )
}
