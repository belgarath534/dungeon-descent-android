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
