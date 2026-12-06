package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Ports AchievementTests. */
class AchievementsTest {
    private fun newRun(diff: Difficulty = Difficulty.IRONBLOOD) =
        Run(PlayerCharacter.create("A", "Wizard", "Elf", "Thief", "Crypt of Malachar", diff))

    @Test fun allAchievementsLoadWithGameCenterIDs() {
        assertEquals(129, AchievementBook.all.size)
        assertEquals(100, AchievementBook.all.count { it.gcId != null })
    }

    @Test fun firstKillUnlocksFirstBloodWithItsReward() {
        val store = MemoryStore(); val w = Wallet(store); val b = AchievementBook(store, w)
        val got = mutableListOf<String>()
        b.onUnlock = { got += it.map { a -> a.id } }
        val shade = Enemy.spawn(Bestiary.crypt.t1[0], floor = 1, playerLevel = 1)
        b.record(GameEvent.EnemyKilled(shade, newRun()))
        assertEquals(listOf("ach-first-blood"), got)
        assertEquals(1.0, b.stat("totalKills"))
        assertEquals(50, w.gold)
        assertEquals("1", store.getItem("dd_trophies"))
        b.record(GameEvent.EnemyKilled(shade, newRun()))
        assertEquals(listOf("ach-first-blood"), got)
        // Saved as Swift saves it.
        assertEquals("""{"totalKills":2,"hollowShadeKills":2,"maxFloorReached":1}""", store.getItem("dd_ach_stats"))
    }

    @Test fun victoryStats() {
        val store = MemoryStore(); val b = AchievementBook(store, Wallet(store))
        b.record(GameEvent.RunWon(newRun(Difficulty.IRONBLOOD), diedThisRun = false, seconds = 300.0))
        assertEquals(1.0, b.stat("dungeonsComplete"))
        assertEquals(1.0, b.stat("ironbloodWins"))
        assertEquals(1.0, b.stat("cryptComplete"))
        assertEquals(1.0, b.stat("flawlessRuns"))
        assertEquals(1.0, b.stat("speedRuns"))
        assertEquals("""["Wizard"]""", store.getItem("dd_won_classes"))
        assertTrue("ach-dungeon-1" in b.unlockedIDs)
        assertTrue("ach-ironblood" in b.unlockedIDs)
    }

    @Test fun uniqueBossKillsCountEachBossOnce() {
        val store = MemoryStore(); val b = AchievementBook(store, Wallet(store))
        val boss = Enemy.spawnBoss(Bestiary.crypt.bosses[0], playerLevel = 1, playerMaxAtk = 10)
        b.record(GameEvent.EnemyKilled(boss, newRun()))
        b.record(GameEvent.EnemyKilled(boss, newRun()))
        assertEquals(1.0, b.stat("uniqueBossKills"))
    }

    @Test fun importedUnlocksArePaidOnce() {
        val store = MemoryStore(mapOf("dd_achievements" to """["ach-first-blood","ach-dungeon-1"]"""))
        val w = Wallet(store); val b = AchievementBook(store, w)
        b.payOutstandingRewards()
        assertEquals(100, w.gold)
        assertEquals(2, b.trophies)
        b.payOutstandingRewards()
        assertEquals(100, w.gold)
    }

    @Test fun storeAndGoldConditions() {
        val store = MemoryStore(mapOf("dd_total_sells" to "5"))
        val w = Wallet(store); val b = AchievementBook(store, w)
        w.addGold(1000)
        b.check()
        assertTrue("ach-merchant" in b.unlockedIDs)
        assertTrue("ach-gold-rich" in b.unlockedIDs)
    }
}
