package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Ports BossRushTests. */
class BossRushTest {
    private fun hero(level: Int): PlayerCharacter {
        val ch = PlayerCharacter.create("Hal", "Warrior", "Human", "Blacksmith", "Crypt of Malachar", Difficulty.WANDERER)
        ch.persistLevel = level
        return ch
    }

    @Test fun startingStatsFollowLevelGearAndUpgrades() {
        val info = GameData.classInfo("Warrior")
        val sword = Item(name = "Blade", icon = "🗡️", type = "weapon", desc = "", atkBase = listOf(4, 8))
        val br = BossRush.start(hero(7), sword, null, setOf("cu-hp-boost", "cu-sp-boost"))
        assertEquals(info.maxHp + 10 + 60, br.maxHp)
        assertEquals((sword.weaponAttack.first + sword.weaponAttack.last) / 2 + 3, br.atkBonus)
        assertEquals(32, br.maxSp)
        assertEquals(37, br.sp)
        assertEquals(4, br.potions)
    }

    @Test fun coinsAtThreeSixAndNineAndAWinIsSaved() {
        val br = BossRush.start(hero(40), null, null, emptySet())
        val dice = SeededDice(9u)
        var turns = 0
        while (!br.done && turns < 2000) {
            turns += 1
            br.fight(if (br.hp < br.maxHp / 3 && br.potions > 0) BossRush.Action.potion else BossRush.Action.attack, dice)
        }
        assertTrue(br.won)
        assertEquals(6, br.coinsEarned)
        val store = MemoryStore()
        BossRushScore.save(BossRushScore(9, 300, "5m 0s", "Warrior", "2026-10-26"), store)
        BossRushScore.save(BossRushScore(4, 100, "1m 40s", "Monk", "2026-10-26"), store)
        assertEquals(listOf(9, 4), BossRushScore.load(store).map { it.bosses })
        // A trip saves and loads.
        val back = GameJson.decodeFromString(BossRush.serializer(), GameJson.encodeToString(BossRush.serializer(), br))
        assertEquals(br.coinsEarned, back.coinsEarned)
    }

    @Test fun skillsAreTheFirstTwoCommon() {
        val br = BossRush.start(hero(10), null, null, emptySet())
        assertEquals(2, br.skills.size)
        val t = br.useSkill(0, SeededDice(1u))
        assertTrue(t.acted)
        assertTrue(t.log.isNotEmpty())
    }
}
