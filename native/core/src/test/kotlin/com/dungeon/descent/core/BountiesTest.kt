package com.dungeon.descent.core

import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports BountyTests. */
class BountiesTest {
    @Test fun boardFlow() {
        val store = MemoryStore()
        val wallet = Wallet(store)
        val dice = SeededDice(3u)
        val now = System.currentTimeMillis()
        val today = Bounties.today(store, dice, now)
        assertEquals(3, today.size)
        assertEquals(3, today.map { it.id }.toSet().size)
        assertEquals(today, Bounties.today(store, dice, now), "same three all day")
        assertTrue(Bounties.refresh(store, dice, now))
        assertEquals(4, Bounties.refreshesLeft(store, now))

        assertNotNull(Bounties.register("kill-crypt-wraiths", store))
        assertNull(Bounties.register("kills-10-any", store), "one at a time")
        // Wrong dungeon, wrong enemy: nothing.
        assertNull(Bounties.record(Bounties.Event.Kill("Wailing Wraith", false, false, "The Hollow"), store))
        assertNull(Bounties.record(Bounties.Event.Kill("Hollow Shade", false, false, "Crypt of Malachar"), store))
        assertEquals(0, Bounties.progress(store))
        repeat(2) { assertNull(Bounties.record(Bounties.Event.Kill("Wailing Wraith", false, false, "Crypt of Malachar"), store)) }
        val done = Bounties.record(Bounties.Event.Kill("Elite Wailing Wraith", true, false, "Crypt of Malachar"), store)
        assertEquals("kill-crypt-wraiths", done?.id)
        val gold = wallet.gold
        Bounties.complete(done!!, store, wallet)
        assertEquals(gold + 200, wallet.gold)
        assertEquals("1", store.getItem("dd_trophies"))
        assertNull(Bounties.active(store))
        assertNull(Bounties.banner(store))
    }

    @Test fun singleRunAndNoDeaths() {
        val store = MemoryStore()
        Bounties.register("kills-10-any", store)
        repeat(6) { Bounties.record(Bounties.Event.Kill("Rat", false, false, "The Hollow"), store) }
        assertEquals(6, Bounties.progress(store))
        assertEquals("📋 Blood and Gold: 6/10 enemies killed", Bounties.banner(store))
        Bounties.record(Bounties.Event.RunStarted, store)
        assertEquals(0, Bounties.progress(store), "a single run")
        Bounties.abandon(store)
        Bounties.register("floor-5-any", store)
        assertNull(Bounties.record(Bounties.Event.Floor(5, "The Hollow", true), store))
        assertEquals("floor-5-any", Bounties.record(Bounties.Event.Floor(5, "The Hollow", false), store)?.id)
    }

    @Test fun dayKeyLooksLikeTheWeb() {
        val zone = ZoneId.of("America/New_York")
        val d = LocalDateTime.of(2026, 10, 8, 12, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals("Thu Oct 08 2026", Bounties.dayKey(d, zone))
    }
}
