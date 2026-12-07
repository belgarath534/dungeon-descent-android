package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Ports TrackingTests. */
class TrackingTest {
    private fun hunter(level: Int = 10): PlayerCharacter {
        val c = PlayerCharacter.create("T", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        c.persistLevel = level
        return c
    }

    @Test fun everyLineIdHasALine() {
        val ids = mutableListOf("tree", "heard_flee", "heard_charge", "noise_warn", "cold", "ambush", "ambush_seen", "trap_ok", "trap_fail", "fight",
            "hit", "hit_hard", "miss", "defend", "bandage", "no_bandage", "its_hit", "its_hit_hard", "its_stuck", "blocked",
            "hurt", "badly_hurt", "prey_weak", "prey_dying", "legend_flee", "lost", "bounty_done", "legend_done", "tracks_none")
        for (p in Tracking.prey) ids += listOf("intro_${p.id}", "found_${p.id}", "win_${p.id}")
        for (c in listOf("howl", "snort", "wings", "hiss", "growl")) {
            for (d in listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")) {
                for (k in listOf("close", "near", "far")) ids += "hear_${c}_${d}_$k"
                ids += listOf("tracks_${d}_fresh", "tracks_${d}_old")
            }
        }
        for (d in Compass.entries) ids += listOf("walk_${d.name}", "sneak_${d.name}")
        for (id in ids) {
            assertNotNull(HuntLines.all[id]?.get("en"), id)
            assertNotNull(HuntLines.all[id]?.get("pt"), id)
        }
        assertEquals("zzz", HuntLines.text("zzz"))
    }

    @Test fun directions() {
        assertEquals("north", Tracking.direction(0, -3))
        assertEquals("northeast", Tracking.direction(2, -2))
        assertEquals("east", Tracking.direction(3, 0))
        assertEquals("south", Tracking.direction(-1, 3))
        assertEquals("west", Tracking.direction(-3, -1))
        assertEquals("close", Tracking.distanceWord(1))
        assertEquals("near", Tracking.distanceWord(3))
        assertEquals("far", Tracking.distanceWord(5))
    }

    @Test fun creepingUpForAnAmbush() {
        val h = Tracking.start("wolf", hunter(), dice = SeededDice(11u))
        assertTrue(h.distance >= 2)
        val still = SeededDice(1u)
        val said = mutableListOf<String>()
        repeat(3) {
            if (h.phase != Tracking.Phase.tracking) return@repeat
            h.px = 0; h.py = -3   // it holds still for this test
            said += Tracking.move(h, Compass.north, true, still)
        }
        assertEquals(Tracking.Phase.found, h.phase, said.joinToString(","))
        assertTrue("found_wolf" in said)
        assertFalse(h.seen)
        assertEquals("ambush", Tracking.ambush(h, still).first())
        assertTrue(h.preyHp < h.preyMax)
    }

    @Test fun walkingLoudScaresItAway() {
        val dice = SeededDice(3u)
        val h = Tracking.start("owl", hunter(), dice = dice)
        h.px = 0; h.py = -3
        val said = mutableListOf<String>()
        repeat(2) { said += Tracking.move(h, Compass.north, false, dice) }
        assertTrue("heard_flee" in said || "noise_warn" in said, said.joinToString(","))
    }

    @Test fun anAngryBeastCharges() {
        val dice = SeededDice(5u)
        val h = Tracking.start("bear", hunter(), dice = dice)
        h.px = 0; h.py = -3
        val said = mutableListOf<String>()
        repeat(2) { if (h.phase == Tracking.Phase.tracking) said += Tracking.move(h, Compass.north, false, dice) }
        assertEquals(Tracking.Phase.fight, h.phase, said.joinToString(","))
        assertTrue("heard_charge" in said)
        assertTrue(h.hp < h.maxHp)
    }

    @Test fun fightToTheEndAndCollect() {
        val store = MemoryStore()
        val wallet = Wallet(store)
        val dice = SeededDice(9u)
        val h = Tracking.start("boar", hunter(30), bounty = true, dice = dice)
        h.phase = Tracking.Phase.found
        Tracking.face(h)
        var n = 0
        while (h.phase == Tracking.Phase.fight && n < 100) { Tracking.strike(h, Tracking.Strike.attack, dice); n += 1 }
        assertEquals(Tracking.Phase.won, h.phase)
        val gold = wallet.gold
        val got = Tracking.collect(h, store, wallet)
        assertEquals(110, got?.first?.gold, "a bounty pays double")
        assertEquals(gold + 110, wallet.gold)
        assertEquals(1, Tracking.trophies(store)["boar"])
        assertEquals(listOf("boar"), Tracking.bountyState(store).done)
        assertTrue(Hunt.xp(store) > 0)
    }

    @Test fun aLegendBreaksAwayOnce() {
        val dice = SeededDice(21u)
        val h = Tracking.start("greyfang", hunter(40), dice = dice)
        h.phase = Tracking.Phase.fight
        val said = mutableListOf<String>()
        var n = 0
        while (h.phase == Tracking.Phase.fight && n < 100) { said += Tracking.strike(h, Tracking.Strike.attack, dice); n += 1 }
        assertTrue("legend_flee" in said, said.joinToString(","))
        assertEquals(Tracking.Phase.tracking, h.phase)
        assertTrue(h.fledOnce)
        assertTrue(h.distance > 0)
    }

    @Test fun dailyBounties() {
        val day = 1_795_392_000_000L
        val a = Tracking.bounties(10, day)
        assertEquals(3, a.size)
        assertEquals(3, a.map { it.id }.toSet().size)
        assertEquals(Tracking.bounties(10, day + 3_600_000).map { it.id }, a.map { it.id })
        assertTrue(Tracking.bounties(1, day).all { it.rank <= 1 })
    }
}
