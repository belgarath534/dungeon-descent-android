package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChroniclesDataTest {
    @Test fun theChroniclesLoad() {
        val d = ChroniclesData.shared
        assertTrue(d.lore.isNotEmpty())
        assertEquals(26, d.stories.size)
        assertEquals(25, d.voidChronicles.size)
        assertTrue(d.music.size > 50)
    }

    @Test fun hiddenStoriesWaitForTheSpireAndJulio() {
        val store = MemoryStore()
        val shelf = ChroniclesData.library(store)
        assertTrue(shelf.none { it.isVoid })
        assertTrue(shelf.none { it.story.spireFloor != null || it.story.id == "julio-story" })
        store.setItem("dd_spire", """{"bestFloor":300}""")
        store.setItem("dd_void_fragments", "2")
        store.setItem("dd_julio_story", "1")
        val more = ChroniclesData.library(store)
        assertEquals(2, more.count { it.isVoid })
        assertEquals(2, more.count { it.isNew })
        assertTrue(more.any { it.story.id == "julio-story" })
        assertEquals(shelf.size + 2 + 2 + 1, more.size)
    }

    @Test fun theFirstReadCounts() {
        val store = MemoryStore(); val book = AchievementBook(store, Wallet(store))
        val s = ChroniclesData.shared.stories.first()
        assertTrue(ChroniclesData.markRead(s, store, book))
        assertFalse(ChroniclesData.markRead(s, store, book))
        assertEquals(1.0, book.stat("storiesRead"))
    }
}
