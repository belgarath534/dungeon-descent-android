package com.dungeon.descent.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * XP, level-ups, level points, kill rewards and lives (Progression.swift).
 * So far: the XP table, enemy tiers, gaining XP and level points. rewardKill and
 * handleDeath come with the systems they call.
 */
object Progression {
    /** XP needed to go from each level to the next (XP_TABLE). */
    val xpTable = listOf(0, 100, 220, 380, 580, 820, 1100, 1430, 1810, 2240, 9999)

    enum class Tier { T1, T2, T3, BOSS }

    /** Endless Descent's XP table (AFKRun.xpTable) and its level cap. */
    private val afkXpTable = listOf(0, 100, 220, 380, 580, 820, 1100, 1430, 1810, 2240)
    private const val afkMaxLevel = 50

    /**
     * The same curve as Endless Descent: the table to level 10, then 500
     * more a level (12.0.2; levels 10 to 25 used to need 9999 each).
     */
    fun xpNeeded(level: Int): Int {
        val l = maxOf(1, level)
        if (l >= afkMaxLevel) return 9999
        return if (l < afkXpTable.size) afkXpTable[l] else afkXpTable.last() + (l - 9) * 500
    }

    /**
     * Adds XP and levels up as far as it reaches. Returns how many levels
     * were gained. Each batch of level-ups gives 3 level points, once.
     */
    fun gainXP(run: Run, amount: Int): Int {
        if (amount <= 0) return 0
        var a = amount
        if (run.pilgrimProf) a = jsRound(a * 1.15)
        // Ancient Knowledge: the web version sold it but never applied it.
        if (run.has("cu-xp-boost")) a = jsRound(a * 1.15)
        if (run.backstoryXPBonus > 0) a = jsRound(a * (1 + run.backstoryXPBonus))
        Events.bonuses(run.event)?.let { if (it.xpMult != 1.0) a = jsRound(a * it.xpMult) }
        if (DailyChallenge.xpMult(run) != 1.0) a = jsRound(a * DailyChallenge.xpMult(run))
        if (run.xpBoostFloors > 0) a = jsRound(a * run.xpBoostMult)
        run.xp += a
        if (run.level >= run.levelCap) return 0
        var needed = xpNeeded(run.level)
        var gained = 0
        while (run.xp >= needed && run.level < run.levelCap) {
            run.xp -= needed
            run.level += 1
            gained += 1
            needed = xpNeeded(run.level)
        }
        if (gained > 0) run.levelPoints += 3
        Races.onLevelUp(run, gained)
        if (gained > 0 && run.backstorySPBonus > 0) {
            run.maxSp += run.backstorySPBonus * gained
            run.sp = minOf(run.maxSp, run.sp + run.backstorySPBonus * gained)
        }
        return gained
    }

    fun xp(tier: Tier) = when (tier) { Tier.T1 -> 15; Tier.T2 -> 28; Tier.T3 -> 45; Tier.BOSS -> 120 }

    /** Like getEnemyTier(): anything not in tier 1, tier 2 or the bosses counts as tier 3. */
    fun tier(name: String, dungeon: String, difficulty: Difficulty = Difficulty.WANDERER): Tier {
        val pool = Bestiary.enemies(dungeon, difficulty)
        return when {
            pool.t1.any { it.name == name } -> Tier.T1
            pool.t2.any { it.name == name } -> Tier.T2
            pool.bosses.any { it.name == name } -> Tier.BOSS
            else -> Tier.T3
        }
    }

    /** Stats a level point can be spent on (LP_STATS). */
    enum class Stat(val id: String, val label: String, val summary: String) {
        STRENGTH("strength", "Strength", "+2 ATK — hit harder"),
        STAMINA("stamina", "Stamina", "+10 max HP — survive longer"),
        DEFENSE("defense", "Defense", "+2 DEF — reduce damage taken"),
        INTELLIGENCE("intelligence", "Intelligence", "+5 max SP — more skill energy"),
        AGILITY("agility", "Agility", "+3% crit chance and +5% flee chance"),
        LUCK("luck", "Luck", "+10% gold drops and better loot");

        companion object { fun of(id: String) = entries.firstOrNull { it.id == id } }
    }

    /** 12.0.2: the level points a character has spent (extra["lpSpent"], stat → count). */
    fun savedSpend(ch: PlayerCharacter): Map<Stat, Int> {
        val o = ch.extra["lpSpent"] as? JsonObject ?: return emptyMap()
        val out = mutableMapOf<Stat, Int>()
        for ((k, v) in o) { val s = Stat.of(k); val n = v.asNumber(); if (s != null && n != null && n > 0) out[s] = n.toInt() }
        return out
    }

    fun recordSpend(ch: PlayerCharacter, stat: Stat) {
        val o = (ch.extra["lpSpent"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
        val n = o[stat.id].asNumber() ?: 0.0
        o[stat.id] = JsonPrimitive(n + 1)
        ch.extra["lpSpent"] = JsonObject(o)
    }

    /** The points a run at this level has: 3 a level past 1. Spent ones go back on their stats. Returns how many. */
    fun restore(run: Run, spent: Map<Stat, Int>): Int {
        val budget = 3 * maxOf(0, run.level - 1)
        var used = 0
        for (stat in Stat.entries) {
            val n = minOf(spent[stat] ?: 0, budget - used)
            repeat(maxOf(0, n)) { run.levelPoints += 1; spend(run, stat) }
            used += maxOf(0, n)
        }
        run.levelPoints += budget - used
        return used
    }

    /** Spends one level point. Returns false if there are none left. */
    fun spend(run: Run, stat: Stat): Boolean {
        if (run.levelPoints <= 0) return false
        when (stat) {
            Stat.STRENGTH -> run.atkBonus += 2
            Stat.STAMINA -> { run.maxHp += 10; run.hp = minOf(run.maxHp, run.hp + 10) }
            Stat.DEFENSE -> run.defBonus += 2
            Stat.INTELLIGENCE -> { run.maxSp += 5; run.sp = minOf(run.maxSp, run.sp + 5) }
            Stat.AGILITY -> { run.fleeBonus += 0.05; run.critBonus += 0.03 }
            Stat.LUCK -> run.luckBonus += 0.10
        }
        run.levelPoints -= 1
        return true
    }
}
