package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ports SiegeTests. */
class SiegeTest {
    @Test fun fortressUpgradesAndSave() {
        val store = MemoryStore()
        val f = Siege.load(store)
        assertEquals(50, f.maxDurability)
        assertFalse(Siege.buy("reinforce", f, 100, emptyList()).first)
        assertTrue(Siege.buy("reinforce", f, 1000, emptyList()).first)
        assertEquals(60, f.maxDurability)
        val m1 = Minion("a", "Rat", "🐀", 6, "common", 0.0)
        val m2 = Minion("b", "Bat", "🦇", 7, "common", 0.0)
        f.wavePoints = 1000
        assertTrue(Siege.buy("station", f, 1000, listOf(m1, m2)).second.startsWith("Rat"))
        assertTrue(Siege.buy("station", f, 1000, listOf(m1, m2)).second.startsWith("Bat"), "the next minion, not the same one")
        assertFalse(Siege.offered(f, listOf(m1, m2)).any { it.id == "station" })
        Siege.save(f, store)
        val back = Siege.load(store)
        assertEquals(2, back.level)
        assertEquals(2, back.stationed.size)
    }

    @Test fun battlesEnd() {
        val dice = SeededDice(8u)
        var won = 0
        for ((i, cls) in listOf("Warrior", "Paladin", "Wizard", "Berserker").withIndex()) {
            val ch = PlayerCharacter.create("S$i", cls, "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
            ch.persistLevel = 25
            val b = Siege.start(ch, Siege.Fortress())
            assertEquals(jsRound(GameData.classInfo(cls).maxHp * 1.5), b.maxHp)
            var turns = 0
            while (!b.won && b.lost == null && turns < 500) {
                turns += 1
                if (b.hp < b.maxHp / 2 && b.potions > 0) { Siege.potion(b); continue }
                Siege.act(b, Siege.Action.Attack, dice)
            }
            assertTrue(turns < 500)
            if (b.won) won += 1
            assertTrue(Siege.finish(b).durability >= 10)
        }
        assertTrue(won > 0)
    }
}
