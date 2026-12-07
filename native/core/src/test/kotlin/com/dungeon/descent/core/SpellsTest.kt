package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports the spell tests that don't cast (testShopAndLearning, SpellTypeTests, drops). */
class SpellsTest {
    private fun ch(cls: String) = PlayerCharacter.create("W", cls, "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)

    @Test fun shopAndLearning() {
        assertEquals(48, Spells.scrolls.size)
        assertEquals(48, Spells.scrolls.mapNotNull { it.spellId }.toSet().size)
        val c = ch("Wizard")
        val dice = SeededDice(1u)
        val book = Spells.shop[0]
        assertEquals(Spells.Purchase.TOO_POOR, Spells.buy(book, c, 50, null, dice).first)
        assertEquals(Spells.Purchase.BOOK, Spells.buy(book, c, 500, null, dice).first)
        assertTrue(Spells.hasBook(c))
        // Spell Weaver never fails to learn.
        val frost = Spells.entry("frost-lance")!!
        assertEquals(Spells.Purchase.LEARNED, Spells.buy(frost, c, 500, "spell-weaver", dice).first)
        assertEquals(listOf("frost-lance"), Spells.learned(c))
        assertEquals(Spells.Purchase.ALREADY_KNOWN, Spells.buy(frost, c, 500, null, dice).first)
        // A warrior carries the scroll instead.
        val (res, item) = Spells.buy(frost, ch("Warrior"), 500, null, dice)
        assertEquals(Spells.Purchase.SCROLL, res)
        assertEquals("spell-scroll", item?.type)
    }

    @Test fun startingScrollsAndDrops() {
        val r = Run(ch("Warrior"))
        val dice = SeededDice(5u)
        assertNull(Spells.startingScrolls(r, dice))
        r.subclass = "void-born"
        assertNotNull(Spells.startingScrolls(r, dice))
        assertEquals(3, r.inventory.count { it.type == "spell-scroll" })
        var drops = 0
        repeat(400) { if (Spells.drop(r, dice) != null) drops++ }
        assertTrue(drops in 5..40, "$drops")
    }

    @Test fun everySpellHasExactlyOneListedType() {
        for (s in Spells.scrolls) {
            val id = s.spellId ?: continue
            val homes = Spells.SpellType.entries.filter { Spells.types[it]?.contains(id) == true }
            assertEquals(1, homes.size, "$id is in $homes")
        }
        assertEquals(Spells.SpellType.VOID, Spells.type("void-bolt"))
        assertEquals(Spells.SpellType.TIME, Spells.type("time-stop"))
    }

    @Test fun tabsAndMoving() {
        val ids = listOf("void-bolt", "fireball", "time-stop")
        assertEquals(listOf(Spells.SpellType.ELEMENTAL, Spells.SpellType.VOID, Spells.SpellType.TIME), Spells.typesPresent(ids))
        val moved = Spells.move(ids, "time-stop", -1)!!
        assertEquals(1, moved.second)
        assertEquals(listOf("void-bolt", "time-stop", "fireball"), moved.first)
        assertNull(Spells.move(moved.first, "void-bolt", -1), "already first")
    }

    @Test fun hooks() {
        val r = Run(ch("Wizard"))
        r.enemy = Enemy(name = "Dummy", icon = "", hp = 100, maxHp = 100, atk = 10..10, gold = 1..1)
        r.inCombat = true
        val log = mutableListOf<String>()
        r.fight.phantom = 2
        assertEquals(0, Spells.incoming(r, 30, log))
        assertEquals(0, Spells.shapeAttack(r, 30, false, log), "intangible: can't attack")
        r.fight.phantom = 0
        r.fight.bloodOath = 1
        val hp = r.hp
        assertEquals(45, Spells.shapeAttack(r, 30, false, log))
        assertEquals(hp - 20, r.hp)
        r.fight.controlled = 1
        assertTrue(Spells.beforeEnemy(r, log))
        assertEquals(90, r.enemy!!.hp)
        r.spellCooldown = 1
        Spells.tick(r, log)
        assertEquals("✨ Spells ready.", log.last())
    }
}

/** Ports ClassTraitTests. */
class ClassTraitsTest {
    private fun newRun(cls: String, dungeon: String = "Crypt of Malachar", traits: Boolean = true): Run {
        val r = Run(PlayerCharacter.create("C", cls, "Human", "Thief", dungeon, Difficulty.WANDERER))
        r.spirit = null
        ClassTraits.start(r, traits)
        return r
    }

    @Test fun startEffectsAndTheSetting() {
        val full = Run(PlayerCharacter.create("C", "Sorcerer", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)).maxHp
        assertEquals(jsRound(full * 0.8), newRun("Sorcerer").maxHp)
        assertEquals(full, newRun("Sorcerer", traits = false).maxHp)
        assertFalse(newRun("Sorcerer", traits = false).classTraits)
        assertEquals(3, newRun("Berserker").atkBonus)
        assertEquals(3, newRun("Naturalist").defBonus)
        assertEquals(4, newRun("Shaman", dungeon = "Frosthold Abyss").defBonus)
        assertEquals(0, newRun("Shaman").defBonus)
        assertTrue(newRun("Wizard").inventory.any { it.name == "Spell Scroll" })
        assertEquals(3.0, newRun("Cleric").potionMult)
        assertFalse(ClassTraits.canFlee(newRun("Berserker")))
        assertTrue(ClassTraits.canFlee(newRun("Berserker", traits = false)))
    }

    private val dummy get() = Enemy(name = "Dummy", icon = "", hp = 500, maxHp = 500, atk = 10..10, gold = 1..1)

    @Test fun openingShotEveryFight() {
        repeat(2) {
            val r = newRun("Ranger")
            Combat.begin(r, dummy)
            val log = mutableListOf<String>()
            val d = LoadedDice()
            assertEquals(35, ClassTraits.attack(r, 20, d, log))
            assertEquals(20, ClassTraits.attack(r, 20, d, log))
        }
    }

    @Test fun firstBloodEveryFight() {
        val r = newRun("Assassin")
        Combat.begin(r, dummy)
        assertTrue(ClassTraits.firstBloodCrit(r))
        assertFalse(ClassTraits.firstBloodCrit(r))
        Combat.begin(r, dummy)
        assertTrue(ClassTraits.firstBloodCrit(r))
    }

    @Test fun killsFloorsAndRooms() {
        val w = newRun("Warlock")
        w.hp = 10
        assertFalse(ClassTraits.onKill(w, dummy, LoadedDice()).isEmpty())
        assertEquals(15, w.hp)
        val n = newRun("Necromancer")
        n.hp = 10
        ClassTraits.onKill(n, dummy, LoadedDice(chances = listOf(true)))
        assertEquals("Dummy", n.raised?.name)
        Combat.begin(n, dummy)
        assertNull(n.raised)
        assertNotNull(n.fight.ally)
        val war = newRun("Warrior")
        war.floor = 3
        ClassTraits.onFloor(war)
        assertEquals(1, war.atkBonus)
        val dr = newRun("Druid", dungeon = "The Hollow")
        dr.hp = 10
        assertNotNull(ClassTraits.onRoom(dr))
        assertEquals(13, dr.hp)
    }

    @Test fun undyingResolveOnTheLastLife() {
        val r = newRun("DeathKnight")
        val log = mutableListOf<String>()
        r.hp = 0
        r.lives = 2
        assertFalse(ClassTraits.undying(r, log))
        r.lives = 1
        assertTrue(ClassTraits.undying(r, log))
        assertEquals(1, r.hp)
        r.hp = 0
        assertFalse(ClassTraits.undying(r, log), "once a run")
    }

    @Test fun monkIronBodyAndAvoids() {
        val m = newRun("Monk")
        m.def = 4
        m.hp = m.maxHp
        assertEquals(0, ClassTraits.defense(m))
        m.hp = 1
        assertEquals(m.totalDef, ClassTraits.defense(m))
        assertTrue(ClassTraits.avoids(m, dummy, LoadedDice(chances = listOf(true)), mutableListOf()))
    }

    @Test fun shamanDoublesTheGoodSideOfTheWeather() {
        val r = newRun("Shaman")
        r.weather = Weather("dead-calm", "Dead Calm", "", "", "Enemies have -15% attack. Gold drops +30%.", enemyAtkMult = 0.85, goldMult = 1.3)
        ClassTraits.shapeWeather(r)
        assertEquals(0.70, r.weather!!.enemyAtkMult, 1e-9)
        assertEquals(1.6, r.weather!!.goldMult, 1e-9)
    }

    @Test fun spellsAndSkills() {
        assertEquals(0, Spells.cooldownFor("shadow-blast", newRun("ShadowMage")))
        assertEquals(3, Spells.cooldownFor("time-stop", newRun("TimeMage")))
        assertEquals(1.4, ClassTraits.spellPower(newRun("Elementalist"), "fireball"))
        assertEquals(3, ClassTraits.skillCostCut(newRun("Sorcerer")))
        assertTrue(ClassTraits.voidSure(newRun("VoidWalker"), "extraction"))
    }
}

/** Ports the spell tests that cast in a fight (SpellTests in DungeonCoreTests.swift). */
class SpellCastTest {
    private fun fight(cls: String = "Wizard", spells: List<String> = emptyList(), hp: Int = 10_000): Run {
        val r = Run(PlayerCharacter.create("Sp", cls, "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        r.spirit = null
        r.learnedSpells = spells
        Combat.begin(r, Enemy(name = "Dummy", icon = "🎯", hp = hp, maxHp = hp, atk = 10..10, gold = 1..1))
        return r
    }

    @Test fun frostLanceFreezesAndCooldown() {
        val r = fight(spells = listOf("frost-lance"))
        val dice = SeededDice(2u)
        val res = Spells.cast(r, "frost-lance", dice)
        assertTrue(res.acted)
        assertTrue(res.playerDamage > 0)
        assertNull(res.enemyDamage, "casting is a free action")
        assertEquals(3, r.spellCooldown)
        assertFalse(Spells.cast(r, "frost-lance", dice).acted)
        val hp = r.hp
        Combat.takeTurn(r, PlayerAction.defend, dice)
        assertEquals(hp, r.hp, "the frozen enemy skips its attack")
        assertEquals(2, r.spellCooldown)
    }

    @Test fun echoStaffRepeatsSpells() {
        val plain = fight(spells = listOf("frost-lance"))
        val echo = fight(spells = listOf("frost-lance"))
        echo.equippedWeapon = Item(name = "Echo Staff", icon = "🔮", type = "weapon", desc = "")
        val a = Spells.cast(plain, "frost-lance", SeededDice(2u))
        val b = Spells.cast(echo, "frost-lance", SeededDice(2u))
        assertFalse(a.log.any { it.contains("Echo Staff") })
        assertTrue(b.log.any { it.contains("Echo Staff") })
        assertTrue(b.playerDamage > a.playerDamage)
    }

    @Test fun shieldsAndPacts() {
        val dice = SeededDice(3u)
        var r = fight(spells = listOf("blood-shield", "grave-pact", "phantom-step"))
        Spells.cast(r, "blood-shield", dice)
        val hp = r.hp
        Combat.takeTurn(r, PlayerAction.defend, dice)
        assertEquals(hp, r.hp)

        r = fight(spells = listOf("grave-pact"))
        r.enemy!!.atk = 500..500
        Spells.cast(r, "grave-pact", dice)
        assertEquals(1, r.hp)
        val before = r.fight.gravePactHp
        repeat(3) { Combat.takeTurn(r, PlayerAction.defend, dice) }
        assertTrue(r.hp >= before, "HP comes back when the pact ends")

        r = fight(spells = listOf("phantom-step"))
        Spells.cast(r, "phantom-step", dice)
        val full = r.hp
        val t = Combat.takeTurn(r, PlayerAction.attack, dice)
        assertEquals(0, t.playerDamage, "can't attack while intangible")
        assertEquals(full, r.hp, "the hit passes through")
    }

    @Test fun timeLordAndShadowStepAndRefusals() {
        val dice = SeededDice(4u)
        var r = fight("TimeMage", spells = listOf("time-stop"))
        r.subclass = "time-lord"
        Spells.cast(r, "time-stop", dice)
        assertEquals(3, r.enemy?.stunTurns)
        assertTrue(r.hp > 0)

        r = fight(spells = listOf("shadow-step"))
        assertTrue(Spells.cast(r, "shadow-step", dice).fled)
        assertFalse(r.inCombat)

        r = fight(spells = listOf("the-last-word", "the-sacrifice"))
        assertFalse(Spells.cast(r, "the-last-word", dice).acted)
        assertEquals(0, r.spellCooldown, "a refused spell costs no cooldown")
        assertTrue(Spells.cast(r, "the-sacrifice", dice).enemyDied)
    }

    @Test fun scrollsDropsAndSubclasses() {
        val dice = SeededDice(5u)
        val r = fight("Warrior")
        r.inventory.add(Spells.scrollItem(Spells.entry("soulfire")!!))
        val res = Spells.read(r, r.inventory.size - 1, dice)
        assertTrue(res.acted)
        assertFalse(r.inventory.any { it.type == "spell-scroll" })
        assertEquals(0, r.spellCooldown, "scrolls don't start the cooldown")

        r.subclass = "void-born"
        assertNotNull(Spells.startingScrolls(r, dice))
        assertEquals(3, r.inventory.count { it.type == "spell-scroll" })

        val w = fight("Arcanist", spells = listOf("soulfire", "void-bolt"))
        w.subclass = "spell-weaver"
        Spells.cast(w, "soulfire", dice)
        assertEquals(0, w.spellCooldown, "Spell Weaver casts twice before the cooldown")
        Spells.cast(w, "void-bolt", dice)
        assertEquals(3, w.spellCooldown)

        var drops = 0
        repeat(400) { if (Spells.drop(r, dice) != null) drops++ }
        assertTrue(drops in 5..40, "$drops")
    }

    @Test fun frozenCantCast() {
        val r = Run(PlayerCharacter.create("T", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        Combat.begin(r, Enemy(name = "Ice Wraith", icon = "❄️", hp = 50, maxHp = 50, atk = 1..1, gold = 1..1))
        r.frozen = true
        r.learnedSpells = listOf("fireball")
        assertFalse(Spells.cast(r, "fireball", SystemDice()).acted)
    }

    /** Every spell, cast many times: no crash, no HP out of bounds. */
    @Test fun everySpellCastsSafely() {
        val dice = SeededDice(31u)
        for (s in Spells.scrolls) {
            val id = s.spellId ?: continue
            repeat(10) {
                val r = fight(spells = listOf(id), hp = 300)
                r.enemy!!.isBoss = true
                Combat.takeTurn(r, PlayerAction.attack, dice)
                val res = Spells.cast(r, id, dice)
                assertTrue(r.hp >= 0 && r.hp <= r.maxHp, id)
                r.enemy?.let { assertTrue(it.hp >= 0, id) }
                if (res.acted) repeat(4) { if (r.inCombat) Combat.takeTurn(r, PlayerAction.attack, dice) }
            }
        }
    }
}
