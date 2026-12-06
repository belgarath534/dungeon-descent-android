package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun withSpirit(id: String?) =
    Run(PlayerCharacter.create("S", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)).also { it.spirit = id }

/** Ports the spirit fight hook tests (SpiritTests). */
class SpiritHooksTest {
    @Test fun rareSleepsUntilLevelFive() {
        val r = withSpirit("void-wraith")
        val dice = SeededDice(1u)
        val log = mutableListOf<String>()
        r.inCombat = true
        r.enemy = Enemy.spawn(Bestiary.crypt.t1[0], 1, 1).also { it.hp = 1000 }
        Spirits.attack(r, 20, dice, log)
        assertEquals(1000, r.enemy!!.hp)
        assertTrue(log.last().contains("dormant"))
        r.level = 5
        Spirits.attack(r, 20, dice, log)
        assertEquals(993, r.enemy!!.hp)
    }

    @Test fun marketSpriteAndCrow() {
        val r = withSpirit("market-sprite")
        assertEquals(80, Spirits.shopPrice(100, r))
        r.spirit = "shadow-crow"
        assertEquals(100, Spirits.shopPrice(100, r))
        val g = r.gold
        assertEquals(3, Spirits.kill(r, SeededDice(1u), mutableListOf()))
        assertEquals(g + 3, r.gold)
    }

    @Test fun combatStartHooks() {
        val t = withSpirit("stone-turtle")
        t.enemy = Enemy.spawn(Bestiary.crypt.t1[0], 1, 1)
        Spirits.combatStart(t, mutableListOf())
        assertEquals(15, t.fight.shield)
        val w = withSpirit("glacial-wolf").also { it.level = 5 }
        w.enemy = Enemy.spawn(Bestiary.crypt.t1[0], 1, 1)
        Spirits.combatStart(w, mutableListOf())
        assertEquals(4, w.fight.def)
        val s = withSpirit("shadow-stalker").also { it.level = 5 }
        s.enemy = Enemy(name = "Brute", icon = "👹", hp = 50, maxHp = 50, atk = 10..20, gold = 1..1)
        Spirits.combatStart(s, mutableListOf())
        assertEquals(8..16, s.enemy!!.atk)
    }

    @Test fun medusaGuardsOnce() {
        val r = withSpirit("medusa-spirit").also { it.level = 10 }
        r.enemy = Enemy.spawn(Bestiary.crypt.t1[0], 1, 1)
        Spirits.combatStart(r, mutableListOf())
        assertTrue(Spirits.guards(r, LoadedDice(chances = listOf(false)), mutableListOf()))
        assertTrue(!Spirits.guards(r, LoadedDice(chances = listOf(false)), mutableListOf()))
    }
}
