package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ports ShapeshifterMaskTests. */
class ShapeshifterMaskTest {
    private fun newRun() = Run(PlayerCharacter.create("M", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))

    @Test fun maskCopiesAbilityOncePerRun() {
        val r = newRun()
        val mask = Item(name = "Shapeshifter's Mask", icon = "🎭", type = "consumable", desc = "",
            extra = mapOf("shadowItem" to JsonPrimitive("shapeshifterMask")))
        r.inventory = mutableListOf(mask, mask.copy())
        assertFalse(Inventory.use(r, 0).used)
        val e = Enemy(name = "Reflection", icon = "🪞", hp = 50, maxHp = 50, atk = 5..5, gold = 0..0)
        e.mechanics = mapOf("reflection" to JsonPrimitive(true))
        r.enemy = e
        r.inCombat = true
        val out = Inventory.use(r, 0)
        assertTrue(out.used)
        assertTrue("reflection" in out.message, out.message)
        assertFalse(Inventory.use(r, 0).used)
        val log = mutableListOf<String>()
        assertEquals(0, ShapeshifterMask.incoming(r, 12, log))
        assertEquals(38, r.enemy?.hp)
        assertEquals(12, ShapeshifterMask.incoming(r, 12, log))
    }

    @Test fun secondLife() {
        val r = newRun()
        r.fight.mask = "twiceDead"
        r.hp = 5
        assertEquals(0, ShapeshifterMask.incoming(r, 20, mutableListOf()))
        assertEquals(r.maxHp / 2, r.hp)
    }
}

/** Ports DeathLogTests. */
class DeathLogTest {
    @Test fun deathsKeepTheWebFieldsAndTheLastFive() {
        val ch = PlayerCharacter.create("Ash", "Warrior", "Human", "Blacksmith", "Crypt of Malachar", Difficulty.WANDERER)
        val r = Run(ch, 0)
        r.kills = 7
        r.level = 3
        for (f in 1..7) ch.logDeath(f, "Skeleton", r)
        assertEquals(5, ch.deaths.size)
        assertEquals(7, ch.deaths[0].floor)
        assertEquals(7, ch.deaths[0].kills)
        assertEquals(3, ch.deaths[0].level)
        assertEquals("The Crypt is silent again. As if you were never there.", ch.deaths[0].flavor)
    }

    @Test fun deletingBuriesTheCharacter() {
        val store = MemoryStore()
        val roster = CharacterRoster(store)
        val ch = PlayerCharacter.create("Bea", "Monk", "Elf", "Scholar", "Crypt of Malachar", Difficulty.IRONBLOOD)
        ch.logDeath(4, "Ghoul")
        roster.add(ch)
        roster.bury(0)
        assertTrue(roster.characters.isEmpty())
        val raw = store.getItem("dd_graveyard") ?: ""
        assertTrue("\"name\":\"Bea\"" in raw, raw)
        assertTrue("\"killedBy\":\"Ghoul\"" in raw, raw)
    }
}

/** Ports EventEnemyTests. */
class EventEnemyTest {
    private fun abyssRun(level: Int, floor: Int): Run {
        val r = Run(PlayerCharacter.create("Big", "Warrior", "Human", "Thief", "The Abyssal Deep", Difficulty.WANDERER))
        r.level = level
        r.floor = floor
        return r
    }

    private fun shipMonster(r: Run): Enemy {
        r.pendingEvent = "abyssal-ship"
        val store = MemoryStore()
        return Encounters.choose(0, r, LoadedDice(listOf(9, 0)), Wallet(store), store = store).enemy!!
    }

    @Test fun theSunkenShipMonsterScales() {
        val t = Bestiary.enemies("The Abyssal Deep").t2[0]
        val low = shipMonster(abyssRun(1, 1))
        val high = shipMonster(abyssRun(50, 9))
        assertEquals(t.name, low.name)
        assertEquals(t.hp, low.hp)
        assertTrue(high.hp > t.hp * 5)
        assertTrue(high.atk.first > t.atk.first * 3)
    }

    @Test fun theSirenScales() {
        val r = abyssRun(50, 9)
        r.pendingEvent = "abyssal-singing"
        val store = MemoryStore()
        val siren = Encounters.choose(0, r, LoadedDice(chances = listOf(false)), Wallet(store), store = store).enemy!!
        assertEquals("Siren", siren.name)
        assertTrue(siren.hp > 65 * 5)
    }
}
