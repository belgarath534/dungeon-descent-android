package com.dungeon.descent.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EncountersTest {
    private fun newRun(dungeon: String = "Crypt of Malachar") =
        Run(PlayerCharacter.create("E", "Warrior", "Human", "Thief", dungeon, Difficulty.WANDERER))

    @Test fun floorPlanKeepsFirstAndLastRoomsNormal() {
        val dice = SeededDice(11u)
        var specials = 0; var middles = 0
        repeat(500) {
            val r = newRun()
            r.floorRoomsNeeded = 8
            Encounters.planFloor(r, dice)
            assertEquals(8, r.roomPlan.size)
            assertEquals("normal", r.roomPlan.first())
            assertEquals("normal", r.roomPlan.last())
            middles += 6
            specials += r.roomPlan.count { it != "normal" }
        }
        assertTrue(abs(specials.toDouble() / middles - 0.39) < 0.03)
    }

    @Test fun specialRooms() {
        val store = MemoryStore()
        val w = Wallet(store)
        val dice = SeededDice(4u)
        val r = newRun()
        r.floor = 3
        val t = Encounters.enterSpecial(Encounters.specialRooms.first { it.type == "treasure" }, r, dice, w, store)
        assertEquals(35, t.gold)
        assertTrue(w.gold >= 35)
        r.hp = 50
        Encounters.enterSpecial(Encounters.specialRooms.first { it.type == "rest" }, r, dice, w, store)
        assertEquals(74, r.hp)
        val c = Encounters.enterSpecial(Encounters.specialRooms.first { it.type == "cursed" }, r, dice, w, store)
        assertTrue(c.enemy?.name?.startsWith("Cursed ") == true)
        assertTrue(Encounters.enterSpecial(Encounters.specialRooms.first { it.type == "merchant" }, r, dice, w, store).openShop)
    }

    @Test fun eventsMatchTheirDungeons() {
        val dice = SeededDice(8u)
        val crypt = mutableSetOf<String>(); val abyss = mutableSetOf<String>()
        repeat(3000) {
            Encounters.rollEvent(newRun(), dice)?.let { crypt.add(it.id) }
            Encounters.rollEvent(newRun("The Abyssal Deep"), dice)?.let { abyss.add(it.id) }
        }
        assertEquals(setOf("julio", "shrine", "chest", "wounded", "inscription", "magic-chamber", "wishing-well", "music-room", "fairy-bargain", "relic-altar", "echo-chamber"), crypt)
        assertEquals(setOf("abyssal-singing", "abyssal-crack", "abyssal-ship", "abyssal-shrine", "abyssal-witness"), abyss)
    }

    @Test fun everyEventChoiceResolves() {
        val dice = SeededDice(21u)
        val w = Wallet(MemoryStore())
        w.addGold(100)
        for (e in Encounters.events) for (c in e.choices.indices) repeat(20) {
            val r = newRun(e.dungeons?.first() ?: "Crypt of Malachar")
            r.gold = 100
            r.inventory = mutableListOf(Encounters.potion)
            r.pendingEvent = e.id
            val out = Encounters.choose(c, r, dice, w)
            assertTrue(out.message.isNotEmpty(), "${e.id} $c")
            assertNull(r.pendingEvent)
        }
    }

    @Test fun elitesAppearFromFloorFour() {
        val dice = SeededDice(2u)
        val r = newRun()
        r.floor = 3
        assertFalse((0 until 300).any { Combat.nextEnemy(r, dice).isElite })
        r.floor = 5
        val elites = (0 until 1000).count { Combat.nextEnemy(r, dice).isElite }
        assertTrue(abs(elites / 1000.0 - 0.15) < 0.04, "$elites")
    }

    @Test fun inscriptionAndWoundedGiveXP() {
        val r = newRun()
        r.inventory = mutableListOf(Encounters.potion)
        r.pendingEvent = "wounded"
        Encounters.choose(0, r, LoadedDice(), Wallet(MemoryStore()))
        assertEquals(40, r.xp)
        assertTrue(r.inventory.isEmpty())
    }

    @Test fun levelUpsCarryXPAndGiveThreePointsPerBatch() {
        val r = newRun(); r.spirit = null
        assertEquals(2, Progression.gainXP(r, 330))
        assertEquals(3, r.level)
        assertEquals(10, r.xp)
        assertEquals(3, r.levelPoints)
    }

    @Test fun pilgrimXPAndLevelCap() {
        val p = Run(PlayerCharacter.create("P", "Warrior", "Human", "Pilgrim", "Crypt of Malachar", Difficulty.WANDERER))
        Progression.gainXP(p, 90)
        assertEquals(2, p.level)
        assertEquals(3, p.xp)
        val capped = newRun()
        Progression.gainXP(capped, 100_000)
        assertEquals(10, capped.level)
    }

    @Test fun fiveJulioFragmentsUnlockTheStory() {
        val store = MemoryStore()
        val dice = SeededDice(3u)
        val seen = mutableSetOf<String>()
        for (i in 1..5) {
            val got = JulioFragments.collect(store, dice)!!
            assertEquals(i, got.count)
            assertEquals(i == 5, got.storyUnlocked)
            seen.add(got.fragment.id)
        }
        assertEquals(5, seen.size)
        assertEquals("true", store.getItem("dd_julio_story"))
        assertNull(JulioFragments.collect(store, dice))
    }

    @Test fun sunkenPagesInOrder() {
        val store = MemoryStore()
        assertEquals(1, SunkenPages.next(store)!!.second)
        repeat(7) { SunkenPages.next(store) }
        assertNull(SunkenPages.next(store))
    }

    @Test fun bargainsAndRareRoomsThroughChoose() {
        val r = newRun()
        val hp = r.maxHp
        r.pendingEvent = Bargains.fairyId
        Encounters.choose(0, r, LoadedDice(), Wallet(MemoryStore()))
        assertEquals(hp + 25, r.maxHp)
        r.pendingEvent = RareRooms.musicId
        Encounters.choose(1, r, LoadedDice(), Wallet(MemoryStore()))
        assertTrue(r.inventory.any { it.type == "sheet-music" })
    }

    @Test fun unicornJoinsOnce() {
        val store = MemoryStore()
        val r = newRun()
        r.hp = 5
        r.pendingEvent = MagicChamber.id
        val out = Encounters.choose(0, r, LoadedDice(), Wallet(store), store = store)
        assertTrue(out.message.contains("Starlight the Unicorn has joined you"))
        assertEquals(r.maxHp, r.hp)
        assertEquals(1, Home.minions(store).count { it.id == MagicChamber.minionId })
        r.pendingEvent = MagicChamber.id
        val again = Encounters.choose(0, r, LoadedDice(), Wallet(store), store = store)
        assertFalse(again.message.contains("has joined"))
        assertEquals(1, Home.minions(store).count { it.id == MagicChamber.minionId })
    }
}

class ShadowEventsTest {
    private fun shadowRun(): Run {
        val r = Run(PlayerCharacter.create("S", "Sentinel", "Human", "Mercenary", "The Shadow World", Difficulty.WANDERER))
        r.floor = 4
        return r
    }

    @Test fun securityRoom() {
        val w = Wallet(MemoryStore())
        val dice = SeededDice(2u)
        val r = shadowRun()
        r.pendingEvent = "shadow-security-east"
        assertEquals(4, Encounters.event("shadow-security-east")?.choices?.size)
        val ok = Encounters.choose(Compass.entries.indexOf(Compass.west), r, dice, w)
        assertTrue(ok.message.contains("escaped"))
        assertEquals(50, ok.gold)
        r.pendingEvent = "shadow-security-east"
        val hp = r.hp
        val late = Encounters.choose(-1, r, dice, w)
        assertTrue(late.message.contains("Time ran out"))
        assertEquals(hp - jsRound(r.maxHp * 0.3), r.hp)
        assertEquals(1, r.shadowCorruption)
    }

    @Test fun corruptionAndRelics() {
        val w = Wallet(MemoryStore())
        val dice = SeededDice(9u)
        val r = shadowRun()
        r.hp = 10
        r.pendingEvent = "shadow-mirror"
        Encounters.choose(0, r, dice, w)
        assertEquals(r.maxHp, r.hp)
        assertEquals(2, r.shadowCorruption)
        r.inventory.add(GameContent.shared.dungeon("The Shadow World").loot.first { it.name == "Door Key" })
        repeat(20) {
            r.pendingEvent = "shadow-two-doors-1"
            val out = Encounters.choose(1, r, dice, w)
            assertTrue(out.message.contains("chest"), out.message)
        }
        r.pendingEvent = "shadow-handwriting"
        Encounters.choose(0, r, dice, w)
        assertTrue(r.shadowNotes)
    }

    @Test fun purgeAndHalfDamage() {
        val r = shadowRun()
        r.shadowCorruption = 3
        val log = mutableListOf<String>()
        assertEquals(5, ShadowWorld.attackRoll(r, 10, log))
        r.sp = 10
        assertTrue(ShadowWorld.purge(r).startsWith("✨ Shadow Purge — 3 corruption stacks cleared!"))
        assertEquals(0, r.shadowCorruption)
        assertEquals(6, r.sp)
    }
}

class EchoChamberTest {
    private fun freshRun(d: Difficulty = Difficulty.WANDERER): Run {
        val r = Run(PlayerCharacter.create("Leo", "Warrior", "Human", "Thief", "Crypt of Malachar", d))
        r.floor = 4
        return r
    }

    private fun entered(d: Difficulty = Difficulty.WANDERER, seed: ULong = 1u): Run {
        val r = freshRun(d)
        r.pendingEvent = EchoChamber.id
        Encounters.choose(0, r, SeededDice(seed), Wallet(MemoryStore()))
        return r
    }

    private fun playRound(r: Run): EchoChamber.Press? {
        var last: EchoChamber.Press? = null
        for (n in r.echo!!.notes) last = EchoChamber.press(n, r)
        return last
    }

    private fun wrongNote(r: Run) = (r.echo!!.notes[r.echo!!.entered] + 1) % EchoChamber.notes

    @Test fun rolledInOrdinaryDungeonsButNotTheAbyss() {
        var found = false
        for (seed in 0 until 600) {
            if (Encounters.rollEvent(freshRun(), SeededDice(seed.toULong()))?.id == EchoChamber.id) { found = true; break }
        }
        assertTrue(found)
        val abyss = freshRun()
        abyss.dungeon = "The Abyssal Deep"
        for (seed in 0 until 600) assertNotEquals(EchoChamber.id, Encounters.rollEvent(abyss, SeededDice(seed.toULong()))?.id)
        assertEquals(2, Encounters.event(EchoChamber.id)?.choices?.size)
    }

    @Test fun leavingStartsNothing() {
        val r = freshRun()
        r.pendingEvent = EchoChamber.id
        val o = Encounters.choose(1, r, SeededDice(3u), Wallet(MemoryStore()))
        assertNull(r.echo)
        assertNull(r.pendingEvent)
        assertTrue(o.message.contains("back away"))
    }

    @Test fun songLengthsFollowDifficulty() {
        assertEquals(3, entered(Difficulty.WANDERER).echo?.notes?.size)
        assertEquals(4, entered(Difficulty.FORSAKEN).echo?.notes?.size)
        assertEquals(5, entered(Difficulty.NIGHTMARE).echo?.notes?.size)
        assertEquals(8, entered(Difficulty.NIGHTMARE).echo?.pattern?.size)
    }

    @Test fun noNoteThreeTimesInARow() {
        for (seed in 0 until 200) {
            val s = EchoChamber.song(30, SeededDice(seed.toULong()))
            assertTrue(s.all { it in 0 until EchoChamber.notes })
            for (i in 2 until s.size) assertFalse(s[i] == s[i - 1] && s[i] == s[i - 2])
        }
    }

    @Test fun eachRoundIsTheSameSongOneNoteLonger() {
        val r = entered()
        val song = r.echo!!.pattern
        assertEquals(EchoChamber.Press.RoundCleared(2, 4), playRound(r))
        assertEquals(song.take(4), r.echo!!.notes)
        assertEquals(0, r.echo!!.entered)
        assertEquals(EchoChamber.Press.RoundCleared(3, 5), playRound(r))
        assertEquals(EchoChamber.Press.RoundCleared(4, 6), playRound(r))
        assertEquals(EchoChamber.Press.Won(true), playRound(r))
    }

    @Test fun rightNotesCount() {
        val r = entered()
        val n = r.echo!!.notes
        assertEquals(EchoChamber.Press.Right(1, 3), EchoChamber.press(n[0], r))
        assertEquals(EchoChamber.Press.Right(2, 3), EchoChamber.press(n[1], r))
    }

    @Test fun wrongNotesStartOverAndThreeBringTheBeast() {
        val r = entered()
        EchoChamber.press(r.echo!!.notes[0], r)
        assertEquals(EchoChamber.Press.Wrong(2), EchoChamber.press(wrongNote(r), r))
        assertEquals(0, r.echo!!.entered)
        assertEquals(0, r.echo!!.round)
        assertEquals(EchoChamber.Press.Wrong(1), EchoChamber.press(wrongNote(r), r))
        assertEquals(EchoChamber.Press.Monster, EchoChamber.press(wrongNote(r), r))
        val beast = EchoChamber.beast(r)
        assertNull(r.echo)
        assertEquals("The Echo Beast", beast.name)
        assertTrue(beast.hp > 0)
    }

    @Test fun missesCarryAcrossRounds() {
        val r = entered()
        EchoChamber.press(wrongNote(r), r)
        playRound(r)
        EchoChamber.press(wrongNote(r), r)
        assertEquals(EchoChamber.Press.Monster, EchoChamber.press(wrongNote(r), r))
    }

    @Test fun hearEachRoundTwiceAtMost() {
        val r = entered()
        assertTrue(EchoChamber.listen(r))
        EchoChamber.press(r.echo!!.notes[0], r)
        assertTrue(EchoChamber.listen(r))
        assertEquals(0, r.echo!!.entered)
        assertFalse(EchoChamber.listen(r))
        EchoChamber.press(wrongNote(r), r)
        assertTrue(EchoChamber.listen(r))
        playRound(r)
        assertEquals(0, r.echo!!.listens)
    }

    @Test fun thePerfectChestIsBiggerAndBetter() {
        val wallet = Wallet(MemoryStore())
        val perfect = entered(seed = 9u)
        while (playRound(perfect) is EchoChamber.Press.RoundCleared) {}
        val before = perfect.inventory.size
        val o = EchoChamber.chest(perfect, SeededDice(5u), wallet)
        assertNull(perfect.echo)
        assertEquals((25 + 4 * 6) * 3 / 2, o.gold)
        assertEquals("echoChamberPerfect", o.stat)
        assertTrue(o.message.contains("perfect"))
        assertTrue(perfect.inventory.size > before)
        for (i in perfect.inventory.drop(before)) if (i.isWeapon || i.isArmor) {
            assertTrue(i.extra["rarity"].asString() in setOf("rare", "epic", "legendary", "mythic"), i.name)
        }
        val sloppy = entered(seed = 9u)
        EchoChamber.press(wrongNote(sloppy), sloppy)
        while (playRound(sloppy) is EchoChamber.Press.RoundCleared) {}
        val o2 = EchoChamber.chest(sloppy, SeededDice(5u), wallet)
        assertEquals(25 + 4 * 6, o2.gold)
        assertEquals("echoChamberCleared", o2.stat)
    }
}

class GravesTest {
    private fun freshRun(dungeon: String = "Crypt of Malachar") =
        Run(PlayerCharacter.create("Leo", "Warrior", "Human", "Thief", dungeon, Difficulty.WANDERER))
    private fun grave(id: String, dungeon: String = "Crypt of Malachar") = Graves.Grave(id, "Mira", "Bard", dungeon, "a Bone Golem", 7)
    private val sword = Item(name = "Frostbrand Sword", icon = "🗡️", type = "weapon", desc = "Cold steel.", atkBase = listOf(9, 14), level = 3)

    @Test fun runGravesSkipMineAndVisitedAndPreferThisDungeon() {
        val store = MemoryStore()
        Graves.savePool(listOf(grave("a", "The Hollow"), grave("b"), grave("mine"), grave("seen"), grave("c", "The Hollow")), store)
        Graves.rememberMine("mine", store)
        Graves.markVisited("seen", store)
        assertEquals(listOf("b", "a", "c"), Graves.forRun("Crypt of Malachar", store).map { it.id })
    }

    @Test fun aGraveCanBeRolledAndReadsTheHero() {
        val r = freshRun()
        r.graves = listOf(grave("g1"))
        var found = false
        for (seed in 0 until 400) if (Encounters.rollEvent(r, SeededDice(seed.toULong()))?.id == "grave-g1") { found = true; break }
        assertTrue(found)
        val ev = Encounters.event("grave-g1", r)!!
        assertTrue(ev.text.contains("Here lies Mira, a Bard, who fell on floor 7 of Crypt of Malachar to a Bone Golem."))
        assertEquals(5, ev.choices.size)
        assertNull(Encounters.event("grave-g1"))
    }

    @Test fun noGravesNoGraveEvents() {
        val r = freshRun()
        for (seed in 0 until 400) assertFalse(Encounters.rollEvent(r, SeededDice(seed.toULong()))?.id?.startsWith("grave-") ?: false)
    }

    @Test fun leavingGoldCostsTheGiverAndBlesses() {
        val store = MemoryStore(); val wallet = Wallet(store)
        val r = freshRun()
        r.graves = listOf(grave("g1"))
        r.gold = 10
        r.pendingEvent = "grave-g1"
        val poor = Encounters.choose(0, r, LoadedDice(), wallet, store = store)
        assertTrue(poor.retry)
        assertNull(poor.graveGift)
        wallet.addGold(200); r.gold = 200
        r.pendingEvent = "grave-g1"
        r.hp = 1
        val atk = r.atkBonus
        val o = Encounters.choose(0, r, LoadedDice(), wallet, store = store)
        assertEquals(Graves.Gift("g1", "Leo", gold = 50), o.graveGift)
        assertEquals(150, r.gold)
        assertEquals(150, wallet.gold)
        assertEquals(atk + 2, r.atkBonus)
        assertTrue(r.hp > 1)
        assertEquals(emptyList(), r.graves)
        assertTrue("g1" in Graves.visited(store))
    }

    @Test fun leavingAMysteryCoin() {
        val store = MemoryStore(mapOf("dd_mystery_coins" to "3")); val wallet = Wallet(store)
        val r = freshRun()
        r.graves = listOf(grave("g1"))
        r.pendingEvent = "grave-g1"
        assertEquals(1, Encounters.choose(1, r, LoadedDice(), wallet, store = store).graveGift?.coins)
        assertEquals(2, CoinShop.coins(store))
        val broke = MemoryStore(); val r2 = freshRun()
        r2.graves = listOf(grave("g2"))
        r2.pendingEvent = "grave-g2"
        assertTrue(Encounters.choose(1, r2, LoadedDice(), Wallet(broke), store = broke).retry)
    }

    @Test fun leavingAnItemIsTwoSteps() {
        val store = MemoryStore(); val wallet = Wallet(store)
        val r = freshRun()
        r.graves = listOf(grave("g1"))
        r.inventory = mutableListOf(sword, Mountainbreaker.weapon)
        r.pendingEvent = "grave-g1"
        val d = LoadedDice()
        assertNull(Encounters.choose(2, r, d, wallet, store = store).graveGift)
        assertEquals("grave-items-g1", r.pendingEvent)
        assertEquals(listOf("Frostbrand Sword, attack 14 to 19", "Never mind"), Encounters.event("grave-items-g1", r)!!.choices)
        Encounters.choose(1, r, d, wallet, store = store)
        assertEquals("grave-g1", r.pendingEvent)
        Encounters.choose(2, r, d, wallet, store = store)
        val o = Encounters.choose(0, r, d, wallet, store = store)
        assertEquals("Frostbrand Sword", o.graveGift?.item?.name)
        assertFalse(r.inventory.any { it.name == "Frostbrand Sword" })
        assertNull(r.pendingEvent)
        assertEquals(emptyList(), r.graves)
    }

    @Test fun nothingToGiveWaits() {
        val store = MemoryStore()
        val r = freshRun()
        r.graves = listOf(grave("g1"))
        r.inventory = mutableListOf()
        r.pendingEvent = "grave-g1"
        assertTrue(Encounters.choose(2, r, LoadedDice(), Wallet(store), store = store).retry)
    }

    @Test fun respectsAndWalkingOn() {
        val store = MemoryStore()
        val r = freshRun()
        r.graves = listOf(grave("g1"), grave("g2"))
        r.sp = 0
        r.pendingEvent = "grave-g1"
        assertNull(Encounters.choose(3, r, LoadedDice(), Wallet(store), store = store).graveGift)
        assertEquals(minOf(r.maxSp, 10), r.sp)
        r.pendingEvent = "grave-g2"
        Encounters.choose(4, r, LoadedDice(), Wallet(store), store = store)
        assertEquals(emptyList(), r.graves)
    }

    @Test fun receivingGiftsOnlyForMyGravesAndOnlyOnce() {
        val store = MemoryStore(); val wallet = Wallet(store)
        Graves.rememberMine("me", store)
        val gifts = listOf(
            "x1" to Graves.Gift("me", "Mira", gold = 50),
            "x2" to Graves.Gift("me", "Kai", coins = 1),
            "x3" to Graves.Gift("me", "Sol", item = sword),
            "x4" to Graves.Gift("someone-else", "Bob", gold = 50),
        )
        val lines = Graves.receive(gifts, store, wallet)
        assertEquals(3, lines.size)
        assertEquals("🪦 Mira found your grave and left you 50 gold.", lines[0])
        assertEquals(50, wallet.gold)
        assertEquals(1, CoinShop.coins(store))
        assertTrue(GlobalInventory(store).has("Frostbrand Sword"))
        assertEquals(emptyList(), Graves.receive(gifts, store, wallet))
        assertEquals(50, wallet.gold)
    }

    @Test fun forgedGiftsAreCapped() {
        val store = MemoryStore(); val wallet = Wallet(store)
        Graves.rememberMine("me", store)
        val god = Item(name = "Cheat Blade", icon = "⚔️", type = "weapon", desc = "x", atkBase = listOf(9999, 99999), level = 999,
            extra = mapOf("legendary" to kotlinx.serialization.json.JsonPrimitive(false)))
        val gifts = listOf(
            "y1" to Graves.Gift("me", "Cheater", gold = 1_000_000),
            "y2" to Graves.Gift("me", "Cheater", coins = 500),
            "y3" to Graves.Gift("me", "Cheater", item = god),
            "y4" to Graves.Gift("me", "Cheater", item = Item(name = "?", icon = "?", type = "made-up", desc = "")),
        )
        assertEquals(3, Graves.receive(gifts, store, wallet).size)
        assertEquals(50, wallet.gold)
        assertEquals(1, CoinShop.coins(store))
        val blade = GlobalInventory(store).items.first { it.name == "Cheat Blade" }
        assertEquals(50, blade.level)
        assertEquals(listOf(40, 40), blade.atkBase)
    }

    @Test fun gravesAndEchoSurviveSavingTheRun() {
        val r = freshRun()
        r.graves = listOf(grave("g1"))
        r.echo = EchoChamber.Game(listOf(1, 2, 3), 3, entered = 1)
        val back = GameJson.decodeFromString(Run.serializer(), GameJson.encodeToString(Run.serializer(), r))
        assertEquals(listOf(grave("g1")), back.graves)
        assertEquals(r.echo, back.echo)
        assertNotNull(back.echo)
    }

    @Test fun aChoiceYouCannotAffordLeavesTheEventOpen() {
        val r = Run(PlayerCharacter.create("E", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        r.inventory.removeAll { it.type == "potion" }
        r.pendingEvent = "npc-wounded-warrior"
        val wallet = Wallet(MemoryStore())
        val out = Encounters.choose(0, r, SeededDice(1u), wallet)
        assertTrue(out.retry)
        assertEquals("npc-wounded-warrior", r.pendingEvent, "the event waits for another choice")
        Encounters.choose(2, r, SeededDice(1u), wallet)
        assertNull(r.pendingEvent)
    }
}
