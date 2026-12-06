package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Ports BattlePassTests. */
class BattlePassTest {
    private val day = 86_400_000L

    @Test fun seasonsQuestsAndTiers() {
        val mon = 1_795_392_000_000L
        assertEquals(1, BattlePass.season(mon).number)
        assertEquals(1, BattlePass.season(mon + 55 * day).number)
        assertEquals(2, BattlePass.season(mon + 56 * day).number)
        assertEquals(1, BattlePass.season(mon - day).number)
        val q = BattlePass.quests(mon)
        assertEquals(5, q.quests.size)
        assertEquals(5, q.quests.map { it.id }.toSet().size)
        assertEquals(BattlePass.quests(mon + 6 * day).week, q.week)

        val store = MemoryStore()
        // 100 kills: 500 XP, so tier 1 (gold) is paid.
        repeat(100) { BattlePass.record(BattlePass.Event.Kill(elite = false, boss = false), store, mon) }
        val p = BattlePass.load(store, mon)
        val killQuest = q.quests.any { it.id == "kills" }
        assertEquals(500 + (if (killQuest) BattlePass.questXP else 0), p.xp)
        assertTrue(p.paid >= 1)
        assertEquals(175, Wallet(store).gold)
        // Tier 5 pays coins and fragments; 25 a title.
        assertEquals(listOf(BattlePass.Reward.CoinsAndFragments(3, 2)), BattlePass.reward(5, 1))
        assertEquals(BattlePass.Reward.Title("S1Veteran"), BattlePass.reward(25, 1).first())
        // A new week starts the quests over, not the XP.
        val next = BattlePass.load(store, mon + 7 * day)
        assertTrue(next.questsDone.isEmpty())
        assertEquals(p.xp, next.xp)
        assertEquals("Season 1, tier 1 of 50. ${p.xp - 500} of 500 XP to the next. 56 days left.", BattlePass.status(store, mon))
    }
}
