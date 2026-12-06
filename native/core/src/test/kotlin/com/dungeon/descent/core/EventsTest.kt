package com.dungeon.descent.core

import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val utc = ZoneOffset.UTC
private fun day(y: Int, m: Int, d: Int, hour: Int = 12) = LocalDateTime.of(y, m, d, hour, 0).toInstant(utc).toEpochMilli()
private fun active(y: Int, m: Int, d: Int) = Events.active(day(y, m, d), utc)
private fun newRun(event: String? = null) =
    Run(PlayerCharacter.create("E", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)).also { it.event = event }
private fun goblin() = Enemy(name = "Goblin", icon = "👺", hp = 40, maxHp = 40, atk = 4..8, gold = 2..4)

/** Ports EventTests, FestivalTests (the parts before Combat), CoinShopTests, the Titles test and TrueEndingTests. */
class EventsTest {
    @Test fun calendar() {
        assertEquals("halloween", active(2026, 10, 26))
        assertEquals("muertos", active(2026, 11, 2))
        assertEquals("christmas", active(2026, 12, 3))
        assertEquals("thanksgiving", active(2026, 11, 24))
        assertEquals("easter", active(2026, 4, 5))
        assertEquals(3, Events.easter(2027).monthValue)
        assertEquals(28, Events.easter(2027).dayOfMonth)
        assertEquals("friday13", active(2026, 3, 13))
        assertEquals("july4", active(2026, 7, 4))
        assertEquals(5, Events.daysLeft("halloween", day(2026, 10, 26), utc))
        assertEquals(36, Events.daysUntil("christmas", day(2026, 10, 26), utc))
        assertTrue(Events.bannerLines(day(2026, 10, 26), utc).isNotEmpty())
        // Noon on Oct 26: Halloween ends at midnight starting Nov 3, 7 days and 12 hours away.
        assertEquals(7 * 24 + 12, Events.hoursRemaining(day(2026, 10, 26), utc))
    }

    @Test fun dataAndEnemies() {
        assertEquals(25, Events.list.size)
        assertEquals(11, Events.enemies("halloween").size) // the Pumpkin King is a boss
        assertEquals(5, Events.shop("demonCoins").size)
    }

    @Test fun seasonalEnemiesReplaceAFifth() {
        val r = newRun("halloween")
        val dice = SeededDice(3u)
        var n = 0
        repeat(200) { if (Events.seasonalEnemy(r, dice) != null) n++ }
        assertTrue(n in 20..70, "$n")
        assertNull(Events.seasonalEnemy(newRun(null), dice))
    }

    @Test fun shopAndNextRun() {
        val store = MemoryStore()
        val w = Wallet(store)
        Events.addCurrency("demonCoins", 40, store)
        val revival = Events.shop("demonCoins").first { it.id == "demon-revival" }
        val brew = Events.shop("demonCoins").first { it.id == "halloween-potion" }
        assertNotNull(Events.buy(revival, "demonCoins", store, w))
        assertNotNull(Events.buy(brew, "demonCoins", store, w))
        assertNull(Events.buy(revival, "demonCoins", store, w)) // 2 left
        assertEquals(2, Events.currency("demonCoins", store))
        val r = newRun()
        val lives = r.lives
        assertEquals(2, Events.applyNextRun(r, store).size)
        assertEquals(lives + 1, r.lives)
        assertTrue(r.inventory.any { it.name == "Pumpkin Brew" })
        assertTrue(Events.applyNextRun(r, store).isEmpty())
    }

    @Test fun cursedModifierAndOldSaves() {
        val store = MemoryStore(mapOf("dd_run_modifiers" to "0"))
        val w = Wallet(store)
        Events.saveNextRun(Events.NextRun(cursedModifier = true), store)
        val r = newRun()
        val d = SeededDice(1u)
        assertNull(RunModifiers.start(r, store, w, d), "modifiers are off")
        Events.applyNextRun(r, store)
        assertNotNull(RunModifiers.start(r, store, w, d))
        assertFalse(Events.comingSoon("cursed-run-mod"))
        store.setItem("dd_event_next_run", """{"bonusLives":1,"xpMult":1,"xpFloors":0,"spiritBoost":false,"sparkler":false,"luckKills":0,"items":[]}""")
        assertEquals(1, Events.nextRun(store).bonusLives)
        assertEquals(10, SeasonalItems.all.size)
    }

    @Test fun datedFestivals() {
        assertEquals("muertos", active(2026, 11, 1))
        assertEquals("mexico", active(2026, 9, 15))
        assertEquals("mexico", active(2026, 9, 16))
        assertEquals("newyear", active(2026, 12, 31))
        assertEquals("newyear", active(2027, 1, 1))
        assertEquals("lunar", active(2027, 2, 6))
        assertEquals("lunar", active(2027, 2, 8))
        assertEquals("chaos", active(2027, 4, 1))
        assertEquals("longestnight", active(2026, 12, 21))
        assertEquals("brazil", active(2026, 9, 7))
        assertEquals("nightmarket", active(2027, 3, 6))
        for (id in Festival.ids) assertNotNull(Events.bonuses(id), id)
        assertEquals("marigolds", Events.bonuses("muertos")?.currency?.key)
        assertEquals(5, Events.shop("marigolds").size)
        assertEquals(4, Events.enemies("muertos").size)
        assertTrue(Festival.isNight("longestnight"))
        assertFalse(Festival.isNight("christmas"))
    }

    @Test fun monthlyFestivals() {
        val ecl = Festival.eclipseDay(2027, 4)
        assertEquals("eclipse", Events.active(day(2027, 4, ecl, hour = 19), utc))
        val mig = Festival.migrationDay(2027, 4)
        assertEquals("migration", active(2027, 4, mig))
        assertNotEquals(ecl, mig)
        val pool = Festival.migrants(newRun("migration"))
        assertTrue(pool.isNotEmpty())
        assertFalse(pool.any { p -> Bestiary.crypt.t1.any { it.name == p.name } && p.desc?.contains("Crypt") == true })
        assertTrue(pool.all { it.mechanics["migrant"].isTruthy() })
        assertEquals(0.25, Festival.merchantChance(newRun("nightmarket"), 0.06))
        assertEquals(0.06, Festival.merchantChance(newRun(null), 0.06))
    }

    @Test fun grito() {
        val r = newRun("mexico").also { it.inCombat = true; it.enemy = goblin() }
        val before = r.totalAtkBonus
        assertTrue(Festival.grito(r).contains("VIVA"))
        assertTrue(r.totalAtkBonus > before)
        assertEquals(3, r.fight.buffTurns)
        assertTrue(Festival.grito(r).contains("already"))
        val n = newRun(null).also { it.inCombat = true; it.enemy = goblin() }
        assertEquals("", Festival.grito(n))
    }

    @Test fun eaglesCry() {
        val r = newRun("july4").also { it.inCombat = true; it.enemy = goblin() }
        assertTrue(Festival.eaglesCry(r).startsWith("🦅"))
        assertEquals(3, r.fight.softenHits)
        assertEquals("Eagle's Cry is already active.", Festival.eaglesCry(r))
    }

    @Test fun ghostAllyEnvelopesAndChaos() {
        val store = MemoryStore(mapOf("dd_graveyard" to """[{"name":"Old Brom","cls":"Warrior","level":4}]"""))
        val r = newRun("muertos")
        r.festivalGhost = Festival.ghost(store, SeededDice(3u))
        assertEquals("ghost of Old Brom", r.festivalGhost?.name)
        assertEquals(7..15, r.festivalGhost?.atk)
        r.enemy = goblin()
        val log = mutableListOf<String>()
        Festival.combatStart(r, log)
        assertNotNull(r.fight.ally)
        assertTrue(log.any { it.contains("Old Brom the Warrior") })

        val l = newRun("lunar")
        val got = (0 until 200).any { s -> Festival.onKill(l, goblin(), SeededDice(s.toULong())).note.contains("🧧") }
        assertTrue(got)
        val m = newRun("migration")
        val migrant = goblin().also { it.setMechanic("migrant", kotlinx.serialization.json.JsonPrimitive(true)) }
        assertEquals(15, Festival.onKill(m, migrant, SeededDice(1u)).xp)

        val c = newRun("chaos").also { it.enemy = goblin() }
        val cl = mutableListOf<String>()
        Festival.combatStart(c, cl)
        assertTrue(cl.any { it.startsWith("🃏 Chaos Day") })
        assertEquals("Remembered", Titles.seasonal["muertos-title"])
    }
}

class CoinShopTest {
    @Test fun buyingSpendsCoinsAndKeepsTheRaidSaveInStep() {
        val store = MemoryStore(mapOf("dd_mystery_coins" to "12", "dd_raid" to """{"mysteryCoins":30}"""))
        assertEquals(30, CoinShop.coins(store))
        assertEquals("30", store.getItem("dd_mystery_coins"))
        val hp = CoinShop.upgrades.first { it.id == "cu-hp-boost" }
        assertTrue(CoinShop.buy(hp, store))
        assertFalse(CoinShop.buy(hp, store))
        assertEquals(15, CoinShop.coins(store))
        assertEquals(15, RaidSave.coins(store))
        assertEquals(setOf("cu-hp-boost"), CoinShop.owned(store))
        assertFalse(CoinShop.buy(CoinShop.upgrades.first { it.id == "cu-void-touched" }, store))
        assertEquals(45, CoinShop.upgrades.size)
    }

    @Test fun upgradesApplyAtRunStart() {
        val r = newRun()
        val hp = r.maxHp; val def = r.defBonus; val gold = r.gold
        CoinShop.apply(setOf("cu-hp-boost", "cu-iron-skin", "cu-starting-gold", "cu-alchemist-gift", "cu-trapper",
            "cu-gamblers-spirit", "cu-void-touched", "cu-second-wind"), r, LoadedDice(), Wallet(MemoryStore()))
        assertEquals(hp + 10, r.maxHp)
        assertEquals(def + 2, r.defBonus)
        assertEquals(gold + 15, r.gold)
        assertEquals(2, r.inventory.count { it.type == "potion" })
        assertTrue(r.inventory.any { it.type == "soul-trap" })
        assertTrue(r.inventory.any { it.type == "gamblers-spirit" })
        assertTrue(r.inventory.any { it.name == "Void Shard" })
        assertTrue(r.secondWind)
    }

    @Test fun masteryRanks() {
        assertEquals(listOf(50, 83, 122, 167), (0..3).map { CoinShop.rankCost(it) })
        val store = MemoryStore(mapOf("dd_mystery_coins" to "140"))
        val vigor = CoinShop.masteries.first()
        assertTrue(CoinShop.buyRank(vigor, store))
        assertTrue(CoinShop.buyRank(vigor, store))
        assertFalse(CoinShop.buyRank(vigor, store))
        assertEquals(7, CoinShop.coins(store))
        val r = newRun(); val hp = r.maxHp
        CoinShop.applyMastery(store, r)
        assertEquals(hp + 10, r.maxHp)
    }

    @Test fun titles() {
        val store = MemoryStore(mapOf("dd_mystery_coins" to "12"))
        assertEquals("Wanderer", Titles.current(store))
        assertTrue(Titles.select("Undying", store), "free")
        assertFalse(Titles.select("Ancient", store), "not bought")
        assertTrue(Titles.buy("Ancient", store))
        assertEquals(2, CoinShop.coins(store))
        assertEquals("Ancient", Titles.current(store))
        assertFalse(Titles.buy("Ember", store), "can't afford")
        assertEquals("Beloved", Titles.grantSeasonal("val-title", store))
        assertTrue(Titles.listed(store).any { it.first == "Beloved" })
        assertTrue(Titles.select("Beloved", store))
    }

    @Test fun gambler() {
        assertEquals(100, Gambler.change(100, true))
        assertEquals(-50, Gambler.change(100, false))
    }

    @Test fun trueEndingPlaysOnceAfterAllEight() {
        val store = MemoryStore()
        for (d in TrueEnding.dungeons.dropLast(1)) assertFalse(TrueEnding.record(d, store))
        assertFalse(TrueEnding.record("The Shadow World", store))
        assertTrue(TrueEnding.record(TrueEnding.dungeons.last(), store))
        TrueEnding.markSeen(store)
        assertFalse(TrueEnding.record("Crypt of Malachar", store))
        TrueEnding.reset(store)
        assertTrue(TrueEnding.record("Crypt of Malachar", store))
    }
}
