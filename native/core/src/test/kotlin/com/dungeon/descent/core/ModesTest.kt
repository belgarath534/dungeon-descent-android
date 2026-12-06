package com.dungeon.descent.core

import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val utc = ZoneOffset.UTC
private fun day(y: Int, m: Int, d: Int) = LocalDateTime.of(y, m, d, 12, 0).toInstant(utc).toEpochMilli()
private fun hero(cls: String = "Warrior", d: Difficulty = Difficulty.WANDERER, runMode: String = "classic") =
    PlayerCharacter.create("H", cls, "Human", "Thief", "Crypt of Malachar", d, runMode = runMode)

/** Ports ChallengeTests, DailyChallengeTests, RunModifierTests, LegacyTests, SanityTests and the Quake test. */
class ModesTest {
    @Test fun dailyMatchesWeb() {
        val a = Challenges.daily(day(2026, 10, 28), utc)
        assertEquals("The Hollow", a.dungeon)
        assertEquals(listOf("triple-gold", "double-hp"), a.mods.map { it.id })
        assertEquals("dd_daily_20261028", a.key)
        val b = Challenges.daily(day(2026, 12, 25), utc)
        assertEquals("The Ashbound Wastes", b.dungeon)
        assertEquals(listOf("double-hp", "no-shop"), b.mods.map { it.id })
    }

    @Test fun everyGauntletDungeonExists() { for (d in Challenges.gauntlet) assertTrue(d in GameData.dungeons, d) }

    @Test fun challengeModifiers() {
        val r = Run(hero("Sentinel"))
        assertEquals(10, Challenges.bossFloor(r))
        r.dailyMods = listOf("double-hp", "early-boss")
        assertEquals(7, Challenges.bossFloor(r))
        val e = Enemy(name = "X", icon = "x", hp = 100, maxHp = 100, atk = 10..20, gold = 1..1, phase1Hp = 66)
        Challenges.shape(e, r)
        assertEquals(200, e.maxHp); assertEquals(132, e.phase1Hp)
        r.dailyMods = listOf("triple-gold", "lucky")
        assertEquals(45, Challenges.gold(10, r))
        assertEquals("4m 07s", Challenges.time(247.0))
        assertEquals(2405, Challenges.weeklyScore(4, 1, true))
    }

    @Test fun todaysChallengeUsesTheWebFormula() {
        // (2026 * 365 + 9 * 31 + 30) % 7 = 4 → Nightmare Day
        assertEquals("dc-nightmare", DailyChallenge.today(day(2026, 10, 30), utc).id)
        assertEquals("dc-speed", DailyChallenge.today(day(2026, 10, 31), utc).id)
        assertEquals("dc-glass", DailyChallenge.today(day(2026, 11, 3), utc).id)
    }

    @Test fun dailyChallengeOnlyAppliesWhenRegistered() {
        val store = MemoryStore()
        val w = Wallet(store)
        val now = day(2026, 11, 3)   // Glass Cannon
        val r = Run(hero())
        assertNull(DailyChallenge.start(r, store, w, now, utc))
        DailyChallenge.register(store, now, utc)
        assertTrue(DailyChallenge.isRegistered(store, now, utc))
        val full = r.maxHp
        assertNotNull(DailyChallenge.start(r, store, w, now, utc))
        assertEquals(full / 2, r.maxHp)
        assertEquals(2.0, DailyChallenge.attackMult(r))
        DailyChallenge.decline(store, now, utc)
        assertTrue(!DailyChallenge.isRegistered(store, now, utc))
    }

    @Test fun runModifiers() {
        val store = MemoryStore()
        val w = Wallet(store)
        val r = Run(hero("Sentinel"))
        RunModifiers.setEnabled(false, store)
        assertNull(RunModifiers.start(r, store, w, SeededDice(1u)))
        RunModifiers.setEnabled(true, store)
        val m = RunModifiers.start(r, store, w, LoadedDice(rolls = listOf(7)))
        assertEquals("blessed", m?.id)
        assertEquals(4, r.inventory.count { it.name == "Health Potion" })
        r.modifier = "frozen"
        assertEquals(7, RunModifiers.rooms(8, r))
        assertEquals(4, RunModifiers.rooms(4, r))
        assertEquals(1, RunModifiers.rooms(1, r), "the boss floor keeps its one room")
        r.modifier = "goldcurse"
        assertEquals(60, RunModifiers.potionCost(Item(name = "P", icon = "", type = "potion", desc = ""), 30, r))
    }

    @Test fun legacyCarriesLevelAndScalesByTier() {
        val ch = hero(runMode = "legacy")
        val r = Run(ch)
        r.level = 7
        r.unlockedSkills = listOf("a")
        assertNotNull(Legacy.cleared(ch, r))
        assertEquals(2, ch.dungeonTier)
        assertEquals(7, ch.persistLevel)
        val next = Run(ch)
        assertEquals(2, Legacy.start(next, ch).size)
        assertEquals(7, next.level)
        assertEquals(0, Progression.restore(next, emptyMap()))
        assertEquals(18, next.levelPoints)
        assertEquals(listOf("a"), next.unlockedSkills)
        val e = Enemy(name = "X", icon = "x", hp = 100, maxHp = 100, atk = 10..20, gold = 10..10)
        Legacy.shape(e, next)
        assertEquals(120, e.hp)
        assertEquals(11..22, e.atk)
        assertEquals(12, e.gold.first)
    }

    @Test fun classicNeverScales() {
        val ch = hero()
        val r = Run(ch)
        assertTrue(Legacy.start(r, ch).isEmpty())
        assertEquals(1, r.legacyTier)
    }

    @Test fun onlyInsaneHasSanity() {
        val r = Run(hero())
        assertTrue(Sanity.drain(r, 50).isEmpty())
        assertNull(r.sanity)
        assertNull(Sanity.encounter(r, SystemDice()))
    }

    @Test fun drainWarnsAndZeroEndsTheRun() {
        val r = Run(hero(d = Difficulty.INSANE))
        assertEquals(100, Sanity.value(r))
        assertTrue(Sanity.drain(r, 55).first().contains("50 percent"))
        assertEquals(45, r.sanity)
        assertEquals(0, Sanity.hit(r, 20).size)
        assertEquals(37, r.sanity)
        Sanity.restore(r, 100)
        assertEquals(100, r.sanity)
        Sanity.drain(r, 100)
        assertEquals(0, r.hp)
    }

    @Test fun quakeEveryThirdHitAndStoneMemory() {
        val r = Run(hero())
        r.equippedWeapon = Mountainbreaker.weapon
        r.enemy = Enemy(name = "Wall", icon = "x", hp = 9999, maxHp = 9999, atk = 1..1, gold = 1..1)
        r.inCombat = true
        val log = mutableListOf<String>()
        assertEquals(10, Mountainbreaker.onHit(r, 10, log))
        assertEquals(10, Mountainbreaker.onHit(r, 10, log))
        assertEquals(20, Mountainbreaker.onHit(r, 10, log))
        assertEquals(1, r.enemy?.stunTurns)
        repeat(50) { Mountainbreaker.onKill(r, log) }
        assertEquals(2, Mountainbreaker.memory(r.equippedWeapon))
        assertTrue(log.any { it.contains("Stone Memory +2") })
    }

    @Test fun prestigeStarsAndBossPower() {
        val ch = hero()
        assertEquals(0, Prestige.stars(ch))
        ch.extra["prestige"] = kotlinx.serialization.json.JsonPrimitive(3.0)
        assertEquals("H ★3", Prestige.label(ch))
        val r = Run(ch)
        val hp = r.maxHp
        assertEquals(1, Prestige.start(r, ch).size)
        assertEquals(jsRound(hp * 1.15), r.maxHp)
        assertEquals(12, Prestige.hit(r, 10))
        assertEquals(19.5, BossPower.hitsToKill(r))
        val boss = Enemy(name = "B", icon = "b", hp = 10, maxHp = 10, atk = 1..1, gold = 1..1, isBoss = true)
        val strong = BossPower.scaled(boss, r)
        assertTrue(strong.maxHp > 10)
        assertEquals(10, boss.maxHp, "the original is untouched")
        assertEquals(strong, BossPower.scaled(strong, r), "never twice")
    }
}
