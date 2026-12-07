package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ports HollowAbyssalTests. */
class HollowAbyssalTest {
    private fun run(dungeon: String): Run {
        val r = Run(PlayerCharacter.create("T", "Warrior", "Human", "Thief", dungeon, Difficulty.WANDERER))
        r.spirit = null
        return r
    }

    private fun foe(dungeon: String, name: String): Enemy {
        val t = Bestiary.enemies(dungeon)
        return Enemy.spawn((t.t1 + t.t2 + t.t3 + t.elites).first { it.name == name }, floor = 1, playerLevel = 1)
    }

    @Test fun risenRisesOnce() {
        val r = run("The Hollow")
        val e = foe("The Hollow", "The Risen")
        e.hp = 1
        Combat.begin(r, e)
        val dice = SeededDice(1u)
        assertFalse(Combat.takeTurn(r, PlayerAction.attack, dice).enemyDied)
        assertEquals(jsRound(e.maxHp * 0.2), r.enemy?.hp)
        r.enemy!!.hp = 1
        assertTrue(Combat.takeTurn(r, PlayerAction.attack, dice).enemyDied)
    }

    @Test fun twinMirrorsYou() {
        val r = run("The Hollow")
        val e = HollowAbyssal.prepare(foe("The Hollow", "The Twin"), r)
        assertEquals(r.maxHp, e.maxHp)
        assertEquals((r.atkBonus + 5)..(r.atkBonus + 12), e.atk)
    }

    @Test fun doorWardenBlocksFlee() {
        val r = run("The Hollow")
        Combat.begin(r, foe("The Hollow", "The Door Warden"))
        assertFalse(Combat.takeTurn(r, PlayerAction.flee, SeededDice(3u)).fled)
        assertTrue(r.inCombat)
    }

    @Test fun bellSkipsYourNextTurn() {
        val r = run("The Hollow")
        val e = foe("The Hollow", "The Bell Ringer")
        e.hp = 9999; e.maxHp = 9999
        r.hp = 9999; r.maxHp = 9999
        Combat.begin(r, e)
        val dice = SeededDice(5u)
        Combat.takeTurn(r, PlayerAction.attack, dice)
        assertFalse(r.frozen)
        Combat.takeTurn(r, PlayerAction.attack, dice)
        assertTrue(r.frozen)
    }

    @Test fun deepStalkerStudiesThenStrikes() {
        val r = run("The Abyssal Deep")
        val e = foe("The Abyssal Deep", "Deep Stalker")
        e.hp = 9999; e.maxHp = 9999
        Combat.begin(r, e)
        val t = Combat.takeTurn(r, PlayerAction.attack, SeededDice(7u))
        assertEquals(0, t.enemyDamage)
        assertTrue(t.log.any { "studying" in it }, "${t.log}")
    }

    @Test fun drownedSailorSilencesSkills() {
        val r = run("The Abyssal Deep")
        val e = foe("The Abyssal Deep", "Drowned Sailor")
        e.hp = 9999; e.maxHp = 9999
        r.hp = 9999; r.maxHp = 9999
        Combat.begin(r, e)
        val dice = SeededDice(9u)
        repeat(3) { Combat.takeTurn(r, PlayerAction.defend, dice) }
        assertTrue(HollowAbyssal.silenced(r))
    }
}
