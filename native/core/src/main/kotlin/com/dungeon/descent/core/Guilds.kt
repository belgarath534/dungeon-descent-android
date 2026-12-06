package com.dungeon.descent.core

import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

/**
 * 12.2 GUILDS (Guilds.swift): up to 20 players under one name, with their own
 * chat and a Guild Boss each week. The guild, its members and its chat live
 * online; this is the part that doesn't need a network: names, the week, the
 * boss, your strikes and the reward.
 */
object Guilds {
    const val maxMembers = 20
    const val strikesPerDay = 5
    const val goldReward = 1_500
    const val fragmentReward = 5

    private fun trimSpaces(s: String) = s.trim { it == ' ' || it == '\t' }

    /** Letters, numbers, spaces, apostrophes and hyphens; 3 to 24 characters. Null when it's fine. */
    fun nameProblem(raw: String): String? {
        val name = trimSpaces(raw)
        val count = name.codePointCount(0, name.length)
        if (count < 3) return "A guild name needs at least 3 characters."
        if (count > 24) return "A guild name can be at most 24 characters."
        if (name.any { !(it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == ' ' || it == '\'' || it == '-') }) {
            return "Use only letters, numbers, spaces, apostrophes and hyphens in a guild name."
        }
        if ("  " in name) return "Use only one space between words."
        if (CommunityEnemies.hasBadWord(name)) return "That guild name is not allowed. Please choose another."
        return null
    }

    fun descProblem(raw: String): String? {
        if (raw.codePointCount(0, raw.length) > 120) return "The description can be at most 120 characters."
        if (CommunityEnemies.hasBadWord(raw)) return "The description contains inappropriate content."
        return null
    }

    /** The name everyone's checked against, so "Iron Wolves" and "iron wolves" are the same guild. */
    fun key(name: String) = trimSpaces(name).lowercase()

    data class Boss(val name: String, val intro: String, val taunts: List<String>)

    val bosses = listOf(
        Boss("The Siege Engine", "A war machine with no crew rolls out of the dark. It was built to break guilds.",
            listOf("Its gears shriek.", "A plank tears loose and it keeps coming.", "Chains rattle somewhere inside it.")),
        Boss("The Twin Wardens", "Two guards who never sleep, sharing one shield and one grudge.",
            listOf("One guards while the other swings.", "They trade places. You barely see it.", "The shield rings like a bell.")),
        Boss("The Swarm Queen", "The walls hum. Every crack in the stone is a door for her children.",
            listOf("The humming gets louder.", "Wings, everywhere.", "Something crawls up your sleeve.")),
        Boss("The Iron Abbot", "A monk in rusted armour, praying to something that answers.",
            listOf("He mutters a prayer. The room goes cold.", "His censer swings, trailing black smoke.", "Iron creaks as he kneels and rises.")),
        Boss("The Tide Beneath", "The floor is wet. Then it is water. Then it is looking at you.",
            listOf("A wave crashes over your feet.", "The water pulls back, gathering.", "Salt stings your eyes.")),
        Boss("The Ember Choir", "A hundred burning voices, singing one note that never ends.",
            listOf("The note gets higher.", "Sparks fall like snow.", "One voice drops out. Two more join.")),
    )

    data class Week(
        /** "2026-W48": the year and the week (Monday to Sunday, UTC). */
        val key: String,
        val boss: Boss,
    ) {
        internal val damageKey get() = "dd_guild_dmg_$key"
        internal val claimedKey get() = "dd_guild_claimed_$key"
    }

    fun week(now: Long = System.currentTimeMillis()): Week {
        val d = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC)
        val y = d.get(IsoFields.WEEK_BASED_YEAR)
        val w = d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        val n = (floor(now / 1000.0 / 86400 + 3) / 7).toInt() // whole weeks since a Monday
        return Week("%04d-W%02d".format(y, w), bosses[((n % bosses.size) + bosses.size) % bosses.size])
    }

    fun lastWeek(now: Long = System.currentTimeMillis()) = week(now - 7 * 86_400_000L)

    /** Days until the next boss (Monday, midnight UTC), rounded up. */
    fun daysLeft(now: Long = System.currentTimeMillis()): Int {
        val into = (now / 1000.0 / 86400 + 3) % 7
        return maxOf(1, ceil(7 - into).toInt())
    }

    /** The boss's HP for a guild this size. */
    fun hp(members: Int) = 10_000 + 6_000 * minOf(maxMembers, maxOf(1, members))

    fun remaining(totalDamage: Int, members: Int) = maxOf(0, hp(members) - totalDamage)

    private fun today(now: Long) = WorldBoss.dateString(now)

    fun myDamage(week: Week, store: GameStore) = store.getItem(week.damageKey)?.toIntOrNull() ?: 0

    fun strikesUsed(store: GameStore, now: Long = System.currentTimeMillis()) =
        store.getItem("dd_guild_strikes_" + today(now))?.toIntOrNull() ?: 0

    fun strikesLeft(store: GameStore, now: Long = System.currentTimeMillis()) = maxOf(0, strikesPerDay - strikesUsed(store, now))

    data class Strike(val damage: Int, val crit: Boolean, val taunt: String, val myTotal: Int)

    /** One strike: 100 plus 15 a level, give or take a fifth, 15% for double, never more than 5,000. */
    fun strike(week: Week, level: Int, store: GameStore, now: Long = System.currentTimeMillis(), dice: Dice): Strike? {
        val used = strikesUsed(store, now)
        if (used >= strikesPerDay) return null
        val base = 100 + 15 * maxOf(1, level)
        var dmg = dice.roll((base * 4 / 5)..(base * 6 / 5))
        val crit = dice.chance(0.15)
        if (crit) dmg *= 2
        dmg = minOf(5_000, dmg)
        val total = myDamage(week, store) + dmg
        store.setItem(week.damageKey, total.toString())
        store.setItem("dd_guild_strikes_" + today(now), (used + 1).toString())
        val taunt = week.boss.taunts[dice.roll(0..week.boss.taunts.size - 1)]
        return Strike(dmg, crit, taunt, total)
    }

    /** The reward for a Guild Boss that fell, once, if you struck it. Returns (gold, fragments). */
    fun claim(week: Week, totalDamage: Int, members: Int, store: GameStore, wallet: Wallet): Pair<Int, Int>? {
        if (totalDamage < hp(members) || myDamage(week, store) <= 0 || store.getItem(week.claimedKey) != null) return null
        store.setItem(week.claimedKey, "1")
        wallet.addGold(goldReward)
        store.setItem("dd_soul_fragments", (CustomSpirits.fragments(store) + fragmentReward).toString())
        return goldReward to fragmentReward
    }

    /** "The Siege Engine: 40,000 of 70,000 HP left. 3 days until the next boss." */
    fun status(week: Week, totalDamage: Int?, members: Int, now: Long = System.currentTimeMillis()): String {
        val d = daysLeft(now)
        val time = "$d day${if (d == 1) "" else "s"} until the next boss."
        if (totalDamage == null) return "${week.boss.name}. The guild's damage can't be reached right now. $time"
        val left = remaining(totalDamage, members)
        if (left == 0) return "${week.boss.name} has fallen this week. $time"
        return "${week.boss.name}: ${"%,d".format(Locale.US, left)} of ${"%,d".format(Locale.US, hp(members))} HP left. $time"
    }
}
