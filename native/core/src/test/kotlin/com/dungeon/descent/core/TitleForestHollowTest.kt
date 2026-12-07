package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Ports EarnedTitleTests. */
class EarnedTitleTest {
    @Test fun gauntletAndShopTitlesShowInThePicker() {
        val store = MemoryStore(mapOf("dd_achievements" to """["gauntlet_champion"]""", "dd_unlocked_titles" to """["TheEndless"]"""))
        val tags = Titles.listed(store).map { it.first }
        assertTrue("Gauntlet Champion" in tags)
        assertTrue("TheEndless" in tags)
        assertTrue(Titles.select("Gauntlet Champion", store))
        assertEquals("Gauntlet Champion", Titles.current(store))
        assertFalse("Gauntlet Champion" in Titles.listed(MemoryStore()).map { it.first })
    }
}

/** Ports ForestTests. */
class ForestTest {
    private fun run(dungeon: String) = Run(PlayerCharacter.create("F", "Sentinel", "Human", "Mercenary", dungeon, Difficulty.WANDERER))

    @Test fun meterBoxAndPotions() {
        val r = run("The Whispering Forest")
        assertEquals("🌲 Warning. Corruption at 50 percent.", WhisperingForest.corrupt(r, 50).first())
        r.floor = 3
        assertNotNull(WhisperingForest.onFloor(r))
        r.inventory.add(Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "", heal = 40))
        r.hp = 5
        Inventory.use(r, r.inventory.size - 1)
        assertEquals(40, r.forestCorruption)
        val box = r.inventory.indexOfFirst { WhisperingForest.isMusicBox(it) }
        assertTrue(Inventory.use(r, box).used)
        assertEquals(0, r.forestCorruption)
        r.forestCorruption = 95
        WhisperingForest.corrupt(r, 10)
        assertEquals(0, r.hp, "the forest takes a life")
        assertEquals(0, r.forestCorruption, "and lets go, so a revive isn't killed again")
        val elsewhere = run("Crypt of Malachar")
        assertTrue(WhisperingForest.corrupt(elsewhere, 50).isEmpty())
        assertEquals(0, elsewhere.forestCorruption)
    }
}

/** Ports HollowEventTests (the Time Descender test is in LeftoversTest). */
class HollowEventTest {
    @Test fun weepingChildAndMother() {
        val w = Wallet(MemoryStore())
        val r = Run(PlayerCharacter.create("W", "Sentinel", "Human", "Mercenary", "The Hollow", Difficulty.WANDERER))
        r.floor = 6
        r.pendingEvent = "weeping-child"
        val calm = Encounters.choose(1, r, LoadedDice(listOf(20), listOf(true)), w)
        assertEquals("wepingChildSoothed", calm.stat)
        assertTrue(r.weepingChildSoothed)
        assertEquals("👶 Lead Her to the Child", Encounters.event("weeping-mother-child")?.choices?.first())
        r.pendingEvent = "weeping-mother-child"
        val max = r.maxHp
        val dice = LoadedDice(listOf(35))
        val reunion = Encounters.choose(0, r, dice, w)
        assertEquals("motherReunion", reunion.stat)
        assertEquals(max + 5, r.maxHp)
        r.pendingEvent = "weeping-mother"
        assertEquals("The Weeping Mother", Encounters.choose(1, r, dice, w).enemy?.name)
        val box = Enemy(name = "The Music Box", icon = "🎵", hp = 0, maxHp = 38, atk = 7..12, gold = 8..14)
        box.mechanics = mapOf("isMusicBox" to JsonPrimitive(true))
        assertNotNull(HollowEvents.onKill(box, r))
        assertTrue(r.inventory.any { HollowEvents.isBoxItem(it) })
        r.pendingEvent = "weeping-child-box"
        val played = Encounters.choose(2, r, LoadedDice(listOf(25), listOf(true)), w)
        assertEquals("music-box", played.music)
        assertFalse(r.inventory.any { HollowEvents.isBoxItem(it) }, "the box is used up")
    }
}
