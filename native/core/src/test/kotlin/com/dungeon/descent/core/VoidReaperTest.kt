package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports VoidReaperTests. */
class VoidReaperTest {
    private val now = 1_000_000_000_000.0

    @Test fun cycle() {
        val s = VoidReaper.State()
        s.countdownStart = now - 86_400_000
        s.targetWakeDate = now + 86_400_000
        assertEquals(50, s.pct(now))
        assertEquals(1, s.daysLeft(now))
        assertEquals(VoidReaper.Transition.none, VoidReaper.transition(s, now))
        assertEquals(VoidReaper.Transition.wake, VoidReaper.transition(s, now + 86_400_001))
        s.awake = true
        s.awakenedAt = now
        assertTrue(s.isAwake(now + 3_600_000))
        assertEquals(47, s.hoursLeft(now + 3_600_000), "48 hours now")
        assertEquals(VoidReaper.Transition.none, VoidReaper.transition(s, now + 25 * 3_600_000))
        assertEquals(VoidReaper.Transition.expire, VoidReaper.transition(s, now + 49 * 3_600_000))
        s.currentHp = 1_000_000
        assertEquals(2, s.phase)
        s.defeated = true
        assertEquals(VoidReaper.Transition.restart, VoidReaper.transition(s, now))
        val parsed = VoidReaper.State.of(mapOf("currentHp" to 1234, "awake" to true, "lastKiller" to "Leo"))
        assertEquals(1234, parsed.currentHp)
        assertEquals(2_000_000, parsed.totalHp)
        assertEquals(500_000, VoidReaper.State.of(mapOf("totalHp" to 500_000)).currentHp)
    }

    @Test fun configuredHpAndResetNote() {
        val dice = SeededDice(1u)
        val d = mapOf<String, Any?>("defeated" to true, "configuredHp" to 750_000, "countdownStart" to now - 1)
        val (rec, did) = VoidReaper.advanced(d, now, "iOS 12.4", dice)!!
        assertEquals(VoidReaper.Transition.restart, did)
        val s = VoidReaper.State.of(rec)
        assertEquals(750_000, s.totalHp)
        assertEquals(750_000, s.currentHp)
        assertFalse(s.defeated)
        assertEquals(750_000, s.configuredHp, "kept for the next cycle")
        assertEquals("defeated", s.lastReset?.why)
        assertEquals("iOS 12.4", s.lastReset?.by)
        assertTrue(s.targetWakeDate >= now + 7 * 86_400_000.0)
        assertTrue(s.targetWakeDate <= now + 20 * 86_400_000.0)
        assertFalse(rec.values.any { it == null })
        assertEquals(VoidReaper.minHp, VoidReaper.State.of(mapOf("configuredHp" to 5)).configuredHp)
    }

    /** The zombie: a client with an old copy must not wake or curse a boss that was just killed. */
    @Test fun noWakeOrCurseAfterAKill() {
        val dice = SeededDice(3u)
        var d: Map<String, Any?> = mapOf("awake" to true, "awakenedAt" to now - 3_600_000, "countdownStart" to now - 10 * 86_400_000,
            "targetWakeDate" to now - 3_600_000, "currentHp" to 100, "totalHp" to 2_000_000)
        val w = assertIs<VoidReaper.StrikeOutcome.Write>(VoidReaper.struck(d, 500, "Alden", now))
        assertTrue(w.killed)
        assertEquals(listOf(VoidReaper.Post.defeated), w.posts)
        d = w.record
        // A late strike after the kill is refused.
        assertEquals(VoidReaper.StrikeOutcome.Abort, VoidReaper.struck(d, 500, "Late", now))
        // The next transition is a restart, never a wake or a curse, even a day later.
        val (rec, did) = VoidReaper.advanced(d, now + 86_400_000, "web", dice)!!
        assertEquals(VoidReaper.Transition.restart, did)
        assertNull(rec["punishmentUntil"])
        val s = VoidReaper.State.of(rec)
        assertFalse(s.awake)
        assertEquals(VoidReaper.Transition.none, VoidReaper.transition(s, now + 86_400_000), "no second wake")
        assertNull(VoidReaper.advanced(rec, now + 86_400_000, "web", dice))
    }

    @Test fun postsOncePerCycle() {
        val dice = SeededDice(4u)
        val sleeping = mapOf<String, Any?>("targetWakeDate" to now - 1, "countdownStart" to now - 9 * 86_400_000, "totalHp" to 900_000, "currentHp" to 900_000)
        val (woke, did) = VoidReaper.advanced(sleeping, now, "iOS", dice)!!
        assertEquals(VoidReaper.Transition.wake, did)
        assertEquals(setOf("awake"), VoidReaper.State.of(woke).posted)
        assertNull(VoidReaper.advanced(woke, now + 1, "iOS", dice), "a second client finds it awake")
        val p2 = assertIs<VoidReaper.StrikeOutcome.Write>(VoidReaper.struck(woke, 400_000, "A", now))
        assertEquals(listOf(VoidReaper.Post.phase2), p2.posts)
        assertFalse(p2.killed)
        val again = assertIs<VoidReaper.StrikeOutcome.Write>(VoidReaper.struck(p2.record, 1, "B", now))
        assertTrue(again.posts.isEmpty())
        // Corruption heals it, never above full.
        val healed = assertIs<VoidReaper.StrikeOutcome.Write>(VoidReaper.struck(woke, -50, "C", now))
        assertEquals(900_000, VoidReaper.State.of(healed.record).currentHp)
    }

    @Test fun expireCurses() {
        val dice = SeededDice(5u)
        val d = mapOf<String, Any?>("awake" to true, "awakenedAt" to now - 49 * 3_600_000, "currentHp" to 5, "totalHp" to 10)
        val (rec, did) = VoidReaper.advanced(d, now, "Android", dice)!!
        assertEquals(VoidReaper.Transition.expire, did)
        val s = VoidReaper.State.of(rec)
        assertTrue(s.cursed(now + 23 * 3_600_000))
        assertEquals("window expired", s.lastReset?.why)
        assertEquals(VoidReaper.defaultHp, s.totalHp)
        assertEquals("💀 The Void Reaper was not stopped. All dungeons are cursed for 24 hours.", VoidReaper.message(VoidReaper.Post.cursed))
        assertEquals("⚡ Phase 2 — The Void Hungers. HP: 1,200,000. Keep pushing!", VoidReaper.message(VoidReaper.Post.phase2, 1_200_000))
    }

    private fun hero(level: Int, cls: String = "Warrior"): Run {
        val r = Run(PlayerCharacter.create("V", cls, "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        r.level = level
        return r
    }

    private fun awake() = VoidReaper.State().also { it.awake = true }

    @Test fun realDamageAndAffinities() {
        val dice = SeededDice(7u)
        val shared = awake()
        val f = VoidReaper.Fight(hero(1))
        val plain = VoidReaper.strike(f, VoidReaper.Swing.attack, shared, dice = dice)
        assertTrue(plain.damage > 0)
        assertTrue(plain.damage < 100, "a level-1 hit, not 500")
        // Holy: weak (×1.75). Corruption: it heals.
        val r = hero(1)
        r.atkBonus = 100
        r.equippedWeapon = Item(name = "Iron Sword", icon = "🗡️", type = "weapon", desc = "")
        var holy = 0; var physical = 0
        for (i in 0 until 40) {
            val d1 = SeededDice((100 + i).toULong()); val d2 = SeededDice((100 + i).toULong())
            physical += VoidReaper.strike(VoidReaper.Fight(r), VoidReaper.Swing.defend, shared, dice = d1).damage
            val b = VoidReaper.Fight(r)
            b.run.equippedWeapon!!.extra = b.run.equippedWeapon!!.extra + ("enchants" to JsonArray(listOf(JsonPrimitive("hallowed"))))
            assertEquals(DamageType.holy, b.attackType)
            holy += VoidReaper.strike(b, VoidReaper.Swing.defend, shared, dice = d2).damage
        }
        assertEquals(1.75, holy.toDouble() / physical, 0.05)
        val c = VoidReaper.Fight(r)
        c.run.equippedWeapon!!.extra = c.run.equippedWeapon!!.extra + ("enchants" to JsonArray(listOf(JsonPrimitive("corrupting"))))
        assertTrue(VoidReaper.strike(c, VoidReaper.Swing.defend, shared, dice = dice).damage < 0, "it drinks in Corruption")
        assertEquals(DamageType.physical, VoidReaper.Fight(r).attackType, "the fights don't share the run")
    }

    @Test fun counterScalesWithLevelAndDefense() {
        fun average(run: Run, defend: Boolean = false): Double {
            var total = 0
            for (i in 0 until 200) {
                val f = VoidReaper.Fight(run)
                f.run.defending = defend
                total += VoidReaper.counter(f, 1, SeededDice(i.toULong()), mutableListOf())
            }
            return total / 200.0
        }
        val low = average(hero(1)); val high = average(hero(50))
        assertTrue(high > low * 4)
        val armored = hero(50)
        armored.defBonus = 40
        assertTrue(average(armored) < high)
        assertTrue(average(hero(50), defend = true) < high * 0.4)
        val f = VoidReaper.Fight(hero(50))
        f.run.hp = 10
        val out = VoidReaper.heal(f, 3, SeededDice(9u))
        assertNotNull(out)
        assertEquals(2, f.potions)
        assertTrue(out.first > 0)
    }

    @Test fun gun() {
        val f = VoidReaper.Fight(hero(10))
        val b = VoidReaper.strike(f, VoidReaper.Swing.gun, awake(), Guns.all.first(), SeededDice(11u))
        assertTrue(b.damage > 0)
    }

    @Test fun laterDungeonsAreHarder() {
        assertEquals(1.0, Legacy.depthMult("Crypt of Malachar"))
        assertEquals(1.0, Legacy.depthMult("The Ashbound Wastes"))
        assertEquals(1.15, Legacy.depthMult("Frosthold Abyss"), 0.0001)
        assertEquals(1.75, Legacy.depthMult("The Shadow World"), 0.0001)
        val crypt = Run(PlayerCharacter.create("C", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        val deep = Run(PlayerCharacter.create("C", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        deep.dungeon = "The Hollow"
        val e = Enemy(name = "X", icon = "x", hp = 100, maxHp = 100, atk = 10..20, gold = 1..2)
        val f = e.copy()
        Legacy.shape(e, crypt)
        Legacy.shape(f, deep)
        assertEquals(100, e.hp)
        assertEquals(135, f.hp)
        assertEquals(13..27, f.atk)
    }

    @Test fun worldCurseMakesEnemiesStronger() {
        val r = Run(PlayerCharacter.create("C", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        val plain = Combat.nextEnemy(r, SeededDice(5u))
        r.worldCurse = true
        val cursed = Combat.nextEnemy(r, SeededDice(5u))
        assertEquals(jsRound(plain.hp * 1.5), cursed.hp)
    }
}
