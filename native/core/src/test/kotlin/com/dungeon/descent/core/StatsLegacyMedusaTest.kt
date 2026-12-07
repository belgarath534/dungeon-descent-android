package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports ItemStatTextTests. */
class ItemStatTextTest {
    @Test fun weaponAndArmorStats() {
        val w = Item(name = "Sword", icon = "⚔", type = "weapon", desc = "", atkBase = listOf(10, 14))
        val w2 = w.copy(level = 3)
        val a = Item(name = "Mail", icon = "🛡", type = "armor", desc = "", defBase = 6)
        assertEquals("ATK 10-14", w.statText)
        assertEquals("ATK 15-19", w2.statText)
        assertEquals("DEF +6", a.statText)
        assertEquals("attack 10 to 14", w.statSpoken)
        assertEquals("better than", w2.compared(w))
        assertEquals("worse than", w.compared(w2))
        assertNull(w.compared(a))
        assertNull(w.compared(null))
        assertNull(Item(name = "Potion", icon = "🧪", type = "potion", desc = "").statText)
    }
}

/** Ports LegacyLevelTests. */
class LegacyLevelTest {
    @Test fun legacyKeepsLevelAsItIsReached() {
        val ch = PlayerCharacter.create("Ana", "Monk", "Elf", "Thief", "Crypt of Malachar", Difficulty.WANDERER, "legacy")
        val run = Run(ch)
        run.level = 4
        assertTrue(Legacy.keepLevel(ch, run))
        assertEquals(4, ch.persistLevel)
        run.level = 3
        assertFalse(Legacy.keepLevel(ch, run), "never goes down")
        assertEquals(4, ch.persistLevel)
        val classic = PlayerCharacter.create("Bo", "Monk", "Elf", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        run.level = 6
        assertFalse(Legacy.keepLevel(classic, run), "Classic runs start fresh")
    }
}

/** Ports MedusaTests. */
class MedusaTest {
    @Test fun gazeSpareAndReunion() {
        val r = Run(PlayerCharacter.create("M", "Sentinel", "Human", "Mercenary", "The Hollow", Difficulty.WANDERER))
        r.floor = 5
        val e = Enemy(name = "Medusa", icon = "🐍", hp = 85, maxHp = 85, atk = 10..18, gold = 20..35)
        e.mechanics = mapOf("medusa" to JsonPrimitive(true))
        Combat.begin(r, e)
        assertTrue(r.medusa.met)
        val dice = LoadedDice(chances = listOf(true, true, true))
        val log = mutableListOf<String>()
        val def = r.totalDef
        assertTrue(Medusa.gaze(r, dice, log))
        assertEquals(def - 3, r.totalDef)
        Medusa.tick(r, log); Medusa.tick(r, log)
        assertEquals(def, r.totalDef, "petrification fades after 2 turns")
        assertTrue(Medusa.gaze(r, dice, log))
        assertTrue(r.frozen)
        assertTrue(Medusa.gaze(r, dice, log))
        assertEquals(0, r.hp, "turned to stone")

        Medusa.spare(r)
        assertTrue(Medusa.walksWithYou(r))
        Combat.begin(r, Enemy(name = "Rat", icon = "🐀", hp = 5, maxHp = 5, atk = 1..2, gold = 1..1))
        assertTrue(r.fight.medusaGuard)
        val store = MemoryStore()
        assertEquals(0.60, Medusa.fatherChance(store))
        Medusa.reunion(r, store)
        assertFalse(Medusa.walksWithYou(r))
        assertEquals(0.57, Medusa.fatherChance(store), 0.0001)
    }
}

/** Ports MilestoneTests. */
class MilestoneTest {
    @Test fun milestoneBuffsAndGlobalMax() {
        val r = Run(PlayerCharacter.create("Gus", "Warrior", "Human", "Blacksmith", "Crypt of Malachar", Difficulty.WANDERER))
        val hp = r.maxHp
        val def = r.defBonus
        r.applyMilestoneBuffs(mapOf("hpUp" to 2, "defUp" to 1, "atkUp" to 1))
        assertEquals(hp + 5, r.maxHp)
        assertEquals(def + 3, r.defBonus)
        val store = MemoryStore()
        val book = AchievementBook(store, Wallet(store))
        book.setGlobalMax("bestFloor", 4.0)
        book.setGlobalMax("bestFloor", 2.0)
        assertEquals(4.0, book.globalStats["bestFloor"].asNumber())
    }
}

/** Ports RosterReentryTests. */
class RosterReentryTest {
    @Test fun updateCanReadTheRosterWhileChanging() {
        val store = MemoryStore()
        val roster = CharacterRoster(store)
        roster.add(PlayerCharacter.create("Ana", "Monk", "Elf", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        var seen = 0
        roster.update(0) { ch ->
            ch.persistLevel = 7
            seen = roster.characters.size
        }
        assertEquals(1, seen)
        assertEquals(7, roster.characters[0].persistLevel)
    }
}
