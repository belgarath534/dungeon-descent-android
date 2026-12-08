package com.dungeon.descent.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

/** An achievement from the web version's ACHIEVEMENTS list, with its check turned into data. */
@Serializable
data class Achievement(
    val id: String,
    val name: String,
    val icon: String,
    val desc: String,
    val hint: String,
    val gold: Int,
    val trophies: Int,
    /** Game Center achievement ID ("DD_FIRST_BLOOD"), when there is one. */
    val gcId: String? = null,
    internal val condition: Condition,
    /** Google Play Games achievement ID, when there is one. */
    val gpId: String? = null,
) {
    @Serializable
    data class Condition(
        val stat: String? = null, val key: String? = null, val listKey: String? = null, val equalsKey: String? = null,
        val value: String? = null, val gold: Int? = null, val trophies: Int? = null, val min: Double? = null,
    )
}

/** What happened in the game, for achievements and stats. */
sealed class GameEvent {
    data class EnemyKilled(val enemy: Enemy, val run: Run) : GameEvent()
    data class LevelReached(val level: Int) : GameEvent()
    data class FloorReached(val floor: Int) : GameEvent()
    data class FloorCleared(val tookNoDamage: Boolean) : GameEvent()
    data class RunWon(val run: Run, val diedThisRun: Boolean, val seconds: Double) : GameEvent()
    data object Died : GameEvent()
    data object JulioMet : GameEvent()
    data object ElixirUsed : GameEvent()
    data object DailyQuestCompleted : GameEvent()
}

/** A whole number is written without ".0", as Swift's encoder does. */
internal fun numJson(d: Double): JsonPrimitive =
    if (d == Math.floor(d) && kotlin.math.abs(d) < 1e15) JsonPrimitive(d.toLong()) else JsonPrimitive(d)

/**
 * Achievements, trophies and lifetime stats, saved under the web version's
 * keys ("dd_ach_stats", "dd_achievements", "dd_trophies", "dd_global_stats").
 */
class AchievementBook(private val store: GameStore, private val wallet: Wallet) {
    /** Called with achievements as they unlock (for the popup and Play Games). */
    var onUnlock: (List<Achievement>) -> Unit = {}
    /** Called with everything recorded (the Battle Pass listens). */
    var onEvent: (GameEvent) -> Unit = {}

    companion object {
        val all: List<Achievement> get() = GameContent.shared.achievements
        private val strings = ListSerializer(String.serializer())
        private val completeKey = mapOf(
            "Crypt of Malachar" to "cryptComplete", "The Ashbound Wastes" to "ashboundComplete",
            "Frosthold Abyss" to "frostholdComplete", "The Sunken Archives" to "sunkenComplete",
            "The Hollow" to "hollowComplete", "The Whispering Forest" to "whisperComplete",
            "The Infernal Descent" to "infernalComplete", "The Abyssal Deep" to "abyssalComplete",
        )
    }

    // Saved state. Stats and unlocks are read once and kept in memory; every change is written back.

    private var statsCache: Map<String, JsonElement>? = null
    private var unlockedCache: List<String>? = null

    var stats: Map<String, JsonElement>
        get() = statsCache ?: obj("dd_ach_stats").also { statsCache = it }
        set(v) { statsCache = v; store.setItem("dd_ach_stats", JsonObject(v).toString()) }

    var unlockedIDs: List<String>
        get() = unlockedCache ?: (decode(strings, "dd_achievements") ?: emptyList()).also { unlockedCache = it }
        set(v) { unlockedCache = v; encode(strings, v, "dd_achievements") }

    /** Re-reads stats and unlocks from the save (after importing one). */
    fun reload() { statsCache = null; unlockedCache = null }

    private var rewardedIDs: List<String>
        get() = decode(strings, "dd_ach_rewarded") ?: emptyList()
        set(v) = encode(strings, v, "dd_ach_rewarded")

    val trophies: Int get() = jsParseInt(store.getItem("dd_trophies")) ?: 0

    var globalStats: Map<String, JsonElement>
        get() = obj("dd_global_stats")
        set(v) = store.setItem("dd_global_stats", JsonObject(v).toString())

    fun stat(key: String): Double {
        val p = stats[key] as? JsonPrimitive ?: return 0.0
        if (p.isString) return 0.0
        p.booleanOrNull?.let { return if (it) 1.0 else 0.0 }
        return p.doubleOrNull ?: 0.0
    }

    // Updating

    fun increment(key: String, n: Double = 1.0) { stats = stats + (key to numJson(stat(key) + n)) }

    fun setMax(key: String, value: Double) { if (value > stat(key)) stats = stats + (key to numJson(value)) }

    /** Sets a once-only flag. Returns true the first time. */
    fun markOnce(key: String): Boolean {
        if ((stats[key] as? JsonPrimitive)?.let { !it.isString && it.booleanOrNull == true } == true) return false
        stats = stats + (key to JsonPrimitive(true))
        return true
    }

    private fun globalNum(g: Map<String, JsonElement>, key: String) = (g[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

    /** setGlobalStatMax: keeps the highest value seen. */
    fun setGlobalMax(key: String, value: Double) {
        val g = globalStats
        globalNum(g, key)?.let { if (it >= value) return }
        globalStats = g + (key to numJson(value))
    }

    fun trackGlobal(key: String, amount: Double = 1.0) {
        val g = globalStats
        globalStats = g + (key to numJson((globalNum(g, key) ?: 0.0) + amount))
    }

    /** Records what happened, updates stats the way the web version does, and unlocks whatever is now earned. */
    fun record(event: GameEvent) {
        onEvent(event)
        when (event) {
            is GameEvent.EnemyKilled -> {
                val e = event.enemy; val run = event.run
                increment("totalKills")
                trackGlobal("totalKills")
                if (e.isElite) { increment("eliteKills"); trackGlobal("eliteKills") }
                if (e.flag("isTwin")) increment("twinKilled")
                // 12.1: three achievements nothing counted.
                if (e.name == "Hollow Shade") increment("hollowShadeKills")
                if (e.flag("dddi")) increment("dddiDefeated")
                setMax("bestGoldRun", run.gold.toDouble())
                setMax("maxFloorReached", run.floor.toDouble())
                if (e.isBoss) {
                    if (markOnce("boss_" + e.name.split(" ").filter { it.isNotEmpty() }.joinToString("_"))) increment("uniqueBossKills")
                    if (run.difficulty == Difficulty.NIGHTMARE) increment("nightmareBossKills")
                }
            }
            is GameEvent.LevelReached -> setMax("maxLevel", event.level.toDouble())
            is GameEvent.FloorReached -> { setMax("maxFloorReached", event.floor.toDouble()); trackGlobal("totalFloors") }
            is GameEvent.FloorCleared -> if (event.tookNoDamage) increment("noDmgFloors")
            is GameEvent.RunWon -> {
                val run = event.run
                increment("dungeonsComplete")
                trackGlobal("runsCompleted")
                when (run.difficulty) {
                    Difficulty.IRONBLOOD -> increment("ironbloodWins")
                    Difficulty.CONDEMNED -> increment("condemnedWins")
                    Difficulty.FORSAKEN -> increment("forsakenWins")
                    Difficulty.NIGHTMARE -> increment("nightmareWins")
                    else -> {}
                }
                completeKey[run.dungeon]?.let { increment(it) }
                if (run.dungeon == "The Infernal Descent") increment("infernalTrialWon")
                if (run.unlockedSkills.size >= 5) markOnce("allSkillsUnlocked")
                if (run.dungeon == "The Abyssal Deep") {
                    markOnce("abyssalBossDefeated")
                    if (run.hardcore) markOnce("abyssalHardcoreWin")
                }
                if (run.ngPlus) {
                    increment("ngPlusComplete")
                    setMax("ngPlusMaxCount", (run.ngPlusCount ?: 1).toDouble())
                }
                if (!event.diedThisRun) increment("flawlessRuns")
                if (event.seconds < 600) increment("speedRuns")
                val won = decode(strings, "dd_won_classes") ?: emptyList()
                if (run.cls !in won) {
                    encode(strings, won + run.cls, "dd_won_classes")
                    setMax("uniqueClassesWon", (won.size + 1).toDouble())
                }
            }
            GameEvent.Died -> { increment("totalDeaths"); trackGlobal("totalDeaths") }
            GameEvent.JulioMet -> increment("julioFound")
            GameEvent.ElixirUsed -> increment("elixirsUsed")
            GameEvent.DailyQuestCompleted -> increment("dailyQuestsComplete")
        }
        check()
    }

    /** Unlocks every achievement whose condition is now met, paying its gold and trophies. */
    fun check(): List<Achievement> {
        val have = unlockedIDs.toSet()
        val fresh = all.filter { it.id !in have && isMet(it) }
        if (fresh.isEmpty()) return emptyList()
        unlockedIDs = unlockedIDs + fresh.map { it.id }
        reward(fresh)
        onUnlock(fresh)
        return fresh
    }

    /** Unlocks one achievement directly (the web version's awardAchievement). */
    fun award(id: String) {
        if (id in unlockedIDs) return
        val a = all.firstOrNull { it.id == id } ?: return
        unlockedIDs = unlockedIDs + id
        reward(listOf(a))
        onUnlock(listOf(a))
    }

    /** Pays out achievements unlocked without their reward, such as ones in an imported web save. */
    fun payOutstandingRewards() {
        val rewarded = rewardedIDs
        reward(all.filter { it.id in unlockedIDs && it.id !in rewarded })
    }

    private fun reward(list: List<Achievement>) {
        val rewarded = rewardedIDs
        val due = list.filter { it.id !in rewarded }
        if (due.isEmpty()) return
        rewardedIDs = rewarded + due.map { it.id }
        store.setItem("dd_trophies", (trophies + due.sumOf { it.trophies }).toString())
        wallet.addGold(due.sumOf { it.gold })
    }

    internal fun isMet(a: Achievement): Boolean {
        val c = a.condition
        val min = c.min ?: 1.0
        c.stat?.let { return stat(it) >= min }
        c.key?.let { return (jsParseInt(store.getItem(it)) ?: 0) >= min }
        c.listKey?.let { k ->
            val list = store.getItem(k)?.let { runCatching { GameJson.parseToJsonElement(it) as? JsonArray }.getOrNull() }
            return (list?.size ?: 0) >= min
        }
        c.equalsKey?.let { return store.getItem(it) == c.value }
        c.gold?.let { return wallet.gold >= it }
        c.trophies?.let { return trophies >= it }
        return false
    }

    // JSON helpers

    private fun obj(key: String): Map<String, JsonElement> =
        store.getItem(key)?.let { runCatching { GameJson.parseToJsonElement(it).jsonObject.toMap() }.getOrNull() } ?: emptyMap()

    private fun <T> decode(s: KSerializer<T>, key: String): T? =
        store.getItem(key)?.let { runCatching { GameJson.decodeFromString(s, it) }.getOrNull() }

    private fun <T> encode(s: KSerializer<T>, v: T, key: String) = store.setItem(key, GameJson.encodeToString(s, v))
}
