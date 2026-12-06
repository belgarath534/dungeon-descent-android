package com.dungeon.descent.core

import kotlin.math.roundToInt

/**
 * PRESTIGE (Prestige.swift): a character at their level cap can start over at
 * level 1 for a permanent star, up to 10. prestige() itself comes with the Spire's coins.
 */
object Prestige {
    const val maxStars = 10
    const val hpPerStar = 0.05
    const val atkPerStar = 0.05
    const val goldPerStar = 0.10

    fun stars(ch: PlayerCharacter) = ch.extra["prestige"].asNumber()?.toInt()?.coerceIn(0, maxStars) ?: 0

    /** "Kai ★3", or just the name. */
    fun label(ch: PlayerCharacter): String { val s = stars(ch); return if (s > 0) "${ch.name} ★$s" else ch.name }

    /** The level a prestige needs: 10, or 25 in Legacy. */
    fun requiredLevel(ch: PlayerCharacter) = minOf(ch.levelCap, 25)

    /** The reason a character can't prestige yet, or null when they can. */
    fun blocker(ch: PlayerCharacter): String? {
        if (stars(ch) >= maxStars) return "${ch.name} already has every star there is."
        val level = ch.persistLevel ?: 1
        if (level < requiredLevel(ch)) return "Reach level ${requiredLevel(ch)} to prestige. ${ch.name} is level $level."
        return null
    }

    private fun pct(x: Double, s: Int) = (x * s * 100).roundToInt()

    /** initDungeon: the stars' bonuses for this run. */
    fun start(r: Run, ch: PlayerCharacter): List<String> {
        val s = stars(ch)
        if (s <= 0) return emptyList()
        r.prestige = s
        r.maxHp = jsRound(r.maxHp * (1 + hpPerStar * s))
        r.hp = r.maxHp
        return listOf("⭐ Prestige $s — +${pct(hpPerStar, s)}% health, +${pct(atkPerStar, s)}% attack, +${pct(goldPerStar, s)}% gold.")
    }

    /** 12.2: a hit with the stars' attack bonus (5% a star on your whole hit). */
    fun hit(run: Run, dmg: Int): Int {
        val s = run.prestige ?: return dmg
        if (s <= 0 || dmg <= 0) return dmg
        return maxOf(dmg + 1, jsRound(dmg * (1 + atkPerStar * s)))
    }

    /** The gold an enemy drops, with the stars. */
    fun shape(e: Enemy, run: Run) {
        val s = run.prestige ?: return
        if (s <= 0) return
        val g = 1 + goldPerStar * s
        val lo = jsRound(e.gold.first * g); val hi = jsRound(e.gold.last * g)
        e.gold = lo..maxOf(lo, hi)
    }
}
