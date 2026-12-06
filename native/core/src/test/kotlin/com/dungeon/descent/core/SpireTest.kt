package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports SpireTests, the Ascension tests of SpireBeyondTests, and DailyDescentTests. */
class SpireTest {
    private fun climber() = PlayerCharacter.create("S", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)

    @Test fun bossesAppearAndRestFloorsBetween() {
        assertTrue(Spire.boss(10))
        assertFalse(Spire.isRest(10))
        assertTrue(Spire.isRest(20))
        assertFalse(Spire.isRest(1800))
        val store = MemoryStore(); val w = Wallet(store)
        val r = Spire.start(climber(), store, w)
        assertEquals(1, r.floor)
        assertEquals(120 + 150, r.maxHp)
        r.floor = 10
        Spire.enter(r, store, w, SeededDice(1u))
        assertEquals("The Gate Warden", r.enemy?.name)
        assertTrue(r.enemy!!.isBoss)
    }

    @Test fun climbSavesBestAndPaysOnce() {
        val store = MemoryStore(); val w = Wallet(store)
        val r = Spire.start(climber(), store, w)
        r.atk = 10_000
        val dice = SeededDice(4u)
        Spire.enter(r, store, w, dice)
        val before = w.gold
        Spire.turn(r, Spire.Action.attack, store, w, dice)
        assertTrue(r.cleared)
        assertEquals(4, w.gold - before)
        repeat(19) {
            Spire.next(r, store, w, dice)
            if (!r.cleared) Spire.turn(r, Spire.Action.attack, store, w, dice)
        }
        assertEquals(20, r.floor)
        assertTrue(r.cleared)
        assertEquals(20, Spire.bestFloor(store))
        val diamonds = w.diamonds
        val again = Spire.start(climber(), store, w)
        assertEquals(20, again.floor)
        repeat(20) { Spire.enter(again, store, w, dice) }
        assertEquals(diamonds, w.diamonds)
    }

    @Test fun timeEaterVictory() {
        val store = MemoryStore(); val w = Wallet(store)
        val r = Spire.start(climber(), store, w)
        r.floor = 1800
        r.atk = 100_000
        val dice = SeededDice(2u)
        Spire.enter(r, store, w, dice)
        assertEquals("The Time Eater", r.enemy?.name)
        Spire.turn(r, Spire.Action.attack, store, w, dice)
        assertTrue(r.won)
        assertTrue(CoinShop.coins(store) >= 25)
        assertEquals(0.25, Blacksmith.discount(store).pct)
    }

    @Test fun spireKillsGiveXPAndLevels() {
        val store = MemoryStore(); val w = Wallet(store)
        val ch = climber()
        ch.persistLevel = 3
        ch.extra["persistXp"] = JsonPrimitive(200)
        val r = Spire.start(ch, store, w)
        assertEquals(3, r.level)
        assertEquals(200, r.xp)
        val hp = r.maxHp
        r.floor = 10
        r.atk = 100_000
        val dice = SeededDice(5u)
        Spire.enter(r, store, w, dice)
        val lines = Spire.turn(r, Spire.Action.attack, store, w, dice)
        assertEquals(4, r.level)
        assertEquals(20, r.xp)
        assertEquals(hp + 25, r.maxHp)
        assertEquals(100_002, r.atk)
        assertTrue(lines.any { it.startsWith("⬆ LEVEL UP! Level 4.") })
        r.level = Progression.afkLevelCap
        assertEquals(emptyList(), Spire.gainXP(r, 99_999))
        assertEquals(Progression.afkLevelCap, r.level)
    }

    @Test fun deathSaves() {
        val store = MemoryStore(); val w = Wallet(store)
        val r = Spire.start(climber(), store, w)
        r.floor = 7; r.hp = 1; r.potions = 0; r.def = -1000
        val dice = SeededDice(3u)
        Spire.enter(r, store, w, dice)
        r.enemy!!.hp = 1_000_000
        Spire.turn(r, Spire.Action.defend, store, w, dice)
        assertTrue(r.dead)
        assertEquals(7, Spire.bestFloor(store))
    }

    @Test fun ascension() {
        val store = MemoryStore(); val wallet = Wallet(store)
        assertFalse(Spire.canAscend(store))
        Spire.saveBest(Spire.top, store)
        assertTrue(Spire.canAscend(store))
        assertTrue(Spire.beyondUnlocked(store))
        Spire.ascend(store)
        assertEquals(1, Spire.ascension(store))
        assertEquals(1, Spire.bestFloor(store), "climb again from floor 1")
        assertTrue(Spire.beyondUnlocked(store), "Beyond stays open")
        val a = Spire.start(climber(), store, wallet)
        val base = a.copy(ascension = null)
        a.floor = 7; base.floor = 7
        Spire.enter(a, store, wallet, SeededDice(5u))
        Spire.enter(base, store, wallet, SeededDice(5u))
        assertEquals(base.enemy!!.maxHp * 1.25, a.enemy!!.maxHp.toDouble(), 2.0)
    }

    @Test fun theTimeEaterUnbound() {
        val store = MemoryStore(); val wallet = Wallet(store)
        val r = Spire.start(climber(), store, wallet)
        r.ascension = 2
        r.floor = Spire.top
        r.hp = 1_000_000; r.maxHp = 1_000_000; r.atk = 50
        val dice = SeededDice(1u)
        Spire.enter(r, store, wallet, dice)
        assertEquals(Spire.unbound, r.enemy?.name)
        val lines = mutableListOf<String>()
        repeat(8) { lines += Spire.turn(r, Spire.Action.attack, store, wallet, dice) }
        assertTrue(lines.any { it.contains("rewinds") }, "it rewinds every fourth turn")
        r.enemy!!.hp = 1
        r.bossTurns = 0
        r.atk = 1_000_000
        Spire.turn(r, Spire.Action.attack, store, wallet, dice)
        assertTrue(r.won)
        assertTrue(Spire.isTimebreaker(store))
        assertEquals(2, Spire.bestAscension(store))
    }

    // Daily Descent

    private val utc: ZoneId = ZoneOffset.UTC
    private fun day(y: Int, m: Int, d: Int, hour: Int = 12) = LocalDateTime.of(y, m, d, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun thirtyDayCycleAndBonusGold() {
        assertEquals(30, DailyDescent.cycle.size)
        assertEquals(25, DailyDescent.reward(1).gold)
        assertEquals(700, DailyDescent.reward(30).gold)
        assertEquals(75, DailyDescent.reward(31).gold)
        assertEquals(125, DailyDescent.reward(61).gold)
        assertEquals(listOf("💰 55g", "✨ 5 Soul Fragments"), DailyDescent.reward(3).parts)
    }

    @Test fun claimStreakAndRewards() {
        val store = MemoryStore(); val w = Wallet(store)
        assertEquals(1, DailyDescent.claim(store, w, day(2026, 10, 1), utc)?.day)
        assertNull(DailyDescent.claim(store, w, day(2026, 10, 1, 23), utc))
        assertTrue(DailyDescent.status(store, day(2026, 10, 1), utc).claimed)
        assertEquals(2, DailyDescent.claim(store, w, day(2026, 10, 2, 0), utc)?.day)
        assertEquals(65, w.gold)
        assertEquals(listOf("Health Potion"), GlobalInventory(store).items.map { it.name })
        DailyDescent.claim(store, w, day(2026, 10, 3), utc)
        assertEquals("5", store.getItem("dd_soul_fragments"))
        DailyDescent.claim(store, w, day(2026, 10, 4), utc)
        DailyDescent.claim(store, w, day(2026, 10, 5), utc)
        assertEquals(1, CoinShop.coins(store))
        val st = DailyDescent.state(store)
        assertEquals(5, st.streak)
        assertEquals("2026-10-5", st.lastClaim)
        assertEquals(5, st.totalDays)
        assertEquals("""{"streak":5,"lastClaim":"2026-10-5","totalDays":5}""", store.getItem("dd_daily_descent"))
    }

    @Test fun missingADayStartsOver() {
        val store = MemoryStore(mapOf("dd_daily_descent" to """{"streak":12,"lastClaim":"2026-9-28","totalDays":40}"""))
        val w = Wallet(store)
        assertEquals(13, DailyDescent.status(store, day(2026, 9, 29), utc).next.day)
        assertEquals(1, DailyDescent.status(store, day(2026, 9, 30), utc).next.day)
        assertEquals(1, DailyDescent.claim(store, w, day(2026, 9, 30), utc)?.day)
        assertEquals(41, DailyDescent.state(store).totalDays)
    }
}
