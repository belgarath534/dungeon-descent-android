package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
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
 * typed as they are ported; the rest stay as JSON until then.
 */
class GameContent private constructor(val raw: JsonObject) {
    val classSkills: Map<String, List<Skill>> =
        json.decodeFromJsonElement(raw.getValue("classSkills"))
    val startingSkills: Map<String, String> =
        json.decodeFromJsonElement(raw.getValue("startingSkills"))
    val dungeonNames: Set<String> = raw.getValue("dungeons").jsonObject.keys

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
