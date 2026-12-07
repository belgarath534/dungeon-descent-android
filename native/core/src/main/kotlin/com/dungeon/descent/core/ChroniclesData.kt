package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * The Chronicles' text (ChroniclesView.swift): lore, the Library's stories,
 * the Void Chronicles and the music catalogue, from chronicles.json.
 */
@Serializable
data class ChroniclesData(
    val lore: List<Lore> = emptyList(),
    val stories: List<Story> = emptyList(),
    val voidChronicles: List<Story> = emptyList(),
    val music: List<Track> = emptyList(),
) {
    @Serializable data class Lore(val label: String, val title: String, val paragraphs: List<String>)
    @Serializable data class Story(
        val id: String? = null, val title: String, val author: String, val version: String, val dungeon: String,
        val excerpt: String, val body: List<String>, val hidden: Boolean? = null, val spireFloor: Int? = null,
        val audio: String? = null,
    )
    @Serializable data class Track(val key: String, val label: String, val dungeon: String)

    /** One story on the Library's shelf: void fragments first, then what you've unlocked. */
    data class Shelved(val story: Story, val isVoid: Boolean, val title: String, val meta: String, val isNew: Boolean)

    companion object {
        val shared: ChroniclesData by lazy {
            val text = ChroniclesData::class.java.getResourceAsStream("/chronicles.json")
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            text?.let { runCatching { GameContent.json.decodeFromString(serializer(), it) }.getOrNull() } ?: ChroniclesData()
        }

        fun storyKey(s: Story) = "dd_story_${s.id ?: "undefined"}"

        /** The Spire's best floor, which unlocks its hidden fragments. */
        fun spireBest(store: GameStore): Int = runCatching {
            (GameContent.json.parseToJsonElement(store.getItem("dd_spire") ?: "") as JsonObject)["bestFloor"]
                ?.jsonPrimitive?.doubleOrNull?.toInt()
        }.getOrNull() ?: 1

        /** The Library as the player sees it (library in ChroniclesView). */
        fun library(store: GameStore, data: ChroniclesData = shared): List<Shelved> {
            val fragments = minOf(jsParseInt(store.getItem("dd_void_fragments")) ?: 0, data.voidChronicles.size).coerceAtLeast(0)
            val best = spireBest(store)
            val voids = (0 until fragments).map { i ->
                val s = data.voidChronicles[i]
                Shelved(s, true, "👁 ${s.title}", "${s.dungeon} · Fragment ${i + 1} of 25", false)
            }
            val visible = data.stories.filter { s ->
                if (s.hidden != true) true
                else if (s.id == "julio-story" && store.getItem("dd_julio_story") == null) false
                else !(s.spireFloor != null && best < s.spireFloor)
            }.map { s ->
                val isNew = s.spireFloor != null && store.getItem(storyKey(s)) == null
                Shelved(s, false, (if (isNew) "✦ NEW — " else "") + s.title, "${s.dungeon} · ${s.version} · By ${s.author}", isNew)
            }
            return voids + visible
        }

        /** openStory: the first read counts toward storiesRead. Returns true on a first read. */
        fun markRead(s: Story, store: GameStore, achievements: AchievementBook): Boolean {
            val key = storyKey(s)
            if (store.getItem(key) != null) return false
            store.setItem(key, "1")
            achievements.increment("storiesRead")
            achievements.setMax("storyRead_${s.id ?: "undefined"}", 1.0)
            achievements.check()
            return true
        }
    }
}
