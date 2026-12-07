package com.dungeon.descent

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Plays through the real screens: create a character, enter the dungeon, take a few steps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    /** Every button TalkBack can reach says something. */
    private fun assertEveryButtonIsLabelled(where: String) {
        val nodes = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        val silent = nodes.filter { n ->
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
            val desc = n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("").orEmpty()
            // Merged children count too (a button's Text inside it).
            val childText = n.children.joinToString("") { c ->
                c.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
            }
            (text + desc + childText).isBlank()
        }
        assertTrue("$where: ${silent.size} button(s) with nothing for TalkBack to say", silent.isEmpty())
    }

    @Test fun createAPlayAndLeave() {
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        assertTrue(rule.onAllNodes(isHeading()).fetchSemanticsNodes().size >= 6)
        assertEveryButtonIsLabelled("Character creation")

        rule.onNode(hasSetTextAction()).performTextInput("Tester")
        rule.onNodeWithText("Ranger").performScrollTo().performClick()
        rule.onNodeWithText("Create character").performScrollTo().performClick()

        rule.onNodeWithText("Tester").assertExists()
        assertEveryButtonIsLabelled("Character list")
        rule.onNodeWithContentDescription("Play Tester", substring = true).performScrollTo().performClick()

        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Floor 1", substring = true)).assertExists()
        assertEveryButtonIsLabelled("Dungeon")
        // A few rooms: whatever comes, the screen keeps a way forward.
        repeat(6) {
            val north = rule.onAllNodesWithText("North")
            if (north.fetchSemanticsNodes().isNotEmpty()) north.onFirst().performClick()
            else clickFirstOf(rule.onAllNodes(hasClickAction()))
            assertEveryButtonIsLabelled("Dungeon, step $it")
        }
        rule.onNodeWithContentDescription("Open inventory", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Inventory")
    }

    private fun clickFirstOf(c: SemanticsNodeInteractionCollection) {
        if (c.fetchSemanticsNodes().isNotEmpty()) c.onFirst().performScrollTo().performClick()
    }
}
