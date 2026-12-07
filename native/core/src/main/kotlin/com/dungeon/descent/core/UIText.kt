package com.dungeon.descent.core

import kotlinx.serialization.Serializable

/**
 * The dungeon's words from the web version (UIText.swift): DEATH_LINES,
 * DEFEAT_QUOTES, CLOSING_LINES and the Codex, from uitext.json.
 */
@Serializable
data class UIText(
    val deathLines: Map<String, Map<String, List<String>>> = emptyMap(),
    val defeatQuotes: Map<String, List<String>> = emptyMap(),
    val nightmareDefeatQuotes: List<String> = emptyList(),
    val closingLines: Map<String, Map<String, String>> = emptyMap(),
    val codex: Codex? = null,
) {
    @Serializable
    data class Codex(val world: List<Entry>, val enemy: List<Entry>, val artifacts: List<Entry>) {
        @Serializable data class Entry(val id: String, val title: String, val icon: String, val unlockHint: String, val body: String)
    }

    /** getDeathCinematicLine: special killers in The Hollow, bosses, then by depth. */
    fun deathLine(killer: String, floor: Int, dungeon: String, dice: Dice = SystemDice()): String {
        val lines = deathLines[dungeon] ?: deathLines["Crypt of Malachar"] ?: emptyMap()
        fun pick(l: List<String>?) = l?.takeIf { it.isNotEmpty() }?.let { it[dice.roll(0..it.size - 1)] }
        if (dungeon == "The Hollow") {
            val special = mapOf("Medusa" to "medusa", "Lord Phorcys" to "lord_phorcys", "The Weeping Child" to "weeping_child",
                "The Music Box" to "music_box", "The Oldest Guest" to "oldest_guest")
            special[killer]?.let { k -> pick(lines[k])?.let { return it } }
        }
        val bosses = listOf("Malachar", "The Eternal Pyre", "The Eternal Winter", "The Last Resident",
            "The House Itself", "The Grieving One", "The Head Archivist", "The Void Below")
        if (bosses.any { it in killer }) pick(lines["boss"])?.let { return it }
        return pick(if (floor <= 3) lines["early"] else if (floor <= 6) lines["mid"] else lines["late"]) ?: "The dungeon claims another."
    }

    fun closingLine(dungeon: String, cls: String): String =
        (closingLines[dungeon] ?: closingLines["Crypt of Malachar"])?.get(cls) ?: "You descended. You survived. The dungeon remembers."

    companion object {
        val shared: UIText by lazy {
            val text = UIText::class.java.getResourceAsStream("/uitext.json")?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            text?.let { runCatching { GameContent.json.decodeFromString(serializer(), it) }.getOrNull() } ?: UIText()
        }
    }
}
