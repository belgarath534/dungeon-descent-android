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

/** Ports ClassTraitTests that don't need a fight. */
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
