package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive

private fun newRun(cls: String = "Warrior", dungeon: String = "Crypt of Malachar", race: String = "Human") =
    Run(PlayerCharacter.create("T", cls, race, "Thief", dungeon, Difficulty.WANDERER))

private fun foe(name: String = "Grave Rat", hp: Int = 100, atk: IntRange = 5..8, boss: Boolean = false) =
    Enemy(name, "👾", hp, hp, atk, 1..2).also { it.isBoss = boss }

/** Ports EnemyMovesTests that don't need the fight loop (EnemyMovesTests.swift). */
class EnemyMovesTest {
    private fun fight(e: Enemy): Run {
        val r = Run(PlayerCharacter.create("M", "Warrior", "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER))
        r.enemy = e; r.inCombat = true; r.sp = 40
        return r
    }
    private fun boss(name: String = "The Test Tyrant") = Enemy(name, "", 1000, 1000, 10..10, 0..0).also { it.isBoss = true }
    private fun turn(r: Run): Pair<EnemyAbilities.Move, List<String>> {
        val log = mutableListOf<String>()
        return EnemyAbilities.beforeAttack(r, LoadedDice(), log) to log
    }

    @Test fun eachBossHasThreeDifferentMovesThatNeverChange() {
        for (name in listOf("Malachar the Undying", "The Frost Queen", "Leviathan", "The Test Tyrant")) {
            val a = EnemyMoves.bossMoves(name)
            assertEquals(3, a.size); assertEquals(3, a.toSet().size, name)
            assertEquals(a, EnemyMoves.bossMoves(name))
        }
    }

    @Test fun movesMatchTheIphone() {
        // The seed is the iPhone's, so each boss has the same moves on both.
        assertEquals(EnemyMoves.seed("The Test Tyrant"), "The Test Tyrant".fold(0L) { h, c -> (h * 31 + c.code) and 0x7fffffff }.toInt())
    }

    @Test fun rotationWarnsThenLandsTheBigHit() {
        val r = fight(boss())
        val moves = EnemyMoves.bossMoves("The Test Tyrant")
        val said = mutableListOf<String>()
        for (t in 1..7) {
            val (m, log) = turn(r)
            if (t % 2 == 1) assertFalse(log.any { it.startsWith("⚡") || it.startsWith("⚠️") }, "turn $t is a plain attack")
            else said.addAll(log)
            assertFalse(m.skipAttack)
            r.enemy!!.hp = 1000
        }
        for (move in moves) assertTrue(said.any { it.contains(move.title) }, "${move.title} was used: $said")
        val (warn, wlog) = turn(r)
        assertTrue(warn.skipAttack)
        assertTrue(wlog.any { it.contains("⚠️") && it.contains("Defend") })
        assertEquals(true, r.enemy!!.windup)
        val (big, blog) = turn(r)
        assertEquals(EnemyMoves.bigHitMultiplier, big.multiplier, 0.001)
        assertTrue(big.ignoreDefense)
        assertTrue(blog.any { it.contains(EnemyMoves.bigHitName("The Test Tyrant")) })
        assertNull(r.enemy!!.windup)
    }

    @Test fun defendingBracesAgainstTheBigHit() {
        val r = fight(boss())
        r.enemy!!.windup = true; r.defending = true
        val (m, log) = turn(r)
        assertEquals(1.0, m.multiplier, 0.001); assertFalse(m.ignoreDefense)
        assertTrue(log.any { it.contains("braced") })
    }

    @Test fun belowHalfHealthTheBossUsesAMoveEveryTurn() {
        val r = fight(boss())
        r.enemy!!.hp = 400
        repeat(3) { val (m, log) = turn(r); assertTrue(m.skipAttack || log.any { it.startsWith("⚡") }, "$log") }
    }

    @Test fun enemiesGetAMoveThatFitsThem() {
        assertEquals(EnemyMoves.Kind.fire, EnemyMoves.kind("Ash Imp"))
        assertEquals(EnemyMoves.Kind.frost, EnemyMoves.kind("Frost Yeti"))
        assertEquals(EnemyMoves.Kind.poison, EnemyMoves.kind("Cave Spider"))
        assertEquals(EnemyMoves.Kind.dead, EnemyMoves.kind("Brittle Skeleton"))
        assertEquals(EnemyMoves.Kind.beast, EnemyMoves.kind("Dire Wolf"))
        assertEquals(EnemyMoves.Kind.fighter, EnemyMoves.kind("Bandit Captain"))
    }

    @Test fun onlyEnemiesWithoutAMoveGetOne() {
        val plain = Enemy("Plain Bandit", "", 50, 50, 5..8, 0..0)
        assertTrue(EnemyMoves.needsMove(plain))
        assertFalse(EnemyMoves.needsMove(plain.copy().also { it.setMechanic("burn", JsonPrimitive(4.0)) }))
        assertTrue(EnemyMoves.needsMove(plain.copy().also { it.setMechanic("isElite", JsonPrimitive(true)) }))
        assertFalse(EnemyMoves.needsMove(Enemy("Death Knight", "", 50, 50, 5..8, 0..0)), "it has Shield Slam")
        assertFalse(EnemyMoves.needsMove(boss()))
    }

    @Test fun venomBitePoisonsYou() {
        val r = fight(Enemy("Cave Spider", "", 50, 50, 8..12, 0..0))
        val log = mutableListOf<String>()
        EnemyAbilities.beforeAttack(r, LoadedDice(chances = listOf(true)), log)
        assertTrue(log.any { it.contains("Venom Bite") }, "$log")
        assertEquals(3, r.poisonTurns); assertEquals(3, r.poisonDamage)
    }

    @Test fun mostOfTheGamesEnemiesNowHaveAMove() {
        var given = 0
        for (name in GameData.dungeons) {
            val d = Bestiary.enemies(name)
            for (t in d.t1 + d.t2 + d.t3 + d.elites) {
                val e = Enemy(t.name, t.icon, t.hp, t.hp, t.atk, t.gold).also { it.mechanics = t.mechanics }
                if (EnemyMoves.needsMove(e)) given++
            }
        }
        assertTrue(given > 40)
    }

    @Test fun harderDifficultiesGiveBossesAFourthMove() {
        assertEquals(3, EnemyMoves.moveCount(Difficulty.WANDERER))
        assertEquals(4, EnemyMoves.moveCount(Difficulty.NIGHTMARE))
        val four = EnemyMoves.bossMoves("Leviathan", 4)
        assertEquals(4, four.toSet().size)
        assertEquals(EnemyMoves.bossMoves("Leviathan"), four.take(3))
    }

    @Test fun aBossEnragesOnceBelowThirtyPercent() {
        val r = fight(boss())
        r.enemy!!.hp = 250; r.enemy!!.turnsTaken = 2
        assertTrue(turn(r).second.any { it.contains("enraged") })
        assertEquals(13..13, r.enemy!!.atk)
        assertFalse(turn(r).second.any { it.contains("enraged") })
    }

    @Test fun stoneShieldBlocksYourNextHit() {
        val r = fight(boss())
        r.enemy!!.guardUp = true
        val log = mutableListOf<String>()
        assertEquals(0, EnemyAbilities.onPlayerHit(r, 50, true, LoadedDice(), log))
        assertEquals(50, EnemyAbilities.onPlayerHit(r, 50, true, LoadedDice(), log))
    }

    @Test fun everyNewBossMoveDoesSomething() {
        for (move in EnemyMoves.BossMove.entries) {
            val name = (0 until 5000).map { "Boss $it" }.first { EnemyMoves.bossMoves(it)[0] == move }
            val r = fight(boss(name))
            r.gold = 500; r.enemy!!.hp = 900; r.enemy!!.turnsTaken = 1
            val before = r.snapshot()
            val (m, log) = turn(r)
            assertTrue(log.any { it.contains(move.title) }, "$move: $log")
            val e = r.enemy!!
            val changed = m.multiplier != 1.0 || m.extra > 0 || m.ignoreDefense || r.poisonTurns != before.poisonTurns ||
                r.sp != before.sp || r.gold != before.gold || e.hp != 900 || e.atk != before.enemy!!.atk ||
                e.guardUp == true || e.minionTurns != null || HollowAbyssal.silenced(r)
            assertTrue(changed, "$move did nothing")
            if (move == EnemyMoves.BossMove.plunder) assertEquals(25, e.plundered)
        }
    }
}

/** Ports the Jinn tests. */
class JinnTest {
    private fun jinn() = newRun("Sorcerer", race = "Jinn").also { it.raceTraits = true }

    @Test fun theJinnIsARace() = assertTrue(GameData.races.any { it.id == "Jinn" })

    @Test fun fireAndWindHitHarderAndFrostEnemiesTakeMore() {
        val r = jinn()
        assertEquals(120, Races.jinnDealt(r, 100, DamageType.fire, foe("Cave Bandit")))
        assertEquals(120, Races.jinnDealt(r, 100, DamageType.storm, foe("Cave Bandit")))
        assertEquals(100, Races.jinnDealt(r, 100, DamageType.physical, foe("Cave Bandit")))
        assertEquals(120, Races.jinnDealt(r, 100, DamageType.physical, foe("Frost Wraith")))
        r.race = "Human"
        assertEquals(100, Races.jinnDealt(r, 100, DamageType.fire, foe("Frost Wraith")))
    }

    @Test fun fireHurtsLessAndWaterAndSpiritsHurtMore() {
        val r = jinn()
        assertEquals(70, Races.jinnTaken(r, 100, foe("Ash Imp")))
        assertEquals(115, Races.jinnTaken(r, 100, foe("Abyssal Eel")))
        assertEquals(115, Races.jinnTaken(r, 100, foe("Wailing Wraith")))
        assertEquals(100, Races.jinnTaken(r, 100, foe("Cave Bandit")))
    }

    @Test fun theJinnTurnsToSmoke() {
        val log = mutableListOf<String>()
        assertTrue(Races.dodges(jinn(), foe("Cave Bandit"), LoadedDice(chances = listOf(true)), log))
        assertTrue(log.any { it.contains("smoke") })
        assertFalse(Races.dodges(jinn(), foe("Cave Bandit"), LoadedDice(chances = listOf(false)), log))
    }
}

/** Ports DamageTypesTests and BestiaryMemoryTests. */
class DamageTypesTest {
    @Test fun skillsGetTheRightType() {
        assertEquals(DamageType.fire, DamageTypes.of("Fireball", "Hurl a ball of flame."))
        assertEquals(DamageType.ice, DamageTypes.of("Frost Lance", "A spear of ice."))
        assertEquals(DamageType.storm, DamageTypes.of("Chain Lightning", "Lightning jumps."))
        assertEquals(DamageType.holy, DamageTypes.of("Smite", "Holy light strikes."))
        assertEquals(DamageType.corruption, DamageTypes.of("Void Bolt", "Dark energy."))
        assertEquals(DamageType.poison, DamageTypes.of("Toxic Flask", "A flask of poison."))
        assertEquals(DamageType.arcane, DamageTypes.of("Arcane Missile", "Pure mana."))
        assertEquals(DamageType.physical, DamageTypes.of("Power Strike", "A heavy blow."))
        assertEquals(DamageType.fire, DamageTypes.of("Soulfire", "Burns the soul."))
        assertEquals(DamageType.storm, DamageTypes.of("Lightning Step", "Move fast."))
    }

    @Test fun enemiesAreWeakOrStrong() {
        fun m(t: DamageType, n: String, d: String) = DamageTypes.multiplier(t, foe(n), d)
        assertEquals(DamageTypes.weak, m(DamageType.fire, "Frost Wraith", "Frosthold Abyss"))
        assertEquals(DamageTypes.immune, m(DamageType.ice, "Frost Wraith", "Frosthold Abyss"))
        assertEquals(DamageTypes.weak, m(DamageType.holy, "Frost Wraith", "Frosthold Abyss"))
        assertEquals(DamageTypes.weak, m(DamageType.ice, "Cinder Imp", "The Ashbound Wastes"))
        assertEquals(DamageTypes.immune, m(DamageType.fire, "Cinder Imp", "The Ashbound Wastes"))
        assertEquals(DamageTypes.weak, m(DamageType.holy, "Brittle Skeleton", "Crypt of Malachar"))
        assertEquals(DamageTypes.immune, m(DamageType.poison, "Brittle Skeleton", "Crypt of Malachar"))
        assertEquals(DamageTypes.absorbs, m(DamageType.corruption, "Void Crawler", "The Shadow World"))
        assertEquals(DamageTypes.veryWeak, m(DamageType.corruption, "Fallen Seraph", "The Sky Ruins"))
        assertEquals(DamageTypes.resists, m(DamageType.physical, "Stone Golem", "Crypt of Malachar"))
        assertEquals(DamageTypes.weak, m(DamageType.fire, "Cursed Frost Wraith", "Frosthold Abyss"))
        assertEquals(DamageTypes.veryWeak, DamageTypes.multiplier(DamageType.holy, foe("Malachar the Undying", boss = true), "Crypt of Malachar"))
        assertEquals(DamageTypes.weak, DamageTypes.multiplier(DamageType.fire, foe("Queen Verdana", boss = true), "The Sky Ruins"))
    }

    @Test fun everyEnemyCanBeBeaten() {
        for (d in GameData.dungeons) {
            val t = Bestiary.enemies(d)
            for (tpl in t.pool(1) + t.pool(5) + t.pool(8) + t.elites + t.bosses) {
                val a = DamageTypes.affinities(Enemy(tpl.name, tpl.icon, tpl.hp, tpl.hp, tpl.atk, tpl.gold), d)
                assertTrue(a.values.count { it == 0.0 } <= 1, "${tpl.name} is immune to too much")
                assertTrue((a[DamageType.physical] ?: 1.0) >= 0.5, tpl.name)
            }
        }
    }

    @Test fun hittingAWeaknessHurtsMore() {
        val r = newRun("Elementalist", "Frosthold Abyss")
        val e = foe("Frost Wraith")
        val log = mutableListOf<String>()
        val dice = SeededDice(1u)
        assertEquals(175, DamageTypes.apply(100, DamageType.fire, e, r, dice = dice, log = log))
        assertEquals(1, DamageTypes.apply(100, DamageType.ice, e, r, dice = dice, log = log))
        assertEquals(1.75, r.learnedAffinities?.get("Frost Wraith")?.get("fire"))
        assertEquals("Weak to 🔥 Fire · Immune to ❄️ Ice", DamageTypes.describe(r.learnedAffinities!!.getValue("Frost Wraith")))
        val v = foe("Void Crawler"); v.hp = 50
        assertEquals(0, DamageTypes.apply(100, DamageType.corruption, v, r, dice = dice, log = log))
        assertEquals(100, v.hp)
    }

    @Test fun theBestiaryRemembersWeaknesses() {
        val store = MemoryStore()
        val r = newRun(dungeon = "Frosthold Abyss")
        r.learnedAffinities = mapOf("Frost Wraith" to mapOf("fire" to 1.75))
        DamageTypes.remember(r, store)
        r.learnedAffinities = mapOf("Frost Wraith" to mapOf("ice" to 0.0))
        DamageTypes.remember(r, store)
        assertEquals("Weak to 🔥 Fire · Immune to ❄️ Ice", DamageTypes.bestiaryLine("Frost Wraith", store))
        assertNull(DamageTypes.bestiaryLine("Grave Rat", store))
    }
}

/** Ports CorruptionDamageTests (all but the potion one, which needs the bag). */
class CorruptionDamageTest {
    private fun calm() = LoadedDice(List(50) { 6 }, List(50) { false })

    @Test fun theMeterFillsByStage() {
        val r = newRun("Warlock"); val e = foe(hp = 1000); val log = mutableListOf<String>(); val d = calm()
        DamageTypes.apply(10, DamageType.corruption, e, r, 15, d, log)
        assertEquals(25, e.corruptionMeter)
        assertTrue(log.any { it.contains("Unsettled") })
        DamageTypes.apply(10, DamageType.corruption, e, r, 15, d, log)
        assertTrue(log.any { it.contains("Maddened") })
        assertEquals("Maddened", CorruptionDamage.stage(e.corruptionMeter ?: 0))
    }

    @Test fun consumedKillsAtOnce() {
        val r = newRun("Warlock"); val e = foe(hp = 5000); val log = mutableListOf<String>(); val d = calm()
        repeat(4) { DamageTypes.apply(10, DamageType.corruption, e, r, 30, d, log) }
        assertEquals(0, e.hp)
        assertTrue(log.any { it.contains("consumes") && it.contains("corrupted damage") })
        assertEquals(1, r.consumedKills)
    }

    @Test fun bossesAreNotConsumed() {
        val r = newRun("Warlock"); val e = foe("Malachar the Undying", 1000, boss = true); val log = mutableListOf<String>(); val d = calm()
        repeat(4) { DamageTypes.apply(10, DamageType.corruption, e, r, 30, d, log) }
        assertEquals(850, e.hp)
        assertEquals(CorruptionDamage.bossMaddenedTurns, e.maddenedTurns)
        assertTrue((e.corruptionMeter ?: 0) < CorruptionDamage.consumed)
    }

    @Test fun voidThingsNeverFill() {
        val r = newRun("Warlock", "The Shadow World"); val e = foe("Void Crawler")
        DamageTypes.apply(50, DamageType.corruption, e, r, 30, calm(), mutableListOf())
        assertNull(e.corruptionMeter); assertNull(r.darkness)
    }

    @Test fun maddenedEnemiesHitThemselves() {
        val r = newRun("Warlock"); val log = mutableListOf<String>()
        r.enemy = foe(hp = 100).also { it.corruptionMeter = 60 }
        assertTrue(CorruptionDamage.enemyActs(r, LoadedDice(listOf(7), listOf(true)), log))
        assertEquals(93, r.enemy!!.hp)
        r.enemy = foe(hp = 100).also { it.corruptionMeter = 30 }
        assertTrue(CorruptionDamage.enemyActs(r, LoadedDice(emptyList(), listOf(true)), log))
    }

    @Test fun darknessBuildsHitsHarderAndBreaksOut() {
        val r = newRun("Warlock"); val log = mutableListOf<String>()
        r.hp = 100; r.maxHp = 100
        repeat(5) { CorruptionDamage.addDarkness(r, 5, log) }
        assertEquals(25, CorruptionDamage.darkness(r)); assertEquals(1.1, CorruptionDamage.damageBonus(r))
        r.darkness = 95
        CorruptionDamage.addDarkness(r, 5, log)
        assertEquals(75, r.hp); assertEquals(50, r.darkness); assertEquals(1, r.darknessPeaks)
    }
}

/** Ports EnchantmentsTests (all but the Mine and the fight's attack type). */
class EnchantmentsTest {
    private fun sword(rarity: String = "common") = Item(name = "Iron Sword", icon = "🗡️", type = "weapon", desc = "A sword.",
        atkBase = listOf(5, 9), level = 1, extra = mapOf("rarity" to JsonPrimitive(rarity)))
    private fun armor() = Item(name = "Leather Armor", icon = "🛡️", type = "armor", desc = "Armor.", defBase = 3, level = 1)
    private fun wallet(gold: Int = 10_000, diamonds: Int = 100, rubies: Int = 50) =
        Wallet(MemoryStore()).also { it.setGold(gold); it.setDiamonds(diamonds); it.setRubies(rubies) }

    @Test fun enchantingCostsAndSlots() {
        val w = wallet(); val s = sword()
        assertEquals(1, Enchantments.slots(s))
        assertTrue(Enchantments.enchant(s, "emberbrand", w).ok)
        assertEquals(8000, w.gold)
        assertFalse(Enchantments.enchant(s, "twinstrike", w).ok)
        val l = sword("legendary")
        assertEquals(3, Enchantments.slots(l))
        assertTrue(Enchantments.enchant(l, "rimebite", w).ok)
        assertFalse(Enchantments.enchant(l, "emberbrand", w).ok)
        assertTrue(Enchantments.enchant(l, "executioner", w).ok)
        assertEquals(42, w.rubies)
        assertFalse(Enchantments.enchant(l, "briarguard", w).ok)
        assertEquals("Enchanted: ❄️ Rimebite, 🪦 Executioner", Enchantments.describe(l))
    }

    @Test fun cantAffordIt() {
        val s = sword()
        val out = Enchantments.enchant(s, "corrupting", wallet(0, 0, 0))
        assertFalse(out.ok); assertTrue(out.message.contains("12 Rubies")); assertTrue(Enchantments.list(s).isEmpty())
    }

    @Test fun removingCostsGoldAndFreesTheSlot() {
        val w = wallet(); val s = sword()
        Enchantments.enchant(s, "twinstrike", w)
        assertTrue(Enchantments.remove(s, "twinstrike", w).ok)
        assertEquals(10_000 - Enchantments.removeCost, w.gold)
        assertTrue(Enchantments.enchant(s, "bloodthirst", w).ok)
    }

    @Test fun aTomeIsFree() {
        val s = sword()
        assertTrue(Enchantments.useTome(s, wallet(0, 0, 0), SeededDice(4u)).ok)
        assertEquals(1, Enchantments.list(s).size)
    }

    @Test fun elementalWeaponsChangeYourAttacks() {
        val r = newRun()
        assertEquals(DamageType.physical, Enchantments.attackType(r))
        val s = sword(); Enchantments.enchant(s, "hallowed", wallet())
        r.equippedWeapon = s
        assertEquals(DamageType.holy, Enchantments.attackType(r))
    }

    @Test fun executionerAndBloodthirst() {
        val r = newRun(); val s = sword("rare"); val w = wallet()
        Enchantments.enchant(s, "executioner", w); Enchantments.enchant(s, "bloodthirst", w)
        r.equippedWeapon = s
        r.enemy = foe(hp = 100).also { it.hp = 15 }
        val log = mutableListOf<String>(); val calm = LoadedDice(emptyList(), List(10) { false })
        assertEquals(25, Enchantments.beforeHit(r, 10, calm, log))
        r.hp = 50; r.maxHp = 100
        Enchantments.afterHit(r, 50, calm, log)
        assertEquals(56, r.hp)
    }

    @Test fun wardingAndSecondWind() {
        val r = newRun()
        val a = armor().also { it.extra = mapOf("rarity" to JsonPrimitive("rare")) }
        val w = wallet()
        Enchantments.enchant(a, "warding-fire", w); Enchantments.enchant(a, "second-wind", w)
        r.equippedArmor = a; r.dungeon = "The Ashbound Wastes"; r.enemy = foe("Cinder Imp")
        val log = mutableListOf<String>()
        assertEquals(DamageType.fire, Enchantments.attackElement(foe("Cinder Imp"), r.dungeon))
        assertEquals(10, Enchantments.incoming(r, 20, log))
        r.enemy = foe("Grave Rat"); r.dungeon = "Crypt of Malachar"
        assertEquals(20, Enchantments.incoming(r, 20, log))
        r.maxHp = 100; r.hp = 20
        Enchantments.afterHurt(r, 5, log); assertEquals(50, r.hp)
        r.hp = 10
        Enchantments.afterHurt(r, 5, log); assertEquals(10, r.hp)
    }

    @Test fun clearmindHalvesDarkness() {
        val r = newRun(); val a = armor()
        Enchantments.enchant(a, "clearmind", wallet())
        r.equippedArmor = a
        CorruptionDamage.addDarkness(r, 10, mutableListOf())
        assertEquals(5, r.darkness)
    }

    @Test fun rubiesFromBossesByDifficulty() {
        assertEquals(1, Enchantments.bossRubies(Difficulty.WANDERER))
        assertEquals(3, Enchantments.bossRubies(Difficulty.NIGHTMARE))
        assertEquals(5, Enchantments.bossRubies(Difficulty.IMPOSSIBLE))
        val r = newRun()
        assertEquals(1, Enchantments.onKill(r, foe("Malachar the Undying", boss = true), LoadedDice(emptyList(), listOf(false, false, false)), mutableListOf()))
        assertEquals(1, r.rubiesFound)
    }

    @Test fun aWalletKeepsRubies() {
        val w = wallet(rubies = 0)
        w.addRubies(3)
        assertTrue(w.spendRubies(2)); assertFalse(w.spendRubies(2))
        assertEquals(1, w.rubies)
    }
}
