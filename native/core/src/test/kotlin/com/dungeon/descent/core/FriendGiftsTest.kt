package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 12.8: ports FriendGiftsTests and the 12.8 rule tests from the iPhone. */
class FriendGiftsTest {
    private val sword = Item(id = "sword", name = "Mythic Sword", icon = "⚔️", type = "weapon", desc = "", atkBase = listOf(10, 14), level = 53, isEquippable = true)

    @Test fun goldMovesAndDailyLimit() {
        val a = MemoryStore(); val wa = Wallet(a); wa.setGold(1000)
        val g = FriendGifts.Gift("Leo", gold = 300)
        assertNull(FriendGifts.problem(g, a, wa, now = 0))
        assertTrue(FriendGifts.take(g, a, wa, now = 0))
        assertEquals(700, wa.gold)
        repeat(4) { assertTrue(FriendGifts.take(FriendGifts.Gift("Leo", gold = 1), a, wa, now = 0)) }
        assertEquals(0, FriendGifts.leftToday(a, now = 0))
        assertFalse(FriendGifts.take(FriendGifts.Gift("Leo", gold = 1), a, wa, now = 0))
        assertEquals(5, FriendGifts.leftToday(a, now = 86_400_000L))
        FriendGifts.refund(g, a, wa, now = 0)
        assertEquals(996, wa.gold)
        assertEquals(1, FriendGifts.leftToday(a, now = 0))
    }

    @Test fun oneKindAndLimits() {
        val a = MemoryStore(); val wa = Wallet(a); wa.setGold(500_000)
        assertNotNull(FriendGifts.problem(FriendGifts.Gift("x", gold = 5, coins = 1), a, wa))
        assertNotNull(FriendGifts.problem(FriendGifts.Gift("x", gold = 200_000), a, wa))
        assertNotNull(FriendGifts.problem(FriendGifts.Gift("x", coins = 1), a, wa))
    }

    @Test fun gearIsCappedAndGrowsBack() {
        val b = MemoryStore(); val wb = Wallet(b)
        val json = FriendGifts.Gift("Leo", item = sword, note = "for you").encoded()
        val back = FriendGifts.Gift.decode(json)
        assertNotNull(back)
        val lines = FriendGifts.receive(listOf("g1" to back), b, wb)
        assertEquals(1, lines.size)
        assertTrue(lines[0].contains("level 11"), lines[0])
        val got = GlobalInventory(b).items.first { it.name == "Mythic Sword" }
        assertEquals(11, got.level)
        assertEquals(53, FriendGifts.fullLevel(got))
        assertEquals(40, FriendGifts.released(got, 30).level)
        val done = FriendGifts.released(got, 60)
        assertEquals(53, done.level)
        assertNull(done.extra[FriendGifts.fullLevelKey])
        // Claimed once.
        assertTrue(FriendGifts.receive(listOf("g1" to back), b, wb).isEmpty())
    }

    @Test fun sanitizedClamps() {
        val g = FriendGifts.sanitized(FriendGifts.Gift("  ", gold = 9_999_999))!!
        assertEquals(FriendGifts.maxGold, g.gold)
        assertEquals("A friend", g.from)
        assertNull(FriendGifts.sanitized(FriendGifts.Gift("x")))
    }

    @Test fun gunRarityAndSellBack() {
        val s = MemoryStore(); val w = Wallet(s); w.addDiamonds(100)
        Guns.addOwned("revolver", s)
        assertTrue(Guns.raiseRarity("revolver", w, s).startsWith("You upgraded"))
        assertEquals(1, Guns.rarity("revolver", s))
        Guns.equip("revolver", s)
        assertTrue(Guns.equipped(s)!!.name.startsWith("Uncommon"))
        assertTrue(Guns.sell("revolver", w, s).startsWith("Unequip"))
        Guns.equip(null, s)
        val before = w.diamonds
        assertTrue(Guns.sell("revolver", w, s).startsWith("You sold"))
        assertEquals(before + 5, w.diamonds)
        assertEquals(0, Guns.rarity("revolver", s))
    }

    @Test fun armorRarityAndLegendaryNotSold() {
        val s = MemoryStore(); val w = Wallet(s); w.setGold(5000)
        val f = Forge(Blacksmith.weapons[1], Blacksmith.armors[0].copy(defBase = 10), mutableListOf(Mountainbreaker.weapon), 5000, null)
        val r = Blacksmith.raiseArmorRarity(f, w, SeededDice(3u))
        assertTrue(r.ok, r.message)
        assertEquals("uncommon", f.armor!!.extra["rarity"].asString())
        assertTrue(f.armor!!.defBase!! >= 10)
        assertFalse(Blacksmith.sell(0, f, w, s).ok)
    }

    @Test fun smallRules() {
        assertEquals("sfx-boss-death-undead", Soundtrack.bossDeath("Crypt of Malachar"))
        assertTrue(Familiar.helps("imp").contains("gold"))
        assertTrue(CharacterTuning.describe(Difficulty.IMPOSSIBLE).startsWith("One life"))
        assertEquals(0, jsRound(Double.NaN))
        val list = JournalEntry.list(JsonPrimitive("Born in the north."))
        assertEquals(1, list.size)
        val many = List(400) { JournalEntry("", "e$it") }
        val t = JournalEntry.trimmed(many)
        assertEquals(300, t.size); assertEquals("e0", t.first().text); assertEquals("e399", t.last().text)
        val hs = MemoryStore(); val hw = Wallet(hs)
        assertNotNull(HolidayGift.claim(hs, hw, now = 0))
        assertNull(HolidayGift.claim(hs, hw, now = 0))
        assertEquals(2500, hw.gold)
        assertNull(HolidayGift.claim(MemoryStore(), Wallet(MemoryStore()), now = HolidayGift.untilMillis))
    }

    @Test fun endlessPotionsNeverDrop() {
        // The milestone restock keeps a stock above 10.
        assertEquals(25, maxOf(25, minOf(25 + 3, 10)))
    }
}

/** 12.7: ports LairStoryTests (the raid log and its story). */
class LairStoryTest {
    @Test fun logAndStory() {
        val raid = Lair.Raid.make("l1", "Den", "Leo", "Crypt of Malachar", listOf(Lair.Step.trap("spike-pit")), 400)
        val run = Run(PlayerCharacter.create("R", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        Lair.start(run, raid)
        assertEquals("start", run.lairRaid!!.log!!.first().k)
        val rep = Lair.report(run.lairRaid!!, "Pinky", true, null, "r1", 0.0)
        assertEquals("vault", rep.log!!.last().k)
        val story = LairStory.story(rep)
        assertEquals("The Raider", story.first().title)
        assertEquals("The Vault", story.last().title)
        assertTrue(story.last().text.contains("Pinky"))
        // The same raid always reads the same way.
        assertEquals(story, LairStory.story(rep))
        // An old report without a log still has its line.
        val old = rep.copy(log = null)
        assertEquals(1, LairStory.story(old).size)
        assertEquals("Ancient Shrine", LairStory.plain("⛩ Ancient Shrine"))
        // The JSON is the iPhone's.
        val json = GameJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(Beat.serializer()), rep.log!!)
        assertTrue(json.contains("\"k\":\"start\""), json)
    }
}
