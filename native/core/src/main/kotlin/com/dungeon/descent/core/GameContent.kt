package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** A class skill (Skills.swift's Skill). */
@Serializable
data class Skill(
    val name: String,
    val icon: String,
    val desc: String,
    val spCost: Int,
    val tier: String,
    val effect: String,
)

/**
 * The game's data tables, loaded once from gamedata.json (GameContent.swift):
 * the same file the iPhone uses, so both read identical numbers. Tables are
 * typed as they are ported; the rest stay in [raw] until then.
 */
class GameContent private constructor(val raw: JsonObject) {
    class Dungeon(
        val enemies: DungeonEnemies,
        val loot: List<Item>,
        val shop: List<Item>,
        val rooms: List<String>,
        val floors: List<String>,
    )

    val dungeons: Map<String, Dungeon> = raw.getValue("dungeons").jsonObject.mapValues { (_, v) ->
        val o = v.jsonObject
        Dungeon(
            enemies = DungeonEnemies.fromJson(o.getValue("enemies")),
            loot = o["loot"]?.jsonArray?.map(Item::fromJson) ?: emptyList(),
            shop = o["shop"]?.jsonArray?.map(Item::fromJson) ?: emptyList(),
            rooms = o["rooms"]?.jsonArray?.mapNotNull { it.asString() } ?: emptyList(),
            floors = o["floors"]?.jsonArray?.mapNotNull { it.asString() } ?: emptyList(),
        )
    }
    val nightmareEnemies: DungeonEnemies? = raw["nightmareEnemies"]?.let(DungeonEnemies::fromJson)
    val traps: Map<String, List<Trap>> = raw.getValue("traps").jsonObject.mapValues { (_, v) -> v.jsonArray.map(Trap::fromJson) }
    val classSkills: Map<String, List<Skill>> = json.decodeFromJsonElement(raw.getValue("classSkills"))
    val startingSkills: Map<String, String> = json.decodeFromJsonElement(raw.getValue("startingSkills"))
    val enemySpecials: Map<String, EnemySpecial> = raw.getValue("enemySpecials").jsonObject.mapValues { (_, v) ->
        val o = v.jsonObject
        EnemySpecial(o.str("name") ?: "", o.num("chance") ?: 0.0, o.str("msg") ?: "", o.str("effect") ?: "")
    }

    val dailyQuests: List<DailyQuest> by lazy { json.decodeFromJsonElement(raw.getValue("dailyQuests")) }
    val achievements: List<Achievement> by lazy { json.decodeFromJsonElement(raw.getValue("achievements")) }
    val raidPool: List<Raid.Foe> by lazy { json.decodeFromJsonElement(raw.getValue("raidPool")) }
    val raidBoss: Raid.Foe by lazy { json.decodeFromJsonElement(raw.getValue("raidBoss")) }

    val dungeonNames: Set<String> get() = dungeons.keys

    /** A dungeon's tables, or the Crypt's for an unknown name. */
    fun dungeon(name: String): Dungeon = dungeons[name] ?: dungeons.getValue(GameData.dungeons[0])

    companion object {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }

        val shared: GameContent by lazy {
            val text = GameContent::class.java.getResourceAsStream("/gamedata.json")
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: error("gamedata.json is missing from the core module")
            GameContent(json.parseToJsonElement(text).jsonObject)
        }
    }
}
