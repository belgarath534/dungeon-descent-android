package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Ports the kill-reward and death tests from DungeonCoreTests.swift and friends. */
class RewardsTest {
    private fun newRun(cls: String = "Warrior", diff: Difficulty = Difficulty.WANDERER, race: String = "Human", hardcore: Boolean = false) =
        Run(PlayerCharacter.create("P", cls, race, "Thief", "Crypt of Malachar", diff, hardcoreMode = hardcore))
    private val shade get() = Enemy.spawn(Bestiary.crypt.t1[0], floor = 1, playerLevel = 1)
    private fun feather() = Item(name = "Phoenix Feather", icon = "🪶", type = "phoenix-feather", desc = "")

    @Test fun killRewardWithGoblinGold() {
        val r = newRun(race = "Goblin")
        val w = Wallet(MemoryStore())
        val reward = Progression.rewardKill(r, shade, LoadedDice(listOf(4)), w)
        assertEquals(5, reward.gold)
        assertEquals(15, reward.xp)
        assertEquals(5, w.gold)
        assertEquals("Hollow Shade is defeated! You gain 5 gold and 15 XP.", reward.message)
    }

    @Test fun luckPotionFortuneAndPhoenix() {
        val r = newRun()
        r.luckKills = 1
        r.runeFortune = true
        val reward = Progression.rewardKill(r, shade, LoadedDice(listOf(4)), Wallet(MemoryStore()))
        assertEquals(10, reward.gold)
        assertEquals(0, r.luckKills)

        val p = newRun()
        p.inventory = mutableListOf(feather())
        p.hp = 0
        assertEquals(Progression.DeathOutcome.Phoenix, Progression.handleDeath(p))
        assertEquals(36, p.hp)
        assertEquals(3, p.lives)
    }

    @Test fun lives() {
        val r = newRun()
        r.hp = 0
        assertEquals(Progression.DeathOutcome.Revived(2), Progression.handleDeath(r))
        assertEquals(48, r.hp)
        assertEquals(Progression.DeathOutcome.Revived(1), Progression.handleDeath(r))
        assertEquals(Progression.DeathOutcome.RunOver, Progression.handleDeath(r))
        assertEquals(Progression.DeathOutcome.RunOver, Progression.handleDeath(newRun(diff = Difficulty.IRONBLOOD)))
    }

    @Test fun resurrection() {
        val r = newRun("Paladin")
        r.resurrection = true
        r.lives = 1
        r.hp = 0
        assertEquals(Progression.DeathOutcome.Resurrected, Progression.handleDeath(r))
        assertEquals(65, r.hp)
        assertEquals(1, r.lives)
    }

    @Test fun sanctuaryArmorSavesOncePerFloor() {
        val s = newRun()
        s.equippedArmor = Item(name = "Chain Mail", icon = "", type = "armor", desc = "",
            extra = mapOf("rarityEffect" to JsonPrimitive("sanctuary")))
        s.hp = 0
        assertEquals(Progression.DeathOutcome.GearSaved, Progression.handleDeath(s))
        assertEquals(1, s.hp)
        s.hp = 0
        assertEquals(Progression.DeathOutcome.Revived(2), Progression.handleDeath(s))
    }

    @Test fun secondWindThenDeathsBargain() {
        val r = newRun()
        r.coinUpgrades = setOf("cu-second-wind", "cu-deaths-bargain")
        r.secondWind = true
        r.deathsBargain = true
        r.lives = 1
        r.hp = 0
        assertEquals(Progression.DeathOutcome.SecondWind, Progression.handleDeath(r))
        assertEquals(1, r.hp)
        assertEquals(1, r.lives)
        r.enemy = Enemy(name = "Rat", icon = "🐀", hp = 500, maxHp = 500, atk = 1..2, gold = 1..2)
        r.hp = 0
        assertEquals(Progression.DeathOutcome.RunOver, Progression.handleDeath(r))
        assertEquals(r.atk.last * 2, r.bargainStrike)
        assertEquals(500 - r.atk.last * 2, r.enemy?.hp)
    }

    @Test fun hardcoreDiesOnFirstDeathDespiteLives() {
        val r = newRun("Monk", race = "Orc", hardcore = true)
        assertEquals(3, r.lives)
        r.hp = 0
        assertEquals(Progression.DeathOutcome.RunOver, Progression.handleDeath(r))
    }

    @Test fun impossibleAllowsNoRevives() {
        val r = newRun(diff = Difficulty.IMPOSSIBLE)
        r.inventory.add(feather())
        r.secondWind = true; r.deathsBargain = true; r.resurrection = true
        r.inCombat = true
        r.hp = 0
        assertEquals(Progression.DeathOutcome.RunOver, Progression.handleDeath(r))
        assertEquals(0, r.lives)
        val w = newRun()
        w.inventory.add(feather())
        w.inCombat = true
        w.hp = 0
        assertNotEquals(Progression.DeathOutcome.RunOver, Progression.handleDeath(w))
    }

    @Test fun insaneAtZeroSanityIsTheEnd() {
        val r = newRun(diff = Difficulty.INSANE)
        r.sanity = 0
        r.inventory.add(feather())
        r.hp = 0
        assertEquals(Progression.DeathOutcome.RunOver, Progression.handleDeath(r))
    }

    @Test fun killsGiveXPAndCanLevelUp() {
        val r = newRun()
        val w = Wallet(MemoryStore())
        var levels = 0
        repeat(20) { levels += Progression.rewardKill(r, shade, SeededDice(it.toULong()), w).levelsGained }
        assertTrue(levels >= 1)
        assertEquals(w.gold, r.gold - newRun().gold)
    }
}
