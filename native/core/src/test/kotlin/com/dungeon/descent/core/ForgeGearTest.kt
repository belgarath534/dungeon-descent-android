package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun newRun(cls: String = "Warrior") =
    Run(PlayerCharacter.create("G", cls, "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
private fun mb(level: Int) = Mountainbreaker.weapon.copy(level = level)

/** Ports the Weapon Forge tests, GearKeepTests and SharedGearTests (the parts before Combat and Inventory). */
class ForgeGearTest {
    @Test fun forgeCraftsARealWeapon() {
        val store = MemoryStore()
        WeaponForge.add("iron-scrap", 5, store)
        val w = WeaponForge.craft("iron-blade", store, LoadedDice(listOf(0)))!! // Burning
        assertEquals(2, WeaponForge.stash(store)["iron-scrap"])
        assertEquals(8..14, w.weaponAttack, "the recipe's attack, not the web's 5-8 fallback")
        assertEquals("burn", w.forgeEffect)
        val d2 = LoadedDice(listOf(1))
        val rr = WeaponForge.reroll(w, store, d2)!!
        assertEquals("lifesteal", rr.forgeEffect)
        assertNull(WeaponForge.stash(store)["iron-scrap"])
        assertNull(WeaponForge.reroll(rr, store, d2), "no scraps left")
        assertEquals("Iron Blade", WeaponForge.keep(rr, store).name)
        WeaponForge.add("iron-scrap", 3, store)
        val second = WeaponForge.keep(WeaponForge.craft("iron-blade", store, LoadedDice(listOf(0)))!!, store)
        assertEquals("Iron Blade (Burning)", second.name)
        assertEquals(2, WeaponForge.count(store))
    }

    @Test fun forgeEffectsInAFight() {
        val store = MemoryStore()
        WeaponForge.add("iron-scrap", 3, store)
        val r = newRun()
        r.equippedWeapon = WeaponForge.craft("iron-blade", store, LoadedDice(listOf(0)))
        r.enemy = Enemy(name = "Rat", icon = "🐀", hp = 500, maxHp = 500, atk = 1..1, gold = 1..1)
        val log = mutableListOf<String>()
        WeaponForge.afterHit(r, 10, LoadedDice(chances = listOf(true)), log)
        assertTrue(log.any { it.contains("burning") })
        assertEquals(3, r.enemy?.dotTurns)
    }

    @Test fun forgeDropsRespectTheFloor() {
        val store = MemoryStore()
        assertEquals("common", WeaponForge.drop(1, store, LoadedDice(listOf(8), listOf(true)))?.rarity)
        assertEquals("dragon-scale", WeaponForge.drop(8, store, LoadedDice(listOf(8), listOf(true)))?.id)
    }

    @Test fun deathKeepsTheUpgradedCopy() {
        val stash = GlobalInventory(MemoryStore())
        stash.save(listOf(mb(21)))
        val r = newRun()
        r.inventory = mutableListOf(mb(50))
        stash.keepOnDeath(r)
        assertEquals(listOf<Int?>(50), stash.items.filter { it.name == Mountainbreaker.weapon.name }.map { it.level })
    }

    @Test fun aLowerCopyNeverReplacesAHigherOne() {
        val s = MemoryStore()
        val stash = GlobalInventory(s)
        stash.save(listOf(mb(50)))
        stash.add(mb(21))
        assertEquals(listOf<Int?>(50), stash.items.map { it.level })
        stash.save(listOf(mb(21), mb(50)))
        val r = newRun()
        stash.loadInto(r)
        assertEquals(listOf<Int?>(50), r.inventory.map { it.level })
    }

    @Test fun swappingOutKeepsTheUpgradedCopyOnVictory() {
        val stash = GlobalInventory(MemoryStore())
        stash.save(listOf(mb(21)))
        stash.saveEquipped(mb(50), null)
        val r = newRun()
        stash.loadInto(r)
        // Equip a dagger instead: the hammer goes back in the bag.
        r.inventory.add(r.equippedWeapon!!)
        r.equippedWeapon = Item(name = "Dagger", icon = "🗡", type = "weapon", desc = "", atkBase = listOf(3, 5), level = 1)
        stash.keep(r)
        val saved = stash.items.filter { it.name == Mountainbreaker.weapon.name }
        assertEquals(1, saved.size)
        assertEquals(50, saved.first().level)
    }

    private fun levels(g: GlobalInventory) = (g.items + listOfNotNull(g.equippedWeapon)).filter { Mountainbreaker.isIt(it) }.map { it.level ?: 1 }

    @Test fun winningWithAnOldCopyKeepsTheBetterOne() {
        val g = GlobalInventory(MemoryStore())
        g.saveEquipped(mb(49), null)
        g.keep(newRun("Artificer").also { it.equippedWeapon = mb(21) })
        assertEquals(listOf(49), levels(g))
        val h = GlobalInventory(MemoryStore())
        h.save(listOf(mb(49)))
        h.keep(newRun("Artificer").also { it.inventory = mutableListOf(mb(21)) })
        assertEquals(listOf(49), levels(h))
        val k = GlobalInventory(MemoryStore())
        k.saveEquipped(mb(21), null)
        k.keep(newRun("Artificer").also { it.equippedWeapon = mb(30) })
        assertEquals(listOf(30), levels(k))
    }

    @Test fun otherGearIsUntouched() {
        val g = GlobalInventory(MemoryStore())
        val sword = Item(name = "Iron Sword", icon = "⚔️", type = "weapon", desc = "", atkBase = listOf(5, 8), level = 3)
        g.save(listOf(sword))
        val mail = Item(name = "Chain Mail", icon = "🛡", type = "armor", desc = "", defBase = 5, level = 2)
        g.keep(newRun("Artificer").also { it.inventory = mutableListOf(sword, mail) })
        assertEquals(listOf("Iron Sword", "Chain Mail"), g.items.map { it.name })
        assertEquals(listOf(3, 2), g.items.map { it.level ?: 1 })
    }

    @Test fun resumingARunPicksUpTheBetterCopy() {
        val g = GlobalInventory(MemoryStore())
        g.saveEquipped(mb(49), null)
        val a = newRun("Artificer").also { it.equippedWeapon = mb(21); it.inventory = mutableListOf(mb(21)) }
        val changed = g.refresh(a)
        assertEquals(49, a.equippedWeapon?.level)
        assertEquals(49, a.inventory.first().level)
        assertEquals(listOf("Mountainbreaker, now level 49", "Mountainbreaker, now level 49"), changed)
        assertEquals(emptyList(), g.refresh(a))
    }

    @Test fun potionsInTheStash() {
        val g = GlobalInventory(MemoryStore())
        g.changePotions(-3)
        assertEquals(3, g.potionCount)
        g.changePotions(2)
        assertEquals(1, g.potionCount)
        g.add(Drops.enchanter()); g.add(Drops.enchanter())
        assertEquals(1, g.items.count { it.type == "enchanter" })
        assertNotNull(Drops.spiritOrb(emptySet(), LoadedDice(listOf(0), listOf(true))))
    }

    @Test fun winningARunKeepsAMountainbreakerForgedMeanwhile() {
        val store = MemoryStore()
        assertTrue(Mountainbreaker.forge(store).second.contains("You have 0"))
        Mountainbreaker.addShards(5, store)
        val run = newRun()
        GlobalInventory(store).loadInto(run)
        assertTrue(Mountainbreaker.forge(store).second.contains("is yours"))
        GlobalInventory(store).keep(run)
        assertTrue(GlobalInventory(store).has("Mountainbreaker"))
        assertTrue(!Mountainbreaker.isLost(store))
        GlobalInventory(store).loadInto(run)
        GlobalInventory(store).keep(run)
        assertEquals(1, GlobalInventory(store).items.count { it.name == "Mountainbreaker" })
    }

    @Test fun aLostMountainbreakerCanBeRecoveredOnce() {
        val store = MemoryStore()
        Mountainbreaker.addShards(5, store)
        Mountainbreaker.forge(store)
        GlobalInventory(store).save(emptyList())
        assertTrue(Mountainbreaker.isLost(store))
        assertTrue(!Mountainbreaker.isLost(store, alsoCarried = true))
        assertTrue(Mountainbreaker.recover(store).first)
        val back = GlobalInventory(store).items.first { it.name == "Mountainbreaker" }
        assertEquals(Mountainbreaker.recoveredLevel, back.level)
        assertEquals(Mountainbreaker.maxMemory, Mountainbreaker.memory(back))
        assertTrue(!Mountainbreaker.recover(store).first, "Recovered twice")
    }
}
