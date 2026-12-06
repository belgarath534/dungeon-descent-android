package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports DailyDealsTests, FamiliarTests and FamiliarHelpTests. */
class DealsFamiliarTest {
    private fun hero() = PlayerCharacter.create("T", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)

    @Test fun theDaysDealsAreFixedForTheDayAndChange() {
        val a = DailyDeals.today(DailyDeals.Shop.coins, "2026-12-03")
        assertEquals(3, a.size)
        assertEquals(DailyDeals.today(DailyDeals.Shop.coins, "2026-12-03"), a, "the same all day, for everyone")
        assertEquals(3, a.map { it.id }.toSet().size, "three different deals")
        val week = (1..7).map { DailyDeals.today(DailyDeals.Shop.coins, "2026-12-0$it").map { d -> d.id } }
        assertTrue(week.toSet().size > 1, "they change from day to day")
        assertEquals(3, DailyDeals.today(DailyDeals.Shop.endless, "2026-12-03").size)
        assertEquals(177670u, DailyDeals.hash("a"))
        // The web picks these for December 3, 2026.
        assertEquals(listOf("d-cu-potions", "d-cu-vigor", "d-cu-focus"), DailyDeals.today(DailyDeals.Shop.coins, "2026-12-03").map { it.id })
        assertEquals(listOf("d-afk-ward", "d-afk-whetstone", "d-afk-potions"), DailyDeals.today(DailyDeals.Shop.endless, "2026-12-03").map { it.id })
    }

    @Test fun buyingADealForTheNextRun() {
        val store = MemoryStore()
        val wallet = Wallet(store)
        store.setItem("dd_mystery_coins", "20")
        val day = "2026-12-03"
        val deal = DailyDeals.today(DailyDeals.Shop.coins, day).first { !it.now }
        assertTrue(DailyDeals.buy(deal, DailyDeals.Shop.coins, store, wallet, day).second)
        assertEquals(20 - deal.cost, CoinShop.coins(store))
        assertFalse(DailyDeals.buy(deal, DailyDeals.Shop.coins, store, wallet, day).second, "once a day")
        assertEquals(listOf(deal.id), DailyDeals.pending(DailyDeals.Shop.coins, store))
        val r = Run(hero())
        val before = listOf(r.atkBonus, r.maxHp, r.maxSp, r.inventory.size, r.gold)
        assertEquals(1, DailyDeals.applyDungeon(store, r, wallet).size)
        assertNotEquals(before, listOf(r.atkBonus, r.maxHp, r.maxSp, r.inventory.size, r.gold), "the boost was given")
        assertTrue(DailyDeals.pending(DailyDeals.Shop.coins, store).isEmpty(), "used up")
        assertTrue(DailyDeals.applyDungeon(store, r, wallet).isEmpty(), "only once")
    }

    @Test fun dealsGivenAtOnce() {
        val store = MemoryStore()
        val wallet = Wallet(store)
        store.setItem("dd_mystery_coins", "50")
        for (day in (1..28).map { "2026-11-%02d".format(it) }) {
            for (deal in DailyDeals.today(DailyDeals.Shop.coins, day)) if (deal.now) DailyDeals.buy(deal, DailyDeals.Shop.coins, store, wallet, day)
        }
        assertTrue(wallet.rubies > 0 || CustomSpirits.fragments(store) > 0 || GlobalInventory(store).items.any { it.type == "enchanted-tome" })
    }

    @Test fun endlessDealsAndUpgrades() {
        val store = MemoryStore()
        val save = AFKSave.load(store)
        save.totalPoints = 1000
        save.save(store)
        val day = "2026-12-03"
        val deals = DailyDeals.today(DailyDeals.Shop.endless, day)
        for (d in deals) assertTrue(DailyDeals.buy(d, DailyDeals.Shop.endless, store, Wallet(store), day).second)
        assertEquals(1000 - deals.sumOf { it.cost }, AFKSave.load(store).totalPoints)
        val u = AFKSave.load(store)
        u.upgrades = mapOf("afk-heavy-hands" to 2, "afk-plating" to 1, "afk-point-sense" to 3)
        val plain = AFKRun.start(hero(), 0, AFKSave(), null, null)
        val run = AFKRun.start(hero(), 0, u, null, null)
        assertEquals(plain.atk + 16, run.atk)
        assertEquals(plain.def + 3, run.def)
        assertEquals(1.3, run.pointsMult ?: 1.0, 0.001)
        assertEquals(deals.size, DailyDeals.applyEndless(store, run).size)
        assertTrue(DailyDeals.pending(DailyDeals.Shop.endless, store).isEmpty())
    }

    @Test fun bondLevelsTitlesAndSpecies() {
        val store = MemoryStore(mapOf("dd_familiar" to """{"speciesId":"raven","bond":0,"name":""}"""))
        val book = AchievementBook(store, Wallet(store))
        var f = Familiar.load(store)
        assertEquals("raven", f.startingSpeciesId, "older saves get their starting species")
        assertEquals("your Raven", f.displayName)
        assertNull(Familiar.gainBond(29, store, book))
        assertEquals("your Raven grows closer to you. Bond level 2.", Familiar.gainBond(1, store, book))
        assertEquals(2.0, book.stat("familiarBondLevel"))
        Familiar.gainBond(120, store, book)
        f = Familiar.load(store)
        assertEquals(6, f.level)
        assertEquals("the Bonded", f.title)
        assertEquals("🐦‍⬛ ✦ Lv.6", f.menuBadge)
        assertFalse(Familiar.choose("imp", store, book), "locked")
        store.setItem("dd_trophies", "100")
        assertTrue(Familiar.choose("imp", store, book))
        Familiar.rename("  Pip  ", store)
        assertEquals("Pip", Familiar.load(store).displayName)
        assertTrue(Familiar.choose("raven", store, book), "the starting species is always open")
    }

    @Test fun newPlayersGetOne() {
        val store = MemoryStore()
        val f = Familiar.load(store, SeededDice(4u))
        assertEquals(0, f.bond)
        assertEquals(f.speciesId, Familiar.load(store).speciesId, "saved")
    }

    private fun helpHero(): Run {
        val r = Run(PlayerCharacter.create("F", "Warrior", "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER))
        r.maxHp = 200; r.hp = 100; r.maxSp = 50; r.sp = 10; r.floor = 4
        return r
    }
    private fun pet(id: String, bond: Int = 0) = Familiar.State(id, id, bond, "")

    @Test fun eachFamiliarHelps() {
        var r = helpHero()
        assertNotNull(Familiar.afterWin(r, pet("raven")))
        assertEquals(13, r.sp)
        r = helpHero()
        Familiar.afterWin(r, pet("wisp"))
        assertEquals(104, r.hp)
        r = helpHero()
        assertEquals(7, Familiar.afterWin(r, pet("imp"))?.second)
        r = helpHero()
        Familiar.afterWin(r, pet("cat"))
        assertTrue(r.hp > 100)
        assertTrue(r.sp > 10)
    }

    @Test fun aStrongerBondHelpsMore() {
        val a = helpHero(); val b = helpHero()
        Familiar.afterWin(a, pet("raven"))
        Familiar.afterWin(b, pet("raven", 30 * 9))
        assertTrue(b.sp > a.sp)
    }

    @Test fun nothingWhenAlreadyFull() {
        val r = helpHero()
        r.sp = r.maxSp
        assertNull(Familiar.afterWin(r, pet("raven")))
    }
}
