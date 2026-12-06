package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.IsoFields
import kotlin.math.ceil
import kotlin.math.floor

/**
 * THE BATTLE PASS (BattlePass.swift, 12.0): an 8-week season of 50 tiers,
 * earned by playing (never bought). Everything you do gives Pass XP; five
 * weekly quests give a lot more; every 500 XP is a tier, and each tier's
 * reward is paid as you reach it. A new season starts every 8 weeks (from
 * Monday 23 November 2026, UTC). Saved under the web version's keys.
 */
object BattlePass {
    const val tiers = 50
    const val xpPerTier = 500
    const val questXP = 250
    internal const val seasonDays = 56.0
    /** Monday 23 November 2026, 00:00 UTC, in seconds. */
    internal const val firstSeason = 1_795_392_000.0

    // MARK: Seasons

    /** Start and end are in milliseconds. */
    data class Season(val number: Int, val start: Long, val end: Long) {
        val key get() = "dd_pass_s$number"
        fun daysLeft(now: Long = System.currentTimeMillis()): Int = maxOf(0, ceil((end - now) / 1000.0 / 86400).toInt())
    }

    fun season(now: Long = System.currentTimeMillis()): Season {
        val span = seasonDays * 86400
        val n = maxOf(0, floor((now / 1000.0 - firstSeason) / span).toInt())
        val start = ((firstSeason + n * span) * 1000).toLong()
        return Season(n + 1, start, start + (span * 1000).toLong())
    }

    // MARK: What earns XP

    sealed class Event {
        data class Kill(val elite: Boolean, val boss: Boolean) : Event()
        data object Floor : Event()
        data object DungeonCleared : Event()
        data object WorldBossStrike : Event()
        data object WeeklyLadderRun : Event()
        data object EndlessFloor : Event()
        data object SpireFloor : Event()
        data object DailyQuest : Event()
    }

    fun xp(e: Event): Int = when (e) {
        is Event.Kill -> if (e.boss) 60 else if (e.elite) 15 else 5
        Event.Floor -> 10
        Event.DungeonCleared -> 150
        Event.WorldBossStrike -> 10
        Event.WeeklyLadderRun -> 100
        Event.EndlessFloor -> 2
        Event.SpireFloor -> 5
        Event.DailyQuest -> 50
    }

    // MARK: Weekly quests

    data class Quest(val id: String, val text: String, val target: Int) {
        /** The event that moves it on. */
        internal fun counts(e: Event): Boolean = when (id) {
            "kills" -> e is Event.Kill
            "elites" -> e is Event.Kill && e.elite
            "bosses" -> e is Event.Kill && e.boss
            "floors" -> e == Event.Floor
            "clears" -> e == Event.DungeonCleared
            "worldboss" -> e == Event.WorldBossStrike
            "weekly" -> e == Event.WeeklyLadderRun
            "endless" -> e == Event.EndlessFloor
            "spire" -> e == Event.SpireFloor
            else -> false
        }
    }

    val questPool: List<Quest> = listOf(
        Quest("kills", "Defeat 60 enemies", 60),
        Quest("elites", "Defeat 8 elite enemies", 8),
        Quest("bosses", "Defeat 3 bosses", 3),
        Quest("floors", "Reach 25 new floors in dungeon runs", 25),
        Quest("clears", "Clear 2 dungeons", 2),
        Quest("worldboss", "Strike the World Boss 15 times", 15),
        Quest("weekly", "Finish a Weekly Ladder run", 1),
        Quest("endless", "Descend 50 floors in Endless Descent", 50),
        Quest("spire", "Climb 15 floors of The Spire", 15),
    )

    data class Week(val week: String, val quests: List<Quest>)

    /** This ISO week's five quests, the same for every player. */
    fun quests(now: Long = System.currentTimeMillis()): Week {
        val d = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC)
        val y = d.get(IsoFields.WEEK_BASED_YEAR); val w = d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        val pool = questPool.toMutableList(); val picked = mutableListOf<Quest>()
        var s = y * 100 + w + 9_000_000
        while (picked.size < 5 && pool.isNotEmpty()) {
            val i = (Challenges.seeded(s) * pool.size).toInt() % pool.size
            picked += pool.removeAt(i)
            s += 1
        }
        return Week("%d-W%02d".format(y, w), picked)
    }

    // MARK: Rewards

    sealed class Reward {
        data class Gold(val amount: Int) : Reward()
        data class CoinsAndFragments(val coins: Int, val fragments: Int) : Reward()
        data class Title(val title: String) : Reward()

        val text: String get() = when (this) {
            is Gold -> "$amount gold"
            is CoinsAndFragments -> "$coins Mystery Coins and $fragments Soul Fragments"
            is Title -> "the title $title"
        }
    }

    /** Every 5th tier: coins and fragments; tiers 25 and 50: a title (with the coins); the rest: gold. */
    fun reward(tier: Int, season: Int): List<Reward> = when {
        tier == 50 -> listOf(Reward.Title("S${season}Legend"), Reward.CoinsAndFragments(10, 5))
        tier == 25 -> listOf(Reward.Title("S${season}Veteran"), Reward.CoinsAndFragments(5, 3))
        tier % 5 == 0 -> listOf(Reward.CoinsAndFragments(3, 2))
        else -> listOf(Reward.Gold(150 + 25 * tier))
    }

    // MARK: Progress

    @Serializable
    data class Progress(
        var xp: Int = 0,
        /** Tiers already paid. */
        var paid: Int = 0,
        var week: String = "",
        var quest: MutableMap<String, Int> = mutableMapOf(),
        var questsDone: MutableList<String> = mutableListOf(),
    ) {
        val tier get() = minOf(tiers, xp / xpPerTier)
        val xpIntoTier get() = if (tier >= tiers) xpPerTier else xp % xpPerTier
    }

    fun load(store: GameStore, now: Long = System.currentTimeMillis()): Progress {
        val s = season(now)
        val p = store.getItem(s.key)?.let { runCatching { GameJson.decodeFromString(Progress.serializer(), it) }.getOrNull() } ?: Progress()
        val wk = quests(now).week
        if (p.week != wk) { p.week = wk; p.quest = mutableMapOf(); p.questsDone = mutableListOf() }
        return p
    }

    internal fun save(p: Progress, store: GameStore, now: Long) =
        store.setItem(season(now).key, GameJson.encodeToString(Progress.serializer(), p))

    /** What one event earned: the lines to show and say (quest done, new tier). */
    data class Outcome(
        var xp: Int = 0, val lines: MutableList<String> = mutableListOf(),
        var newTier: Boolean = false, var questDone: Boolean = false,
    )

    /** Records something that happened: Pass XP, quest progress and any tier rewards, paid into the store. */
    fun record(e: Event, store: GameStore, now: Long = System.currentTimeMillis()): Outcome {
        val p = load(store, now)
        val out = Outcome()
        var gained = xp(e)
        for (q in quests(now).quests) {
            if (!q.counts(e) || q.id in p.questsDone) continue
            val v = (p.quest[q.id] ?: 0) + 1
            p.quest[q.id] = v
            if (v >= q.target) {
                p.questsDone += q.id
                gained += questXP
                out.questDone = true
                out.lines += "📜 Weekly quest complete: ${q.text}! +$questXP Pass XP."
            }
        }
        p.xp += gained
        out.xp = gained
        val s = season(now).number
        while (p.paid < p.tier) {
            p.paid += 1
            val rewards = reward(p.paid, s)
            for (r in rewards) pay(r, store)
            out.newTier = true
            out.lines += "🏆 Battle Pass tier ${p.paid}! You earn " + rewards.joinToString(" and ") { it.text } + "."
        }
        save(p, store, now)
        return out
    }

    internal fun pay(r: Reward, store: GameStore) {
        when (r) {
            is Reward.Gold -> Wallet(store).addGold(r.amount)
            is Reward.CoinsAndFragments -> {
                Spire.addCoins(r.coins, store)
                store.setItem("dd_soul_fragments", (CustomSpirits.fragments(store) + r.fragments).toString())
            }
            is Reward.Title -> {
                val strings = ListSerializer(String.serializer())
                val titles = store.getItem("dd_unlocked_titles")
                    ?.let { runCatching { GameJson.decodeFromString(strings, it) }.getOrNull() }?.toMutableList() ?: mutableListOf()
                if (r.title !in titles) titles += r.title
                store.setItem("dd_unlocked_titles", GameJson.encodeToString(strings, titles))
            }
        }
    }

    /** "Season 1, tier 12 of 50. 300 of 500 XP to the next. 41 days left." */
    fun status(store: GameStore, now: Long = System.currentTimeMillis()): String {
        val s = season(now); val p = load(store, now)
        val next = if (p.tier >= tiers) "Every tier is yours." else "${p.xpIntoTier} of $xpPerTier XP to the next."
        return "Season ${s.number}, tier ${p.tier} of $tiers. $next ${s.daysLeft(now)} days left."
    }
}
