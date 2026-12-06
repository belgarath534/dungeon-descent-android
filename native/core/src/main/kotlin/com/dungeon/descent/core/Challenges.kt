package com.dungeon.descent.core

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.IsoFields
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * CHALLENGES (Challenges.swift): The Gauntlet, the Daily Dungeon and the
 * Weekly Ladder. Dates are milliseconds since 1970, in the device's time zone.
 */
object Challenges {
    val gauntlet = listOf("Crypt of Malachar", "The Ashbound Wastes", "Frosthold Abyss",
        "The Sunken Archives", "The Hollow", "The Whispering Forest")

    data class Modifier(val id: String, val name: String, val desc: String)

    /** DAILY_MODIFIERS_POOL */
    val modifiers = listOf(
        Modifier("double-hp", "Iron Flesh", "All enemies have double HP."),
        Modifier("triple-gold", "Gold Rush", "Enemies drop triple gold."),
        Modifier("no-potions", "Dry Run", "Potions cannot be used."),
        Modifier("fast-enemies", "Frenzied", "Enemies deal 25% more damage."),
        Modifier("early-boss", "Boss Summoned", "The boss appears on floor 7 instead of 10."),
        Modifier("double-xp", "Seasoned Ground", "Double XP from all kills."),
        Modifier("no-shop", "Stripped", "The shop does not appear."),
        Modifier("lucky", "Fortune Favors", "All gold drops increased by 50%."),
    )

    fun modifier(id: String) = modifiers.firstOrNull { it.id == id }

    private fun date(now: Long, zone: ZoneId) = Instant.ofEpochMilli(now).atZone(zone)

    /** _getDailyDungeonSeed: YYYYMMDD in local time. */
    fun seed(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Int {
        val d = date(now, zone)
        return d.year * 10000 + d.monthValue * 100 + d.dayOfMonth
    }

    /** _seededRandom: the same sine trick as the web version, so everyone gets the same Daily Dungeon. */
    fun seeded(s: Int): Double { val x = sin(s.toDouble()) * 10000; return x - floor(x) }

    data class Daily(val dungeon: String, val mods: List<Modifier>, val key: String)

    private fun pick(s: Int): Pair<String, List<Modifier>> {
        val d = (seeded(s) * gauntlet.size).toInt()
        val m1 = (seeded(s + 1) * modifiers.size).toInt()
        var m2 = (seeded(s + 2) * modifiers.size).toInt()
        if (m2 == m1) m2 = (m2 + 1) % modifiers.size
        return gauntlet[minOf(d, gauntlet.size - 1)] to listOf(modifiers[m1], modifiers[m2])
    }

    /** _getDailySetup */
    fun daily(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Daily {
        val s = seed(now, zone)
        val (d, mods) = pick(s)
        return Daily(d, mods, "dd_daily_$s")
    }

    /** The Weekly Ladder: one dungeon and two modifiers for the whole week (Monday to Sunday). */
    data class Weekly(val dungeon: String, val mods: List<Modifier>, val key: String, val season: String, val name: String)

    fun weekly(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Weekly {
        val d = date(now, zone)
        val y = d.get(IsoFields.WEEK_BASED_YEAR); val w = d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        val s = y * 100 + w + 7_000_000
        val (dungeon, mods) = pick(s)
        return Weekly(dungeon, mods, "dd_weekly_${y}w$w", "weekly-%d-W%02d".format(y, w), "Week $w")
    }

    /** 100 a floor reached, 5 a kill, and 2000 for beating the boss. */
    fun weeklyScore(floor: Int, kills: Int, cleared: Boolean) = maxOf(0, floor) * 100 + maxOf(0, kills) * 5 + if (cleared) 2000 else 0

    fun weeklyBest(store: GameStore, now: Long = System.currentTimeMillis()) = store.getItem(weekly(now).key)?.toIntOrNull() ?: 0

    /** Keeps the better score. True when it's a new best. */
    fun recordWeekly(score: Int, key: String, store: GameStore): Boolean {
        if (score <= (store.getItem(key)?.toIntOrNull() ?: 0)) return false
        store.setItem(key, score.toString())
        return true
    }

    /** Today's best time, once cleared. */
    fun todaysBest(store: GameStore, now: Long = System.currentTimeMillis()) = store.getItem(daily(now).key)

    fun has(run: Run, id: String) = id in run.dailyMods

    /** The boss floor: 7 under Boss Summoned, otherwise 10. */
    fun bossFloor(run: Run) = if (has(run, "early-boss")) 7 else 10

    /** Iron Flesh and Frenzied on a freshly spawned enemy. */
    fun shape(e: Enemy, run: Run) {
        if (has(run, "double-hp")) { e.hp *= 2; e.maxHp *= 2; e.phase1Hp *= 2; e.phase2Hp *= 2 }
        if (has(run, "fast-enemies")) {
            val lo = jsRound(e.atk.first * 1.25); val hi = jsRound(e.atk.last * 1.25)
            e.atk = lo..maxOf(lo, hi)
        }
    }

    /** Gold Rush and Fortune Favors on a kill's gold. */
    fun gold(g: Int, run: Run): Int {
        var n = g
        if (has(run, "triple-gold")) n *= 3
        if (has(run, "lucky")) n = jsRound(n * 1.5)
        return n
    }

    /** The time shown for a cleared Daily Dungeon ("4m 07s"). */
    fun time(seconds: Double): String { val s = maxOf(0, seconds.roundToInt()); return "${s / 60}m ${"%02d".format(s % 60)}s" }
}
