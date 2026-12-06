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

/** Ports the skill tests that need a fight (DungeonCoreTests, NewSkillsTests, EnemyMovesTests). */
class SkillUseTest {
    private fun newRun(cls: String, race: String = "Human") =
        Run(PlayerCharacter.create("S", cls, race, "Thief", "Crypt of Malachar", Difficulty.WANDERER))
    private val dummy get() = Enemy(name = "Dummy", icon = "", hp = 500, maxHp = 500, atk = 10..10, gold = 1..1)

    @Test fun damageSkillThenCounter() {
        val r = newRun("Warrior")
        r.unlockedSkills = listOf("shield-bash")
        Combat.begin(r, dummy)
        val res = Skills.use(r, "shield-bash", LoadedDice(listOf(10, 10)))
        assertEquals(9, res.playerDamage)
        assertEquals(12, r.sp)
        assertEquals(6, r.totalDef)
        assertNotNull(res.enemyDamage)
    }

    @Test fun freeSkillsSkipTheCounterAndStunsBlockIt() {
        val r = newRun("Paladin")
        r.unlockedSkills = listOf("lay-on-hands")
        r.hp = 50
        Combat.begin(r, dummy)
        val heal = Skills.use(r, "lay-on-hands", LoadedDice(listOf(6)))
        assertEquals(85, r.hp)
        assertNull(heal.enemyDamage)
        val n = newRun("Naturalist")
        n.unlockedSkills = listOf("entangle")
        Combat.begin(n, dummy)
        assertNull(Skills.use(n, "entangle", LoadedDice(listOf(10))).enemyDamage)
        assertEquals(n.maxHp, n.hp)
    }

    @Test fun notEnoughSPDoesNothing() {
        val r = newRun("Warrior")
        r.unlockedSkills = listOf("indomitable")
        Combat.begin(r, dummy)
        assertFalse(Skills.use(r, "indomitable", LoadedDice()).acted)
        assertEquals(20, r.sp)
    }

    @Test fun shieldsDodgesAndDamageOverTime() {
        val r = newRun("Sorcerer")
        r.unlockedSkills = listOf("mana-shield")
        Combat.begin(r, dummy)
        val d = LoadedDice(listOf(10, 10, 10))
        Skills.use(r, "mana-shield", d)
        Combat.takeTurn(r, PlayerAction.defend, d)
        assertEquals(70, r.hp)
        assertEquals(19, r.fight.shield)
        val v = newRun("Naturalist")
        v.unlockedSkills = listOf("venom")
        Combat.begin(v, dummy)
        val d2 = LoadedDice(listOf(10, 10, 10))
        Skills.use(v, "venom", d2)
        Combat.takeTurn(v, PlayerAction.defend, d2)
        assertEquals(2, v.enemy?.dotTurns)
        assertEquals(500 - 5 - 8, v.enemy?.hp)
    }

    @Test fun previouslyBrokenSkillsNowWork() {
        val r = newRun("Elementalist")
        r.unlockedSkills = listOf("fireball")
        Combat.begin(r, dummy)
        assertEquals(18, Skills.use(r, "fireball", LoadedDice(listOf(10, 10), listOf(false))).playerDamage)
        val ranger = newRun("Ranger")
        ranger.unlockedSkills = listOf("aimed-shot")
        Combat.begin(ranger, dummy)
        assertEquals(16, Skills.use(ranger, "aimed-shot", LoadedDice(listOf(10, 10))).playerDamage)
    }

    @Test fun everySkillWorksInAFight() {
        val dice = SeededDice(77u)
        for (c in GameData.classes) for (s in Skills.all(c.id)) repeat(5) {
            val r = newRun(c.id)
            r.sp = 200; r.maxSp = 200; r.gold = 50; r.kills = 4
            r.unlockedSkills = Skills.all(c.id).map { it.effect }
            r.lastSkill = Skills.all(c.id)[0].effect
            Combat.begin(r, Enemy(name = "Golem", icon = "", hp = 300, maxHp = 300, atk = 5..15, gold = 1..1))
            Combat.takeTurn(r, PlayerAction.attack, dice)
            val res = Skills.use(r, s.effect, dice)
            val id = "${c.id}/${s.effect}"
            assertTrue(res.acted, id)
            assertTrue(r.hp >= 0, id)
            assertTrue(r.hp <= r.maxHp, id)
            r.enemy?.let { assertTrue(it.hp >= 0, id) }
            repeat(4) { if (r.inCombat) Combat.takeTurn(r, PlayerAction.attack, dice) }
        }
    }

    private fun fightRun(cls: String, effect: String): Run {
        val r = newRun(cls)
        r.inCombat = true
        r.enemy = Enemy(name = "Dummy", icon = "🎯", hp = 1000, maxHp = 1000, atk = 1..1, gold = 1..1)
        r.unlockedSkills = listOf(effect)
        r.maxHp = 200; r.hp = 100; r.sp = 50; r.maxSp = 100
        return r
    }

    private val batch1 = mapOf(
        "Cleric" to listOf("mending-touch", "radiant-spark", "candle-ward", "rebuke", "beacon-of-hope", "holy-fire", "sacred-vow", "choir-of-angels", "divine-intervention", "judgment-day"),
        "Wizard" to listOf("arcane-dart", "mirror-image", "fire-bolt", "runic-ward", "lightning-lance", "dispel", "arcane-echo", "disintegrate", "wizards-tower", "prismatic-spray"),
        "Elementalist" to listOf("ember-whip", "granite-skin", "gust", "frostbite", "magma-fist", "tidal-wave", "static-field", "avatar-of-storms", "primal-fusion", "eruption"),
        "VoidWalker" to listOf("void-lash", "blink", "hollow-touch", "unravel", "rift-tear", "event-horizon", "null-spike", "starless-night", "void-embrace", "erase"),
        "ShadowMage" to listOf("gloom-bolt", "whisper-of-fear", "shadow-leech", "veil", "umbral-chains", "dark-harvest", "doppelganger", "eclipse", "shadow-puppet", "abyss-lord"),
        "Shaman" to listOf("sh-chain-lightning", "sh-healing-totem", "sh-wind-shear", "sh-spirit-drum", "sh-spirit-wolf", "sh-rain-call", "sh-magma-totem", "sh-elemental-fury", "sh-spirit-walk", "sh-thunderstorm"),
        "Arcanist" to listOf("arc-mana-lance", "arc-study", "arc-glyph", "arc-missiles", "arc-mana-drain", "arc-null-field", "arc-rune-of-power", "arc-astral-beam", "arc-infinite-loop", "arc-unravel"),
        "PlagueDoctor" to listOf("pd-adrenaline", "pd-scalpel", "pd-poultice", "pd-contagion", "pd-crows-feast", "pd-fumigate", "pd-diagnosis", "pd-purge-by-fire", "pd-patient-zero", "pd-bring-out-dead"),
        "Artificer" to listOf("ar-wrench", "ar-bear-trap", "ar-battery", "ar-rocket", "ar-power-armor", "ar-drones", "ar-magnet", "ar-mech-suit", "ar-gear-grinder", "ar-chain-reaction"),
        "TimeMage" to listOf("quicken", "second-hand", "borrowed-time", "hourglass-shield", "time-bomb", "echo-strike", "freeze-frame", "rewind-the-wound", "accelerate", "aging-curse"),
        "BloodKnight" to listOf("red-edge", "bloodlust", "clotted-guard", "open-vein", "crimson-thorns", "sanguine-feast", "blood-for-blood", "scarlet-tide", "vampire-lord", "heartstopper"),
        "Druid" to listOf("moonbeam", "leaf-shield", "stag-charge", "healing-rain", "panther-form", "strangling-vines", "lunar-blessing", "wyrm-form", "gaias-heart", "tempest"),
        "Warlock" to listOf("hellfire-spark", "minor-pact", "evil-eye", "dread", "imp-swarm", "curse-of-weakness", "soul-siphon", "summon-archfiend", "madness", "abyssal-gate"),
        "DeathKnight" to listOf("frost-strike", "bone-armor", "blood-boil", "ghoul-bite", "howling-blast", "anti-magic-shell", "rune-strike", "frost-wyrm", "crown-of-winter", "undeath"),
        "Ranger" to listOf("twin-arrows", "hawk-strike", "hide-in-brush", "fire-arrow", "animal-companion", "headshot", "snare-trap", "arrow-storm", "spirit-of-the-hunt", "one-shot-one-kill"),
        "Sentinel" to listOf("shield-slam", "hold-the-line", "guardians-resolve", "riposte", "watchtower", "stoneguard", "shieldbreaker", "living-fortress", "vengeful-aegis", "the-last-wall"),
        "Naturalist" to listOf("boar-rush", "spore-cloud", "herbal-poultice", "owl-eyes", "wolf-pack", "thick-barkskin", "hornet-nest", "great-bears-maul", "wild-hunt", "rebirth-of-spring"),
        "Sorcerer" to listOf("magic-missile", "ember-spark", "arcane-ward", "focus", "thunderclap", "ice-prison", "mana-scorch", "falling-meteor", "starfall", "overchannel"),
        "Necromancer" to listOf("bone-spear", "blood-siphon", "grave-chill", "wither", "haunt", "grave-rise", "soul-rot", "bone-colossus", "reapers-toll", "unholy-covenant"),
        "Berserker" to listOf("wild-swing", "seething", "bloodletting", "savage-bite", "skull-crusher", "pain-fuel", "whirlwind", "unchained", "blood-moon-fury", "last-berserk"),
        "Bard" to listOf("sharp-note", "jig", "encore", "drumbeat", "brass-blast", "mocking-verse", "ballad-of-ages", "showstopper", "standing-ovation", "sirens-song"),
        "Alchemist" to listOf("fire-flask", "tonic", "frost-vial", "quick-mix", "shrapnel-bomb", "iron-skin-draught", "caustic-cloud", "magma-grenade", "mutagen", "liquid-gold-elixir"),
        "Warrior" to listOf("shoulder-charge", "second-wind", "pommel-strike", "brace", "cleave", "rallying-shout", "iron-retort", "earthsplitter", "banner-of-the-fallen", "last-light"),
        "Monk" to listOf("palm-strike", "deflecting-hands", "breath-of-stone", "flowing-kicks", "chi-burst", "still-water", "mirror-palm", "hundred-fists", "empty-mind", "phoenix-palm"),
        "Assassin" to listOf("throat-jab", "caltrops", "quick-fingers", "vanish", "kidney-shot", "venom-cocktail", "expose-weakness", "thousand-shadows", "silent-death", "blade-dancer"),
        "Paladin" to listOf("shield-of-faith", "righteous-blow", "blessing", "holy-ward", "hammer-of-light", "oath-of-vengeance", "purify", "avenging-wings", "martyrs-light", "aegis-of-dawn"),
    )

    @Test fun everyNewSkillHasItsOwnBehaviourAndWorksInAFight() {
        for ((cls, effects) in batch1) for (e in effects) {
            assertNotNull(SkillTable.specs["$cls/$e"], "$cls/$e has no behaviour")
            val r = fightRun(cls, e)
            val enemyHp = r.enemy!!.hp; val hp = r.hp; val sp = r.sp
            val res = Skills.use(r, e, SeededDice(7u))
            assertTrue(res.acted, "$cls/$e: ${res.announcement}")
            val changed = r.enemy?.let { it.hp != enemyHp } ?: true
            assertTrue(changed || r.hp != hp || r.sp != sp || r.fight != fightRun(cls, e).fight || r.freeSkills > 0, "$cls/$e did nothing")
        }
    }

    @Test fun focusGivesSPBack() {
        val r = fightRun("Sorcerer", "focus")
        Skills.use(r, "focus", SeededDice(1u))
        assertEquals(55, r.sp)
    }

    @Test fun aFewNumbers() {
        val d = SeededDice(1u)
        val r = fightRun("Paladin", "blessing")
        Skills.use(r, "blessing", d)
        assertTrue(r.hp >= 119)
        val s = fightRun("Assassin", "silent-death")
        s.enemy!!.hp = 250
        Skills.use(s, "silent-death", d)
        assertTrue(s.enemy == null || s.enemy!!.hp <= 0)
    }

    private fun apocalypse(cls: String) = newRun(cls).also { r ->
        val axe = ItemTables.cryptShop.first { it.name == "Battle Axe" }
        r.equippedWeapon = axe.copy(extra = axe.extra + ("rarityEffect" to JsonPrimitive("apocalypse")))
    }

    @Test fun apocalypseCannotLoopFreeSkills() {
        val s = apocalypse("Sorcerer")
        s.unlockedSkills = listOf("arcane-armor")
        Combat.begin(s, dummy)
        val d = LoadedDice()
        assertTrue(Skills.use(s, "arcane-armor", d).acted)
        repeat(100) { assertFalse(Skills.use(s, "arcane-armor", d).acted) }
        assertEquals(40, s.fight.shield)
        val m = apocalypse("Monk")
        m.unlockedSkills = listOf("enlightenment")
        Combat.begin(m, dummy)
        val maxSp = m.maxSp
        assertTrue(Skills.use(m, "enlightenment", d).acted)
        repeat(50) { assertFalse(Skills.use(m, "enlightenment", d).acted) }
        assertEquals(maxSp + 10, m.maxSp)
        Combat.begin(m, dummy)
        assertTrue(Skills.use(m, "enlightenment", d).acted)
        assertEquals(maxSp + 20, m.maxSp)
    }

    private fun walker(): Run {
        val r = Run(PlayerCharacter.create("V", "VoidWalker", "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER))
        r.unlockedSkills = listOf("shadow-meld", "the-void", "void-mastery")
        r.sp = 200; r.maxSp = 200
        Combat.begin(r, Enemy(name = "D", icon = "", hp = 9999, maxHp = 9999, atk = 1..1, gold = 1..1))
        return r
    }

    @Test fun aFreeSkillWorksOnceATurn() {
        val r = walker()
        val d = LoadedDice()
        assertTrue(Skills.use(r, "shadow-meld", d).acted)
        val again = Skills.use(r, "shadow-meld", d)
        assertFalse(again.acted)
        assertTrue(again.announcement?.contains("already used this turn") == true)
        Combat.takeTurn(r, PlayerAction.attack, d)
        assertTrue(Skills.use(r, "shadow-meld", d).acted, "a new turn")
    }

    @Test fun theVoidAndVoidMasteryCountOnceARun() {
        val r = walker()
        val d = LoadedDice()
        assertTrue(Skills.use(r, "the-void", d).acted)
        assertTrue(Skills.use(r, "void-mastery", d).acted)
        val bonus = r.allDamageBonus; val atk = r.atkBonus
        Combat.begin(r, Enemy(name = "D2", icon = "", hp = 9999, maxHp = 9999, atk = 1..1, gold = 1..1))
        assertFalse(Skills.use(r, "the-void", d).acted)
        assertFalse(Skills.use(r, "void-mastery", d).acted)
        assertEquals(bonus, r.allDamageBonus)
        assertEquals(atk, r.atkBonus)
    }
}
