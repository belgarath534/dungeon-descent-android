package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun hero(d: Difficulty = Difficulty.WANDERER, cls: String = "Warrior") =
    Run(PlayerCharacter.create("R", cls, "Human", "Thief", "Crypt of Malachar", d))

/** Ports RoomTests, the floor-name and room-description tests, the Impossible rules and the seasonal items. */
class RoomsTest {
    @Test fun roomOddsMatchWebVersion() {
        val dice = SeededDice(2024u)
        val n = 200_000
        val counts = (0 until n).groupingBy { Rooms.roll(Difficulty.WANDERER, dice = dice) }.eachCount()
        assertEquals(0.40, counts.getValue(Rooms.Outcome.fight).toDouble() / n, 0.01)
        assertEquals(0.28, counts.getValue(Rooms.Outcome.loot).toDouble() / n, 0.01)
        assertEquals(0.32, counts.getValue(Rooms.Outcome.event).toDouble() / n, 0.01)
        assertEquals(0.60, Rooms.combatChance(Difficulty.NIGHTMARE))
    }

    @Test fun floorNamesAndRoomCounts() {
        for (d in GameData.dungeons) assertNotEquals("Floor 1", Rooms.floorName(1, d), d)
        assertEquals("The Foyer", Rooms.floorName(1, "The Hollow"))
        assertEquals("The Hollow Nave", Rooms.floorName(11, "Crypt of Malachar"))
        assertEquals("The Place That Wasn't", Rooms.floorName(1, "The Shadow World"))
        assertEquals("The Landing", Rooms.floorName(1, SkyRuins.name))
        assertEquals(1, Rooms.roomsNeeded(7, Difficulty.WANDERER, bossFloor = 7, dice = SeededDice(1u)))
        assertTrue(Rooms.roomsNeeded(2, Difficulty.WANDERER, dice = SeededDice(1u)) in 5..8)
    }

    @Test fun roomDescriptionsDependOnDepth() {
        val r = hero()
        val dice = SeededDice(1u)
        val early = (0 until 200).map { Rooms.description(r, dice) }.toSet()
        r.floor = 9
        val deep = (0 until 200).map { Rooms.description(r, dice) }.toSet()
        assertTrue(early.intersect(deep).isEmpty())
    }

    @Test fun revealedRoomsComeFirst() {
        val r = hero()
        r.upcomingRooms = listOf(Rooms.Outcome.loot, Rooms.Outcome.event)
        assertEquals(Rooms.Outcome.loot, Rooms.next(r, SeededDice(1u)))
        assertEquals(listOf(Rooms.Outcome.event), r.upcomingRooms)
    }

    @Test fun impossibleRules() {
        val p = hero(Difficulty.IMPOSSIBLE)
        val potion = Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "", heal = 40)
        assertFalse(Impossible.blocksPotion(p, potion), "between fights is fine")
        p.inCombat = true
        assertTrue(Impossible.blocksPotion(p, potion))
        assertFalse(Impossible.blocksPotion(p, SkyRuins.antidote), "antidotes still work")
        assertTrue(Impossible.noMerchant(p, 5))
        assertFalse(Impossible.noMerchant(p, 7))
        assertFalse(Impossible.noMerchant(hero(Difficulty.NIGHTMARE), 5))
    }

    @Test fun seasonalItemsDoWhatTheySay() {
        val r = hero()
        r.inventory = mutableListOf(SeasonalItems.all.getValue("liberty-cannon"))
        assertFalse(SeasonalItems.use(r, 0)!!.used, "only in a fight")
        r.inCombat = true
        r.enemy = Enemy(name = "Goblin", icon = "👺", hp = 40, maxHp = 40, atk = 4..8, gold = 2..4)
        assertTrue(SeasonalItems.use(r, 0)!!.enemyDied)
        assertTrue(r.inventory.isEmpty())
        r.inventory = mutableListOf(SeasonalItems.all.getValue("stpat-rainbow"), SeasonalItems.all.getValue("liberty-potion"))
        SeasonalItems.use(r, 0)
        assertEquals(40, r.fight.shield)
        r.hp = 10
        SeasonalItems.use(r, 0)
        assertTrue(r.debuffImmune)
        assertEquals(minOf(r.maxHp, 110), r.hp)
        assertNull(SeasonalItems.use(r.also { it.inventory = mutableListOf(SkyRuins.seed) }, 0))
    }
}
