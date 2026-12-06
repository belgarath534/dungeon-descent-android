package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * 12.2 (BossPower.swift): a boss's HP is at least 15 to 40 of your average
 * hits, and each of its hits takes at least 7% of your max HP.
 */
object BossPower {
    /** 15, plus 1.5 a prestige star and 1 a weapon level past 10, up to 40. */
    fun hitsToKill(run: Run): Double {
        val stars = (run.prestige ?: 0).toDouble()
        val weapon = maxOf(0, (run.equippedWeapon?.level ?: 1) - WeaponGrowth.freeLevels).toDouble()
        return minOf(40.0, 15 + 1.5 * stars + weapon)
    }
    const val hitShare = 0.07
    const val impossibleHitShare = 0.10

    /** Your average hit right now. */
    fun averageHit(run: Run): Int {
        val base = (run.atk.first + run.atk.last) / 2.0 + run.totalAtkBonus
        return Prestige.hit(run, maxOf(1, jsRound(base)))
    }

    fun scaled(e: Enemy, run: Run): Enemy {
        if (!e.isBoss || e.mechanics["bossPower"] != null) return e
        val b = e.copy()
        b.setMechanic("bossPower", JsonPrimitive(true))
        val wantHp = jsRound(averageHit(run) * hitsToKill(run))
        if (wantHp > b.maxHp) {
            val f = wantHp.toDouble() / maxOf(1, b.maxHp)
            b.hp = jsRound(b.hp * f)
            b.maxHp = wantHp
            b.phase1Hp = jsRound(b.phase1Hp * f)
            b.phase2Hp = jsRound(b.phase2Hp * f)
        }
        val wantHit = jsRound(run.maxHp * (if (run.difficulty == Difficulty.IMPOSSIBLE) impossibleHitShare else hitShare))
        val mid = (b.atk.first + b.atk.last) / 2
        if (wantHit > mid) {
            val lo = jsRound(wantHit * 0.8); val hi = jsRound(wantHit * 1.4)
            b.atk = lo..maxOf(lo, hi)
        }
        return b
    }
}
