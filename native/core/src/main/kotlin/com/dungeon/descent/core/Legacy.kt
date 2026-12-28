package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToInt

/**
 * Legacy Mode (Legacy.swift): the level carries between runs (up to 50), and
 * each dungeon you clear raises the Dungeon Tier.
 */
object Legacy {
    /** The highest Legacy level, the same as Endless Descent's. */
    const val maxLevel = 50
    fun isLegacy(ch: PlayerCharacter) = ch.runMode == "legacy"

    fun hpMult(tier: Int) = 1 + maxOf(0, tier - 1) * 0.20
    fun atkMult(tier: Int) = 1 + maxOf(0, tier - 1) * 0.10
    fun goldMult(tier: Int) = 1 + maxOf(0, tier - 1) * 0.15

    /** initDungeon: the saved level, XP and skills, and the tier. */
    fun start(r: Run, ch: PlayerCharacter): List<String> {
        if (!isLegacy(ch)) return emptyList()
        val notes = mutableListOf<String>()
        val level = minOf(r.levelCap, maxOf(1, ch.persistLevel ?: 1))
        if (level > 1) {
            r.level = level
            FriendGifts.release(r)
            ch.extra["persistXp"].asNumber()?.let { r.xp = maxOf(0, it.toInt()) }
            (ch.extra["persistSkills"] as? JsonArray)?.mapNotNull { it.asString() }?.distinct()?.let { if (it.isNotEmpty()) r.unlockedSkills = it }
            // 12.5: skills forgotten in the Character menu, to choose again.
            val n = ch.extra["skillRepicks"].asNumber()
            if (n != null && n > 0) {
                r.skillRepicks = n.toInt()
                notes += "✨ Choose your ${n.toInt()} forgotten skill${if (n == 1.0) "" else "s"} again."
            }
            notes += "🌑 Legacy — you return at level $level."
        }
        val tier = maxOf(1, ch.dungeonTier ?: 1)
        r.legacyTier = tier
        if (tier > 1) {
            notes += "🌑 Legacy — Dungeon Tier $tier. Enemies are ${((hpMult(tier) - 1) * 100).roundToInt()}% stronger. Gold rewards ${((goldMult(tier) - 1) * 100).roundToInt()}% higher."
        }
        return notes
    }

    /** 12.0.2: from the third dungeon, enemies have +15% HP and attack, and 10% more each dungeon after. */
    fun depthMult(dungeon: String): Double {
        val i = GameData.dungeons.indexOf(dungeon)
        if (i < 2) return 1.0
        return 1.15 + (i - 2) * 0.10
    }

    /** applyTierScaling (with the dungeon's depth first, in every run mode). */
    fun shape(e: Enemy, run: Run) {
        val d = depthMult(run.dungeon)
        if (d != 1.0) {
            e.hp = jsRound(e.hp * d)
            e.maxHp = e.hp
            val lo = jsRound(e.atk.first * d); val hi = jsRound(e.atk.last * d)
            e.atk = lo..maxOf(lo, hi)
            if (e.isBoss) { e.phase1Hp = jsRound(e.hp * 0.66); e.phase2Hp = jsRound(e.hp * 0.33) }
        }
        val t = run.legacyTier
        if (t <= 1) return
        e.hp = jsRound(e.hp * hpMult(t))
        e.maxHp = e.hp
        val a = atkMult(t)
        val lo = jsRound(e.atk.first * a); val hi = jsRound(e.atk.last * a)
        e.atk = lo..maxOf(lo, hi)
        val g = goldMult(t)
        val glo = jsRound(e.gold.first * g); val ghi = jsRound(e.gold.last * g)
        e.gold = glo..maxOf(glo, ghi)
    }

    /** A Legacy character's level is kept the moment it's reached. False when there was nothing to keep. */
    fun keepLevel(ch: PlayerCharacter, run: Run): Boolean {
        if (!isLegacy(ch) || run.level <= (ch.persistLevel ?: 1)) return false
        ch.persistLevel = run.level
        ch.extra["persistXp"] = JsonPrimitive(run.xp.toDouble())
        keepSkills(ch, run)
        Multiclass.keep(ch, run)
        return true
    }

    /** Saves the run's skills on the character, and how many forgotten ones are still to be chosen. */
    fun keepSkills(ch: PlayerCharacter, run: Run) {
        ch.extra["persistSkills"] = JsonArray(run.unlockedSkills.map { JsonPrimitive(it) })
        val n = run.skillRepicks
        if (n != null && n > 0) ch.extra["skillRepicks"] = JsonPrimitive(n.toDouble()) else ch.extra.remove("skillRepicks")
    }

    /** The dungeon is cleared: the level is saved and the tier goes up. Returns the news, if any. */
    fun cleared(ch: PlayerCharacter, run: Run): String? {
        ch.persistLevel = maxOf(ch.persistLevel ?: 1, run.level)
        ch.extra["persistXp"] = JsonPrimitive(run.xp.toDouble())
        keepSkills(ch, run)
        Multiclass.keep(ch, run)
        if (!isLegacy(ch)) return null
        val tier = (ch.dungeonTier ?: 1) + 1
        ch.dungeonTier = tier
        return "Legacy Mode — Dungeon Tier $tier unlocked! Enemies will be stronger next run, but so will the rewards."
    }
}
