package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IntrosTest {
    private fun run(cls: String) = Run(PlayerCharacter.create("I", cls, "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))

    @Test fun textsAndFallbacks() {
        assertEquals("The audit begins NOW.", Intros.bossIntro("Grand Overseer of the DDDI"))
        assertEquals(Intros.bossFallback, Intros.bossIntro("Nobody"))
        assertEquals("Entering the Crypt", Intros.dungeonIntros["Crypt of Malachar"]!!.first)
        assertEquals(10, Intros.dungeonIntros.size)
        assertEquals("Nothing lives here. Yet. Give it time.", Intros.runStartQuote("Crypt of Malachar", "Druid"))
        assertNull(Intros.runStartQuote("Crypt of Malachar", "Nobody"))
    }

    @Test fun classItemsWork() {
        val w = run("Warrior")
        val banner = Intros.classShopItem(w)!!
        w.inventory.add(banner)
        val atk = w.atkBonus
        assertTrue(Intros.use(w, 0)!!.used)
        assertEquals(atk + 5, w.atkBonus)
        assertTrue(w.inventory.isEmpty())
        val a = run("Assassin")
        a.inventory.add(Intros.classShopItem(a)!!)
        Intros.use(a, 0)
        assertTrue(a.markedKill)
        val p = run("Paladin")
        p.inventory.add(Intros.classShopItem(p)!!)
        assertNull(Intros.use(p, 0))
        p.ngPlus = true
        assertEquals("Veteran Elixir", Intros.classShopItem(p)!!.name)
    }
}
