package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports testDungeonNewsOnce. */
class DungeonNewsTest {
    @Test fun dungeonNewsOnce() {
        val store = MemoryStore()
        assertNull(DungeonUnlockNews.next(listOf("Crypt of Malachar"), store))
        assertEquals("The Hollow", DungeonUnlockNews.next(listOf("Crypt of Malachar", "The Hollow"), store)?.dungeon)
        assertNull(DungeonUnlockNews.next(listOf("Crypt of Malachar", "The Hollow"), store))
        assertTrue(GameData.dungeons.drop(1).all { it in DungeonUnlockNews.info }, "every dungeon after the first announces itself")
    }
}
