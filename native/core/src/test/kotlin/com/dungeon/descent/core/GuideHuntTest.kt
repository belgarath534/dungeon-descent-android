package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports GuideTests and HuntTests. */
class GuideHuntTest {
    @Test fun everyPersonalityHasEveryMoment() {
        val dice = SeededDice(5u)
        for (p in Guide.personalities) for (m in Guide.Moment.entries) {
            val l = Guide.line(m, p, 7, dice)
            assertNotNull(l, "$p $m")
            assertFalse(l.contains("{lvl}"))
        }
        assertEquals("Mira", Guide.name(MemoryStore()))
        assertEquals("Rook", Guide.name(MemoryStore(mapOf("dd_companion_name" to "Rook"))))
    }

    @Test fun ranksAndHunt() {
        val store = MemoryStore()
        assertEquals("Scout", Hunt.rank(store).name)
        assertNull(Hunt.addXP(60, store))
        assertEquals("Tracker", Hunt.addXP(60, store)?.name)
        assertEquals(120, Hunt.xp(store))
        assertEquals(250, Hunt.next(Hunt.rank(store)).xpNeeded)

        val ch = PlayerCharacter.create("H", "Sentinel", "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER)
        val h = Hunt.Hunter(ch)
        assertEquals(GameData.classInfo("Sentinel").maxHp, h.maxHp, "the character's own class stats")
        val dice = SeededDice(4u)
        var gold = 0; var kills = 0
        repeat(60) {
            if (h.dead) return@repeat
            val m = Hunt.tick(h, Hunt.ranks[3], dice)
            gold += m.gold
            if (m.killed != null) kills += 1
        }
        assertEquals(h.gold, gold)
        assertEquals(h.kills, kills)
        assertTrue(kills > 0)
    }
}
