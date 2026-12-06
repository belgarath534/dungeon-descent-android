package com.dungeon.descent.core

import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports HunterTests and DailyQuestTests. */
class HunterQuestsTest {
    private fun hunted() = Run(PlayerCharacter.create("H", "Sentinel", "Human", "Mercenary", "Crypt of Malachar",
        Difficulty.WANDERER, hunterMode = true))

    @Test fun closesInAndAsks() {
        val r = hunted()
        assertEquals(10, r.hunter?.dist)
        repeat(7) { Hunter.advance(r) }
        assertEquals(Hunter.Step.Choose(2, Hunter.line(2)), Hunter.advance(r))
        r.inCombat = true
        assertEquals(Hunter.Step.Closer(1, Hunter.line(1)), Hunter.advance(r), "no choice mid-fight")
        assertEquals(Hunter.Step.Caught, Hunter.advance(r))
    }

    @Test fun floorsAndPhaseTwo() {
        val r = hunted()
        r.hunter!!.dist = 4
        r.floor = 2
        assertTrue(Hunter.newFloor(r)!!.contains("faster"))
        assertEquals(7, r.hunter?.dist)
        assertEquals(2, r.hunter?.phase)
        r.hunter!!.turns = 0
        repeat(3) { Hunter.advance(r) }
        assertEquals(3, r.hunter?.dist, "an extra step every third turn")
        r.hunter!!.dist = 9
        Hunter.newFloor(r)
        assertEquals(10, r.hunter?.dist)
    }

    @Test fun caughtAndSlain() {
        val r = hunted()
        val lives = r.lives
        assertTrue(Hunter.caught(r))
        assertEquals(lives - 1, r.lives)
        assertEquals(8, r.hunter?.dist)
        r.lives = 1
        assertFalse(Hunter.caught(r))
        assertEquals(0, r.lives)
        val s = hunted()
        s.level = 3
        val e = Hunter.enemy(3)
        assertEquals(120, e.hp)
        assertTrue(e.isBoss && Hunter.isHunter(e))
        val (xp, gold) = Hunter.slain(s)
        assertEquals(290, xp)
        assertEquals(145, gold)
        assertNull(s.hunter)
        assertEquals("Hunter's Trophy", s.inventory.last().name)
        assertEquals(0.4, Hunter.heartbeat(1))
        assertNull(Hunter.heartbeat(6))
    }

    private fun quests(day: String, store: MemoryStore = MemoryStore()): DailyQuests {
        val zone = ZoneId.systemDefault()
        val q = DailyQuests(store, zone)
        val t = LocalDate.parse(day).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        q.now = { t }
        return q
    }

    @Test fun sameQuestAllDayAndRotatesByDayOfYear() {
        assertEquals("dq-kills-10", quests("2026-01-01").quest.id)
        assertEquals("dq-kills-20", quests("2026-01-02").quest.id)
        val store = MemoryStore()
        assertEquals(quests("2026-01-04", store).quest.id, quests("2026-01-04", store).quest.id)
    }

    @Test fun progressAndCompletionHappenOnce() {
        val q = quests("2026-01-01")
        assertNull(q.report("loot", 5))
        assertNull(q.report("kills", 9))
        assertEquals(9, q.progress)
        assertEquals("dq-kills-10", q.report("kills", 3)?.id)
        assertTrue(q.isComplete)
        assertNull(q.report("kills", 1))
        assertTrue(q.summary.endsWith("Complete!"))
    }

    @Test fun floorQuestsUseTheFloorReached() {
        val q = quests("2026-01-04")
        assertEquals("floor", q.quest.type)
        assertNull(q.reachedFloor(4, usedPotion = false))
        assertNotNull(q.reachedFloor(8, usedPotion = true))
    }

    @Test fun everyQuestDayIsItsOwnQuest() {
        assertEquals("dq-spirit", quests("2026-01-15").quest.id)
        assertEquals("dq-sunken", quests("2026-01-17").quest.id)
    }

    @Test fun rewardPaysGoldAndPotion() {
        val w = Wallet(MemoryStore())
        val r = Run(PlayerCharacter.create("Q", "Bard", "Elf", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        DailyQuests.payReward(GameContent.shared.dailyQuests.first { it.id == "dq-kills-20" }, r, w)
        assertEquals(150, w.gold)
        assertEquals("Health Potion", r.inventory.last().name)
    }
}
