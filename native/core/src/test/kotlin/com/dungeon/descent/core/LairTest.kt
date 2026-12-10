package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** 12.6 Heist Mode (LairTests.swift): building a Lair, raiding one, and the vault. */
class LairTest {
    private fun hero(level: Int = 1, cls: String = "Warrior") =
        Run(PlayerCharacter.create("Leo", cls, "Human", "Blacksmith", "Crypt of Malachar", Difficulty.WANDERER)).also { it.level = level }

    private val skeleton get() = Lair.monsters("Crypt of Malachar")[0].second[0]
    private val boss get() = Lair.monsters("Crypt of Malachar").first { it.first == "bosses" }.second[0]

    private fun Lair.Plan.with(step: Lair.Step) = Lair.add(step, this).first

    private fun plan() = Lair.Plan("The Bone Vault")
        .with(Lair.Step.monster(skeleton)).with(Lair.Step.trap("lair-blade")).with(Lair.Step.event("shrine"))
        .with(Lair.Step.puzzle("riddle-gate")).with(Lair.Step.monster(boss))

    // Building

    @Test fun everyDungeonHasMonstersInEveryTier() {
        for (d in GameData.dungeons) {
            val groups = Lair.monsters(d)
            assertEquals(Lair.tiers, groups.map { it.first }, d)
            assertTrue(groups[0].second.isNotEmpty(), "$d has no common monsters")
        }
    }

    @Test fun aGoodPlanHasNoProblem() {
        assertNull(Lair.problem(plan()))
        assertEquals("2 monsters, 1 trap, 1 event and a puzzle.", plan().summary)
    }

    @Test fun limits() {
        var p = Lair.Plan("Too Much")
        fun add(s: Lair.Step): String? { val (np, no) = Lair.add(s, p); p = np; return no }
        repeat(Lair.maxMonsters) { assertNull(add(Lair.Step.monster(skeleton))) }
        assertNotNull(add(Lair.Step.monster(skeleton)), "16th monster")
        repeat(Lair.maxTraps) { assertNull(add(Lair.Step.trap("lair-pit"))) }
        assertNotNull(add(Lair.Step.trap("lair-pit")), "16th trap")
        for (e in Lair.events.take(Lair.maxEvents)) assertNull(add(Lair.Step.event(e.id)))
        assertNotNull(add(Lair.Step.event("chest")), "6th event")
        assertNull(add(Lair.Step.puzzle("rune-lock")))
        assertNotNull(add(Lair.Step.puzzle("riddle-gate")), "2nd puzzle")
        assertNull(Lair.problem(p))
    }

    @Test fun onlyOneBoss() {
        var p = Lair.Plan("Two Kings")
        Lair.add(Lair.Step.monster(boss), p).let { (np, no) -> assertNull(no); p = np }
        assertNotNull(Lair.add(Lair.Step.monster(boss), p).second)
        p = p.copy(steps = p.steps + Lair.Step.monster(boss))
        assertNotNull(Lair.problem(p))
    }

    @Test fun needsANameAndAMonster() {
        assertNotNull(Lair.problem(Lair.Plan("  ")))
        assertNotNull(Lair.problem(Lair.Plan("Empty").with(Lair.Step.trap("lair-blade"))))
    }

    @Test fun movingUpAndDown() {
        var p = plan()
        val first = p.steps[0].id; val second = p.steps[1].id
        p = Lair.move(p, 1, up = true)!!
        assertEquals(listOf(second, first), p.steps.map { it.id }.take(2))
        assertNull(Lair.move(p, 0, up = true), "already first")
        assertNull(Lair.move(p, p.steps.size - 1, up = false), "already last")
        p = Lair.move(p, 0, up = false)!!
        assertEquals(listOf(first, second), p.steps.map { it.id }.take(2))
    }

    @Test fun everyEventAndPuzzleAndTrapExists() {
        for (e in Lair.events) {
            val id = if (e.id == "shadow-two-doors") "shadow-two-doors-0" else e.id
            assertNotNull(Encounters.event(id), e.id)
        }
        assertTrue(Lair.traps.size >= 12)
        assertEquals(Lair.traps.size, Lair.traps.map { it.id }.toSet().size, "trap ids are unique")
        assertFalse(Lair.traps.any { it.effect == "pushback" })
        assertEquals(3, Lair.puzzles.size)
    }

    @Test fun aPlanSurvivesBeingSaved() {
        val p = plan()
        assertEquals(p, Lair.planFromJson(Lair.planJson(p)))
    }

    @Test fun aPlanFromTheIPhoneReads() {
        // As Swift's JSONEncoder writes it (no nulls, kind as a word).
        val json = """{"name":"Bone Vault","theme":"Crypt of Malachar","steps":[""" +
            """{"id":"A1","kind":"monster","ref":"Gorp","monster":{"tier":"custom","dungeon":"","name":"Gorp","icon":"👾","hp":77,"atkLo":5,"atkHi":9,"creator":"Leo"}},""" +
            """{"id":"A2","kind":"trap","ref":"lair-blade"},{"id":"A3","kind":"puzzle","ref":"rune-lock"}]}"""
        val p = Lair.planFromJson(json)!!
        assertEquals(listOf(Lair.Kind.MONSTER, Lair.Kind.TRAP, Lair.Kind.PUZZLE), p.steps.map { it.kind })
        assertEquals("Leo", p.steps[0].monster?.creator)
        assertNull(Lair.problem(p))
        // And back: the same words the iPhone reads.
        val out = Lair.planJson(p)
        assertTrue("\"kind\":\"monster\"" in out)
        assertFalse("null" in out)
    }

    // The vault

    @Test fun theVaultFillsAndStopsAtItsCap() {
        val p = plan()
        assertEquals(10 + 2 + 1 + 2 + 3, Lair.rate(p))
        assertEquals(Lair.rate(p), Lair.vault(0, 0.0, 3600.0, p))
        assertEquals(Lair.cap(p), Lair.vault(0, 0.0, 3600.0 * 100, p))
        assertEquals(5, Lair.vault(5, 100.0, 50.0, p), "time never runs backwards")
    }

    @Test fun collectingEmptiesTheVaultIntoTheWallet() {
        val wallet = Wallet(MemoryStore())
        val s = Lair.Save("lair_me")
        Lair.setPlan(plan(), s, 0.0)
        val before = wallet.gold
        val got = Lair.collect(s, 7200.0, wallet)
        assertEquals(2 * Lair.rate(plan()), got)
        assertEquals(before + got, wallet.gold)
        assertEquals(0, Lair.vault(s, 7200.0))
        assertEquals(0, Lair.collect(s, 7200.0, wallet))
    }

    @Test fun raidsComeOutOfTheVaultAndFeesGoIn() {
        val s = Lair.Save("lair_me")
        Lair.setPlan(plan(), s, 0.0)
        s.stored = 300
        val theft = Lair.Report("a", "Mira", true, 90, 10.0, "")
        val fall = Lair.Report("b", "Rook", false, Lair.entryFee, 20.0, "")
        val fresh = Lair.receive(listOf(theft, fall), s, 20.0)
        assertEquals(listOf("b", "a"), fresh.map { it.id }, "newest first")
        assertEquals(300 - 90 + Lair.entryFee, Lair.vault(s, 20.0))
        assertEquals(1, s.robbed)
        assertEquals(1, s.defended)
        assertTrue(Lair.shielded(s, 20.0))
        assertFalse(Lair.shielded(s, 10 + Lair.shieldHours * 3600 + 1))
        assertTrue(Lair.receive(listOf(theft, fall), s, 30.0).isEmpty(), "a report only counts once")
        Lair.receive(listOf(Lair.Report("c", "Vex", true, 99_999, 40.0, "")), s, 40.0)
        assertEquals(0, Lair.vault(s, 40.0), "never below empty")
    }

    @Test fun theSaveRoundTrips() {
        val store = MemoryStore()
        val s = Lair.load(store)
        assertTrue(s.id.startsWith("lair_"))
        Lair.setPlan(plan(), s, 5.0)
        Lair.save(s, store)
        assertEquals(s, Lair.load(store))
    }

    // Finding a Lair

    @Test fun targetsSkipMineShieldedAndFarAwayLevels() {
        val p = plan()
        fun l(id: String, level: Int, stored: Int, shield: Double = 0.0) = Lair.Listing(id, id, level, p, stored, 1000.0, shield)
        val all = listOf(l("mine", 10, 900), l("near", 12, 100), l("rich", 8, 500), l("far", 40, 999), l("shielded", 10, 999, 5000.0))
        assertEquals(listOf("rich", "near"), Lair.targets(all, "mine", 10, 1000.0).map { it.id })
        assertEquals(listOf("far"), Lair.targets(listOf(l("far", 40, 1)), "mine", 1, 1000.0).map { it.id })
    }

    // Raiding

    @Test fun aRaidWalksThePlanInOrderToTheVault() {
        val run = hero(level = 5)
        val p = plan()
        Lair.start(run, Lair.Raid.make("x", p.name, "Mira", p.theme, p.steps, 400))
        assertEquals(p.steps.size + 1, run.floorRoomsNeeded)
        assertEquals(1, run.lives)
        val d = SeededDice(3u)
        val e = (Lair.enter(run, d) as? Lair.Room.Fight)?.enemy ?: fail("monster first")
        assertEquals(skeleton.name, e.name)
        assertEquals(JsonPrimitive(true), e.mechanics["lairMonster"])
        val trap = (Lair.enter(run, d) as? Lair.Room.Event)?.id ?: fail("trap second")
        assertEquals(Lair.trapEventId, trap)
        assertEquals(2, Encounters.event(trap, run)?.choices?.size)
        assertEquals("shrine", (Lair.enter(run, d) as? Lair.Room.Event)?.id)
        val pz = (Lair.enter(run, d) as? Lair.Room.Event)?.id ?: fail("puzzle fourth")
        assertEquals(Lair.puzzleEventId, pz)
        assertEquals(3, Encounters.event(pz, run)?.choices?.size)
        val b = (Lair.enter(run, d) as? Lair.Room.Fight)?.enemy ?: fail("boss fifth")
        assertTrue(b.isBoss)
        assertEquals(120, (Lair.enter(run, d) as? Lair.Room.Vault)?.gold)
    }

    @Test fun monstersScaleWithTheRaider() {
        val weak = Lair.enemy(skeleton, hero(level = 1), false)
        val strong = Lair.enemy(skeleton, hero(level = 20), false)
        assertTrue(strong.hp > weak.hp)
        assertTrue(Lair.enemy(skeleton, hero(level = 1), true).hp > weak.hp)
    }

    @Test fun customMonstersKeepTheirStats() {
        val m = Lair.Monster.make("custom", "", "Gorp", "👾", 77, 5, 9, creator = "Leo")
        val e = Lair.enemy(m, hero(level = 30), false)
        assertEquals(77, e.hp)
        assertEquals(5..9, e.atk)
    }

    private fun raidRun(steps: List<Lair.Step>, cls: String = "Warrior") =
        hero(cls = cls).also { Lair.start(it, Lair.Raid.make("x", "L", "Mira", "Crypt of Malachar", steps, 100)) }

    @Test fun trapsSpringOrGetDisarmed() {
        var sprung = 0; var disarmed = 0
        for (seed in 0 until 200) {
            val run = raidRun(listOf(Lair.Step.trap("lair-blade")))
            val d = SeededDice(seed.toULong())
            Lair.enter(run, d)
            run.pendingEvent = Lair.trapEventId
            val hp = run.hp
            val out = Encounters.choose(0, run, d, Wallet(MemoryStore()))
            assertTrue(out.message.isNotEmpty())
            if (run.hp < hp) { sprung++; assertEquals(hp - 18, run.hp) } else disarmed++
        }
        assertTrue(sprung > 40, "sprung $sprung")
        assertTrue(disarmed > 60, "disarmed $disarmed")
    }

    @Test fun theAlarmBellToughensTheNextMonster() {
        val run = raidRun(listOf(Lair.Step.trap("lair-alarm"), Lair.Step.monster(skeleton)))
        val d = SeededDice(1u)
        Lair.enter(run, d)
        Lair.spring(Lair.trap("lair-alarm")!!, run, "")
        assertEquals(true, run.lairRaid?.alarm)
        val e = (Lair.enter(run, d) as? Lair.Room.Fight)?.enemy ?: fail("monster")
        assertTrue(e.hp > Lair.enemy(skeleton, run, false).hp)
        assertEquals(false, run.lairRaid?.alarm, "only the next one")
    }

    @Test fun aWrongAnswerJamsTheVault() {
        for (id in listOf("riddle-gate", "rune-lock", "lever-room")) {
            val run = raidRun(listOf(Lair.Step.puzzle(id)))
            val d = SeededDice(7u)
            Lair.enter(run, d)
            run.pendingEvent = Lair.puzzleEventId
            val q = run.lairRaid!!.question!!
            assertEquals(3, q.answers.size, id)
            assertTrue(q.question.isNotEmpty(), id)
            Encounters.choose((q.correct + 1) % 3, run, d, Wallet(MemoryStore()))
            assertEquals(true, run.lairRaid?.jammed, id)
            assertEquals(15, run.lairRaid?.loot, "half of 30% of 100")
            if (id == "rune-lock") assertEquals(true, run.lairRaid?.alarm)
        }
        val run = raidRun(listOf(Lair.Step.puzzle("rune-lock")))
        val d = SeededDice(7u)
        Lair.enter(run, d)
        run.pendingEvent = Lair.puzzleEventId
        Encounters.choose(run.lairRaid!!.question!!.correct, run, d, Wallet(MemoryStore()))
        assertEquals(false, run.lairRaid?.jammed)
        assertEquals(30, run.lairRaid?.loot)
    }

    @Test fun theRuneLockAnswerIsTheNextInTheSequence() {
        val d = SeededDice(11u)
        repeat(20) {
            val q = Lair.question("rune-lock", d)
            val nums = q.question.split(": ")[1].split(".")[0].split(", ").mapNotNull { it.toIntOrNull() }
            assertEquals(4, nums.size)
            assertEquals(nums[3] + (nums[1] - nums[0]), q.answers[q.correct].toInt())
        }
    }

    @Test fun aReportSaysWhatHappened() {
        val raid = Lair.Raid.make("x", "L", "Mira", "Crypt of Malachar", plan().steps, 200).also { it.index = 3; it.monstersBeaten = 1 }
        val lost = Lair.report(raid, "Rook", false, "a Bone Spike", "r1", 9.0)
        assertEquals(Lair.entryFee, lost.gold)
        assertTrue("a Bone Spike" in lost.note)
        val won = Lair.report(raid, "Rook", true, null, "r2", 9.0)
        assertEquals(60, won.gold)
        assertTrue("stole 60 gold" in won.line)
    }

    @Test fun aRaidSurvivesSavingTheRun() {
        val run = raidRun(plan().steps)
        assertEquals(run.lairRaid, run.snapshot().lairRaid)
    }
}
