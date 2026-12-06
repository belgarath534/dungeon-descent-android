package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ports VoidModeTests. */
class VoidModeTest {
    @Test fun wavesCooldownsAndWin() {
        val dice = SeededDice(11u)
        var wins = 0
        repeat(40) {
            val v = VoidMode()
            var turns = 0
            while (!v.won && !v.lost && turns < 500) {
                turns += 1
                if (v.waveCleared) { v.nextWave(); continue }
                val a = when {
                    v.hp < 250 && v.drainCooldown == 0 -> VoidMode.Action.drain
                    v.shieldCooldown == 0 && v.hp < 350 -> VoidMode.Action.shield
                    v.blastCooldown == 0 -> VoidMode.Action.blast
                    else -> VoidMode.Action.strike
                }
                assertTrue(v.act(a, dice).acted)
            }
            assertTrue(turns < 500)
            if (v.won) wins += 1
        }
        assertTrue(wins > 0)
        assertEquals(90, VoidMode.waves[0][0].hp, "the table itself is untouched")

        val v = VoidMode()
        v.act(VoidMode.Action.blast, dice)
        assertFalse(v.act(VoidMode.Action.blast, dice).acted, "blast is on cooldown")
    }

    @Test fun rewardsWithoutCodes() {
        val store = MemoryStore()
        val b = RewardCodes.birthday(2026, store)
        assertTrue(b.ok)
        assertEquals(1500, b.gold)
        assertTrue(b.sword)
        assertEquals(0.15, Blacksmith.discount(store).pct)
        assertFalse(RewardCodes.birthday(2026, store).ok, "once a year")
        assertTrue(RewardCodes.birthday(2027, store).ok)
        // Claimed the 500 gold on an older build: the rest is still owed, once.
        store.setItem("dd_birthday_claimed_2028", "true")
        assertEquals(1000, RewardCodes.birthday(2028, store).gold)
        assertFalse(RewardCodes.birthday(2028, store).ok)
        // Every Void Mode prize can come up, and each one pays out.
        val dice = SeededDice(1u)
        val seen = mutableSetOf<VoidMode.Prize>()
        repeat(300) { seen += VoidMode.victoryPrize(dice) }
        assertEquals(VoidMode.Prize.entries.size, seen.size)
        assertEquals(750, RewardCodes.give(VoidMode.Prize.gold750, store).gold)
        assertEquals(10, RewardCodes.give(VoidMode.Prize.coins10, store).coins)
        RewardCodes.give(VoidMode.Prize.xpBoost, store)
        assertEquals(2.0, Events.nextRun(store).xpMult)
    }
}
