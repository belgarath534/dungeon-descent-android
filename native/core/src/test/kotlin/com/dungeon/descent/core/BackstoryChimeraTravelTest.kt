package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports BackstoryTests. */
class BackstoryTest {
    @Test fun originBonusesReachTheRun() {
        val ch = PlayerCharacter.create("Cid", "Warrior", "Human", "Scholar", "Crypt of Malachar", Difficulty.WANDERER)
        ch.extra["backstory"] = JsonPrimitive("true-believer")
        val wallet = Wallet(MemoryStore())
        var r = Run(ch, 0)
        r.applyStartBonuses(wallet)
        assertEquals(4, r.lives)

        ch.extra["backstory"] = JsonPrimitive("debt-collector")
        r = Run(ch, 0)
        r.applyStartBonuses(wallet)
        assertEquals(25, r.gold)
        assertEquals(25, wallet.gold)

        ch.extra["backstory"] = JsonPrimitive("last-hope")
        r = Run(ch, 0)
        r.applyStartBonuses(wallet)
        val sp = r.maxSp
        Progression.gainXP(r, Progression.xpNeeded(1))
        assertEquals(sp + 5, r.maxSp)
    }
}

/** Ports ChimeraTests. */
class ChimeraTest {
    @Test fun parts() {
        val store = MemoryStore()
        val r = Run(PlayerCharacter.create("C", "Sentinel", "Human", "Mercenary", "The Whispering Forest", Difficulty.WANDERER))
        r.floor = 9
        val parts = Chimera.spawn(r, store, SeededDice(3u))!!
        assertEquals("The Corrupted Chimera", Chimera.name(parts), "always on the forest's floor 9, the first time")
        assertNull(Chimera.spawn(r, store, LoadedDice(chances = listOf(false))), "only the first visit is certain")
        Combat.beginAmbush(r, parts)
        assertEquals(2, r.foes.size)
        val log = mutableListOf<String>()
        Chimera.beforeAttack(r, log)
        assertEquals(15, r.forestCorruption, "the Maw corrupts")
        r.enemy = parts[1]
        val hp = r.hp
        Chimera.reflect(r, 40, log)
        assertEquals(hp - 10, r.hp, "the Thornbound reflects a quarter")
    }
}

/** Ports ChooseDungeonTests. */
class ChooseDungeonTest {
    @Test fun travelNormalAndNewGamePlus() {
        val ch = PlayerCharacter.create("T", "Warrior", "Human", "Thief", "The Abyssal Deep", Difficulty.WANDERER)
        ch.completed = true
        ch.travel("Crypt of Malachar", true, 9, 50)
        assertEquals("Crypt of Malachar", ch.dungeon)
        assertTrue(ch.ngPlusActive)
        assertEquals(1, ch.ngPlusCount)
        assertTrue(Run(ch).ngPlus)
        ch.travel("The Hollow", false, 9, 50)
        assertEquals("The Hollow", ch.dungeon)
        assertFalse(ch.ngPlusActive)
        assertFalse(ch.completed)
        val r = Run(ch)
        assertFalse(r.ngPlus)
        assertEquals(9, r.level)
    }
}
