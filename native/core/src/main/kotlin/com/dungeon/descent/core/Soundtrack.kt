package com.dungeon.descent.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Music, ambience and sound-effect names (AudioTables in Soundtrack.swift). */
class AudioTables(
    val tracks: Map<String, String>,
    val ambient: Map<String, String>,
    val enemySfx: Map<String, String>,
    val bossSfx: Map<String, String>,
) {
    companion object {
        internal fun fromJson(o: JsonObject): AudioTables {
            fun m(k: String) = (o[k] as? JsonObject)?.mapNotNull { (key, v) -> v.asString()?.let { key to it } }?.toMap() ?: emptyMap()
            return AudioTables(m("tracks"), m("ambient"), m("enemySfx"), m("bossSfx"))
        }
        val shared: AudioTables by lazy { fromJson(GameContent.shared.raw.getValue("audio").jsonObject) }
    }
}

/** Which music and sounds play where (Soundtrack.swift). */
object Soundtrack {
    private val tables get() = AudioTables.shared

    /** File name in the audio folder for a music track name ("floor1" → "music-floor1.mp3"). */
    fun fileForTrack(name: String): String? = tables.tracks[name] ?: extraTracks[name]

    /** 12.6: tracks newer than the shared audio map (Heist Mode). */
    private val extraTracks = mapOf(
        "heist-sneak" to "music-heist-sneak.mp3",
        "heist-fight" to "music-heist-fight.mp3",
        "heist-vault" to "music-heist-vault.mp3",
    )

    /** getMenuTrack: the holiday's music on Halloween, Friday the 13th, Christmas and the game's birthday. */
    fun menuTrack(event: String? = Events.active()): String = when (event) {
        "halloween", "friday13" -> "menu-halloween"
        "christmas" -> "menu-christmas"
        "birthday" -> "menu-birthday"
        else -> "menu"
    }

    /** "hunt-forest": the Hunting Grounds. */
    fun fileForAmbient(key: String): String? = if (key == "hunt-forest") "hunt-forest.mp3" else tables.ambient[key]

    private val prefixes = mapOf(
        "The Ashbound Wastes" to "ash", "Frosthold Abyss" to "frost", "The Sunken Archives" to "sunken",
        "The Hollow" to "hollow", "The Whispering Forest" to "whisper", "The Abyssal Deep" to "abyssal",
        "The Infernal Descent" to "infernal", "The Shadow World" to "shadow", "The Sky Ruins" to "skyruins",
    )

    /** Exploration music by depth: three tracks per dungeon and a boss track on floor 10. */
    fun exploreTrack(dungeon: String, floor: Int): String {
        prefixes[dungeon]?.let { p ->
            if (floor >= 10) return "$p-boss"
            // The Hollow uses its first track throughout (its second was a broken upload).
            if (p == "hollow") return "hollow1"
            return if (floor <= 3) "${p}1" else if (floor <= 6) "${p}2" else "${p}3"
        }
        return when {
            floor <= 1 -> "floor1"
            floor <= 4 -> "floor2"
            floor <= 6 -> "floor3"
            floor <= 9 -> "floor4"
            else -> "boss"
        }
    }

    fun battleTrack(dungeon: String): String = prefixes[dungeon]?.let { "$it-battle" } ?: "battle"

    /** The boss music; the Abyssal Deep's boss changes music with each phase. */
    fun bossTrack(dungeon: String, phase: Int = 1): String {
        if (dungeon == "The Abyssal Deep" && phase >= 2) return "abyssal-boss-p${minOf(phase, 4)}"
        return exploreTrack(dungeon, 10)
    }

    fun ambientKey(dungeon: String, difficulty: Difficulty): String {
        if (difficulty == Difficulty.NIGHTMARE) return "nightmare"
        return when (dungeon) {
            "The Ashbound Wastes" -> "ashbound"
            "Frosthold Abyss" -> "frosthold"
            "The Sunken Archives" -> "sunken"
            "The Hollow" -> "hollow"
            "The Whispering Forest" -> "whisper"
            "The Infernal Descent" -> "infernal"
            "The Abyssal Deep" -> "abyssal"
            "The Shadow World" -> "shadow"
            "The Sky Ruins" -> "sky"
            else -> "crypt"
        }
    }

    /** The sound an enemy makes when it appears, themed by dungeon. */
    fun enemyCue(dungeon: String, boss: Boolean): String =
        (if (boss) tables.bossSfx[dungeon] else tables.enemySfx[dungeon]) ?: (if (boss) "sfx-boss-undead" else "sfx-enemy-undead")

    /** 12.8: a boss's death, themed like its roar (Soundtrack.swift bossDeath). */
    fun bossDeath(dungeon: String): String {
        val roar = enemyCue(dungeon, boss = true)
        if (roar == "sfx-boss-bloom-roar") return "sfx-boss-death-sky"
        return roar.replace("sfx-boss-", "sfx-boss-death-")
    }
}
