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

/** Ports GuildTests and TournamentTests. */
class GuildsTournamentTest {
    @Test fun guildNames() {
        assertNull(Guilds.nameProblem("Iron Wolves"))
        assertNull(Guilds.nameProblem("Leo's Raiders-2"))
        assertNotNull(Guilds.nameProblem("Io"))
        assertNotNull(Guilds.nameProblem("a".repeat(25)))
        assertNotNull(Guilds.nameProblem("Wolves/Den"))
        assertNotNull(Guilds.nameProblem("Dragon🐉"))
        assertNotNull(Guilds.nameProblem("Two  Spaces"))
        assertNotNull(Guilds.nameProblem("shit guild"))
        assertEquals("iron wolves", Guilds.key("  Iron Wolves "))
        assertNotNull(Guilds.descProblem("a".repeat(121)))
    }

    @Test fun guildWeekBossStrikesAndReward() {
        val monday = LocalDateTime.of(2026, 11, 23, 0, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
        val sunday = LocalDateTime.of(2026, 11, 29, 23, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val w = Guilds.week(monday)
        assertEquals("2026-W48", w.key)
        assertEquals(Guilds.week(sunday), w)
        assertNotEquals(Guilds.week(sunday + 2 * 3_600_000L).boss, w.boss)
        assertEquals("2026-W47", Guilds.lastWeek(monday).key)
        assertEquals(7, Guilds.daysLeft(monday))
        assertEquals(1, Guilds.daysLeft(sunday))
        assertEquals(16_000, Guilds.hp(1))
        assertEquals(130_000, Guilds.hp(20))
        assertEquals(130_000, Guilds.hp(50))

        val store = MemoryStore()
        val dice = LoadedDice(listOf(250, 0), listOf(true))
        val s = Guilds.strike(w, 10, store, monday, dice)!!
        assertEquals(500, s.damage)
        assertTrue(s.crit)
        assertEquals(4, Guilds.strikesLeft(store, monday))
        repeat(4) { assertNotNull(Guilds.strike(w, 10, store, monday, dice)) }
        assertNull(Guilds.strike(w, 10, store, monday, dice))
        // A new day, new strikes; the week's damage keeps adding up.
        val tuesday = monday + 86_400_000L
        assertEquals(5, Guilds.strikesLeft(store, tuesday))
        val before = Guilds.myDamage(w, store)
        val t = Guilds.strike(w, 10, store, tuesday, dice)!!
        assertEquals(before + t.damage, t.myTotal)

        val wallet = Wallet(store)
        assertNull(Guilds.claim(w, 20_000, 3, store, wallet))
        assertNotNull(Guilds.claim(w, 28_000, 3, store, wallet))
        assertNull(Guilds.claim(w, 28_000, 3, store, wallet))
        assertEquals("5", store.getItem("dd_soul_fragments"))
        assertNull(Guilds.claim(Guilds.lastWeek(monday), 999_999, 3, store, wallet), "no strikes, no reward")
        assertTrue(Guilds.status(w, 1_000, 1, monday).startsWith("${w.boss.name}: 15,000 of 16,000 HP left."))
    }

    private fun date(y: Int, m: Int, d: Int) = LocalDateTime.of(y, m, d, 12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun tournamentSeasonsAndCountdown() {
        val oct3 = Tournament.season(date(2026, 10, 3))
        assertTrue(oct3.active)
        assertEquals("season_3_2026", oct3.key)
        assertEquals("Autumn 2026", oct3.name)
        assertEquals("The Eternal Colossus", oct3.boss.name)
        val oct26 = Tournament.season(date(2026, 10, 26))
        assertFalse(oct26.active)
        assertEquals(67, oct26.daysUntil)
        val feb = Tournament.season(date(2026, 2, 10))
        assertFalse(feb.active)
        assertEquals("The Eternal Colossus", feb.boss.name)
        assertEquals("The Void Sovereign", Tournament.season(date(2026, 4, 2)).boss.name)
    }

    @Test fun tournamentFightScoresAndBest() {
        val ch = PlayerCharacter.create("Ivy", "Warrior", "Human", "Blacksmith", "Crypt of Malachar", Difficulty.WANDERER)
        val fight = Tournament(ch, Tournament.bosses[0])
        val dice = SeededDice(3u)
        while (!fight.done) fight.act(Tournament.Action.heavy, dice)
        assertEquals(fight.damageDealt + fight.speedBonus + fight.survivalBonus, fight.score)
        if (!fight.won) assertEquals(fight.damageDealt, fight.score)
        val store = MemoryStore()
        val s = Tournament.season(date(2026, 10, 3))
        assertTrue(Tournament.record(300, s, store))
        assertFalse(Tournament.record(200, s, store))
        assertEquals(300, Tournament.best(s, store))
    }
}
