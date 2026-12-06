package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * 12.2 (WeaponGrowth.swift): for every weapon level past 10, enemies have 4%
 * more HP and hit 1% harder, at most 40% harder.
 */
object WeaponGrowth {
    const val freeLevels = 10
    const val hpPerLevel = 0.04
    const val atkPerLevel = 0.01
    const val maxAtkGrowth = 0.40

    fun levelsPast(run: Run) = maxOf(0, (run.equippedWeapon?.level ?: 1) - freeLevels)

    /** How much tougher enemies are at this weapon level, in percent. */
    fun percent(level: Int) = Math.round(maxOf(0, level - freeLevels) * hpPerLevel * 100).toInt()

    /** An enemy grown to meet your weapon (once; marked so it never grows twice). */
    fun scaled(e: Enemy, run: Run): Enemy {
        val n = levelsPast(run)
        if (n <= 0 || e.mechanics["weaponGrown"] != null) return e
        val g = e.copy()
        val hp = 1 + n * hpPerLevel
        val atk = 1 + minOf(maxAtkGrowth, n * atkPerLevel)
        g.maxHp = jsRound(e.maxHp * hp)
        g.hp = jsRound(e.hp * hp)
        val lo = jsRound(e.atk.first * atk)
        g.atk = lo..maxOf(lo, jsRound(e.atk.last * atk))
        g.setMechanic("weaponGrown", JsonPrimitive(true))
        return g
    }
}
