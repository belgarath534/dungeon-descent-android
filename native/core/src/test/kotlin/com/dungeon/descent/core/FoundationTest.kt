package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FoundationTest {
    @Test fun jsRoundMatchesJavaScript() {
        assertEquals(3, jsRound(2.5))
        assertEquals(-2, jsRound(-2.5))
        assertEquals(2, jsRound(2.4))
        assertEquals(40, jsRound(39.6))
        assertEquals(79, jsRound(79.2))
    }

    @Test fun jsParseIntMatchesJavaScript() {
        assertEquals(250, jsParseInt("250"))
        assertEquals(12, jsParseInt("12abc"))
        assertEquals(-7, jsParseInt("  -7"))
        assertNull(jsParseInt("abc"))
        assertNull(jsParseInt(null))
    }

    @Test fun seededDiceRollTheSameAsOnTheIphone() {
        // The iPhone's SeededDice(seed: 1) gives exactly these.
        val d = SeededDice(1uL)
        assertEquals(listOf(57, 75, 98, 45, 45), List(5) { d.roll(1..100) })
        assertEquals(listOf(false, false, false), List(3) { d.chance(0.5) })
    }

    @Test fun loadedDiceGiveTheirAnswers() {
        val d = LoadedDice(rolls = listOf(50, 3), chances = listOf(true))
        assertEquals(10, d.roll(1..10), "clamped to the range")
        assertEquals(3, d.roll(1..10))
        assertEquals(1, d.roll(1..10), "then the lowest")
        assertEquals(true, d.chance(0.5))
        assertEquals(false, d.chance(0.5))
    }

    @Test fun theGameDataLoads() {
        val g = GameContent.shared
        assertEquals(26, g.classSkills.size)
        assertEquals(25, g.classSkills.getValue("Warrior").size)
        assertEquals(10, g.dungeonNames.size)
    }
}
