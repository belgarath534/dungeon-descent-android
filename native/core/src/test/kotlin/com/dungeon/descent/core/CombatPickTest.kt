package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CombatPickTest {
    private fun run(d: Difficulty = Difficulty.WANDERER) =
        Run(PlayerCharacter.create("Eve", "Warrior", "Human", "Blacksmith", "Crypt of Malachar", d))

    @Test fun eliteGuardianIsATougherTierThreeEnemy() {
        val r = run(Difficulty.CONDEMNED)
        r.floor = 10
        val e = Combat.eliteGuardian(r, SeededDice(3u))
        val base = Bestiary.enemies(r.dungeon, r.difficulty).t3.first { it.name == e.name }
        assertEquals(jsRound(base.hp * 1.5 * 1.15), e.maxHp)
        assertTrue(e.isElite)
        assertFalse(e.isBoss)
    }

    @Test fun overseerComesRarelyAndOnlyOnce() {
        val r0 = run()
        val dice = SeededDice(11u)
        var seen = 0
        repeat(3000) { if (DDDI.isOverseer(Combat.nextBoss(r0, dice))) seen++ }
        assertTrue(seen in 20..110, "$seen")
        val done = run(); done.dddiDefeated = true
        repeat(500) { assertFalse(DDDI.isOverseer(Combat.nextBoss(done, dice))) }
    }

    @Test fun normalEnemiesComeFromTheDungeon() {
        val r = run()
        r.floor = 2
        val dice = SeededDice(5u)
        val names = Bestiary.enemies(r.dungeon, r.difficulty).let { t -> (t.pool(2) + t.elites).map { it.name } }.toSet()
        repeat(200) {
            val e = Combat.nextEnemy(r, dice)
            assertTrue(e.hp > 0 && e.maxHp >= e.hp)
            if (!e.flag("seasonal") && !e.flag("community")) assertTrue(e.name in names || e.name == "Something Without a Name", e.name)
        }
    }

    @Test fun voidCurseMakesThemStronger() {
        val r = run()
        r.floor = 2
        val plain = Combat.eliteGuardian(r, SeededDice(9u))
        val e = Enemy(name = "X", icon = "x", hp = 100, maxHp = 100, atk = 10..20, gold = 1..2)
        Combat.cursed(e)
        assertEquals(150, e.maxHp); assertEquals(15..30, e.atk)
        assertTrue(plain.flag("guardian"))
    }

    @Test fun endlessExclusiveFoesFromFloorTwenty() {
        val r = run(Difficulty.ENDLESS)
        r.floor = 19
        val dice = SeededDice(4u)
        repeat(200) { assertEquals(null, EndlessExclusive.encounter(r, dice)) }
        r.floor = 25
        var found: Enemy? = null
        repeat(200) { if (found == null) found = EndlessExclusive.encounter(r, dice) }
        val e = found!!
        assertTrue(e.flag("endlessExclusive"))
        assertTrue(e.desc!!.startsWith("⚠ Special Endless Enemy. "))
        assertEquals(33..41, e.gold)
        val t3 = EndlessExclusive.exclusive["t3"]!!.map { it.name }
        assertTrue(e.name in t3)
        r.floor = 31
        found = null
        repeat(200) { if (found == null) found = EndlessExclusive.encounter(r, dice) }
        assertTrue(found!!.name in EndlessExclusive.exclusive["t4"]!!.map { it.name })
        assertEquals(null, EndlessExclusive.encounter(run(), dice))
    }
}
