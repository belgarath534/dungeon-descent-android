package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private fun newRun(cls: String = "Warrior") = Run(PlayerCharacter.create("Hero", cls, "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))

/** Ports the skill tests in DungeonCoreTests.swift and NewSkillsTests.swift that don't need a fight. */
class SkillsTest {
    @Test fun everyClassStartsWithASkillFromItsOwnList() {
        for (c in GameData.classes) {
            val r = newRun(c.id)
            Skills.start(r, SeededDice(1u))
            assertEquals(1, r.unlockedSkills.size, c.id)
            assertNotNull(Skills.skill(r.unlockedSkills[0], c.id), c.id)
            assertEquals(Skills.all(c.id).size - 1, r.skillPool.size, c.id)
        }
        val w = newRun("Warrior")
        Skills.start(w, SeededDice(2u))
        assertEquals(listOf("shield-bash"), w.unlockedSkills)
    }

    @Test fun offeringAndPickingRemovesTheOthers() {
        val r = newRun("Monk")
        val d = SeededDice(3u)
        Skills.start(r, d)
        Skills.offer(r, d)
        assertEquals(3, r.skillChoices.size)
        assertEquals(setOf("common", "rare", "legendary"), r.skillChoices.mapNotNull { Skills.skill(it, "Monk")?.tier }.toSet())
        val pick = r.skillChoices[1]
        val others = r.skillChoices.filter { it != pick }
        Skills.pick(r, pick)
        assertTrue(pick in r.unlockedSkills)
        assertTrue(r.skillChoices.isEmpty())
        for (o in others) assertFalse(o in r.skillPool)
    }

    @Test fun everyClassGainsFourThreeAndThreeAndEachHasItsBehaviour() {
        val batch = mapOf(
            "Cleric" to listOf("mending-touch", "radiant-spark", "candle-ward", "rebuke", "beacon-of-hope", "holy-fire", "sacred-vow", "choir-of-angels", "divine-intervention", "judgment-day"),
            "Warrior" to listOf("shoulder-charge", "second-wind", "pommel-strike", "brace", "cleave", "rallying-shout", "iron-retort", "earthsplitter", "banner-of-the-fallen", "last-light"),
            "Artificer" to listOf("ar-wrench", "ar-bear-trap", "ar-battery", "ar-rocket", "ar-power-armor", "ar-drones", "ar-magnet", "ar-mech-suit", "ar-gear-grinder", "ar-chain-reaction"),
        )
        for ((cls, effects) in batch) {
            val skills = Skills.all(cls)
            assertEquals(25, skills.size, cls)
            assertEquals(listOf("common", "common", "common", "common", "rare", "rare", "rare", "legendary", "legendary", "legendary"),
                effects.mapNotNull { e -> skills.firstOrNull { it.effect == e }?.tier }, cls)
            for (e in effects) assertNotNull(SkillTable.specs["$cls/$e"], "$cls/$e has no behaviour")
        }
    }

    @Test fun everySkillInTheGameHasABehaviour() {
        // Every class skill is in the table (the Swift table covers all of them).
        for ((cls, list) in GameContent.shared.classSkills) for (s in list) {
            assertTrue(SkillTable.specs.containsKey("$cls/${s.effect}") || s.effect == "smoke-bomb", "$cls/${s.effect}")
        }
        assertEquals(648, SkillTable.specs.size)
    }

    @Test fun specsReadLikeTheirDescriptions() {
        val bash = SkillTable.spec("Warrior", "shield-bash")
        assertEquals(0.9, bash.dmg); assertEquals(3, bash.fightDef)
        val backstab = SkillTable.spec("Assassin", "backstab")
        assertEquals(3.0, backstab.dmg); assertEquals(0.35, backstab.playerMiss)
        assertTrue(SkillTable.spec("Monk", "iron-body").oncePerFight)
        // A copy: changing it leaves the table alone.
        bash.heal = 99
        assertEquals(0, SkillTable.spec("Warrior", "shield-bash").heal)
        // Smoke Bomb works for anyone; an unknown skill is a plain hit.
        assertTrue(SkillTable.spec("Warrior", "smoke-bomb").escapes)
        assertEquals(1.0, SkillTable.spec("Warrior", "no-such-skill").dmg)
    }

    @Test fun costsAfterDiscounts() {
        val r = newRun("Warrior")
        val s = Skill("Test", "x", "", 10, "common", "test")
        assertEquals(10, Skills.cost(s, r))
        r.halfCostSkills = true
        assertEquals(5, Skills.cost(s, r))
        r.freeSkills = 1
        assertEquals(0, Skills.cost(s, r))
    }

    @Test fun movingSkillsInTheBook() {
        val r = newRun("Warrior")
        r.unlockedSkills = listOf("shield-bash", "war-cry", "taunt")
        assertEquals(1, Skills.move(r, "taunt", -1))
        assertEquals(listOf("shield-bash", "taunt", "war-cry"), r.unlockedSkills)
        assertNull(Skills.move(r, "shield-bash", -1))
    }
}

/** Ports SkillTabsTests. */
class SkillTabsTest {
    @Test fun skillsSpreadAcrossTheTabs() {
        val count = mutableMapOf<SkillTabs.Tab, Int>()
        for (cls in GameContent.shared.classSkills.keys) for (s in Skills.all(cls)) {
            val t = SkillTabs.tab(s.effect, cls); count[t] = (count[t] ?: 0) + 1
        }
        for (t in SkillTabs.Tab.entries) assertTrue((count[t] ?: 0) > 40, t.title)
    }

    @Test fun someSkillsLandWhereTheyShould() {
        assertEquals(SkillTabs.Tab.ATTACK, SkillTabs.tab("pd-scalpel", "PlagueDoctor"))
        assertEquals(SkillTabs.Tab.HEALING, SkillTabs.tab("sh-healing-totem", "Shaman"))
        assertEquals(SkillTabs.Tab.DEFENSE, SkillTabs.tab("arc-null-field", "Arcanist"))
        assertEquals(SkillTabs.Tab.BUFFS, SkillTabs.tab("ar-power-armor", "Artificer"))
        assertEquals(SkillTabs.Tab.HEALING, SkillTabs.tab("shadow-meld", "VoidWalker"))
        assertEquals(listOf(SkillTabs.Tab.ATTACK, SkillTabs.Tab.HEALING), SkillTabs.present(listOf("pd-scalpel", "pd-poultice"), "PlagueDoctor"))
    }
}

/** Ports MulticlassTests. */
class MulticlassTest {
    private fun hero(second: String? = "Assassin", legacy: Boolean = true): PlayerCharacter {
        val c = PlayerCharacter.create("Leo", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER,
            runMode = if (legacy) "legacy" else "classic")
        if (second != null) CharacterTuning.setSecondClass(c, second)
        return c
    }

    private fun run(c: PlayerCharacter, level: Int = 1, seed: ULong = 3u): Run {
        val r = Run(c)
        r.level = level
        Multiclass.start(r, c)
        Skills.start(r, SeededDice(seed))
        return r
    }

    private fun levelUp(r: Run, seed: ULong = 5u) {
        r.level += 1
        r.skillChoices = emptyList()
        Skills.offer(r, SeededDice(seed))
    }

    private fun assassin(effect: String) = Skills.all("Assassin").firstOrNull { it.effect == effect }

    private fun levels(vararg p: Pair<String, Int>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second.toDouble()) })

    @Test fun singleClassHeroesAreUnchanged() {
        val r = run(hero(second = null), level = 12)
        assertNull(r.classLevels)
        assertFalse(Multiclass.isMulticlass(r))
        assertEquals(12, Multiclass.level(r, "Warrior"))
        levelUp(r)
        assertFalse(r.skillChoices.isEmpty(), "skills offered right away")
        assertFalse(Multiclass.choosing(r))
    }

    @Test fun aNewSecondClassStartsAtLevelZero() {
        val r = run(hero(), level = 14)
        assertEquals(mapOf("Warrior" to 14, "Assassin" to 0), r.classLevels)
        assertEquals("Warrior 14, Assassin 0", Multiclass.summary(r))
    }

    @Test fun theFirstTenLevelsAreTheMainClasss() {
        val r = run(hero(), level = 1)
        repeat(9) { levelUp(r) }
        assertEquals(10, r.level)
        assertEquals(10, r.classLevels?.get("Warrior"))
        assertFalse(Multiclass.choosing(r))
        levelUp(r)
        assertTrue(Multiclass.choosing(r), "level 11 asks")
        assertTrue(r.skillChoices.isEmpty(), "no skills until a class is chosen")
    }

    @Test fun aClassLevelOffersThatClasssSkillsAndRareOnesWait() {
        val r = run(hero(), level = 10)
        levelUp(r)
        assertNotNull(Multiclass.take(r, "Assassin", SeededDice(9u)))
        assertEquals(1, r.classLevels?.get("Assassin"))
        assertFalse(r.skillChoices.isEmpty())
        for (s in r.skillChoices) {
            val skill = assassin(s)
            assertNotNull(skill, "$s is an Assassin skill")
            assertEquals("common", skill.tier, "Assassin level 1: commons only")
        }
    }

    @Test fun rareAtLevelFourLegendaryAtNine() {
        val c = hero()
        c.extra["classLevels"] = levels("Warrior" to 10, "Assassin" to 3)
        val r = run(c, level = 13)
        assertEquals(3, r.classLevels?.get("Assassin"))
        var sawRare = false
        for (seed in 0 until 40) {
            val t = r.snapshot()
            levelUp(t, seed.toULong())
            Multiclass.take(t, "Assassin", SeededDice(seed.toULong()))
            assertEquals(4, t.classLevels?.get("Assassin"))
            assertFalse(t.skillChoices.any { assassin(it)?.tier == "legendary" })
            if (t.skillChoices.any { assassin(it)?.tier == "rare" }) sawRare = true
        }
        assertTrue(sawRare, "rare Assassin skills at Assassin level 4")
        r.classLevels = mapOf("Warrior" to 10, "Assassin" to 8)
        r.level = 18
        levelUp(r)
        Multiclass.take(r, "Assassin", SeededDice(2u))
        assertTrue(r.skillChoices.any { assassin(it)?.tier == "legendary" }, "level 9: legendary")
    }

    @Test fun theMainClassKeepsItsOwnSkills() {
        val r = run(hero(), level = 10)
        levelUp(r)
        Multiclass.take(r, "Warrior", SeededDice(4u))
        assertEquals(11, r.classLevels?.get("Warrior"))
        val warrior = Skills.all("Warrior").map { it.effect }.toSet()
        assertFalse(r.skillChoices.isEmpty())
        assertTrue(r.skillChoices.all { it in warrior })
    }

    @Test fun twoLevelsAtOnceAskTwice() {
        val r = run(hero(), level = 11)
        r.classLevels = mapOf("Warrior" to 11, "Assassin" to 0)
        r.level = 13
        val d = SeededDice(1u)
        Skills.offer(r, d)
        assertEquals(2, Multiclass.owed(r))
        Multiclass.take(r, "Assassin", d)
        assertTrue(r.skillChoices.isEmpty(), "one more to choose")
        Multiclass.take(r, "Warrior", d)
        assertFalse(r.skillChoices.isEmpty())
        assertEquals(mapOf("Warrior" to 12, "Assassin" to 1), r.classLevels)
        assertNull(Multiclass.take(r, "Warrior", d), "nothing left to take")
    }

    @Test fun theSecondClasssTraitWakesAtLevelThree() {
        val c = hero()
        c.extra["classLevels"] = levels("Warrior" to 10, "Assassin" to 2)
        val r = run(c, level = 12)
        r.classTraits = true
        assertTrue(ClassTraits.on(r, "Warrior"))
        assertFalse(ClassTraits.on(r, "Assassin"))
        r.classLevels = mapOf("Warrior" to 10, "Assassin" to 3)
        assertTrue(ClassTraits.on(r, "Assassin"))
    }

    @Test fun eachClassChoosesItsPathAtItsOwnLevelFive() {
        val c = hero()
        c.extra["classLevels"] = levels("Warrior" to 10, "Assassin" to 4)
        val r = run(c, level = 14)
        assertEquals("Warrior", Subclasses.pendingClass(r), "the main path first")
        val warriorPath = Subclasses.options("Warrior")[0].id
        Subclasses.choose(r, warriorPath)
        assertEquals(warriorPath, r.subclass)
        assertNull(Subclasses.pendingClass(r), "Assassin is only level 4")
        r.classLevels = mapOf("Warrior" to 10, "Assassin" to 5)
        assertEquals("Assassin", Subclasses.pendingClass(r))
        val assassinPath = Subclasses.options("Assassin")[1].id
        Subclasses.choose(r, assassinPath)
        assertEquals(assassinPath, r.subclass2)
        assertEquals(warriorPath, r.subclass, "the main path stays")
        assertTrue(Subclasses.has(r, warriorPath) && Subclasses.has(r, assassinPath))
        assertNull(Subclasses.pendingClass(r))
        assertEquals(assassinPath, Subclasses.current2(r)?.id)
    }

    @Test fun singleClassPathAtLevelFiveAsBefore() {
        val r = run(hero(second = null), level = 4)
        assertFalse(Subclasses.pending(r))
        r.level = 5
        assertTrue(Subclasses.pending(r))
    }

    @Test fun classLevelsTravelWithTheCharacter() {
        val c = hero()
        val r = run(c, level = 12)
        r.classLevels = mapOf("Warrior" to 10, "Assassin" to 2)
        Multiclass.keep(c, r)
        assertEquals(mapOf("Warrior" to 10, "Assassin" to 2), run(c, level = 12).classLevels)
        // Saved levels that don't add up (a prestige reset) start over.
        assertEquals(mapOf("Warrior" to 1, "Assassin" to 0), run(c, level = 1).classLevels)
    }

    @Test fun changingTheSecondClassClearsItsLevels() {
        val c = hero()
        c.extra["classLevels"] = levels("Warrior" to 10, "Assassin" to 2)
        CharacterTuning.setSecondClass(c, "Bard")
        assertNull(c.extra["classLevels"])
        assertEquals(mapOf("Warrior" to 12, "Bard" to 0), run(c, level = 12).classLevels)
        CharacterTuning.setSecondClass(c, null)
        assertNull(run(c, level = 12).classLevels)
    }

    @Test fun aHeroCappedAtTenChoosesAfterLevelThree() {
        val r = run(hero(legacy = false), level = 1)
        assertEquals(10, r.levelCap)
        levelUp(r); levelUp(r)
        assertEquals(3, r.classLevels?.get("Warrior"))
        assertFalse(Multiclass.choosing(r))
        levelUp(r)
        assertTrue(Multiclass.choosing(r), "level 4 asks")
        Multiclass.take(r, "Assassin", SeededDice(1u))
        assertEquals(mapOf("Warrior" to 3, "Assassin" to 1), r.classLevels)
    }

    @Test fun names() {
        assertEquals("Blood Knight", Multiclass.name("BloodKnight"))
        assertEquals("Warrior", Multiclass.name("Warrior"))
    }
}

/** Level points, traits, relics and corruption. */
class ProgressionPartsTest {
    @Test fun spendingLevelPoints() {
        val r = newRun()
        val maxHp = r.maxHp
        assertFalse(Progression.spend(r, Progression.Stat.STRENGTH))
        r.levelPoints = 2
        r.hp = 50
        assertTrue(Progression.spend(r, Progression.Stat.STAMINA))
        assertEquals(maxHp + 10, r.maxHp)
        assertEquals(60, r.hp)
        assertTrue(Progression.spend(r, Progression.Stat.AGILITY))
        assertEquals(0.03, r.critBonus, 1e-9)
        assertEquals(0, r.levelPoints)
    }

    @Test fun levelPointsAreRecordedAndRestored() {
        val c = PlayerCharacter.create("L", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER, runMode = "legacy")
        Progression.recordSpend(c, Progression.Stat.STRENGTH)
        Progression.recordSpend(c, Progression.Stat.STRENGTH)
        assertEquals(mapOf(Progression.Stat.STRENGTH to 2), Progression.savedSpend(c))
        val r = Run(c)
        r.level = 2
        val atk = r.atkBonus
        assertEquals(2, Progression.restore(r, Progression.savedSpend(c)))
        assertEquals(atk + 4, r.atkBonus)
        assertEquals(1, r.levelPoints, "3 a level past 1, 2 put back")
        assertEquals(2, CharacterTuning.spentPoints(c))
        assertTrue(CharacterTuning.resetStats(c).ok)
        assertEquals(0, CharacterTuning.spentPoints(c))
    }

    @Test fun everyClassHasATrait() {
        for (c in GameData.classes) assertNotNull(ClassTraits.trait(c.id), c.id)
    }

    @Test fun relicsGiveTheirStatsOnce() {
        val r = newRun()
        r.dungeon = "The Abyssal Deep"
        val hp = r.maxHp
        val relic = BossRelics.drop(r)
        assertEquals("Leviathan Scale", relic?.name)
        assertEquals(hp + 25, r.maxHp)
        assertNull(BossRelics.drop(r), "already carried")
        assertEquals(7, BossRelics.incoming(r, 10))
        assertEquals(1, BossRelics.incoming(r, 2))
        assertTrue(BossRelics.isRelic(relic!!))
    }

    @Test fun corruptionThresholdsAndBackfire() {
        val r = newRun()
        r.corruption = 20
        r.floor = 5
        val (total, lines) = Corruption.lifeLost(r)!!
        assertEquals(27, total)
        assertTrue(lines.any { it.contains("whisper") })
        assertEquals(1, Corruption.goldMult(r))
        r.corruption = 100
        assertEquals(2, Corruption.goldMult(r))
        r.hp = 50
        val line = Corruption.backfire(r, "Fireball", LoadedDice(chances = listOf(true)))
        assertNotNull(line)
        assertEquals(50 - jsRound(r.maxHp * 0.10), r.hp)
    }
}
