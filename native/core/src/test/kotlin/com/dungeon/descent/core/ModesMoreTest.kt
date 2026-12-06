package com.dungeon.descent.core

import java.time.LocalDateTime
import java.time.ZoneOffset
import com.dungeon.descent.core.AudioMap.Kind as k
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports AudioMapTests, WorldBossTests, HideAndSeekTests and ShadowRealmTests. */
class ModesMoreTest {
    private fun makeRun(cls: String): Run {
        val r = Run(PlayerCharacter.create("T", cls, "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        r.spirit = null
        r.hunter = null
        return r
    }

    @Test fun audioMap() {
        // The line: 2 rooms done of 6, then you, then 4 ahead, then the stairs.
        val r = makeRun("Warrior")
        r.floor = 3; r.floorRoomsNeeded = 6; r.roomsOnFloor = 2
        var m = AudioMap.build(r)
        assertEquals(listOf(k.explored, k.explored, k.you, k.unexplored, k.unexplored, k.unexplored, k.unexplored, k.stairs), m.cues.map { it.kind })
        assertEquals(-4.0, m.cues.first().x)
        assertEquals(4.0, m.cues.last().x)
        assertEquals(m.cues.map { it.x }.sorted(), m.cues.map { it.x })
        assertEquals(AudioMap.gap, m.cues[1].delay, 0.0001)
        assertTrue(m.summary.contains("2 rooms behind you, 4 ahead, then the stairs."), m.summary)
        // The boss floor ends in the boss.
        r.floor = 10; r.floorRoomsNeeded = 1; r.roomsOnFloor = 0
        m = AudioMap.build(r)
        assertEquals(listOf(k.you, k.unexplored, k.boss), m.cues.map { it.kind })
        assertTrue(m.summary.contains("then the boss"), m.summary)
        // A fight puts the enemy in front of you.
        r.enemy = Enemy(name = "Skeleton", icon = "💀", hp = 20, maxHp = 20, atk = 3..5, gold = 1..1)
        m = AudioMap.build(r)
        assertEquals(k.enemy, m.cues.last().kind)
        assertEquals(-2.0, m.cues.last().z)
        assertTrue(m.summary.contains("Skeleton is in front of you."))
    }

    @Test fun audioMapThreeD() {
        val dice = SeededDice(7u)
        val r = makeRun("Mage")
        r.floorRoomsNeeded = 6
        val g = RoomGraph.generate(6, dice)
        val d = g.here.doors[0]
        g.move(d)
        r.roomGraph = g
        r.roomsOnFloor = 1
        val m = AudioMap.build(r)
        assertEquals(AudioMap.Kind.you, m.cues.first().kind)
        val back = m.cues.firstOrNull { it.kind == AudioMap.Kind.explored }
        assertNotNull(back)
        assertEquals(-d.dx * 2.0, back.x)
        assertEquals(-d.dy * 2.0, back.z)
        val cells = g.cells.values.toList()
        val known = cells.filter { c -> c.visited || cells.any { v -> v.visited && v.doors.any { e -> v.gx + e.dx == c.gx && v.gy + e.dy == c.gy } } }
        assertEquals(known.size - 1, m.cues.count { it.kind == AudioMap.Kind.explored || it.kind == AudioMap.Kind.unexplored })
        assertFalse(m.cues.any { it.kind == AudioMap.Kind.stairs })
        assertTrue(m.summary.contains("5 more rooms to find before the stairs."), m.summary)
        assertTrue(m.cues.size <= AudioMap.maxCues)
    }

    @Test fun worldBossSameBossAllDayAndStrikes() {
        val morning = LocalDateTime.of(2026, 11, 18, 1, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val night = morning + 22 * 3_600_000L
        val day = WorldBoss.day(morning)
        assertEquals(WorldBoss.day(night), day)
        assertEquals("worldboss-2026-11-18", day.season)
        assertNotEquals(WorldBoss.day(morning + 86_400_000).boss, day.boss)
        assertEquals(23, WorldBoss.hoursLeft(morning))

        val store = MemoryStore()
        val dice = LoadedDice(listOf(200, 0), listOf(true))
        val s = WorldBoss.strike(day, 10, store, dice)!!
        assertEquals(400, s.damage)
        assertTrue(s.crit)
        assertEquals(9, WorldBoss.strikesLeft(day, store))
        repeat(9) { assertNotNull(WorldBoss.strike(day, 10, store, dice)) }
        assertNull(WorldBoss.strike(day, 10, store, dice))

        val wallet = Wallet(store)
        assertNull(WorldBoss.claim(day, 29_000, store, wallet))
        assertNotNull(WorldBoss.claim(day, 30_000, store, wallet))
        assertNull(WorldBoss.claim(day, 30_000, store, wallet))
        assertEquals("2", store.getItem("dd_soul_fragments"))
        assertEquals("${day.boss.name}: 18,000 of 30,000 HP left. 23 hours until the next boss.", WorldBoss.status(day, 12_000, morning))
    }

    @Test fun hideAndSeekWallsChaseAndEnding() {
        val dice = LoadedDice()
        val hs = HideAndSeek.start(dice)
        assertEquals(6, hs.distance)
        assertEquals(HideAndSeek.Outcome.wall, hs.move(HideAndSeek.Direction.north, dice).outcome)
        assertEquals(0, hs.moves)
        hs.move(HideAndSeek.Direction.east, dice)
        assertEquals(1, hs.moves)
        assertEquals(4, hs.distance)
        assertTrue(hs.chasing)
        var ended = HideAndSeek.Outcome.none
        repeat(20) { if (hs.active) ended = hs.move(HideAndSeek.Direction.east, dice).outcome }
        assertEquals(HideAndSeek.Outcome.caught, ended)
    }

    @Test fun hideAndSeekRunsAlwaysEnd() {
        for (seed in 1uL..200uL) {
            val dice = SeededDice(seed)
            val hs = HideAndSeek.start(dice)
            var n = 0
            while (hs.active && n < 500) {
                n += 1
                if (hs.distance <= 2 && dice.chance(0.5)) hs.hide(dice)
                else hs.move(if (dice.chance(0.5)) HideAndSeek.Direction.east else HideAndSeek.Direction.south, dice)
            }
            assertFalse(hs.active)
        }
    }

    @Test fun shadowRealmOpensWhenTheShadowWorldIsCleared() {
        val store = MemoryStore()
        assertFalse(ShadowRealm.unlock("Crypt of Malachar", store))
        assertFalse(ShadowRealm.unlocked(store))
        assertTrue(ShadowRealm.unlock(ShadowWorld.name, store))
        assertTrue(ShadowRealm.unlocked(store))
        assertFalse(ShadowRealm.unlock(ShadowWorld.name, store), "only the first time")
    }

    @Test fun shadowRealmWavesBossesAndTheBoard() {
        val ch = PlayerCharacter.create("Nyx", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        ch.persistLevel = 3
        val s = ShadowRealm.start(ch, null, null)
        assertEquals(GameData.classInfo("Warrior").maxHp + 30, s.maxHp)
        assertEquals(14, s.atk)
        val d = SeededDice(8u)
        ShadowRealm.spawn(s, d)
        assertFalse(s.enemy!!.isBoss)
        s.wave = 10
        ShadowRealm.spawn(s, d)
        assertEquals("Shadow Sovereign", s.enemy?.name)
        assertEquals(280, s.enemy?.hp)
        s.enemy!!.hp = 1
        assertTrue(ShadowRealm.act(s, ShadowRealm.Action.attack, d).killed)
        assertEquals(1, s.kills)
        assertNotNull(ShadowRealm.drink(s))
        assertEquals(2, s.potions)
        val store = MemoryStore()
        for (w in listOf(3, 12, 7)) ShadowRealm.record(s.copy(wave = w), store)
        assertEquals(listOf(12, 7, 3), ShadowRealm.board(store).map { it.wave })
    }
}
