package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports ConductorTests (the move and verse tests are in RoomEventsTest). */
class ConductorTest {
    private fun hero(floor: Int = 5): Run {
        val r = Run(PlayerCharacter.create("Co", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        r.floor = floor
        return r
    }

    @Test fun startsOncePerFloorAndNotOnBossFloors() {
        val r = hero(5)
        val dice = SeededDice(2u)
        var hits = 0
        repeat(2000) { if (ConductorHall.shouldStart(r, false, dice)) hits++ }
        assertTrue(hits in 20..110, "$hits")
        repeat(500) { assertFalse(ConductorHall.shouldStart(r, true, dice)) }
        ConductorHall.start(r)
        assertNotNull(r.conductor)
        r.conductor = null
        repeat(500) { assertFalse(ConductorHall.shouldStart(r, false, dice)) }
        val early = hero(2)
        early.conductorFloor = 0
        repeat(500) { assertFalse(ConductorHall.shouldStart(early, false, dice)) }
    }

    @Test fun rewardsAndPenalties() {
        val w = Wallet(MemoryStore())
        val r = hero(5)
        val dice = SeededDice(1u)
        r.hp = r.maxHp
        ConductorHall.start(r)
        assertEquals(jsRound(r.maxHp * 0.25), ConductorHall.heard(r))
        assertNotNull(r.conductor)
        val before = w.gold
        val (gold, item) = ConductorHall.escaped(r, w, dice)
        assertEquals(200, gold)
        assertEquals(before + 200, w.gold)
        assertNotNull(item)
        assertNull(r.conductor)
        ConductorHall.start(r)
        r.hp = 3
        r.gold = 1000
        val t = ConductorHall.taken(r)
        assertEquals(1, r.hp)
        assertEquals(125, t.second)
        assertEquals(875, r.gold)
        assertNull(r.conductor)
        assertEquals(6, ConductorHall.files.size)
    }

    @Test fun savesInTheRun() {
        val r = hero()
        val h = ConductorHall.start(r)
        h.silent = true
        h.step = 3
        r.conductor = h
        val back = GameJson.decodeFromString(Run.serializer(), GameJson.encodeToString(Run.serializer(), r))
        assertEquals(h, back.conductor)
        assertEquals(5, back.conductorFloor)
    }
}

/** Ports NewFoesTests. */
class NewFoesTest {
    private fun run(dungeon: String, floor: Int = 4): Run {
        val r = Run(PlayerCharacter.create("N", "Warrior", "Human", "Thief", dungeon, Difficulty.WANDERER))
        r.floor = floor
        r.spirit = null
        return r
    }

    private fun spawn(dungeon: String): Run {
        val r = run(dungeon)
        val e = NewFoes.encounter(r, LoadedDice(listOf(0, 0), listOf(true)))!!
        Combat.begin(r, e)
        return r
    }

    @Test fun onlyInTheirDungeonFromFloorThree() {
        assertNull(NewFoes.encounter(run("Crypt of Malachar", 2), LoadedDice(chances = listOf(true))))
        assertEquals(NewFoes.counter, NewFoes.encounter(run("Crypt of Malachar"), LoadedDice(chances = listOf(true)))?.name)
        assertEquals(NewFoes.liar, NewFoes.encounter(run("The Hollow"), LoadedDice(chances = listOf(true)))?.name)
        assertEquals(NewFoes.bellChoir, NewFoes.encounter(run("The Sunken Archives"), LoadedDice(chances = listOf(true)))?.name)
        assertEquals(NewFoes.silent, NewFoes.encounter(run("The Shadow World"), LoadedDice(chances = listOf(true)))?.name)
        assertNull(NewFoes.encounter(run("Frosthold Abyss"), LoadedDice(chances = listOf(true))))
    }

    @Test fun countingThingHitsTripleAtZeroAndDefendResets() {
        val r = spawn("Crypt of Malachar")
        val d = LoadedDice()
        var log = mutableListOf<String>()
        val hits = mutableListOf<Int>()
        repeat(6) {
            r.hp = r.maxHp
            hits.add(Combat.enemyTurn(r, d, Combat.Options(), log))
        }
        assertTrue("🔢 Five…" in log)
        assertTrue("🔢 ZERO. It strikes with everything it has!" in log)
        assertTrue(hits[5] > hits[4] * 2, "$hits")
        r.defending = true
        log = mutableListOf()
        Combat.enemyTurn(r, d, Combat.Options(), log)
        assertEquals(5.0, r.enemy?.number("count"))
    }

    @Test fun bellHealSkipsTheAttack() {
        val r = spawn("The Sunken Archives")
        val e = r.enemy!!
        e.hp = 10
        e.mechanics = e.mechanics + ("bellNext" to JsonPrimitive("heal"))
        r.enemy = e
        val hp = r.hp
        val log = mutableListOf<String>()
        assertEquals(0, Combat.enemyTurn(r, LoadedDice(), Combat.Options(), log))
        assertEquals(hp, r.hp)
        assertTrue(r.enemy!!.hp > 10)
        assertTrue(log.any { it.startsWith("🔔") && "rings" in it })
    }

    @Test fun liarAndSilentChangeOnlyWhatYouHear() {
        val liar = spawn("The Hollow")
        val said = NewFoes.announcement(liar.enemy!!, liar, 9, 5, emptyList(), LoadedDice(chances = listOf(true, true)))!!
        assertTrue(said.startsWith("The Liar misses you completely!"))
        assertTrue(said.endsWith("Your HP: ${liar.hp} of ${liar.maxHp}."))
        val silent = spawn("The Shadow World")
        assertEquals("Silence. Your HP: ${silent.hp} of ${silent.maxHp}.",
            NewFoes.announcement(silent.enemy!!, silent, 7, 0, emptyList(), LoadedDice()))
    }
}
