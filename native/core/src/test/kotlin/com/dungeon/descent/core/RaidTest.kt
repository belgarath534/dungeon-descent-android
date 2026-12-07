package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Ports RaidTests. */
class RaidTest {
    @Test fun wavesScaleAndTheLegionClosesWaveFive() {
        val ch = PlayerCharacter.create("Ivy", "Paladin", "Human", "Blacksmith", "Crypt of Malachar", Difficulty.WANDERER)
        ch.persistLevel = 60
        val dice = SeededDice(5u)
        val raid = Raid.start(ch, null, null, setOf("cu-raid-boost"), false, dice)
        assertEquals(5, raid.potions)
        assertTrue(raid.enemies.size in 5..7)
        var turns = 0
        var sawLegion = false
        while (!raid.done && turns < 5000) {
            turns += 1
            if (raid.wave == 5 && raid.enemies.lastOrNull()?.name == "The Undying Legion") sawLegion = true
            raid.fight(if (raid.hp < raid.maxHp / 3 && raid.potions > 0) Raid.Action.potion else Raid.Action.attack, dice)
        }
        assertTrue(raid.won)
        assertTrue(sawLegion)
        assertTrue(raid.gold > 0)

        val store = MemoryStore()
        assertEquals(1, RaidSave.recordWin(store, raid.gold))
        assertTrue(RaidSave.doneToday(store))
        RaidSave.recordWin(store, 0); RaidSave.recordWin(store, 0)
        assertEquals(2, RaidSave.recordWin(store, 0))
        assertEquals(4, RaidSave.totalWon(store))
    }

    @Test fun skillsWork() {
        val ch = PlayerCharacter.create("Ivy", "Wizard", "Human", "Blacksmith", "Crypt of Malachar", Difficulty.WANDERER)
        ch.persistLevel = 10
        val raid = Raid.start(ch, null, null, emptySet(), true, SeededDice(2u))
        assertTrue(raid.enemies.size in 5..10)
        assertEquals(3, raid.skills.size)
        assertTrue(raid.useSkill(0, SeededDice(3u)).acted)
        val back = GameJson.decodeFromString(Raid.serializer(), GameJson.encodeToString(Raid.serializer(), raid))
        assertEquals(raid.enemies, back.enemies)
    }
}
