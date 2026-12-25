package com.nuvio.app.features.details.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.nuvio.app.core.ui.DesktopEscapeShortcut
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaEpisodeCardStyle
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.details.rememberEpisodeSearch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.details_episode_search
import nuvio.composeapp.generated.resources.details_episode_search_empty
import nuvio.composeapp.generated.resources.episodes_season
import org.jetbrains.compose.resources.stringResource
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class EpisodeSearchDesktopTest {
    @get:Rule val compose = createComposeRule()

    private val anger = MetaVideo("show:3:1", "Anger × and × Light", season = 3, episode = 1)
    private lateinit var searchLabel: String
    private lateinit var emptyLabel: String
    private lateinit var seasonThree: String
    private var opened: MetaVideo? = null

    @Test
    fun aTitleFromAnotherSeasonIsFoundAndOpened() {
        show(MetaEpisodeCardStyle.Horizontal)

        compose.onNodeWithText("Anger × and × Light").assertDoesNotExist()
        compose.onNodeWithContentDescription(searchLabel).performClick()
        val field = compose.onNode(hasSetTextAction())
        field.assertIsFocused()
        compose.onNodeWithText("Departure").assertIsDisplayed()

        field.performTextInput("anger x light")
        compose.onNodeWithText("Departure").assertDoesNotExist()
        compose.onNodeWithText(seasonThree).assertDoesNotExist()
        compose.onNodeWithText("Anger × and × Light").performClick()
        compose.runOnIdle { assertEquals(anger, opened) }

        field.performTextReplacement("zzzz")
        compose.onNodeWithText(emptyLabel).assertIsDisplayed()

        compose.runOnIdle { assertNotNull(DesktopEscapeShortcut.onBack).invoke() }
        field.assertDoesNotExist()
        compose.onNodeWithText("Departure").assertIsDisplayed()
        compose.onNodeWithText(seasonThree).assertIsDisplayed()
    }

    @Test
    fun theListLayoutShowsTheSameResults() {
        show(MetaEpisodeCardStyle.List)

        compose.onNodeWithContentDescription(searchLabel).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("light")
        compose.onNodeWithText("Departure").assertDoesNotExist()
        compose.onNodeWithText("Anger × and × Light").performClick()
        compose.runOnIdle { assertEquals(anger, opened) }
    }

    private fun show(style: MetaEpisodeCardStyle) {
        val details = MetaDetails("show", "series", "Show", videos = listOf(
            MetaVideo("show:1:1", "Departure", season = 1, episode = 1),
            MetaVideo("show:2:1", "Tragedy", season = 2, episode = 1),
            anger,
        ))
        compose.setContent {
            NuvioTheme {
                searchLabel = stringResource(Res.string.details_episode_search)
                emptyLabel = stringResource(Res.string.details_episode_search_empty)
                seasonThree = stringResource(Res.string.episodes_season, 3)
                var query by remember { mutableStateOf<String?>(null) }
                DetailSeriesContent(
                    meta = details,
                    selectedSeasonOverride = null,
                    onSeasonSelect = {},
                    episodeSearch = rememberEpisodeSearch(details, query) { query = it },
                    episodeCardStyle = style,
                    onEpisodeClick = { opened = it },
                )
            }
        }
    }
}
