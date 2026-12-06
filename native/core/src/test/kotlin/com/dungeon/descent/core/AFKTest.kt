package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun champion(cls: String = "Warrior", difficulty: Difficulty = Difficulty.WANDERER) =
    PlayerCharacter.create("Ivy", cls, "Human", "Blacksmith", "Crypt of Malachar", difficulty)

private fun newRun(cls: String = "Warrior", weapon: Item? = null, save: AFKSave = AFKSave(), now: Double = 0.0) =
    AFKRun.start(champion(cls), 0, save, weapon, null, now)

private fun sword(enchant: String?): Item {
    val w = Item(name = "Iron Sword", icon = "🗡️", type = "weapon", desc = "")
    if (enchant != null) w.extra = w.extra + ("enchants" to JsonArray(listOf(JsonPrimitive(enchant))))
    return w
}

private fun roundTrip(r: AFKRun) = GameJson.decodeFromString(AFKRun.serializer(), GameJson.encodeToString(AFKRun.serializer(), r))

class AFKTest {
    @Test fun runStartsLikeTheWebVersion() {
        val save = AFKSave()
        save.upgrades = mapOf("afk-hp-boost" to 2, "afk-extra-potion" to 1, "afk-slow-fight" to 1, "afk-iron-will" to 1)
        val run = newRun(save = save)
        assertEquals(1000 + 100 + 200, run.maxHp)
        assertEquals(28, run.atk)
        assertEquals(6, run.potions)
        assertEquals(20.0, run.fightSeconds)
        assertEquals("warrior", run.classPassive)
        val wiz = newRun("Wizard")
        assertEquals(800, wiz.maxHp)
        assertEquals(jsRound(28 * 1.30), wiz.atk)
    }

    @Test fun runsDescendUntilTheyFallAndSurviveSaving() {
        for (seed in 1uL..20uL) {
            val dice = SeededDice(seed)
            val run = newRun(listOf("Warrior", "Assassin", "Bard", "Wizard")[(seed % 4u).toInt()])
            var t = 0.0
            while (run.running && t < 15 * 5000) {
                t += run.fightSeconds
                run.fight(dice, AFKSave(), t)
                assertTrue(run.hp <= run.maxHp)
                assertTrue(run.log.size <= 50)
            }
            assertTrue(run.floor > 10, "seed $seed")
            assertTrue(run.level <= AFKRun.maxLevel)
            val back = roundTrip(run)
            assertEquals(run.floor, back.floor)
            assertEquals(run.log, back.log)
        }
    }

    @Test fun fightsOwedForTimeAway() {
        val run = newRun(now = 1000.0)
        assertEquals(0, run.fightsDue(1014.0))
        assertEquals(1, run.fightsDue(1015.0))
        assertEquals(240, run.fightsDue(1000.0 + 3600))
        run.running = false
        assertEquals(0, run.fightsDue(1000.0 + 3600))
    }

    @Test fun shopChallengeAndPoints() {
        val store = MemoryStore()
        val save = AFKSave()
        save.totalPoints = 400
        val title = AFKRun.shop.first { it.id == "afk-title-void" }
        assertTrue(save.buy(title, store).second)
        assertFalse(save.buy(title, store).second)
        assertEquals(100, save.totalPoints)
        assertEquals("""["TheEndless"]""", store.getItem("dd_unlocked_titles"))
        save.save(store)
        assertEquals(100, AFKSave.load(store).totalPoints)

        val run = newRun(save = save)
        val day = LocalDate.of(2026, 1, 5)
        assertEquals("defeat-boss", AFKSave.todaysChallenge(day).id)
        assertNull(save.checkChallenge(run, day))
        run.bossesDefeated = 1
        assertNotNull(save.checkChallenge(run, day))
        assertTrue(save.challengeDone(day))
        assertEquals(180, save.totalPoints)
        run.points = 37
        run.floor = 42
        save.finish(run)
        assertEquals(217, save.totalPoints)
        assertEquals(42, save.bestFloor)
    }

    /** Fights planned ahead and the game's own catch-up later roll the same dice. */
    @Test fun plannedFightsMatchLaterFights() {
        val ch = PlayerCharacter.create("Plan", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        val save = AFKSave()
        val start = AFKRun.start(ch, 0, save, null, null)
        start.diceState = 12345uL
        fun play(r0: AFKRun, n: Int): AFKRun {
            val r = r0.copy()
            repeat(n) {
                if (!r.running) return@repeat
                val d = SeededDice(r.diceState!!)
                r.fight(d, save, r.lastFightAt + r.fightSeconds)
                r.diceState = d.state
            }
            return r
        }
        val planned = play(start, 60)
        val later = play(play(start, 25), 35)
        assertEquals(planned.floor, later.floor)
        assertEquals(planned.hp, later.hp)
        assertEquals(planned.points, later.points)
        assertEquals(planned.diceState, later.diceState)
    }

    @Test fun statPointsAreEarnedSpentAndAddedToTheNextRun() {
        val ch = PlayerCharacter.create("Ana", "Monk", "Elf", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        val before = AFKRun.start(ch, 0, AFKSave(), null, null, 0.0)
        AFKStats.earn(3, ch)
        assertEquals(3, AFKStats.trained(ch).points)
        assertTrue(AFKStats.spend(AFKStats.Stat.hp, ch))
        assertTrue(AFKStats.spend(AFKStats.Stat.atk, ch))
        assertTrue(AFKStats.spend(AFKStats.Stat.def, ch))
        assertFalse(AFKStats.spend(AFKStats.Stat.hp, ch), "no points left")
        val after = AFKRun.start(ch, 0, AFKSave(), null, null, 0.0)
        assertEquals(before.maxHp + 20, after.maxHp)
        assertEquals(after.maxHp, after.hp)
        assertEquals(before.atk + 2, after.atk)
        assertEquals(before.def + 1, after.def)
        val back = PlayerCharacter.fromJson(ch.toJson())
        assertEquals(AFKStats.trained(ch), AFKStats.trained(back))
    }

    @Test fun rivals() {
        val r = listOf(AFKRivals.Rival("Mira", 57), AFKRivals.Rival("Kai", 51), AFKRivals.Rival("Bo", 12))
        assertNull(AFKRivals.line(3, emptyList()))
        assertEquals("Next rival: Kai, floor 51, 11 to go.", AFKRivals.line(40, r))
        assertEquals("Passed Kai (floor 51)! Next rival: Mira, floor 57, 5 to go.", AFKRivals.line(52, r))
        assertEquals("Next rival: Mira, floor 57, level with you.", AFKRivals.line(57, r))
        assertEquals("You're deeper than every rival on the board!", AFKRivals.line(90, r))
    }

    @Test fun endlessLevelsGoPastTenUpToFifty() {
        assertEquals(100, AFKRun.xpToLevelUp(1))
        assertEquals(2240, AFKRun.xpToLevelUp(9))
        assertEquals(2740, AFKRun.xpToLevelUp(10))
        assertEquals(2240 + 40 * 500, AFKRun.xpToLevelUp(49))
        assertNull(AFKRun.xpToLevelUp(50))
    }

    @Test fun buysAsManyAsThePointsAndRoomAllow() {
        val store = MemoryStore()
        val s = AFKSave()
        s.totalPoints = 350
        val plating = AFKRun.shop.first { it.id == "afk-plating" }
        assertEquals(3, s.affordable(plating))
        val (msg, n) = s.buy(plating, 3, store)
        assertEquals(3, n)
        assertEquals(3, s.upgrades["afk-plating"])
        assertEquals(50, s.totalPoints)
        assertTrue(msg.contains("3 of 5"), msg)
        s.totalPoints = 10_000
        assertEquals(2, s.affordable(plating), "only 2 left before it's maxed")
    }

    @Test fun coinCachesAreNotCappedByWhatYouOwn() {
        val s = AFKSave()
        s.totalPoints = 1000
        val cache = AFKRun.shop.first { it.id == "afk-mystery-coins" }
        assertEquals(5, s.affordable(cache))
        val (msg, n) = s.buy(cache, 5, MemoryStore())
        assertEquals(5, n)
        assertEquals(0, s.totalPoints)
        assertTrue(msg.contains("10 Mystery Coins"), msg)
    }

    private val day1 = 1_765_000_000.0
    private val day2 = day1 + 86_400

    @Test fun aDailySupplyIsBoughtOnceADayAndComesBack() {
        val store = MemoryStore()
        val save = AFKSave()
        save.totalPoints = 1000
        val fury = AFKRun.shop.first { it.id == "afk-daily-fury" }
        assertTrue(save.buy(fury, store, now = day1).second)
        val again = save.buy(fury, store, now = day1)
        assertFalse(again.second)
        assertTrue(again.first.contains("tomorrow"))
        assertEquals(0, save.affordable(fury))
        save.refreshDaily(day2)
        assertEquals(1, save.affordable(fury), "back the next day")
        assertTrue(save.buy(fury, store, now = day2).second)
    }

    @Test fun dailySuppliesOnlyWorkOnTheirDay() {
        val ch = PlayerCharacter.create("E", "Warrior", "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER)
        val save = AFKSave()
        val plain = AFKRun.start(ch, 0, save, null, null, day1)
        save.totalPoints = 1000
        for (id in listOf("afk-daily-fury", "afk-daily-ward", "afk-daily-tonic")) {
            save.buy(AFKRun.shop.first { it.id == id }, MemoryStore(), now = day1)
        }
        val today = AFKRun.start(ch, 0, save, null, null, day1)
        assertTrue(today.atk > plain.atk)
        assertTrue(today.maxHp > plain.maxHp)
        assertEquals(plain.potions + 2, today.potions)
        val tomorrow = AFKRun.start(ch, 0, save, null, null, day2)
        assertEquals(plain.atk, tomorrow.atk, "yesterday's supplies are gone")
    }
}

/** 12.4.1: Endless Descent's enchantments, stances, skills, chests and report. */
class AFKPlusTest {
    @Test fun oldRunsStillLoad() {
        val obj = GameJson.encodeToJsonElement(AFKRun.serializer(), newRun()) as JsonObject
        val old = obj.filterKeys {
            it !in listOf("stance", "weaponEnchants", "armorEnchants", "fights", "sunder", "rubiesFound", "diamondsFound",
                "chests", "chestFloor", "bestFind", "bestFindRank")
        }
        val back = GameJson.decodeFromJsonElement(AFKRun.serializer(), JsonObject(old))
        assertEquals(AFKRun.Stance.balanced, back.currentStance)
        assertEquals(DamageType.physical, back.attackType)
    }

    @Test fun stances() {
        val a = newRun(); val c = newRun()
        a.setStance(AFKRun.Stance.aggressive)
        c.setStance(AFKRun.Stance.careful)
        val foe = AFKRun.foe("Skeleton", "💀", 1000, 5..9)
        assertTrue(a.hit(100, foe, 1000, 1000, SeededDice(1u)).dmg > c.hit(100, foe, 1000, 1000, SeededDice(1u)).dmg)
        assertTrue(a.hurt(100).first > c.hurt(100).first)
        assertEquals(0.45, AFKRun.Stance.careful.potionAt)
    }

    @Test fun holyAgainstUndeadAndCorruptionAgainstVoid() {
        val holy = newRun(weapon = sword("hallowed")); val plain = newRun()
        assertEquals(DamageType.holy, holy.attackType)
        val lich = AFKRun.foe("Skeleton Warrior", "💀", 1000, 5..9)
        val h = holy.hit(100, lich, 1000, 1000, SeededDice(2u)).dmg
        val p = plain.hit(100, lich, 1000, 1000, SeededDice(2u)).dmg
        if (DamageTypes.multiplier(DamageType.holy, lich, "Endless Descent") > 1) assertTrue(h > p)
        val corr = newRun(weapon = sword("corrupting"))
        val voidFoe = AFKRun.foe("Void Leech", "🌑", 1000, 5..9)
        assertTrue(corr.hit(100, voidFoe, 1000, 1000, SeededDice(3u)).dmg < 0, "the void drinks it in")
    }

    @Test fun milestoneChestOncePerFiftyFloors() {
        val r = newRun()
        val s = AFKRun.Step()
        r.floor = 50
        r.milestoneChest(s)
        assertEquals(3, s.diamonds)
        assertEquals(1, s.rubies)
        r.milestoneChest(s)
        assertEquals(1, r.chests, "once per milestone")
        r.floor = 51
        val s2 = AFKRun.Step()
        r.milestoneChest(s2)
        assertEquals(0, s2.diamonds)
    }

    @Test fun longRunsUseSkillsFindRubiesAndReport() {
        var total = 0
        for (seed in 1uL..12uL) {
            val i = seed.toInt()
            val r = newRun(listOf("Warrior", "Cleric", "Wizard")[i % 3], weapon = sword(listOf("emberbrand", "bloodthirst", "twinstrike", null)[i % 4]))
            val dice = SeededDice(seed)
            val before = r.tally
            var t = 0.0
            var fought = 0
            while (r.running && fought < 4000) {
                t += r.fightSeconds
                total += r.fight(dice, AFKSave(), t).rubies
                fought += 1
                assertTrue(r.hp <= r.maxHp)
            }
            assertTrue(r.floor > 10, "seed $seed")
            assertTrue(r.report(before, fought).startsWith("While you were away:"))
        }
        assertTrue(total > 0, "Rubies drop in Endless")
    }

    @Test fun theSpireBeyond() {
        val r = AFKRun.start(champion(), 0, AFKSave(), null, null, 0.0, beyond = true)
        assertEquals(Spire.top + 1, r.floor)
        assertEquals(41, r.depth)
        val dice = SeededDice(3u)
        var t = 0.0
        var n = 0
        val save = AFKSave()
        while (r.running && n < 3000) {
            t += 15
            r.fight(dice, save, t)
            assertNull(save.checkChallenge(r), "Endless's daily challenge isn't for the Beyond")
            n += 1
        }
        assertTrue(r.floor > Spire.top + 1, "it climbs")
        assertTrue(r.log.any { it.text.contains("Beyond") || it.text.contains("Echo of") })
        save.finish(r)
        assertEquals(0, save.bestFloor, "the Endless record is untouched")
    }
}

/** 12.5: the equipped spirit helps in Endless Descent. */
class EndlessSpiritTest {
    private fun run(spirit: String?): AFKRun {
        val c = champion(difficulty = Difficulty.ENDLESS)
        c.lastSpirit = spirit
        return AFKRun.start(c, 0, AFKSave(), null, null, 0.0)
    }

    @Test fun theSpiritComesAlong() {
        val r = run("ember-fox")
        assertEquals("ember-fox", r.spirit)
        assertTrue(r.log.any { it.text.contains("Ember Fox descends with you") })
        assertNull(run(null).spirit)
    }

    @Test fun aStrikingSpiritStrikesAfterYou() {
        val r = run("ember-fox")
        val d = SeededDice(1u)
        val f = AFKRun.SpiritFight()
        val b = AFKRun.Bout(100, 100, 1..2)
        assertEquals(6, r.spiritAfterHit(40, b, f, d).dmg, "15% of a 40 hit")
        assertEquals(94, b.hp)
        val b2 = AFKRun.Bout(100, 100, 1..2)
        assertEquals(0, run(null).spiritAfterHit(40, b2, f, d).dmg)
    }

    @Test fun shellsAndGuards() {
        val r = run("stone-turtle")
        val d = SeededDice(1u)
        val b = AFKRun.Bout(100, 100, 10..12)
        var f = r.spiritStart(b)
        assertEquals(0, r.spiritGuard(10, f, d))
        assertEquals(5, r.spiritGuard(10, f, d), "15-point shell used up")
        val m = run("medusa-spirit")
        f = m.spiritStart(b)
        assertEquals(0, m.spiritGuard(40, f, d))
        assertEquals(40, m.spiritGuard(40, f, d))
        val s = run("shadow-stalker")
        b.atk = 10..20
        s.spiritStart(b)
        assertEquals(10..20, b.atk, "a rare spirit sleeps until level 5")
        s.level = 5
        s.spiritStart(b)
        assertEquals(8..16, b.atk)
        val big = AFKRun.Bout(200, 200, b.atk)
        run("birthday-spirit").spiritStart(big)
        assertEquals(180, big.hp)
    }

    @Test fun oldRunsLoadWithoutASpirit() {
        val obj = GameJson.encodeToJsonElement(AFKRun.serializer(), run("ember-fox")) as JsonObject
        val old = GameJson.decodeFromJsonElement(AFKRun.serializer(), JsonObject(obj - "spirit"))
        assertNull(old.spirit)
    }
}
