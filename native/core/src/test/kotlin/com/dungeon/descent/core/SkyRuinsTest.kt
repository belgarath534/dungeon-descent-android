package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private fun skyRun(cls: String = "Warrior", race: String = "Human") =
    Run(PlayerCharacter.create("Bot", cls, race, "Thief", SkyRuins.name, Difficulty.WANDERER))

/** Ports SkyRuinsTests (the parts before Combat): data, unlock, poison, the garden, Verdana, items and hazards. */
class SkyRuinsTest {
    /** dealDamage's Sky Ruins part, then the hit. */
    private fun hit(r: Run, dmg: Int) {
        val d = SkyRuins.onDamage(r, dmg, mutableListOf())
        r.enemy!!.hp = maxOf(0, r.enemy!!.hp - d)
    }

    @Test fun theDungeonIsThere() {
        assertEquals(SkyRuins.name, GameData.dungeons.last())
        val t = Bestiary.enemies(SkyRuins.name)
        assertEquals(5, t.pool(1).size)
        assertEquals(5, t.pool(5).size)
        assertEquals(4, t.pool(8).size)
        assertEquals(4, t.elites.size)
        assertEquals(listOf("Queen Verdana"), t.bosses.map { it.name })
    }

    @Test fun itUnlocksAfterTheShadowWorld() {
        val store = MemoryStore()
        assertFalse(SkyRuins.unlocked(store))
        store.setItem("dd_cleared_dungeons", "[\"The Shadow World\"]")
        assertTrue(SkyRuins.unlocked(store))
    }

    @Test fun poisonStacksToFiveAndWearsOff() {
        val r = skyRun()
        val log = mutableListOf<String>()
        repeat(7) { SkyRuins.addPoison(r, 1, "a test", log) }
        assertEquals(5, r.sky?.poison)
        assertEquals(10, SkyRuins.poisonPerTurn(r))
        r.hp = 5
        SkyRuins.tickPoison(r, false, log)
        assertEquals(1, r.hp, "Outside a boss fight poison can't take you below 1 HP")
        repeat(3) { SkyRuins.tickPoison(r, false, log) }
        assertEquals(0, r.sky?.poison, "Poison lasts 4 turns")
        r.cls = "PlagueDoctor"
        SkyRuins.addPoison(r, 3, "a test", log)
        assertEquals(3, SkyRuins.poisonPerTurn(r), "The Plague Doctor takes half")
        assertTrue(SkyRuins.status(r).contains("Poison 3"))
    }

    @Test fun theGardenGrowsEveryEightTurns() {
        val r = skyRun()
        r.floor = 2
        r.inCombat = true
        r.enemy = Enemy.spawn(Bestiary.enemies(SkyRuins.name).pool(2).first(), 2, 1)
        val hp = r.enemy!!.maxHp
        val log = mutableListOf<String>()
        repeat(8) { SkyRuins.turnStart(r, false, log) }
        assertEquals(1, r.sky?.gardenStage)
        assertEquals(jsRound(hp * 1.1), r.enemy!!.maxHp)
        SkyRuins.newFloor(r)
        assertEquals(0, r.sky?.gardenStage)
    }

    @Test fun verdanaThornWallRegrowthAndBurning() {
        val r = skyRun()
        r.floor = 10
        val t = Bestiary.enemies(SkyRuins.name).bosses.first()
        r.inCombat = true
        r.enemy = Enemy(name = t.name, icon = t.icon, hp = 600, maxHp = 600, atk = t.atk, gold = t.gold, isBoss = true, mechanics = t.mechanics)
        val log = mutableListOf<String>()
        SkyRuins.combatStart(r, log)
        assertTrue(log.any { it.contains("Welcome to my garden") })
        // Down to two thirds: the thorn wall takes the next hit.
        hit(r, r.enemy!!.hp - jsRound(r.enemy!!.maxHp * 0.6))
        assertTrue(r.enemy!!.flag("skyThornwall"))
        assertEquals(0.5, SkyRuins.attackMultiplier(r))
        val before = r.enemy!!.hp
        hit(r, 30)
        assertEquals(before, r.enemy!!.hp, "The hit goes to the thorn wall")
        assertFalse(r.enemy!!.flag("skyThornwall"))
        // Below a third: she regrows 20 a turn until her roots burn.
        hit(r, r.enemy!!.hp - jsRound(r.enemy!!.maxHp * 0.3))
        assertTrue(r.enemy!!.flag("skyPhase3"))
        val low = r.enemy!!.hp
        SkyRuins.turnStart(r, false, log)
        assertEquals(low + 20, r.enemy!!.hp)
        r.inventory.add(SkyRuins.rootTorch)
        assertTrue(SkyRuins.use(r, r.inventory.size - 1)!!.used)
        val burnt = r.enemy!!.hp
        SkyRuins.turnStart(r, false, log)
        assertEquals(burnt, r.enemy!!.hp, "Burned roots don't regrow")
        // Her kill drops the seed and counts.
        val earned = SkyRuins.onKill(r, r.enemy!!, SeededDice(1u), log)
        assertTrue("skyVerdanaKills" in earned)
        assertTrue(r.inventory.any { it.name == "Seed of the Undying" })
    }

    @Test fun antidoteOnlyWhenPoisoned() {
        val r = skyRun()
        r.inventory.add(SkyRuins.antidote)
        assertFalse(SkyRuins.use(r, 0)!!.used)
        SkyRuins.addPoison(r, 2, "a test", mutableListOf())
        assertTrue(SkyRuins.use(r, 0)!!.used)
        assertEquals(0, r.sky?.poison)
        assertTrue(r.sky!!.antidoteUsed)
    }

    @Test fun floorNineGivesARootTorch() {
        val r = skyRun()
        r.floor = 9
        SkyRuins.newFloor(r)
        assertTrue(r.inventory.any { it.name == "Root Torch" })
    }

    @Test fun seedOfTheUndyingSavesOnce() {
        val r = skyRun()
        r.inventory.add(SkyRuins.seed)
        val log = mutableListOf<String>()
        r.hp = 0
        assertTrue(SkyRuins.seedSaves(r, log))
        assertEquals(1, r.hp)
        r.hp = 0
        assertFalse(SkyRuins.seedSaves(r, log))
        val imp = Run(PlayerCharacter.create("Bot", "Warrior", "Human", "Thief", SkyRuins.name, Difficulty.IMPOSSIBLE))
        imp.inventory.add(SkyRuins.seed); imp.hp = 0
        assertFalse(SkyRuins.seedSaves(imp, log), "no revives on Impossible")
    }

    @Test fun everyHazardHasWorkingChoices() {
        for (id in listOf("sky-gust", "sky-edge", "sky-ivy", "sky-spore", "sky-thornwall", "sky-siren")) {
            val ev = assertNotNull(SkyRuins.event(id), id)
            for (c in ev.choices.indices) {
                val r = skyRun()
                val (out, fall, carried) = SkyRuins.choose(id, c, r)
                assertTrue(out.message.isNotEmpty(), "$id choice $c says nothing")
                assertTrue(r.hp > 0)
                if (id == "sky-edge") assertTrue(fall)
                if (id == "sky-gust" && c == 1) assertTrue(carried)
            }
        }
        assertEquals(listOf("Walk on"), SkyRuins.event("sky-gust", skyRun(race = "Goliath"))?.choices)
    }
}
