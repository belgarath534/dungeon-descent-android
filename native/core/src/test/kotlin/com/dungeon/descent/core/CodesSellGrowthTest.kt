package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun ms(y: Int, m: Int, d: Int, h: Int = 0) = ZonedDateTime.of(y, m, d, h, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()

/** Ports SecretCodeTests. */
class SecretCodeTest {
    @AfterTest fun tearDown() { SecretCodes.chaos = false }

    @Test fun codes() {
        val store = MemoryStore()
        assertNull(SecretCodes.run("go spire", store))
        assertNotNull(SecretCodes.run("uuddlrlrba", store))
        assertTrue(SecretCodes.isChaos(store))
        assertTrue(SecretCodes.chaos)
        SecretCodes.run("chaos", store)
        assertFalse(SecretCodes.isChaos(store))
        SecretCodes.run("WITNESS", store)
        assertTrue(Home.minions(store).any { it.id == "the-witness" })
        SecretCodes.run("4", store, ms(2026, 6, 1), ZoneOffset.UTC)
        assertFalse(Home.minions(store).any { it.id == "liberty-eagle" })
        SecretCodes.run("4", store, ms(2026, 7, 4), ZoneOffset.UTC)
        assertTrue(Home.minions(store).any { it.id == "liberty-eagle" })
        val w = Wallet(store)
        val gold = w.gold
        SecretCodes.run("GIVEGOLD", store)
        assertEquals(gold, w.gold, "no free gold")
    }
}

/** Ports SellTests. */
class SellTest {
    @Test fun sellPricesAndCount() {
        assertEquals(6, Inventory.sellPrice(Item(name = "P", icon = "", type = "potion", desc = "", heal = 40)))
        assertEquals(65, Inventory.sellPrice(Item(name = "W", icon = "", type = "weapon", desc = "", cost = 100, level = 3)))
        assertEquals(15, Inventory.sellPrice(Item(name = "A", icon = "", type = "armor", desc = "")))
        val r = Run(PlayerCharacter.create("Ivy", "Warrior", "Human", "Blacksmith", "Crypt of Malachar", Difficulty.WANDERER))
        r.inventory = mutableListOf(Item(name = "Ruby", icon = "", type = "gem", desc = "", gold = 30))
        val store = MemoryStore()
        val gold = r.gold
        assertEquals(30, Inventory.sell(r, 0, Wallet(store), store))
        assertEquals(gold + 30, r.gold)
        assertTrue(r.inventory.isEmpty())
        assertEquals("1", store.getItem("dd_total_sells"))
        assertNull(Inventory.sell(r, 0, Wallet(store), store))
    }
}

/** Ports SpecialEncounterTests. */
class SpecialEncounterTest {
    @Test fun npcsBoxBunnyWitness() {
        val store = MemoryStore()
        val w = Wallet(store)
        val r = Run(PlayerCharacter.create("N", "Sentinel", "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER))
        r.floor = 3
        assertNotNull(SpecialEncounters.npc(r, LoadedDice(chances = listOf(true))))
        assertNull(SpecialEncounters.npc(r, LoadedDice(chances = listOf(true))), "one a run")

        r.pendingEvent = "npc-wounded-warrior"
        r.inventory = mutableListOf()
        assertTrue(Encounters.choose(0, r, LoadedDice(), w).retry, "no potion: choose again")

        r.event = "friday13"
        assertEquals("black-box", SpecialEncounters.blackBox(r, LoadedDice(chances = listOf(true))))
        assertNull(SpecialEncounters.blackBox(r, LoadedDice(chances = listOf(true))), "once a floor")
        r.pendingEvent = "black-box"
        val box = Encounters.choose(0, r, LoadedDice(), w)
        assertEquals("The Unlucky One", box.enemy?.name)
        assertFalse(box.enemy!!.isBoss, "beating it mustn't end the run as a victory")

        r.event = "easter"
        assertEquals("easter-bunny-owned", SpecialEncounters.easterBunny(r, setOf("easter-bunny"), LoadedDice(chances = listOf(true))))
        r.pendingEvent = "easter-bunny"
        assertEquals("easter-bunny", Encounters.choose(1, r, LoadedDice(), w).spirit)

        assertTrue(SpecialEncounters.witnessJoins(store))
        assertFalse(SpecialEncounters.witnessJoins(store), "only once")
        assertTrue(Home.minions(store).any { it.name == "The Witness" })
    }
}

/** Ports StashTests. */
class StashTest {
    @Test fun deathKeepsGearAndSingletonsOnce() {
        val stash = GlobalInventory(MemoryStore())
        val r = Run(PlayerCharacter.create("Fay", "Warrior", "Human", "Blacksmith", "Crypt of Malachar", Difficulty.WANDERER))
        val sword = Item(name = "Iron Sword", icon = "🗡️", type = "weapon", desc = "")
        val trap = Item(name = "Soul Trap", icon = "🪤", type = "soul-trap", desc = "")
        val potion = Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "", heal = 40)
        r.inventory = mutableListOf(sword, sword.copy(), trap, trap.copy(), potion)
        stash.keepOnDeath(r)
        stash.keepOnDeath(r)
        assertEquals(listOf("Iron Sword", "Soul Trap"), stash.items.map { it.name })
    }
}

/** Ports WayToNewRoomTests. */
class WayToNewRoomTest {
    @Test fun pointsTowardTheNearestUnvisitedRoom() {
        val g = RoomGraph.generate(8, SeededDice(7u))
        var steps = 0
        while (g.unvisited > 0 && steps < 200) {
            val way = g.wayToNew() ?: error("No way to a new room with ${g.unvisited} left")
            assertTrue(g.here.has(way))
            g.move(way)
            steps++
        }
        assertEquals(0, g.unvisited)
        assertNull(g.wayToNew())
        assertEquals("", g.wayToNewText)
    }
}

/** Ports WeaponGrowthTests. */
class WeaponGrowthTest {
    @Test fun weaponsUpgradePastTenAndEnemiesGrow() {
        val store = MemoryStore()
        val wallet = Wallet(store)
        wallet.addGold(10_000_000)
        val sword = Blacksmith.weapons[1].copy(level = 10)
        val armor = Blacksmith.armors[0].copy(level = 10)
        val forge = Forge(sword, armor, mutableListOf(Item(name = "Enchanter", icon = "🪄", type = "enchanter", desc = "",
            extra = mapOf("charges" to JsonPrimitive(3)))), wallet.gold, null)
        val goldBefore = forge.gold
        assertTrue(Blacksmith.upgrade(Blacksmith.Slot.weapon, forge, wallet, store).ok)
        assertEquals(11, forge.weapon?.level)
        assertEquals(goldBefore, forge.gold)
        assertEquals(2, Blacksmith.charges(forge.bag[0]))
        forge.bag.clear()
        assertTrue(Blacksmith.upgrade(Blacksmith.Slot.weapon, forge, wallet, store).ok)
        assertEquals(Blacksmith.upgradeCost(11, null, store), goldBefore - forge.gold)
        assertTrue(Blacksmith.upgradeCost(20, null, store) > 80_000)

        val r = Run(PlayerCharacter.create("T", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        val e = Enemy(name = "Rat", icon = "🐀", hp = 100, maxHp = 100, atk = 10..20, gold = 1..2)
        r.equippedWeapon = sword
        assertEquals(100, WeaponGrowth.scaled(e, r).maxHp)
        r.equippedWeapon = sword.copy(level = 20)
        val g = WeaponGrowth.scaled(e, r)
        assertEquals(140, g.maxHp)
        assertEquals(11..22, g.atk, "1% harder a level past 10 (12.4.1)")
        r.equippedWeapon = sword.copy(level = 90)
        assertEquals(14..28, WeaponGrowth.scaled(e, r).atk, "never more than 40% harder")
        r.equippedWeapon = sword.copy(level = 20)
        assertEquals(140, WeaponGrowth.scaled(g, r).maxHp)
        Combat.begin(r, e)
        assertEquals(140, r.enemy?.hp)
    }
}

/** Ports WebAuditTests (the pages half is EncountersTest.sunkenPagesInOrder). */
class WebAuditTest {
    @Test fun hiddenItemsAreInShops() {
        val shop = ItemTables.shop("Crypt of Malachar").map { it.name }
        assertTrue(shop.any { it in listOf("Soul Trap", "Warding Bell", "Cursed Vial") }, "$shop")
    }
}

/** Ports WeeklyLadderTests. */
class WeeklyLadderTest {
    @Test fun sameWeekSameLadder() {
        val z = ZoneOffset.UTC
        val mon = ms(2026, 11, 16, 12)
        val sun = mon + 6 * 86_400_000L
        val next = mon + 7 * 86_400_000L
        assertEquals(Challenges.weekly(mon, z), Challenges.weekly(sun, z))
        assertNotEquals(Challenges.weekly(mon, z).key, Challenges.weekly(next, z).key)
        assertEquals("weekly-2026-W47", Challenges.weekly(mon, z).season)
        assertEquals(2, Challenges.weekly(mon, z).mods.size)
        assertNotEquals(Challenges.weekly(mon, z).mods[0], Challenges.weekly(mon, z).mods[1])
        assertEquals(3200, Challenges.weeklyScore(10, 40, true))
        val store = MemoryStore()
        assertTrue(Challenges.recordWeekly(900, "k", store))
        assertFalse(Challenges.recordWeekly(500, "k", store))
        assertEquals("900", store.getItem("k"))
    }
}
