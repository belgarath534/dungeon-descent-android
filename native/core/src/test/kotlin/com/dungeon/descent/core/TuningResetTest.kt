package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports CharacterTuningTests and ResetTests. */
class CharacterTuningTest {
    private fun hero(cls: String = "Warrior") = PlayerCharacter.create("T", cls, "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)

    @Test fun resetStatsClearsWhatWasSpent() {
        val c = hero()
        assertFalse(CharacterTuning.resetStats(c).ok, "nothing to reset")
        Progression.recordSpend(c, Progression.Stat.DEFENSE)
        Progression.recordSpend(c, Progression.Stat.DEFENSE)
        Progression.recordSpend(c, Progression.Stat.STAMINA)
        assertEquals(3, CharacterTuning.spentPoints(c))
        assertTrue(CharacterTuning.resetStats(c).ok)
        assertEquals(0, CharacterTuning.spentPoints(c))
        // The next run at level 4 has all nine points free.
        val r = Run(c)
        r.level = 4
        Progression.restore(r, Progression.savedSpend(c))
        assertEquals(9, r.levelPoints)
        assertEquals(0, r.defBonus)
    }

    @Test fun nothingChangesWhileARunIsSaved() {
        val c = hero()
        Progression.recordSpend(c, Progression.Stat.STRENGTH)
        c.extra["midRunSave"] = JsonObject(mapOf("floor" to JsonPrimitive(3)))
        assertFalse(CharacterTuning.resetStats(c).ok)
        assertFalse(CharacterTuning.setDifficulty(c, Difficulty.FORSAKEN).ok)
        assertFalse(CharacterTuning.setSecondClass(c, "Mage").ok)
        assertEquals(1, CharacterTuning.spentPoints(c))
        c.extra["midRunSave"] = JsonNull
        assertTrue(CharacterTuning.resetStats(c).ok, "a cleared save counts as no run")
    }

    @Test fun changingDifficulty() {
        val c = hero()
        assertFalse(CharacterTuning.setDifficulty(c, Difficulty.WANDERER).ok, "already on it")
        assertTrue(CharacterTuning.setDifficulty(c, Difficulty.IMPOSSIBLE).ok)
        assertEquals(Difficulty.IMPOSSIBLE, c.difficultyLevel)
        assertEquals(1, Run(c).lives)
        assertFalse(CharacterTuning.setDifficulty(c, Difficulty.ENDLESS).ok, "Endless is a mode")
        val e = hero(); e.difficulty = "Endless"
        assertFalse(CharacterTuning.setDifficulty(e, Difficulty.WANDERER).ok)
    }

    @Test fun aSecondClassMixesItsSkillsIn() {
        val c = hero("Warrior")
        val choices = CharacterTuning.classChoices(c)
        assertFalse("Warrior" in choices)
        val other = choices.first { it != "Warrior" && Skills.all(it).isNotEmpty() }
        assertFalse(CharacterTuning.setSecondClass(c, "Warrior").ok, "not your own class")
        assertFalse(CharacterTuning.setSecondClass(c, "Nonsense").ok)
        assertTrue(CharacterTuning.setSecondClass(c, other).ok)
        assertEquals(other, CharacterTuning.secondClass(c))
        val r = Run(c)
        assertEquals(other, r.secondClass)
        Skills.start(r, SeededDice(7u))
        val theirs = Skills.all(other).map { it.effect }.toSet()
        assertTrue(r.skillPool.any { it in theirs }, "the second class's skills are in the pool")
        // Taking one resolves to a real skill.
        val pick = r.skillPool.first { it in theirs }
        r.skillChoices = listOf(pick)
        assertNotNull(Skills.pick(r, pick))
        assertTrue(Skills.unlocked(r).any { it.effect == pick })
        assertTrue(CharacterTuning.setSecondClass(c, null).ok)
        assertNull(CharacterTuning.secondClass(c))
        assertNull(Run(c).secondClass)
    }

    @Test fun theFairyAndTheAltarTradeOneThingForAnother() {
        val r = Run(hero())
        r.atkBonus = 5; r.defBonus = 2; r.maxHp = 100; r.hp = 100
        val o = Bargains.choose(Bargains.fairyId, 0, r)!!
        assertEquals(125, r.maxHp); assertEquals(3, r.atkBonus); assertTrue(o.message.isNotEmpty())
        Bargains.choose(Bargains.fairyId, 1, r)
        assertEquals(110, r.maxHp); assertEquals(6, r.atkBonus)
        Bargains.choose(Bargains.fairyId, 2, r)
        assertEquals(9, r.atkBonus); assertEquals(0, r.defBonus)
        val before = Triple(r.maxHp, r.atkBonus, r.defBonus)
        Bargains.choose(Bargains.fairyId, 3, r)
        assertEquals(before, Triple(r.maxHp, r.atkBonus, r.defBonus), "sending her away changes nothing")
        Bargains.choose(Bargains.altarId, 0, r)
        assertEquals(4, r.defBonus); assertEquals(100, r.maxHp)
        Bargains.choose(Bargains.altarId, 1, r)
        assertEquals(130, r.maxHp); assertEquals(8, r.atkBonus)
        Bargains.choose(Bargains.altarId, 2, r)
        assertEquals(11, r.atkBonus); assertEquals(2, r.defBonus)
        assertNull(Bargains.choose("shrine", 0, r))
    }

    @Test fun aTradeNeverLeavesYouUnableToPlay() {
        val r = Run(hero())
        r.maxHp = 35; r.hp = 5; r.atkBonus = 0; r.defBonus = 0
        repeat(5) { Bargains.choose(Bargains.fairyId, 1, r) }
        assertTrue(r.maxHp >= 30)
        assertTrue(r.hp >= 1)
        repeat(5) { Bargains.choose(Bargains.altarId, 1, r) }
        assertTrue(r.atkBonus >= 0)
        repeat(5) { Bargains.choose(Bargains.altarId, 2, r) }
        assertTrue(r.defBonus >= -3)
    }

    @Test fun theBargainsCanBeFound() {
        assertNotNull(Encounters.event(Bargains.fairyId))
        assertNotNull(Encounters.event(Bargains.altarId))
        val r = Run(hero())
        r.pendingEvent = Bargains.altarId
        val out = Encounters.choose(0, r, SeededDice(1u), Wallet(MemoryStore()))
        assertTrue(out.message.contains("Stoneheart"))
    }

    @Test fun noHitTakesMoreThanAThirdOfYourHealth() {
        val r = Run(hero())
        r.maxHp = 1000; r.hp = 1000
        r.debuffImmune = true   // 12.5: a boss's poison is damage over time, not part of the hit
        val boss = Enemy(name = "Queen Verdana", icon = "🌹", hp = 18000, maxHp = 18000, atk = 2000..2400, gold = 1..2)
        boss.isBoss = true
        r.inCombat = true
        r.enemy = boss
        val dice = SeededDice(3u)
        repeat(5) {
            r.hp = 1000
            Combat.takeTurn(r, PlayerAction.defend, dice)
            assertTrue(1000 - r.hp <= 350, "one hit took ${1000 - r.hp}")
        }
    }

    @Test fun skillUpgradesHelpSkillsThatDontDealDamage() {
        fun meld(level: Int?): Int {
            val r = Run(hero("VoidWalker"))
            r.inCombat = true
            r.enemy = Enemy(name = "Rat", icon = "🐀", hp = 500, maxHp = 500, atk = 1..1, gold = 1..1)
            r.unlockedSkills = listOf("shadow-meld")
            r.maxHp = 500; r.hp = 100; r.sp = 50; r.maxSp = 100
            if (level != null) r.skillLevels = r.skillLevels + (Home.skillKey("VoidWalker", "Shadow Meld") to level)
            Skills.use(r, "shadow-meld", SeededDice(1u))
            return r.hp
        }
        assertTrue(meld(5) > meld(null), "level 5 heals more than level 1")
    }
}

class ResetTest {
    private fun legacyHero(level: Int = 30, skills: List<String>): PlayerCharacter {
        val c = PlayerCharacter.create("Jared", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER, runMode = "legacy")
        c.persistLevel = level
        c.extra["persistXp"] = JsonPrimitive(120)
        c.extra["persistSkills"] = JsonArray(skills.map { JsonPrimitive(it) })
        c.extra["prestige"] = JsonPrimitive(10)
        c.dungeonTier = 6
        return c
    }

    private val warriorSkills get() = Skills.all("Warrior").map { it.effect }.take(5)

    /** A run started the way the app starts one. */
    private fun start(c: PlayerCharacter, seed: Int = 4): Run {
        val r = Run(c)
        Legacy.start(r, c)
        Multiclass.start(r, c)
        val d = SeededDice(seed.toULong())
        Skills.start(r, d)
        Skills.offerRepick(r, d)
        return r
    }

    @Test fun resetLevelKeepsTheStars() {
        val c = legacyHero(skills = warriorSkills)
        val o = CharacterTuning.resetLevel(c)
        assertTrue(o.ok, o.message)
        assertEquals(1, c.persistLevel)
        assertEquals(1, c.dungeonTier)
        assertEquals(10, Prestige.stars(c), "no star taken, none given")
        assertTrue(CharacterTuning.savedSkills(c).isEmpty())
        assertFalse(CharacterTuning.resetLevel(c).ok, "already level 1")
        assertEquals(1, start(c).level)
    }

    @Test fun resetSkillsHandsThePicksBack() {
        val c = legacyHero(skills = warriorSkills)
        val o = CharacterTuning.resetSkills(c)
        assertTrue(o.ok, o.message)
        assertEquals(30, c.persistLevel, "the level stays")
        assertTrue(o.message.contains("4 skills"), o.message)
        val r = start(c)
        assertEquals(1, r.unlockedSkills.size, "the class's first skill")
        assertEquals(4, r.skillRepicks)
        assertTrue(r.skillChoices.isNotEmpty(), "the first choice is waiting")
        repeat(4) { assertNotNull(Skills.pick(r, r.skillChoices[0])) }
        assertEquals(5, r.unlockedSkills.size)
        assertNull(r.skillRepicks)
        assertTrue(r.skillChoices.isEmpty(), "done: nothing more on offer")
        Legacy.keepSkills(c, r)
        assertEquals(5, CharacterTuning.savedSkills(c).size)
        assertNull(c.extra["skillRepicks"])
    }

    @Test fun unfinishedPicksWaitForTheNextRun() {
        val c = legacyHero(skills = warriorSkills)
        CharacterTuning.resetSkills(c)
        val r = start(c)
        Skills.pick(r, r.skillChoices[0])
        Legacy.keepSkills(c, r)
        assertEquals(3, c.extra["skillRepicks"].asNumber()?.toInt())
        val again = start(c)
        assertEquals(2, again.unlockedSkills.size)
        assertEquals(3, again.skillRepicks)
    }

    @Test fun repicksOfferTheSecondClassToo() {
        val c = legacyHero(skills = warriorSkills)
        CharacterTuning.setSecondClass(c, "Assassin")
        c.extra["classLevels"] = JsonObject(mapOf("Warrior" to JsonPrimitive(25), "Assassin" to JsonPrimitive(5)))
        CharacterTuning.resetSkills(c)
        val assassin = Skills.all("Assassin").filter { it.tier != "legendary" }.map { it.effect }.toSet()
        val legendary = Skills.all("Assassin").filter { it.tier == "legendary" }.map { it.effect }.toSet()
        var saw = false
        for (seed in 0 until 30) {
            val r = start(c, seed)
            assertFalse(r.skillChoices.any { it in legendary }, "Assassin level 5: no legendary Assassin skills")
            if (r.skillChoices.any { it in assassin }) saw = true
        }
        assertTrue(saw, "Assassin skills are offered")
    }

    @Test fun onlyLegacyHeroesAndNotMidRun() {
        val plain = PlayerCharacter.create("A", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        assertFalse(CharacterTuning.resetLevel(plain).ok)
        assertFalse(CharacterTuning.resetSkills(plain).ok)
        val busy = legacyHero(skills = warriorSkills)
        busy.extra["midRunSave"] = JsonObject(emptyMap())
        assertFalse(CharacterTuning.resetLevel(busy).ok)
        assertFalse(CharacterTuning.resetSkills(busy).ok)
        val one = legacyHero(skills = warriorSkills.take(1))
        assertFalse(CharacterTuning.resetSkills(one).ok, "only the first skill: nothing to reset")
    }
}
