package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ports RaceTests and SubclassTests. */
class RaceTest {
    private fun newRun(race: String, cls: String = "Warrior", dungeon: String = "Crypt of Malachar",
                       traits: Boolean = true, wallet: Wallet = Wallet(MemoryStore())): Run {
        val r = Run(PlayerCharacter.create("R", cls, race, "Thief", dungeon, Difficulty.WANDERER))
        r.spirit = null
        Races.start(r, traits, wallet)
        return r
    }

    @Test fun everyRaceOnTheCardIsHandled() {
        assertEquals(18, GameData.races.size) // 12.3: Aarakocra and Goliath; 12.5: Jinn
    }

    @Test fun statLines() {
        val base = Run(PlayerCharacter.create("R", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        val human = newRun("Human")
        assertEquals(1, human.atkBonus)
        assertEquals(base.maxHp + 5, human.maxHp)
        assertEquals(1, human.defBonus)
        assertEquals(23, human.maxSp)
        val elf = newRun("Elf")
        assertEquals(25, elf.maxSp)
        assertEquals(0.05, elf.fleeBonus, 1e-9)
        assertEquals(0.03, elf.critBonus, 1e-9)
        val dwarf = newRun("Dwarf")
        assertEquals(2, dwarf.atkBonus)
        assertEquals(2, dwarf.defBonus)
        val orc = newRun("Orc")
        assertEquals(4, orc.atkBonus)
        assertEquals(-2, orc.defBonus)
        assertEquals(0, newRun("Orc", cls = "Wizard").defBonus, "never below zero defense")
        assertEquals(0.10, newRun("Tiefling").luckBonus, 1e-9)
        assertEquals(0.05, newRun("Shade").fleeBonus, 1e-9)
        assertEquals(5, newRun("Golem").defBonus)
        assertEquals(30, newRun("Gnome").maxSp)
        assertEquals(20, newRun("Gnome", traits = false).maxSp)
        assertEquals(0.10, newRun("Gnome", traits = false).luckBonus, 1e-9)
    }

    @Test fun goblinStartsWith30Gold() {
        val w = Wallet(MemoryStore())
        assertEquals(30, newRun("Goblin", wallet = w).gold)
        assertEquals(30, w.gold)
    }

    @Test fun abilitiesFollowClassTraits() {
        val base = newRun("Human", traits = false).maxLives
        assertEquals(base + 1, newRun("Angel").maxLives)
        assertEquals(base, newRun("Angel", traits = false).maxLives)
        val full = Run(PlayerCharacter.create("R", "Warrior", "Vampire", "Thief", "Crypt of Malachar", Difficulty.WANDERER)).maxHp
        assertEquals(jsRound(full * 0.8), newRun("Vampire").maxHp)
        assertEquals(full, newRun("Vampire", traits = false).maxHp)
        assertFalse(Races.immune(newRun("Golem", traits = false)))
        assertTrue(Races.immune(newRun("Golem")))
    }

    @Test fun merfolkInTheSunkenArchives() {
        val home = newRun("Merfolk", dungeon = "The Sunken Archives")
        val away = newRun("Merfolk")
        assertEquals(3, home.atkBonus)
        assertEquals(jsRound(away.maxHp * 1.1), home.maxHp)
        assertEquals(48, Races.potionHeal(away, 40))
        assertEquals(40, Races.potionHeal(newRun("Human"), 40))
    }

    @Test fun demonDragonbornAndHalfling() {
        val log = mutableListOf<String>()
        assertEquals(23, Races.attack(newRun("Demon"), 20, LoadedDice(chances = listOf(false)), log))
        assertEquals(23, Races.incoming(newRun("Demon"), 20))
        assertEquals(26, Races.attack(newRun("Dragonborn"), 20, LoadedDice(chances = listOf(true)), log))
        val e = Enemy(name = "Dummy", icon = "", hp = 50, maxHp = 50, atk = 5..5, gold = 1..1)
        assertTrue(Races.dodges(newRun("Halfling"), e, LoadedDice(chances = listOf(true)), log))
        assertFalse(Races.dodges(newRun("Halfling", traits = false), e, LoadedDice(chances = listOf(true)), log))
    }

    @Test fun vampireDrainAndAngelHeal() {
        val v = newRun("Vampire")
        v.hp = 10
        assertTrue(Races.onKill(v).isNotEmpty())
        assertEquals(15, v.hp)
        val a = newRun("Angel")
        a.hp = 10
        Races.onLevelUp(a, 2)
        assertEquals(40, a.hp)
    }

    @Test fun gnomeSkillsAndDwarfPrices() {
        assertEquals(2, Races.skillCostCut(newRun("Gnome")))
        assertEquals(0, Races.skillCostCut(newRun("Gnome", traits = false)))
        assertEquals(90, Races.shopPrice(100, newRun("Dwarf")))
        assertEquals(100, Races.shopPrice(100, newRun("Elf")))
    }

    @Test fun golemShrugsOffFreezeAndPoisonTraps() {
        val r = newRun("Golem")
        val d = SystemDice()
        repeat(200) {
            r.hp = r.maxHp
            Inventory.triggerTrap(r, d)
            assertFalse(r.frozen)
            if (r.poisonTurns > 0) assertEquals(6, r.poisonDamage, "only burns get through")
            r.poisonTurns = 0
        }
    }
}

class SubclassTest {
    private fun run(cls: String) = Run(PlayerCharacter.create("Ivy", cls, "Human", "Blacksmith", "Crypt of Malachar", Difficulty.WANDERER))

    @Test fun everyClassHasTwo() {
        // Berserker and Druid have no subclasses in the web version either.
        for (cls in GameData.classes.map { it.id }) {
            if (cls == "Berserker" || cls == "Druid") continue
            assertEquals(2, Subclasses.options(cls).size, cls)
        }
        val b = run("Berserker")
        b.level = 5
        assertFalse(Subclasses.pending(b))
    }

    @Test fun choosingAppliesStatsOnce() {
        val r = run("Warrior")
        r.level = 5
        assertTrue(Subclasses.pending(r))
        val atk = r.atkBonus; val hp = r.maxHp; val crit = r.critBonus
        assertTrue(Subclasses.choose(r, "gladiator").isNotEmpty())
        assertEquals(atk + 4, r.atkBonus)
        assertEquals(crit + 0.23, r.critBonus, 0.0001)
        assertEquals(hp, r.maxHp)
        assertFalse(Subclasses.pending(r))
        assertTrue(Subclasses.choose(r, "warlord").isEmpty())
    }

    @Test fun ironcladCapsAndUndyingSaves() {
        val r = run("Sentinel")
        r.subclass = "ironclad"
        val log = mutableListOf<String>()
        assertEquals(12, Subclasses.incoming(r, 40, SeededDice(1u), log))
        val dk = run("DeathKnight")
        dk.subclass = "undying"
        dk.hp = 0
        assertTrue(Subclasses.cheatDeath(dk, 5, log))
        assertEquals(1, dk.hp)
        dk.hp = 0
        assertFalse(Subclasses.cheatDeath(dk, 5, log))
    }

    @Test fun warlordStreakResetsEachFloor() {
        val r = run("Warrior")
        r.subclass = "warlord"
        val log = mutableListOf<String>()
        val e = Enemy.spawn(Bestiary.crypt.t1[0], 1, 1)
        Subclasses.onKill(r, e, log)
        Subclasses.onKill(r, e, log)
        assertEquals(4, r.warlordAtk)
        Subclasses.onFloor(r, SeededDice(2u))
        assertEquals(0, r.warlordAtk)
    }

    @Test fun bombOncePerFloor() {
        val r = run("Alchemist")
        r.level = 5
        Subclasses.choose(r, "bomb-thrower")
        val big = Enemy.spawn(Bestiary.crypt.t1[0], 1, 1)
        big.hp = 500
        big.maxHp = 500
        Combat.begin(r, big)
        val dice = SeededDice(4u)
        assertTrue(Combat.throwBomb(r, dice).acted)
        assertEquals(440, r.enemy!!.hp)
        assertFalse(Combat.throwBomb(r, dice).acted)
    }

    @Test fun hawkeyeHeavyNeverMisses() {
        val r = run("Ranger")
        r.subclass = "hawkeye"
        val dice = SeededDice(7u)
        repeat(40) {
            val e = Enemy.spawn(Bestiary.crypt.t1[0], 1, 1)
            e.hp = 10_000
            e.maxHp = 10_000
            Combat.begin(r, e)
            r.hp = r.maxHp
            assertFalse(Combat.takeTurn(r, PlayerAction.heavy, dice).missed)
        }
    }
}
