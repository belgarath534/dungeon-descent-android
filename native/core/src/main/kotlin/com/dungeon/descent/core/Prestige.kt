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

    data class Result(val stars: Int, val gold: Int, val coins: Int, val spoken: String)

    /** Back to level 1 (level, XP, skills and the Legacy tier) for a star. */
    fun prestige(ch: PlayerCharacter, wallet: Wallet, store: GameStore): Result? {
        if (blocker(ch) != null) return null
        val s = stars(ch) + 1
        ch.extra["prestige"] = numJson(s.toDouble())
        ch.persistLevel = 1
        ch.extra["persistXp"] = numJson(0.0)
        ch.extra["persistSkills"] = kotlinx.serialization.json.JsonArray(emptyList())
        // 12.1: a run in progress or a Continue Journey level brought the old level straight back.
        for (k in listOf("skillRepicks", "classLevels", "lpSpent", "midRunSave", "carryLevel", "carryXp")) ch.extra.remove(k)
        ch.floor = 0
        if (ch.dungeonTier != null) ch.dungeonTier = 1
        val gold = 1000 * s
        wallet.addGold(gold)
        Spire.addCoins(1, store)
        return Result(s, gold, 1,
            "${ch.name} is reborn with $s star${if (s == 1) "" else "s"}. Back to level 1, now with ${pct(hpPerStar, s)}% more health, " +
                "${pct(atkPerStar, s)}% more attack and ${pct(goldPerStar, s)}% more gold in every run. You earn $gold gold and a Mystery Coin.")
    }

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
