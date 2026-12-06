package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Boss timer, retry, riddles, the gauntlet, Rhythm, tips, scores, playtime and offline rest. */
class BossExtrasTest {
    private fun run(dungeon: String = "Crypt of Malachar", d: Difficulty = Difficulty.WANDERER) =
        Run(PlayerCharacter.create("B", "Warrior", "Human", "Thief", dungeon, d))
    private fun boss() = Enemy(name = "Boss", icon = "", hp = 100, maxHp = 100, atk = 10..20, gold = 1..1, isBoss = true)

    @Test fun timerLengthEnrageAndMinionFallsWithBoss() {
        val r = run("The Hollow", Difficulty.INSANE)
        assertEquals(120, BossTimer.seconds(r))
        r.dungeon = "Crypt of Malachar"
        r.difficulty = Difficulty.WANDERER
        assertEquals(300, BossTimer.seconds(r))
        Combat.begin(r, boss())
        assertFalse(BossTimer.beaten(r))
        assertNotNull(BossTimer.enrage(r, SeededDice(5u)))
        assertEquals(13..25, r.enemy?.atk)
        assertEquals("Crypt Stalker", r.foes.firstOrNull()?.name)
        r.enemy!!.hp = 1
        Combat.takeTurn(r, PlayerAction.attack, LoadedDice(listOf(99)))
        assertTrue(r.foes.isEmpty())
    }

    @Test fun oneRetryForFifteenPercent() {
        val w = Wallet(MemoryStore())
        w.addGold(1000)
        val r = run()
        r.gold = 1000
        val b = Combat.nextBoss(r, SeededDice(1u))
        b.hp = 10
        r.enemy = b
        r.lives = 0
        r.hp = 0
        assertEquals(150, BossRetry.offer(r))
        assertEquals(150, BossRetry.retry(r, w))
        assertEquals(850, r.gold)
        assertEquals(1, r.lives)
        assertEquals(r.maxHp / 2, r.hp)
        assertEquals(r.enemy?.maxHp, r.enemy?.hp)
        r.lives = 0
        assertNull(BossRetry.offer(r), "once a run")
        r.bossRetryUsed = null
        r.hardcore = true
        assertNull(BossRetry.offer(r))
    }

    @Test fun riddles() {
        val r = run()
        Combat.begin(r, boss())
        val d = SeededDice(2u)
        var q: BossRiddles.Riddle? = null
        repeat(60) { if (q == null) q = BossRiddles.roll(r, d) }
        val riddle = q!!
        assertNull(BossRiddles.roll(r, d), "once a fight")
        assertEquals(3, riddle.answers.size)
        assertTrue(riddle.answers[riddle.correct] == BossRiddles.all.first { it.first == riddle.question }.second[0])
        r.hp = 10
        assertTrue(BossRiddles.answer(r, riddle, riddle.correct).first)
        assertEquals(69, r.hp)
        assertFalse(BossRiddles.answer(r, riddle, null).first)
        assertEquals(13..25, r.enemy?.atk)
        assertTrue(BossRiddles.spoken(riddle).endsWith("You have 30 seconds."))
    }

    @Test fun preBossMinions() {
        val r = run(d = Difficulty.NIGHTMARE)
        val m = PreBossGauntlet.minion(r, 1, 2, SeededDice(3u))
        assertNotNull(m)
        assertEquals(1.0, m.number("preBossWave"))
        assertFalse(m.isElite)
    }

    @Test fun rhythm() {
        assertTrue(Rhythm.matches(listOf(0.0, 0.9, 1.6)))
        assertFalse(Rhythm.matches(listOf(0.0, 0.2, 0.4)))
        assertFalse(Rhythm.matches(listOf(0.0, 0.8)))
        val r = run("The Abyssal Deep")
        Combat.begin(r, boss())
        r.fight.rhythmDue = true
        val before = r.totalDef
        Rhythm.resolve(r, won = true)
        assertFalse(r.fight.rhythmDue)
        assertTrue(r.totalDef > before)
        val atk = r.enemy!!.atk
        Rhythm.resolve(r, won = false)
        assertTrue(r.enemy!!.atk.last > atk.last)
    }

    @Test fun eachTipShowsOnce() {
        val store = MemoryStore()
        assertNotNull(DungeonTips.take("first-boss", store))
        assertNull(DungeonTips.take("first-boss", store))
        assertNull(DungeonTips.take("nope", store))
        assertEquals(listOf("first-boss"), DungeonTips.seen(store))
    }

    @Test fun scoreAddsUpAndRanks() {
        val store = MemoryStore()
        HighScore.add("enemy_kills", 10, store)
        HighScore.add("boss_kills", 500, store)
        HighScore.add("enemy_kills", 10, store)
        val s = HighScore.load(store)
        assertEquals(520, s.total)
        assertEquals(20, s.breakdown["enemy_kills"])
        assertEquals("ADVENTURER", HighScore.rank(s.total).label)
        assertEquals("INITIATE", HighScore.rank(0).label)
        assertEquals("DDDI CERTIFIED", HighScore.rank(250_000).label)
    }

    @Test fun playtime() {
        val store = MemoryStore()
        Playtime.add(3725.0, store)
        Playtime.add(-5.0, store)
        assertEquals(3_725_000.0, Playtime.stored(store))
        assertEquals("1h 2m 5s", Playtime.format(Playtime.stored(store)))
        assertEquals("2m 5s", Playtime.format(125_000.0))
        assertEquals("1 hour 2 minutes", Playtime.spoken(Playtime.stored(store)))
        assertEquals("less than a minute", Playtime.spoken(5000.0))
    }

    @Test fun restedRewardAfterAnHourAway() {
        val store = MemoryStore()
        val w = Wallet(store)
        val ch = PlayerCharacter.create("Rest", "Warrior", "Human", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER)
        ch.persistLevel = 5
        val t0 = 1_800_000_000_000L
        val h = 3_600_000L
        assertNull(OfflineRest.check(store, w, ch, t0), "first time: nothing to compare")
        assertNull(OfflineRest.check(store, w, ch, t0 + h / 2), "half an hour")
        OfflineRest.seen(store, t0 + h)
        val r = OfflineRest.check(store, w, ch, t0 + h + 3 * h)
        assertEquals(165, r?.gold)
        assertEquals(1, r?.fragments)
        assertEquals("3 hours", r?.hoursText)
        assertEquals(165, w.gold)
        assertEquals(1, CustomSpirits.fragments(store))
        assertEquals(440, OfflineRest.check(store, w, ch, t0 + h + 3 * h + 48 * h)?.gold)
    }
}
