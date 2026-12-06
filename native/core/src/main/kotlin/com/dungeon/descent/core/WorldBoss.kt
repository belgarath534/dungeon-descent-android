package com.dungeon.descent.core

import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.ceil

/**
 * THE DAILY WORLD BOSS (WorldBoss.swift): one boss a UTC day with 30,000 HP
 * shared by every player. Each player gets 10 strikes a day; if it falls,
 * everyone who struck it collects 750 gold and 2 Soul Fragments.
 */
object WorldBoss {
    const val hp = 30_000
    const val strikesPerDay = 10
    const val goldReward = 750
    const val fragmentReward = 2

    data class Boss(val name: String, val intro: String, val taunts: List<String>)

    /** The watch widgets list these names in the same order; change both together. */
    val bosses = listOf(
        Boss("The Bone Colossus", "A mountain of bones rises, older than the dungeon itself.",
            listOf("Its ribs grind together.", "Dust pours from its skull.", "It shrugs off a rib and grows another.")),
        Boss("The Drowned King", "Water floods the hall. A crowned corpse stands in it.",
            listOf("The water rises to your knees.", "It gurgles a forgotten order.", "Its crown flickers green.")),
        Boss("Mother of Spiders", "The ceiling moves. It is all legs.",
            listOf("A thousand eyes turn toward you.", "Webs snap around your feet.", "Something skitters behind you.")),
        Boss("The Ash Wyrm", "The air turns to cinders. A dragon of ash uncoils.",
            listOf("Embers rain from its wings.", "It breathes smoke, not fire. Yet.", "Its scales crack and glow.")),
        Boss("The Hollow Bell", "A bell the size of a house rings with no one pulling it.",
            listOf("The toll shakes your teeth.", "It rings again. Closer.", "Silence, then one more toll.")),
        Boss("The Weeping Statue", "A stone giant cries real tears. They burn.",
            listOf("Stone grinds as it turns.", "A tear hisses on the floor.", "It sobs, and the walls crack.")),
        Boss("The Hunger", "No body, only a mouth in the dark, and it is never full.",
            listOf("It swallows the light.", "Teeth, everywhere.", "It chews on nothing, loudly.")),
    )

    data class Day(
        /** "2026-11-18" (UTC). */
        val date: String,
        val boss: Boss,
    ) {
        /** The online ladder this day's damage goes into. */
        val season get() = "worldboss-$date"
        internal val damageKey get() = "dd_wb_dmg_$date"
        internal val strikesKey get() = "dd_wb_strikes_$date"
        internal val claimedKey get() = "dd_wb_claimed_$date"
    }

    internal fun dateString(now: Long): String {
        val d = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC)
        return "%04d-%02d-%02d".format(d.year, d.monthValue, d.dayOfMonth)
    }

    fun day(now: Long = System.currentTimeMillis()): Day {
        val n = (now / 1000.0 / 86400).toInt()
        return Day(dateString(now), bosses[((n % bosses.size) + bosses.size) % bosses.size])
    }

    fun yesterday(now: Long = System.currentTimeMillis()) = day(now - 86_400_000)

    /** Hours until the next boss (midnight UTC), rounded up. */
    fun hoursLeft(now: Long = System.currentTimeMillis()): Int {
        val into = (now / 1000.0) % 86400
        return maxOf(1, ceil((86400 - into) / 3600).toInt())
    }

    // MARK: Your strikes

    fun myDamage(day: Day, store: GameStore) = store.getItem(day.damageKey)?.toIntOrNull() ?: 0
    fun strikesUsed(day: Day, store: GameStore) = store.getItem(day.strikesKey)?.toIntOrNull() ?: 0
    fun strikesLeft(day: Day, store: GameStore) = maxOf(0, strikesPerDay - strikesUsed(day, store))

    data class Strike(val damage: Int, val crit: Boolean, val taunt: String, val myTotal: Int)

    /** One strike: 80 plus 12 a level, give or take a fifth, and a 15% chance of a critical for double. */
    fun strike(day: Day, level: Int, store: GameStore, dice: Dice): Strike? {
        val used = strikesUsed(day, store)
        if (used >= strikesPerDay) return null
        val base = 80 + 12 * maxOf(1, level)
        var dmg = dice.roll((base * 4 / 5)..(base * 6 / 5))
        val crit = dice.chance(0.15)
        if (crit) dmg *= 2
        val total = myDamage(day, store) + dmg
        store.setItem(day.damageKey, total.toString())
        store.setItem(day.strikesKey, (used + 1).toString())
        val taunt = day.boss.taunts[dice.roll(0..day.boss.taunts.size - 1)]
        return Strike(dmg, crit, taunt, total)
    }

    // MARK: The shared HP and the reward

    fun remaining(totalDamage: Int) = maxOf(0, hp - totalDamage)

    /** The reward for a boss that fell, once, if you struck it. Returns (gold, fragments). */
    fun claim(day: Day, totalDamage: Int, store: GameStore, wallet: Wallet): Pair<Int, Int>? {
        if (totalDamage < hp || myDamage(day, store) <= 0 || store.getItem(day.claimedKey) != null) return null
        store.setItem(day.claimedKey, "1")
        wallet.addGold(goldReward)
        store.setItem("dd_soul_fragments", (CustomSpirits.fragments(store) + fragmentReward).toString())
        return goldReward to fragmentReward
    }

    /** "The Hunger: 12,400 of 30,000 HP left, 8 hours until the next boss." */
    fun status(day: Day, totalDamage: Int?, now: Long = System.currentTimeMillis()): String {
        val h = hoursLeft(now)
        val time = "$h hour${if (h == 1) "" else "s"} until the next boss."
        if (totalDamage == null) return "${day.boss.name}. The shared HP can't be reached right now. $time"
        val left = remaining(totalDamage)
        if (left == 0) return "${day.boss.name} has fallen today. $time"
        return "${day.boss.name}: ${"%,d".format(Locale.US, left)} of ${"%,d".format(Locale.US, hp)} HP left. $time"
    }
}
