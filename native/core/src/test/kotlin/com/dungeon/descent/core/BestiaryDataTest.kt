package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BestiaryDataTest {
    @Test fun theBestiaryLoads() {
        val b = BestiaryData.shared
        assertTrue(b.entries.size > 400, "every entry (${b.entries.size})")
        assertEquals("crypt-rat", b.nameToId["Crypt Rat"])
        assertEquals(15, b.milestones["crypt-rat"]?.kills)
    }

    @Test fun creatureTypesReachTheDamageRules() {
        assertEquals("beast", DamageTypes.creatureTypes["Crypt Rat"])
        assertEquals("undead", DamageTypes.creatureTypes["Hollow Shade"])
    }

    @Test fun helpCreditsAndPatchNotesLoad() {
        val s = Statics.shared
        assertTrue(s != null && s.help.tabs.isNotEmpty() && s.credits.sections.isNotEmpty() && s.whatsnew.isNotEmpty())
    }
}

class UITextTest {
    @Test fun deathAndClosingLinesLoad() {
        val t = UIText.shared
        assertTrue(t.deathLines.isNotEmpty() && t.closingLines.isNotEmpty())
        val line = t.deathLine("Brittle Skeleton", 2, "Crypt of Malachar")
        assertTrue(line.isNotEmpty() && line != "The dungeon claims another.", line)
        assertTrue(t.closingLine("Crypt of Malachar", "Warrior").isNotEmpty())
    }

    @Test fun theCodexLoads() {
        val c = UIText.shared.codex
        assertTrue(c != null && c.world.isNotEmpty() && c.enemy.isNotEmpty() && c.artifacts.isNotEmpty())
    }
}
