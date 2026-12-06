package com.dungeon.descent.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/** The lifetime score ("dd_score": {total, breakdown}) and its ranks. */
data class HighScore(var total: Int = 0, val breakdown: MutableMap<String, Int> = mutableMapOf()) {
    data class Rank(val min: Int, val label: String, val color: Long)
    data class Category(val key: String, val label: String, val icon: String)

    companion object {
        val ranks = listOf(
            Rank(0, "INITIATE", 0x888888), Rank(500, "ADVENTURER", 0xa0b0c0), Rank(2000, "VETERAN", 0x70a0d0),
            Rank(5000, "CHAMPION", 0xc0a030), Rank(10000, "LEGEND", 0xc9a227), Rank(25000, "DUNGEON MASTER", 0xe0c060),
            Rank(50000, "THE UNKILLABLE", 0xf0d080), Rank(100000, "DDDI CERTIFIED", 0xfff8dc),
        )

        /** The categories in the order the screen lists them. */
        val categories = listOf(
            Category("enemy_kills", "Enemy Kills", "⚔️"), Category("boss_kills", "Boss Kills", "👑"),
            Category("elite_kills", "Elite Kills", "★"), Category("dungeon_clears", "Dungeon Completions", "🏰"),
            Category("achievements", "Achievements Earned", "✨"), Category("daily_quests", "Daily Quests Completed", "☀️"),
            Category("gold_earned", "Gold Collected", "🪙"), Category("floors_reached", "Floors Explored", "🗺️"),
            Category("boss_rush", "Boss Rush Clears", "⚡"),
        )

        fun load(store: GameStore): HighScore {
            val s = HighScore()
            val v = store.getItem("dd_score")?.let { runCatching { GameJson.parseToJsonElement(it).jsonObject }.getOrNull() } ?: return s
            (v["total"] as? JsonPrimitive)?.doubleOrNull?.let { s.total = it.toInt() }
            (v["breakdown"] as? JsonObject)?.forEach { (k, x) -> (x as? JsonPrimitive)?.doubleOrNull?.let { s.breakdown[k] = it.toInt() } }
            return s
        }

        /** addScore */
        fun add(category: String, points: Int, store: GameStore) {
            val s = load(store)
            s.total += points
            s.breakdown[category] = (s.breakdown[category] ?: 0) + points
            val obj = JsonObject(mapOf("total" to JsonPrimitive(s.total),
                "breakdown" to JsonObject(s.breakdown.mapValues { JsonPrimitive(it.value) })))
            store.setItem("dd_score", obj.toString())
        }

        /** getScoreRank */
        fun rank(total: Int): Rank = ranks.lastOrNull { total >= it.min } ?: ranks[0]
    }
}
