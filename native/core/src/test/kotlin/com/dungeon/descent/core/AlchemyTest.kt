package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun crafter(cls: String = "Sentinel") =
    Run(PlayerCharacter.create("F", cls, "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER))
private fun rat() = Enemy(name = "Rat", icon = "🐀", hp = 50, maxHp = 50, atk = 1..1, gold = 1..1)

/** Ports the Alchemy and Elixir Vendor tests (the parts before Combat and Inventory.use). */
class AlchemyTest {
    @Test fun brewsAndTheBrewsWork() {
        val store = MemoryStore()
        val w = Wallet(store)
        w.addGold(100)
        assertEquals("Bought Blood Vial.", Alchemy.buy("blood-vial", store, w))
        Alchemy.add("ember-shard", store = store)
        val dice = LoadedDice(chances = listOf(false))
        val b = Alchemy.craft("bloodfire", false, store, dice)!!
        assertEquals("Bloodfire Potion", b.potion.name)
        assertEquals(emptyMap(), Alchemy.stock(store))
        assertNull(Alchemy.craft("elixir-of-life", false, store, dice))

        val r = crafter()
        assertTrue(Alchemy.hasEffect(b.potion), "an effect potion is worth drinking at full health")
        assertNotNull(Alchemy.applyEffect(b.potion, r))
        assertTrue(r.brews.burnNext)
        r.inCombat = true; r.enemy = rat()
        Alchemy.combatStart(r, mutableListOf())
        assertEquals(3, r.enemy?.dotTurns, "Bloodfire burns the next enemy")
        assertFalse(r.brews.burnNext)

        // Mirror Flask: the next hit goes back, and you take none of it.
        assertTrue(Alchemy.useTactical(Item(name = "Mirror Flask", icon = "🪞", type = "mirror-flask", desc = ""), r)!!.used)
        val log = mutableListOf<String>()
        assertEquals(0, Alchemy.incoming(r, 10, log))
        assertEquals(42, r.enemy?.hp)
        assertFalse(r.brews.mirror)

        // Time Potion: the enemy loses its next turns.
        Alchemy.useTactical(Item(name = "Time Potion", icon = "⌛", type = "time-potion", desc = ""), r)
        assertEquals(2, r.brews.timeStop)
        assertTrue(Alchemy.timeStopped(r, log))
        assertTrue(log.any { it.contains("Time stands still") })
        assertEquals(1, r.brews.timeStop)

        // Outside a fight the tactical potions stay in the bag.
        assertFalse(Alchemy.useTactical(Item(name = "Fog Flask", icon = "🌫️", type = "fog-flask", desc = ""), crafter())!!.used)
        assertNull(Alchemy.useTactical(Item(name = "Rock", icon = "🪨", type = "junk", desc = ""), crafter()))
    }

    @Test fun alchemistBrewsAreStrongerAndCarryTheirNumbers() {
        val store = MemoryStore()
        Alchemy.add("void-herb", store = store)
        Alchemy.add("moon-petal", store = store)
        val p = Alchemy.craft("phantom-potion-r", true, store, LoadedDice())!!.potion
        val r = crafter("Alchemist").also { it.inCombat = true; it.enemy = rat() }
        Alchemy.useTactical(p, r)
        assertEquals(3, r.brews.phantomTurns, "the web always gave 2, whoever brewed it")
        assertTrue(Alchemy.avoids(r, rat(), LoadedDice(), mutableListOf()))
        assertEquals(2, r.brews.phantomTurns)
    }

    @Test fun mishapsAndStoredPotions() {
        val store = MemoryStore()
        Alchemy.add("bone-powder", store = store); Alchemy.add("golden-honey", store = store)
        val b = Alchemy.craft("basic-health", false, store, LoadedDice(listOf(1), listOf(true)))!!
        assertTrue(b.mishap)
        assertEquals("Mystery Tonic", b.potion.name)
        Alchemy.store(b.potion, store)
        val r = crafter()
        val before = r.inventory.size
        assertEquals(1, Alchemy.collect(r, store))
        assertEquals(before + 1, r.inventory.size)
        assertEquals(0, Alchemy.collect(r, store))
        assertEquals("frost-crystal", Alchemy.drop(rat().copy(name = "Frost Wolf"), store, LoadedDice(listOf(0), listOf(true)))?.id)
    }

    @Test fun elixirVendor() {
        val store = MemoryStore()
        val w = Wallet(store)
        w.addGold(60)
        val r = crafter()
        val day = 1_790_000_000_000L
        assertTrue(ElixirVendor.buy(r, store, w, day).startsWith("Bought"))
        assertEquals(5, w.gold)
        assertTrue(ElixirVendor.buy(r, store, w, day).startsWith("Already"))
        assertEquals(1, ElixirVendor.spares(r).first().count)
        assertNotNull(ElixirVendor.sell(r.inventory.first { it.type == "elixir" }.name, r, w))
        assertEquals(30, w.gold)
        assertTrue(ElixirVendor.spares(r).isEmpty())
    }
}
