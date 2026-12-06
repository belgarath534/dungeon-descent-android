package com.dungeon.descent.core

import kotlin.math.abs

/**
 * The Abyssal Deep's phase 4 (Rhythm.swift): the abyss beats three times,
 * 0.8 seconds apart, and you tap three times to match, each gap within 0.42
 * seconds, before 5 seconds run out. Answering gives +40% attack and +30%
 * defense for 2 turns; hesitating makes the boss 30% stronger.
 */
object Rhythm {
    const val beats = 3
    const val interval = 0.8
    const val window = 0.42
    const val tapTime = 5.0

    /** Tap times in seconds, in order. */
    fun matches(taps: List<Double>): Boolean =
        taps.size == beats && taps.zipWithNext().all { (a, b) -> abs((b - a) - interval) <= window }

    /** rhythmResult. Returns what happened. */
    fun resolve(run: Run, won: Boolean): String {
        run.fight.rhythmDue = false
        if (won) {
            run.fight.buffAtk = jsRound(maxOf(1, run.atk.last + run.totalAtkBonus) * 0.4)
            run.fight.buffDef = jsRound(maxOf(5, run.totalDef) * 0.3)
            run.fight.buffTurns = 2
            return "🌊 You answered the call! +40% ATK and +30% DEF for 2 turns."
        }
        run.enemy?.let { e ->
            val lo = jsRound(e.atk.first * 1.3); val hi = jsRound(e.atk.last * 1.3)
            run.enemy = e.copy(atk = lo..maxOf(lo, hi))
        }
        return "💀 You failed the call. The Leviathan enrages — its attacks are now 30% stronger!"
    }
}
