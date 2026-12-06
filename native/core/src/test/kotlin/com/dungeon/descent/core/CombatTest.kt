package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CombatTest {
    private fun makeRun(cls: String, diff: Difficulty = Difficulty.WANDERER, prof: String = "Thief"): Run {
        val r = Run(PlayerCharacter.create("T", cls, "Human", prof, "Crypt of Malachar", diff))
        r.spirit = null
        return r
    }

    private val shade get() = Enemy.spawn(Bestiary.crypt.t1[0], floor = 1, playerLevel = 1)

    @Test fun attackThenCounter() {
        val run = makeRun("Warrior")
        Combat.begin(run, shade)
        val r = Combat.takeTurn(run, PlayerAction.attack, LoadedDice(listOf(10, 9), listOf(false)))
        assertEquals(8, r.playerDamage)
        assertEquals(16, run.enemy?.hp)
        assertEquals(6, r.enemyDamage)
        assertEquals(114, run.hp)
        assertEquals(listOf("You attack for 8 damage.",
            "Hollow Shade strikes for 9 — you absorb 3. You take 6 damage."), r.log)
        assertEquals("Hollow Shade dealt 6 damage. Your HP: 114 of 120.", r.announcement)
    }

    @Test fun crit() {
        val run = makeRun("Warrior")
        Combat.begin(run, shade)
        val r = Combat.takeTurn(run, PlayerAction.attack, LoadedDice(listOf(10, 4), listOf(true)))
        assertTrue(r.crit)
        assertEquals(14, r.playerDamage)
        assertEquals("CRITICAL HIT! You strike for 14 damage!", r.log.first())
    }

    @Test fun markedKillForcesCrit() {
        val run = makeRun("Assassin")
        run.markedKill = true
        Combat.begin(run, shade)
        val r = Combat.takeTurn(run, PlayerAction.attack, LoadedDice(listOf(10, 4), listOf(false)))
        assertTrue(r.crit)
        assertFalse(run.markedKill)
    }

    @Test fun heavyMissAndHit() {
        val run = makeRun("Warrior")
        Combat.begin(run, shade)
        assertTrue(Combat.takeTurn(run, PlayerAction.heavy, LoadedDice(listOf(10, 4), listOf(true))).missed)
        assertEquals(13, Combat.takeTurn(run, PlayerAction.heavy, LoadedDice(listOf(10, 4), listOf(false))).playerDamage)
    }

    @Test fun defendWithSentinelTrait() {
        val run = makeRun("Sentinel")
        Combat.begin(run, shade)
        val r = Combat.takeTurn(run, PlayerAction.defend, LoadedDice(listOf(9, 9)))
        assertEquals(5, r.playerDamage)
        assertEquals(3, r.enemyDamage)
        assertEquals(142, run.hp)
    }

    @Test fun difficultyAndUndeadResistance() {
        val nightmare = makeRun("Wizard", Difficulty.NIGHTMARE)
        Combat.begin(nightmare, shade)
        assertEquals(14, Combat.takeTurn(nightmare, PlayerAction.attack, LoadedDice(listOf(14, 8))).enemyDamage)
        val digger = makeRun("Wizard", prof = "Gravedigger")
        Combat.begin(digger, shade)
        assertEquals(6, Combat.takeTurn(digger, PlayerAction.attack, LoadedDice(listOf(14, 9))).enemyDamage)
    }

    @Test fun killSkipsCounter() {
        val run = makeRun("Wizard")
        Combat.begin(run, shade)
        val r = Combat.takeTurn(run, PlayerAction.attack, LoadedDice(listOf(32), listOf(true)))
        assertTrue(r.enemyDied)
        assertNull(r.enemyDamage)
        assertFalse(run.inCombat)
        assertEquals(1, run.kills)
    }

    @Test fun seededFightIsRepeatable() {
        fun fight(seed: ULong): Pair<Int, Int> {
            val run = makeRun("Warrior")
            val dice = SeededDice(seed)
            Combat.begin(run, Combat.nextEnemy(run, dice))
            while (run.inCombat) Combat.takeTurn(run, PlayerAction.attack, dice)
            return run.hp to run.kills
        }
        assertEquals(fight(42u).first, fight(42u).first)
        assertEquals(1, fight(7u).second)
    }

    private fun item(name: String) = (ItemTables.cryptShop + ItemTables.cryptLoot).first { it.name == name }

    @Test fun buffsLastThreeTurns() {
        val r = makeRun("Warrior")
        r.inventory = mutableListOf(item("Berserker Draught"))
        Inventory.use(r, 0)
        assertEquals(4, r.totalAtkBonus)
        Combat.begin(r, Enemy(name = "Dummy", icon = "", hp = 999, maxHp = 999, atk = 1..1, gold = 0..0))
        val dice = LoadedDice()
        repeat(3) { Combat.takeTurn(r, PlayerAction.defend, dice) }
        assertEquals(0, r.totalAtkBonus)
    }

    @Test fun fleeWithSwiftPotionAndFailedFleeGetsCountered() {
        val r = makeRun("Warrior")
        Combat.begin(r, shade)
        r.swiftTurns = 2
        assertTrue(Combat.takeTurn(r, PlayerAction.flee, LoadedDice()).fled)
        assertNull(r.enemy)
        val r2 = makeRun("Warrior")
        Combat.begin(r2, shade)
        val res = Combat.takeTurn(r2, PlayerAction.flee, LoadedDice(listOf(5, 9), listOf(false)))
        assertFalse(res.fled)
        assertEquals(6, res.enemyDamage)
    }

    @Test fun bossPhaseSkipsCounterAndHitsHarder() {
        val r = makeRun("Wizard")
        val boss = Enemy.spawnBoss(Bestiary.crypt.bosses[0], playerLevel = 1, playerMaxAtk = 24)
        boss.setMechanic("bossPower", JsonPrimitive(true))
        Combat.begin(r, boss)
        val res = Combat.takeTurn(r, PlayerAction.attack, LoadedDice(listOf(24), listOf(true)))
        assertEquals(77, r.enemy?.hp)
        assertNotNull(res.bossPhaseMessage)
        assertNull(res.enemyDamage)
        assertEquals(19..31, r.enemy?.atk)
        assertEquals(2, r.bossPhase)
    }

    @Test fun cowardsRunFromHealthyHeroes() {
        val r = makeRun("Warrior")
        val rat = Bestiary.crypt.t1.first { it.coward }
        Combat.begin(r, Enemy.spawn(rat, floor = 1, playerLevel = 1))
        val res = Combat.takeTurn(r, PlayerAction.defend, LoadedDice(listOf(1, 2)))
        if (!res.enemyDied) {
            assertTrue(res.enemyFled)
            assertEquals(2, res.goldGained)
            assertNull(r.enemy)
        }
    }

    @Test fun immuneFirstHitAndSpecialMoves() {
        val r = makeRun("Warrior")
        val sentinel = Bestiary.enemies("The Ashbound Wastes").t2.first { it.name == "Pyre Sentinel" }
        Combat.begin(r, Enemy.spawn(sentinel, floor = 4, playerLevel = 1))
        assertEquals(0, Combat.takeTurn(r, PlayerAction.attack, LoadedDice(listOf(12, 5))).playerDamage)
        assertTrue(Combat.takeTurn(r, PlayerAction.attack, LoadedDice(listOf(12, 5))).playerDamage > 0)

        val k = makeRun("Warrior")
        val dk = Bestiary.crypt.t3.first { it.name == "Death Knight" }
        Combat.begin(k, Enemy.spawn(dk, floor = 7, playerLevel = 1))
        val res = Combat.takeTurn(k, PlayerAction.attack, LoadedDice(listOf(8, 10), listOf(false, true)))
        assertEquals(14, res.enemyDamage)
    }

    @Test fun threePhaseBossUnchanged() {
        val r = makeRun("Warrior")
        r.enemy = Enemy(name = "B", icon = "b", hp = 1000, maxHp = 1000, atk = 10..20, gold = 0..0,
            isBoss = true, phase1Hp = 660, phase2Hp = 330)
        r.bossPhase = 2
        r.enemy!!.hp = 100
        assertTrue(Combat.checkBossPhase(r)?.startsWith("⚡ FINAL PHASE") == true)
        assertNull(Combat.checkBossPhase(r))
        assertFalse(r.fight.rhythmDue)
    }

    @Test fun fourPhaseBossReachesTheAbyss() {
        val r = Run(PlayerCharacter.create("A", "Warrior", "Human", "Thief", "The Abyssal Deep", Difficulty.WANDERER))
        val e = Enemy(name = "Abyssal Sovereign", icon = "🌊", hp = 1000, maxHp = 1000, atk = 10..20, gold = 0..0,
            isBoss = true, phase1Hp = 660, phase2Hp = 330)
        e.setMechanic("fourPhase", JsonPrimitive(true))
        e.setMechanic("phaseMsg4", JsonPrimitive("It is everywhere."))
        r.enemy = e; r.inCombat = true; r.bossPhase = 1
        r.enemy!!.hp = 600
        assertNotNull(Combat.checkBossPhase(r))
        r.enemy!!.hp = 300
        assertTrue(Combat.checkBossPhase(r)?.startsWith("⚡ PHASE 3") == true)
        assertEquals(3, r.bossPhase)
        r.enemy!!.hp = 200
        assertNull(Combat.checkBossPhase(r))
        r.enemy!!.hp = 150
        assertEquals("💀 THE ABYSS AWAKENS — It is everywhere.", Combat.checkBossPhase(r))
        assertEquals(4, r.bossPhase)
        assertTrue(r.fight.rhythmDue)
    }

    // Ambushes

    private fun hero(dungeon: String = "Crypt of Malachar"): Run {
        val r = Run(PlayerCharacter.create("A", "Warrior", "Human", "Thief", dungeon, Difficulty.WANDERER))
        r.spirit = null
        r.floor = 7
        return r
    }

    @Test fun everyoneAttacksAndNextStepsUp() {
        val r = hero()
        val dice = SeededDice(21u)
        val foes = Combat.ambushers(r, dice)
        assertEquals(3, foes.size)
        Combat.beginAmbush(r, foes)
        assertEquals(2, r.foes.size)
        r.maxHp = 100_000; r.hp = 100_000
        val t = Combat.takeTurn(r, PlayerAction.defend, dice)
        assertEquals(listOf(1, 1), r.foes.map { it.turnsTaken })
        assertTrue((t.enemyDamage ?: 0) > 0)
        r.enemy!!.hp = 1
        r.atkBonus = 1000
        val k = Combat.takeTurn(r, PlayerAction.attack, dice)
        assertTrue(k.enemyDied)
        assertTrue(k.ambushContinues)
        assertNotNull(k.defeated)
        assertTrue(r.inCombat)
        assertEquals(1, r.foes.size)
        assertEquals(1, r.kills)
        r.enemy!!.hp = 1
        Combat.takeTurn(r, PlayerAction.attack, dice)
        r.enemy!!.hp = 1
        val last = Combat.takeTurn(r, PlayerAction.attack, dice)
        assertTrue(last.enemyDied)
        assertFalse(last.ambushContinues)
        assertFalse(r.inCombat)
        assertEquals(3, r.kills)
    }

    @Test fun retargetAndFleeClearsAmbush() {
        val r = hero()
        val dice = SeededDice(4u)
        Combat.beginAmbush(r, Combat.ambushers(r, dice))
        val second = r.foes[0]
        Combat.retarget(r, 0)
        assertEquals(second, r.enemy)
        r.swiftTurns = 1
        assertTrue(Combat.takeTurn(r, PlayerAction.flee, dice).fled)
        assertTrue(r.foes.isEmpty())
    }

    @Test fun shadowEchoes() {
        val r = hero("The Shadow World")
        val dice = SeededDice(8u)
        assertFalse(Combat.ambushers(r, dice).firstOrNull()?.name?.startsWith("Echo of") ?: false)
        for (name in listOf("The Mimic", "The Drifter")) {
            val e = Enemy.spawn(Bestiary.enemies("The Shadow World").t1.first { it.name == name }, floor = 1, playerLevel = 1)
            e.hp = 0
            Combat.begin(r, e)
            Combat.killed(r, TurnResult())
        }
        val echoes = Combat.ambushers(r, dice)
        assertEquals(2, echoes.size)
        assertTrue(echoes.all { it.name.startsWith("Echo of") && it.number("corruptOnHit") == 1.0 && it.hp > 0 })
    }

    // The Shadow World's bosses

    private fun shadowRun() = Run(PlayerCharacter.create("Sh", "Warrior", "Human", "Thief", "The Shadow World", Difficulty.WANDERER)).also { it.spirit = null }
    private fun template(name: String) = Bestiary.enemies("The Shadow World").let { t ->
        (t.t1 + t.t2 + t.t3 + t.elites + t.bosses).first { it.name == name } }

    @Test fun twiceDeadAndEchoBecomesShapeshifter() {
        val r = shadowRun()
        val e = Enemy.spawn(template("The Twice Dead"), floor = 7, playerLevel = 1)
        e.hp = 1
        Combat.begin(r, e)
        r.atkBonus = 500
        val dice = SeededDice(9u)
        val t1 = Combat.takeTurn(r, PlayerAction.attack, dice)
        assertFalse(t1.enemyDied)
        assertTrue(r.enemy!!.hp > 0)
        r.enemy!!.hp = 1
        assertTrue(Combat.takeTurn(r, PlayerAction.attack, dice).enemyDied)
        r.floor = 10
        val boss = Combat.nextBoss(r, dice)
        assertEquals("The Echo", boss.name)
        Combat.begin(r, boss)
        r.enemy!!.hp = 1
        val t2 = Combat.takeTurn(r, PlayerAction.attack, dice)
        assertFalse(t2.enemyDied)
        assertEquals("The Shapeshifter", r.enemy?.name)
        assertTrue(r.inCombat)
    }

    @Test fun shapeshifterPhases() {
        val r = shadowRun()
        val s = Enemy.spawnBoss(template("The Shapeshifter"), playerLevel = 1, playerMaxAtk = r.atk.last)
        Combat.begin(r, s)
        r.enemy!!.hp = jsRound(r.enemy!!.maxHp * 0.7)
        assertNotNull(ShadowWorld.shapeshifterPhase(r))
        assertEquals(2, r.bossPhase)
        r.enemy!!.hp = jsRound(r.enemy!!.maxHp * 0.4)
        assertNotNull(ShadowWorld.shapeshifterPhase(r))
        assertEquals(r.hp, r.enemy!!.maxHp)
        r.enemy!!.hp = 1
        assertTrue(ShadowWorld.shapeshifterPhase(r)!!.contains("FINAL FORM"))
        assertEquals(2.0, r.enemy!!.number("corruptOnHit"))
    }

    @Test fun lurkerHidesThenCrits() {
        val r = shadowRun()
        val e = Enemy.spawn(template("The Lurker"), floor = 4, playerLevel = 1)
        e.hp = 10_000; e.maxHp = 10_000
        Combat.begin(r, e)
        val dice = SeededDice(3u)
        val first = Combat.takeTurn(r, PlayerAction.defend, dice)
        assertEquals(0, first.enemyDamage)
        assertTrue(first.log.any { it.contains("hides") })
        val second = Combat.takeTurn(r, PlayerAction.defend, dice)
        assertTrue(second.log.any { it.contains("Critical") })
    }
}
