package com.dungeon.descent.core

import kotlinx.serialization.Serializable

/**
 * BESTIARY_DATA, recordKill()'s name map and BESTIARY_MILESTONES
 * (BestiaryData.swift), from bestiary.json: what the Bestiary shows, which
 * kills it counts, and the creature types the damage rules use.
 */
@Serializable
data class BestiaryData(
    val entries: List<Entry> = emptyList(),
    val nameToId: Map<String, String> = emptyMap(),
    val milestones: Map<String, Milestone> = emptyMap(),
) {
    @Serializable
    data class Entry(
        val id: String, val name: String, val icon: String, val tier: String, val desc: String,
        val dungeon: String? = null, val enemyType: String? = null, val isBoss: Boolean? = null, val isElite: Boolean? = null,
    )

    @Serializable
    data class Milestone(val kills: Int, val reward: String, val effect: String? = null)

    companion object {
        val shared: BestiaryData by lazy {
            val text = BestiaryData::class.java.getResourceAsStream("/bestiary.json")
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            text?.let { runCatching { GameContent.json.decodeFromString(serializer(), it) }.getOrNull() } ?: BestiaryData()
        }

        /** 12.4: creature types (undead, spirit, beast, demon) by enemy name, for the damage rules. */
        val creatureTypes: Map<String, String> by lazy {
            shared.entries.mapNotNull { e -> e.enemyType?.let { e.name to it } }.reversed().toMap()
        }
    }
}

/** Help, Credits and What's New (statics.json, from index.html). */
@Serializable
data class Statics(val help: Help, val credits: Credits, val whatsnew: List<Version> = emptyList()) {
    @Serializable data class HelpEntry(val title: String, val body: String)
    @Serializable data class HelpTab(val id: String, val label: String, val entries: List<HelpEntry>)
    @Serializable data class Help(val intro: String, val tabs: List<HelpTab>)
    @Serializable data class CreditLine(val kind: String, val text: String)
    @Serializable data class CreditSection(val title: String, val label: String, val lines: List<CreditLine>)
    @Serializable data class Credits(val title: String, val sub: String, val sections: List<CreditSection>)
    @Serializable data class Version(val num: String, val date: String, val label: String, val changes: List<String>)

    companion object {
        val shared: Statics? by lazy {
            val text = Statics::class.java.getResourceAsStream("/statics.json")
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            text?.let { runCatching { GameContent.json.decodeFromString(serializer(), it) }.getOrNull() }
        }
    }
}
