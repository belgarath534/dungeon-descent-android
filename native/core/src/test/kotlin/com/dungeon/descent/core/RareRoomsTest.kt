package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RareRoomsTest {
    private fun freshRun() = Run(PlayerCharacter.create("R", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))

    @Test fun wishingWellCostsGoldAndGrantsAWish() {
        val wallet = Wallet(MemoryStore())
        val r = freshRun()
        r.gold = 0
        assertTrue(RareRooms.choose(RareRooms.wellId, 0, r, LoadedDice(listOf(2)), wallet)!!.retry)
        wallet.addGold(100); r.gold = 100
        val atk = r.atkBonus
        RareRooms.choose(RareRooms.wellId, 0, r, LoadedDice(listOf(0)), wallet)
        assertEquals(75, r.gold)
        assertEquals(atk + 3, r.atkBonus)
        RareRooms.choose(RareRooms.wellId, 0, r, LoadedDice(listOf(2)), wallet)
        val coin = r.inventory.first { it.type == "wishing-coin" }
        r.hp = 1
        assertTrue(RareRooms.use(r, coin)!!.used)
        assertEquals(r.maxHp, r.hp)
    }

    @Test fun sheetMusicPutsAnEnemyToSleep() {
        val wallet = Wallet(MemoryStore())
        val r = freshRun()
        RareRooms.choose(RareRooms.musicId, 1, r, LoadedDice(), wallet)
        val music = r.inventory.first { it.type == "sheet-music" }
        assertFalse(RareRooms.use(r, music)!!.used)
        r.inCombat = true
        r.enemy = Enemy(name = "Rat", icon = "x", hp = 30, maxHp = 30, atk = 5..5, gold = 1..1)
        RareRooms.use(r, music)
        assertEquals(2, r.enemy?.stunTurns)
        assertNotNull(RareRooms.choose(RareRooms.musicId, 0, r, LoadedDice(listOf(2)), wallet)!!.enemy)
        assertEquals(null, RareRooms.choose("other", 0, r, LoadedDice(), wallet))
    }
}
