package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals

/** The rivals list the Endless notification reads (the line itself is tested in AFKTest). */
class AFKRivalsTest {
    @Test fun savedList() {
        val store = MemoryStore()
        assertEquals(emptyList(), AFKRivals.load(store))
        val r = listOf(AFKRivals.Rival("Mira", 57), AFKRivals.Rival("Kai", 51))
        AFKRivals.save(r, store)
        assertEquals(r, AFKRivals.load(store))
    }
}
