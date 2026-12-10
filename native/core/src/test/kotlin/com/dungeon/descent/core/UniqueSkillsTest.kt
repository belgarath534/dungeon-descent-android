package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals

/** 12.6: each skill once, so two combat buttons never share a key. */
class UniqueSkillsTest {
    private fun hero() = Run(PlayerCharacter.create("U", "Warrior", "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER))

    @Test fun aSkillListedTwiceShowsOnce() {
        val r = hero()
        val (a, b) = Skills.all("Warrior").take(2).map { it.effect }
        r.unlockedSkills = listOf(a, b, a)
        assertEquals(listOf(a, b), Skills.unlocked(r).map { it.effect })
    }

    @Test fun pickingAKnownSkillDoesNotAddItAgain() {
        val r = hero()
        val a = Skills.all("Warrior")[0].effect
        r.unlockedSkills = listOf(a)
        r.skillChoices = listOf(a)
        Skills.pick(r, a)
        assertEquals(listOf(a), r.unlockedSkills)
    }

    @Test fun soulReaperDoesNotStealAnOfferedSkill() {
        val r = hero()
        val all = Skills.all("Warrior").map { it.effect }
        r.unlockedSkills = listOf(all[0])
        r.skillPool = listOf(all[1], all[2])
        r.skillChoices = listOf(all[1])
        r.subclass = "soul-reaper"
        val e = Enemy(name = "Elite", icon = "👾", hp = 10, maxHp = 10, atk = 5..8, gold = 1..2).also { it.isElite = true }
        Subclasses.onKill(r, e, mutableListOf())
        assertEquals(listOf(all[0], all[2]), r.unlockedSkills)
        Skills.pick(r, all[1])
        assertEquals(r.unlockedSkills.distinct(), r.unlockedSkills)
    }
}
