package com.dungeon.descent.core

import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports the tests of VoiceCommands, DevTools, the Independence Tournament, SpeechText, Soundtrack, CloudSync and the Advent Calendar. */
class SmallSystemsTest {
    private val zone = ZoneId.systemDefault()
    private fun at(y: Int, m: Int, d: Int) = LocalDateTime.of(y, m, d, 12, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun voiceCommands() {
        val opts = listOf(VoiceCommands.Option("revive Mortarion", "revive:p2"), VoiceCommands.Option("protect Mortarion", "protect:p2"),
            VoiceCommands.Option("fireball", "skill:fireball")) + VoiceCommands.basics
        assertEquals("attack", VoiceCommands.match("Attack!", opts))
        assertEquals("heavy", VoiceCommands.match("heavy attack", opts))
        assertEquals("revive:p2", VoiceCommands.match("please revive mortarion", opts))
        assertEquals("protect:p2", VoiceCommands.match("Protect Mortarion now", opts))
        assertEquals("skill:fireball", VoiceCommands.match("cast fireball", opts))
        assertEquals("potion", VoiceCommands.match("drink a potion", opts))
        assertEquals("defend", VoiceCommands.match("block", opts))
        assertNull(VoiceCommands.match("banana", opts))
        assertNull(VoiceCommands.match("", opts))
    }

    @Test fun devPasswordAndChange() {
        val store = MemoryStore()
        assertEquals("67", DevTools.password(store))
        assertEquals("Password must be at least 2 characters.", DevTools.changePassword("a", "a", store))
        assertEquals("Passwords do not match.", DevTools.changePassword("abc", "abd", store))
        assertNull(DevTools.changePassword("abc", "abc", store))
        assertEquals("abc", DevTools.password(store))
    }

    @Test fun devUnlockAllAndReset() {
        val store = MemoryStore()
        val roster = CharacterRoster(store)
        DevTools.unlockAll(store)
        assertEquals(GameData.dungeons, roster.unlockedDungeons())
        DevTools.resetUnlocks(store)
        store.removeItem("dd_infernal_unlocked")
        store.removeItem("dd_abyssal_unlocked")
        assertEquals(listOf(GameData.dungeons[0]), roster.unlockedDungeons())
    }

    @Test fun devGunsAndParts() {
        val store = MemoryStore()
        DevTools.unlockAllGuns(store)
        assertEquals(Guns.all.size, Guns.owned(store).size)
        DevTools.giveAllGunParts(store)
        assertTrue(Guns.parts.all { Guns.partCounts(store)[it.id] == 99 })
    }

    @Test fun independenceTournamentOncePerYear() {
        val store = MemoryStore()
        val w = Wallet(store)
        val july = at(2026, 7, 3)
        assertNull(IndependenceTournament.start(1, store, LoadedDice(listOf(0)), 0L))
        val d = LoadedDice(listOf(0))
        assertNotNull(IndependenceTournament.start(1, store, d, july))
        assertEquals(600, IndependenceTournament.state(store).target)
        repeat(23) { assertNull(IndependenceTournament.kill(store, w, july)) }
        assertNotNull(IndependenceTournament.kill(store, w, july))
        assertEquals(500, w.gold)
        assertEquals("5", store.getItem("dd_trophies"))
        assertNull(IndependenceTournament.start(1, store, LoadedDice(listOf(0)), july))
    }

    @Test fun numbersAreSpelledTheWayPeopleSayThem() {
        val cases = listOf(
            "Floor 21" to "Floor twenty one",
            "You have 3,082 gold." to "You have three thousand eighty two gold.",
            "3082" to "three thousand eighty two",
            "Floors 21 through 29" to "Floors twenty one through twenty nine",
            "40% off" to "forty percent off",
            "the 2nd and 23rd floor" to "the second and twenty third floor",
            "HP 0 of 1,000,000" to "HP zero of one million",
            "x1.5 damage" to "x one point five damage",
            "Floor 1800" to "Floor one thousand eight hundred",
            "Level 10, -5 HP" to "Level ten, minus five HP",
            "Wave 105" to "Wave one hundred five",
            "Lv5 Monk" to "Lv five Monk",
            "Deals 20-35 damage" to "Deals twenty to thirty five damage",
            "No numbers here." to "No numbers here.",
            "defeated! +95g." to "defeated! +ninety five gold.",
            "Sell for 1,200g" to "Sell for one thousand two hundred gold",
            "5 gold, 3gems" to "five gold, three gems",
        )
        for ((raw, said) in cases) assertEquals(said, SpeechText.spellNumbers(raw), raw)
    }

    @Test fun tracksMatchTheWebVersion() {
        assertEquals("floor1", Soundtrack.exploreTrack("Crypt of Malachar", 1))
        assertEquals("floor3", Soundtrack.exploreTrack("Crypt of Malachar", 6))
        assertEquals("frost2", Soundtrack.exploreTrack("Frosthold Abyss", 5))
        assertEquals("hollow1", Soundtrack.exploreTrack("The Hollow", 8))
        assertEquals("abyssal-boss", Soundtrack.bossTrack("The Abyssal Deep"))
        assertEquals("ash-battle", Soundtrack.battleTrack("The Ashbound Wastes"))
        assertEquals("nightmare", Soundtrack.ambientKey("The Hollow", Difficulty.NIGHTMARE))
        assertEquals("sfx-enemy-horror", Soundtrack.enemyCue("The Hollow", false))
        assertEquals("skyruins1", Soundtrack.exploreTrack(SkyRuins.name, 2))
        assertEquals("skyruins-boss", Soundtrack.exploreTrack(SkyRuins.name, 10))
    }

    @Test fun everyTrackTheGameAsksForHasAFile() {
        for (d in GameData.dungeons) {
            for (f in 1..10) assertNotNull(Soundtrack.fileForTrack(Soundtrack.exploreTrack(d, f)), "$d $f")
            assertNotNull(Soundtrack.fileForTrack(Soundtrack.battleTrack(d)), d)
            assertNotNull(Soundtrack.fileForAmbient(Soundtrack.ambientKey(d, Difficulty.WANDERER)), d)
        }
        assertNotNull(Soundtrack.fileForTrack("menu"))
    }

    @Test fun bossMusicByPhase() {
        assertEquals("abyssal-boss-p2", Soundtrack.bossTrack("The Abyssal Deep", 2))
        assertEquals("abyssal-boss-p3", Soundtrack.bossTrack("The Abyssal Deep", 3))
        assertEquals("boss", Soundtrack.bossTrack("Crypt of Malachar", 3))
        for (t in listOf("abyssal-boss-p2", "abyssal-boss-p3", "raid-victory", "battle")) assertNotNull(Soundtrack.fileForTrack(t), t)
    }

    @Test fun cloudSyncDecisions() {
        assertEquals(CloudSync.Decision.pull, CloudSync.decide(200.0, 100.0, 50.0))
        assertEquals(CloudSync.Decision.ask, CloudSync.decide(200.0, 100.0, 150.0))
        assertEquals(CloudSync.Decision.push, CloudSync.decide(100.0, 100.0, 150.0))
        assertEquals(CloudSync.Decision.nothing, CloudSync.decide(100.0, 100.0, 90.0))
        assertEquals(CloudSync.Decision.ask, CloudSync.decide(100.0, 0.0, 5.0))
        assertEquals(CloudSync.Decision.pull, CloudSync.decide(100.0, 0.0, 0.0))
        assertEquals(CloudSync.Decision.push, CloudSync.decide(0.0, 0.0, 5.0))
    }

    @Test fun whatTravels() {
        val snap = mapOf("dd_chars" to "[]", "dd_global_gold" to "5", "dd_lang" to "pt-BR", "dd_sync_last" to "1", "swift_x" to "1")
        assertEquals(setOf("dd_chars", "dd_global_gold"), CloudSync.full(snap).keys)
        val s = CloudSync.encode(CloudSync.full(snap))!!
        assertEquals("""{"dd_chars":"[]","dd_global_gold":"5"}""", s)
        assertEquals(mapOf("dd_chars" to "[]", "dd_global_gold" to "5"), CloudSync.decode(s))
        assertTrue(CloudSync.synced("dd_total_playtime"))
        assertFalse(CloudSync.progress("dd_total_playtime"))
        assertTrue(CloudSync.progress("dd_chars"))
        assertFalse(CloudSync.progress("dd_sync_last"))
    }

    @Test fun adventDoorsOpenOnTheirDayAndStayOpenUntilTheEnd() {
        val store = MemoryStore()
        assertFalse(Advent.isOn(store, at(2026, 11, 30)))
        assertTrue(Advent.isOn(store, at(2026, 12, 1)))
        assertTrue(Advent.canOpen(1, store, at(2026, 12, 1)))
        assertFalse(Advent.canOpen(2, store, at(2026, 12, 1)))
        assertTrue(Advent.canOpen(2, store, at(2026, 12, 31)), "missed doors stay open")
        assertEquals(10, Advent.ready(store, at(2026, 12, 10)))
    }

    @Test fun adventOpeningPaysOnce() {
        val store = MemoryStore()
        val wallet = Wallet(store)
        val now = at(2026, 12, 25)
        val gold = wallet.gold
        assertTrue(Advent.open(1, store, wallet, now) is Advent.Result.Opened)
        assertEquals(500, wallet.gold - gold)
        assertTrue(Advent.open(1, store, wallet, now) is Advent.Result.Already)
        assertEquals(500, wallet.gold - gold)
        Advent.open(25, store, wallet, now)
        assertTrue(GlobalInventory(store).items.any { it.name == "Starfall Blade" })
        assertEquals("50", store.getItem("dd_mystery_coins"))
        Advent.open(13, store, wallet, now)
        assertEquals(2, GlobalInventory(store).items.count { it.name == "Root Torch" })
        assertEquals(listOf(1, 25, 13), Advent.opened(store, now))
        assertTrue(Advent.open(5, MemoryStore(), wallet, at(2026, 12, 4)) is Advent.Result.Locked)
    }

    @Test fun everyAdventDoorHasAPrize() {
        assertEquals((1..25).toList(), Advent.days.map { it.day })
        for (p in Advent.days) assertTrue(Advent.text(p).isNotEmpty(), "door ${p.day}")
        assertEquals("7,500 gold, 25 Mystery Coins", Advent.text(Advent.days[23]))
    }
}
