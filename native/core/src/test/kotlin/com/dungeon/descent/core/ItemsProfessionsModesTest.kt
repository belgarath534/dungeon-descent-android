package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports ItemAuditTests. */
class ItemAuditTest {
    private fun newRun(dungeon: String = "Crypt of Malachar"): Run {
        val r = Run(PlayerCharacter.create("I", "Warrior", "Human", "Thief", dungeon, Difficulty.WANDERER))
        r.spirit = null
        r.inventory = mutableListOf()
        return r
    }

    @Test fun cursedVialAndWardingBell() {
        val r = newRun()
        r.inventory = mutableListOf(Item(name = "Cursed Vial", icon = "🌀", type = "cursed", desc = ""))
        val out = Inventory.use(r, 0, LoadedDice(listOf(5)))
        assertTrue(out.used)
        assertEquals(40, out.gold)
        assertTrue(r.inventory.isEmpty())
        r.inventory = mutableListOf(Item(name = "Warding Bell", icon = "🔔", type = "warding-bell", desc = ""))
        assertTrue(Inventory.use(r, 0).used)
        assertEquals(1, r.wardingBell)
        r.firstSearchDone = true
        val f = Inventory.search(r, LoadedDice(emptyList(), listOf(false, true)), Wallet(MemoryStore()))
        assertEquals("avoided", f.trap)
        assertEquals(0, r.wardingBell)
    }

    @Test fun enchanterIsKeptAndExplained() {
        val r = newRun()
        r.inventory = mutableListOf(Drops.enchanter())
        val out = Inventory.use(r, 0)
        assertFalse(out.used)
        assertTrue("3 charges" in out.message)
        assertNotNull(Drops.rollEnchanter(r, LoadedDice(chances = listOf(true))))
    }

    @Test fun drownedKingRisesOnce() {
        val r = newRun("The Abyssal Deep")
        val king = Enemy(name = "The Drowned King", icon = "👑", hp = 5, maxHp = 90, atk = 1..1, gold = 1..1)
        king.mechanics = mapOf("resurrect" to JsonPrimitive(true))
        Combat.begin(r, king)
        assertFalse(Combat.takeTurn(r, PlayerAction.attack, LoadedDice(listOf(99))).enemyDied)
        assertEquals(1, r.enemy?.hp)
        assertTrue(Combat.takeTurn(r, PlayerAction.attack, LoadedDice(listOf(99))).enemyDied)
    }

    @Test fun preBossMinions() {
        val r = newRun()
        r.difficulty = Difficulty.NIGHTMARE
        val m = PreBossGauntlet.minion(r, 1, 2, SeededDice(3u))
        assertNotNull(m)
        assertEquals(1.0, m.number("preBossWave"))
        assertFalse(m.isElite)
    }
}

/** Ports ProfessionTests. */
class ProfessionTest {
    private fun run(prof: String): Run {
        val r = Run(PlayerCharacter.create("P", "Warrior", "Human", prof, "Crypt of Malachar", Difficulty.WANDERER))
        r.inventory = mutableListOf()
        Professions.start(r, prof)
        Skills.start(r, SeededDice(1u))
        return r
    }

    @Test fun streetRatKeepsSmokeBombAfterTheStartingSkill() {
        val r = run("Street Rat")
        assertEquals(2, r.unlockedSkills.size)
        assertTrue("smoke-bomb" in r.unlockedSkills)
        assertEquals(2, Skills.unlocked(r).size)
        assertFalse("smoke-bomb" in r.skillPool)
        assertEquals(0.20, r.fleeBonus, 0.001)
    }

    @Test fun tinkererAndWarden() {
        val t = run("Tinkerer")
        assertEquals(2, t.inventory.count { it.name == "Health Potion" })
        Skills.unlocked(t).firstOrNull()?.let { s -> if (s.spCost >= 2) assertEquals(s.spCost - 2, Skills.cost(s, t)) }
        val w = run("Warden")
        val log = mutableListOf<String>()
        assertTrue(Professions.wardenBlocks(w, log))
        assertFalse(Professions.wardenBlocks(w, log))
        w.floor += 1
        assertTrue(Professions.wardenBlocks(w, log))
    }
}

/** Ports RunModeTests (the hardcore test is in RewardsTest). */
class RunModeTest {
    private fun hero(hardcore: Boolean = false) =
        PlayerCharacter.create("H", "Monk", "Orc", "Thief", "Crypt of Malachar", Difficulty.WANDERER, hardcoreMode = hardcore)

    @Test fun continueJourneyCarriesLevel() {
        val ch = hero()
        ch.completed = true
        assertTrue(ch.continueJourney(6, 120))
        assertEquals("The Ashbound Wastes", ch.dungeon)
        assertFalse(ch.completed)
        val r = Run(ch)
        assertEquals(6, r.level)
        assertEquals(120, r.xp)
        val shadow = hero()
        shadow.dungeon = "The Shadow World"
        assertTrue(shadow.continueJourney(1, 0))
        assertEquals("The Sky Ruins", shadow.dungeon)
        val last = hero()
        last.dungeon = "The Sky Ruins"
        assertFalse(last.continueJourney(1, 0))
    }

    @Test fun newGamePlusMakesEnemiesStronger() {
        val ch = hero()
        ch.startNewGamePlus()
        ch.startNewGamePlus()
        assertEquals(2, ch.ngPlusCount)
        assertTrue(Run(ch).ngPlus)
        val normal = Enemy.spawn(Bestiary.crypt.t1[0], 1, 1)
        val tough = Enemy.spawn(Bestiary.crypt.t1[0], 1, 1, ngPlusCount = 2)
        assertEquals(24, normal.hp)
        assertEquals(jsRound(24 * 1.25), tough.hp)
    }
}
