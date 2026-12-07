package com.dungeon.descent.core

import kotlinx.serialization.json.JsonObject
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports the tests of Prestige.prestige, DailyChallenge.complete, the Time Descender, Corruption.bossPrize and CoinShop.applyEndless. */
class LeftoversTest {
    private val utc = ZoneOffset.UTC
    private fun day(y: Int, m: Int, d: Int) = LocalDateTime.of(y, m, d, 12, 0).toInstant(utc).toEpochMilli()

    @Test fun prestige() {
        val store = MemoryStore(); val wallet = Wallet(store)
        val ch = PlayerCharacter.create("Kai", "Warrior", "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER, runMode = "legacy")
        ch.persistLevel = 12
        assertNotNull(Prestige.blocker(ch))
        assertNull(Prestige.prestige(ch, wallet, store))
        ch.persistLevel = 25
        ch.dungeonTier = 4
        val r = Prestige.prestige(ch, wallet, store)!!
        assertEquals(1, r.stars)
        assertEquals(1000, r.gold)
        assertEquals(1, ch.persistLevel)
        assertEquals(1, ch.dungeonTier)
        assertEquals("Kai ★1", Prestige.label(ch))
        assertEquals(1000, wallet.gold)
        assertEquals("1", store.getItem("dd_mystery_coins"))
    }

    @Test fun prestigeClearsCarriedLevelsAndRunsInProgress() {
        val ch = PlayerCharacter.create("L", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER, runMode = "legacy")
        Progression.recordSpend(ch, Progression.Stat.STRENGTH)
        ch.persistLevel = 25
        ch.floor = 7
        ch.extra["carryLevel"] = numJson(25.0)
        ch.extra["midRunSave"] = JsonObject(emptyMap())
        Prestige.prestige(ch, Wallet(MemoryStore()), MemoryStore())
        assertTrue(Progression.savedSpend(ch).isEmpty())
        assertNull(ch.extra["carryLevel"])
        assertNull(ch.extra["midRunSave"])
        assertEquals(1, Run(ch).level)
        assertEquals(1, Run(ch).floor)
    }

    @Test fun blessedDayAndCompletion() {
        val store = MemoryStore()
        val w = Wallet(store)
        val blessed = day(2026, 11, 5)
        assertEquals("blessedDay", DailyChallenge.today(blessed, utc).effect)
        DailyChallenge.register(store, blessed, utc)
        val r = Run(PlayerCharacter.create("D", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        r.spirit = null
        r.inventory.clear()
        DailyChallenge.start(r, store, w, blessed, utc)
        assertEquals(30, r.gold)
        assertEquals(3, r.inventory.count { it.name == "Health Potion" })
        assertEquals("Blessed Day", DailyChallenge.complete(r, store, blessed, utc)?.name)
        assertNull(DailyChallenge.complete(r, store, blessed, utc), "once a day")
        assertEquals(1, CoinShop.coins(store))
        assertEquals(listOf(DailyChallenge.Past("2026-11-5", "Blessed Day", true)), DailyChallenge.history(store))
    }

    @Test fun timeDescender() {
        val r = Run(PlayerCharacter.create("W", "Sentinel", "Human", "Mercenary", "The Hollow", Difficulty.WANDERER))
        r.floor = 6
        val td = TimeDescender.encounter(r, LoadedDice(chances = listOf(true)))!!
        Combat.begin(r, td)
        assertTrue(r.timeDescenderMet)
        assertNull(TimeDescender.encounter(r, LoadedDice(chances = listOf(true))), "once a run")
        r.enemy = TimeDescender.clock
        r.defending = true
        assertEquals(14, TimeDescender.tick(r, LoadedDice(rolls = listOf(28))), "bracing halves the tick")
        TimeDescender.strike(r, heavy = true, defend = false, dice = LoadedDice(rolls = listOf(30), chances = listOf(false)))
        assertTrue(r.enemy!!.hp < 79)
        val store = MemoryStore()
        val d4 = SeededDice(1u)
        assertTrue(TimeDescender.victory(r, store, d4).second)
        assertTrue(TimeDescender.hasChronoArmor(r))
        assertFalse(TimeDescender.victory(r, store, d4).second, "Chrono Armor only once")
    }

    @Test fun deathMarchBossDropsALegendary() {
        val r = Run(PlayerCharacter.create("D", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        r.floor = 10
        assertNull(RunModifiers.bossPrize(r, SeededDice(1u)), "no prize without Death March")
        r.modifier = "deathmarch"
        val prize = RunModifiers.bossPrize(r, SeededDice(1u))!!
        assertTrue(prize.name.contains("Legendary") || prize.extra["rarity"].asString() == "legendary" || prize.desc.contains("Legendary"), prize.name)
        assertTrue(r.inventory.contains(prize))
    }

    @Test fun fullCorruptionLeavesALegendaryPrize() {
        val r = Run(PlayerCharacter.create("C", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        r.corruption = 60
        assertNull(Corruption.bossPrize(r, SeededDice(1u)))
        r.corruption = 100
        r.floor = 10
        val prize = Corruption.bossPrize(r, SeededDice(1u))!!
        assertTrue(prize.name.contains("Legendary") || prize.extra["rarity"].asString() == "legendary" || prize.desc.contains("Legendary"), prize.name)
        assertTrue(r.inventory.contains(prize))
    }

    @Test fun coinShopEndlessUpgrades() {
        val store = MemoryStore(mapOf("dd_coin_upgrades" to """{"cu-endless-vigor":true,"cu-endless-edge":true,"cu-endless-scholar":true}"""))
        val ch = PlayerCharacter.create("E", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        val plain = AFKRun.start(ch, 0, AFKSave(), null, null, 0.0)
        val run = AFKRun.start(ch, 0, AFKSave(), null, null, 0.0)
        CoinShop.applyEndless(store, run)
        assertEquals(plain.maxHp + 150, run.maxHp)
        assertEquals(run.maxHp, run.hp)
        assertEquals(plain.atk + 10, run.atk)
        assertEquals(1.15, run.pointsMult!!, 0.0001)
    }
}
