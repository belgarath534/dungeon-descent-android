package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports CoopTests, RaidBossTests and the co-op parts of the old-save and potion tests. */
class CoopTest {
    private fun hero(id: String, level: Int = 5): Coop.Player {
        val ch = PlayerCharacter.create(if (id == "a") "Kai" else "Mira", "Warrior", "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER)
        ch.persistLevel = level
        return Coop.player(Run(ch), ch, id, "ios")
    }

    private fun ogre(hp: Int = 999, atk: Int = 5, boss: Boolean = false) = Coop.Foe("Ogre", "👹", hp, maxOf(hp, 30), atk, atk, boss)

    @Test fun playerFromTheRealCharacter() {
        val ch = PlayerCharacter.create("Kai", "Warrior", "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER)
        ch.persistLevel = 5
        val run = Run(ch)
        val gun = Guns.all.first()
        val a = Coop.player(run, ch, "a", "ios", gun)
        assertEquals(5, a.level)
        assertEquals(run.maxHp + 48, a.maxHp)
        assertEquals(run.atk.first + run.totalAtkBonus + 4, a.atkLo)
        assertEquals(run.totalDef, a.def)
        assertEquals(Coop.startPotions, a.potions)
        assertTrue(a.skills.isNotEmpty())
        assertTrue(a.skills.size <= 3)
        assertTrue(a.hasGun)
        assertEquals(gun.damage.first, a.gunLo)
        // A round-trip through the database's maps.
        assertEquals(a, Coop.Player.of(a.dict))
        for (act in listOf(Coop.Action.Attack, Coop.Action.Heavy, Coop.Action.Defend, Coop.Action.Potion, Coop.Action.Gun,
                Coop.Action.Skill("x"), Coop.Action.Revive("b"), Coop.Action.Protect("b"))) {
            assertEquals(act, Coop.Action.of(act.raw))
        }
        // Skills in a keyed object (a list with gaps) still load.
        val keyed = a.dict + ("skills" to a.skills.mapIndexed { i, s -> i.toString() to s.dict }.toMap())
        assertEquals(a.skills, Coop.Player.of(keyed)?.skills)
        assertTrue(a.skills.all { it.summary.isNotEmpty() })
    }

    @Test fun enemiesScaleWithThePartyAndTheDepth() {
        val a = hero("a"); val b = hero("b")
        val solo = Coop.foe("Crypt of Malachar", 1, listOf(a), SeededDice(7u))
        val duo = Coop.foe("Crypt of Malachar", 1, listOf(a, b), SeededDice(7u))
        assertEquals(solo.name, duo.name)
        assertEquals(jsRound(solo.maxHp * 1.7), duo.maxHp)
        val king = Coop.foe("Crypt of Malachar", 10, listOf(a), SeededDice(1u))
        assertTrue(king.boss)
        assertFalse(king.elite)
        assertEquals(king, Coop.Foe.of(king.dict))
    }

    @Test fun potionReviveAndProtect() {
        var a = hero("a"); var b = hero("b")
        a.hp = 10
        val r = Coop.resolve(listOf(a, b), Coop.Foe("Rat", "🐀", 1, 30, 5, 5, false), mapOf("a" to "potion", "b" to "attack"), LoadedDice())
        assertTrue(r.foeDown)
        assertEquals(10 + jsRound(a.maxHp * 0.4), r.party[0].hp)
        assertEquals(Coop.startPotions - 1, r.party[0].potions)
        assertEquals(10, a.hp, "the party passed in is untouched")

        // Revive: a potion brings a downed friend back up.
        a = hero("a"); b.hp = 0
        val rv = Coop.resolve(listOf(a, b), ogre(), mapOf("a" to "revive:b"), LoadedDice())
        assertEquals(maxOf(1, jsRound(b.maxHp * 0.35)), rv.party[1].hp)
        assertEquals(Coop.startPotions - 1, rv.party[0].potions)

        // Protect: the enemy goes for the big hitter, the protector takes it.
        b = hero("b")
        val pr = Coop.resolve(listOf(a, b), ogre(atk = 30), mapOf("a" to "protect:b", "b" to "attack"), LoadedDice())
        assertEquals(b.hp, pr.party[1].hp)
        assertTrue(pr.party[0].hp < a.hp)
        assertTrue(pr.lines.any { it.contains("takes the hit for") })
    }

    @Test fun skillsGunsAndBossPhases() {
        var a = hero("a")
        val bash = Coop.Skill("bash", "Bash", "🔨", 5, dmg = 1.0, stun = 1)
        a.skills = listOf(bash)
        a.sp = 10
        val r = Coop.resolve(listOf(a), ogre(atk = 30), mapOf("a" to "skill:bash"), LoadedDice())
        assertEquals(a.hp, r.party[0].hp, "stunned: no counter-attack")
        assertEquals(10 - 5 + Coop.spPerRound, r.party[0].sp)
        assertTrue(r.lines.any { it.contains("is stunned") })
        // Not enough SP: an attack instead.
        a.sp = 1
        val weak = Coop.resolve(listOf(a), ogre(atk = 1), mapOf("a" to "skill:bash"), LoadedDice())
        assertTrue(weak.lines.first().startsWith("⚔"))

        // The gun: its own damage, one shot used.
        a = hero("a")
        a.gunName = "Pistol"; a.gunLo = 10; a.gunHi = 10; a.gunShots = 2; a.shots = 2
        val g = Coop.resolve(listOf(a), ogre(atk = 1), mapOf("a" to "gun"), LoadedDice())
        assertEquals(999 - (10 + a.atkLo / 2), g.foe.hp)
        assertEquals(1, g.party[0].shots)
        assertEquals(2, Coop.rest(g.party, false)[0].shots)

        // The boss changes phase under two thirds and hits everyone.
        a.atkLo = 40; a.atkHi = 40
        val b = Coop.resolve(listOf(a), Coop.Foe("King", "👑", 100, 100, 10, 10, true), mapOf("a" to "attack"), LoadedDice())
        assertEquals(2, b.foe.phase)
        assertTrue(b.lines.any { it.contains("roars") })
        assertTrue(b.party[0].hp < a.hp)
    }

    @Test fun floorsAndRewards() {
        val weak = hero("a"); weak.hp = 1; weak.def = 0
        val lost = Coop.resolve(listOf(weak), ogre(atk = 50), emptyMap(), LoadedDice())
        assertTrue(lost.partyDown)
        // Between fights the downed stay down; between floors they get up with 30%.
        assertEquals(0, Coop.rest(lost.party, false)[0].hp)
        assertEquals(jsRound(weak.maxHp * 0.3), Coop.rest(lost.party, true)[0].hp)
        assertEquals(2000, Coop.gold(10, true))
        assertEquals(60 + 75, Coop.xp(2, false))
        assertEquals(4, Coop.code(SeededDice(1u)).length)
    }

    @Test fun roomsHoldFiveAndOldRoomsFour() {
        assertEquals(5, Coop.maxPlayers)
        assertEquals(4, Coop.roomMax(emptyMap()))
        assertEquals(5, Coop.roomMax(mapOf("max" to 5)))
        assertEquals(5, Coop.roomMax(mapOf("max" to 9)))
        assertEquals(2, Coop.roomMax(mapOf("max" to 1)))
    }

    @Test fun potionsAreCapped() {
        val ch = PlayerCharacter.create("A", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        assertEquals(Coop.maxPotions, Coop.player(Run(ch), ch, "a", "ios", potions = 9).potions)
        assertEquals(0, Coop.player(Run(ch), ch, "a", "ios", potions = 0).potions)
    }

    private fun party(n: Int) = (0 until n).map { i ->
        val ch = PlayerCharacter.create("P$i", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        val r = Run(ch)
        r.level = 10
        Coop.player(r, ch, "p$i", "ios")
    }

    @Test fun raidBossIsMuchBiggerThanTheDungeonBoss() {
        for (b in Coop.raidBosses) {
            val boss = Coop.foe(b.home, Coop.floors, party(2), SeededDice(4u))
            val raid = Coop.raidFoe(b, party(2), SeededDice(4u))
            assertEquals(boss.maxHp * 3, raid.maxHp, b.name)
            assertTrue(raid.atkLo >= boss.atkLo)
            assertTrue(raid.boss)
            assertEquals(b.name, raid.name)
        }
        val f = Coop.raidFoe(Coop.raidBoss("tyrant"), party(1), SeededDice(1u))
        assertEquals(f.atkHi * 2, Coop.enrage(f).atkHi)
        assertEquals("colossus", Coop.raidBoss("nope").id)
    }

    @Test fun rewardsDiamondsAndGearOnceADay() {
        val d = SeededDice(2u)
        val b = Coop.raidBoss("colossus")
        val first = Coop.raidReward(b, true, true, d)
        assertEquals(5, first.diamonds)
        assertNotNull(first.item)
        assertTrue(first.item!!.name.startsWith("Raid "))
        assertTrue((first.item!!.level ?: 1) >= 3)
        assertTrue(ItemTables.loot(b.home).none { it.name.startsWith("Raid ") }, "the table itself is untouched")
        val again = Coop.raidReward(b, true, false, d)
        assertEquals(0, again.diamonds)
        assertNull(again.item)
        assertEquals(2500, again.gold)
        val lost = Coop.raidReward(b, false, true, d)
        assertEquals(0, lost.diamonds)
        assertEquals(200, lost.gold)
    }
}
