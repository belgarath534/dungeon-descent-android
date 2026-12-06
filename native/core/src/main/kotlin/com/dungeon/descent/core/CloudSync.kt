package com.dungeon.descent.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * CLOUD SYNC (CloudSync.swift): the whole save in the same "saves/{uid}"
 * document the web and iPhone versions use, with full, savedAt and savedBy.
 * Each device remembers the savedAt it last matched ("dd_sync_last") and when
 * its own save last changed ("dd_sync_dirty_at", kept by the app's store).
 */
object CloudSync {
    const val lastKey = "dd_sync_last"
    const val dirtyKey = "dd_sync_dirty_at"

    /** Settings of this device only, never sent or replaced. */
    val deviceOnly = setOf(
        "dd_presence_id", "dd_dev_mode", "dd_lang", "dd_notif_prefs", "dd_icloud_backup_enabled",
        "dd_last_seen", "dd_version_seen", "dd_shake", "dd_music_loop",
    )

    /** Saved by just having the game open, not by playing: synced, but not progress. */
    val passive = setOf("dd_total_playtime")

    /** Whether a key travels with the save. */
    fun synced(key: String) = key.startsWith("dd_") && !key.startsWith("dd_sync_") && key !in deviceOnly

    /** Whether changing a key is progress (this device has something the cloud doesn't). */
    fun progress(key: String) = synced(key) && key !in passive

    /** The part of a save that goes to the cloud. */
    fun full(snapshot: Map<String, String>): Map<String, String> = snapshot.filterKeys { synced(it) }

    /** Firestore's limit is 1 MiB a document; past this the full save isn't sent. */
    const val maxBytes = 900_000

    /** As JSON with sorted keys, or null when too big. */
    fun encode(full: Map<String, String>): String? {
        val s = JsonObject(full.toSortedMap().mapValues { JsonPrimitive(it.value) }).toString()
        return if (s.toByteArray(Charsets.UTF_8).size <= maxBytes) s else null
    }

    fun decode(s: String?): Map<String, String>? {
        val obj = s?.let { runCatching { GameJson.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: return null
        return obj.filterKeys { synced(it) }.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { it.isString }?.let { k to it.content } }.toMap()
    }

    enum class Decision {
        /** The cloud has a newer save and nothing changed here: load it. */
        pull,
        /** This device has progress the cloud doesn't: send it. */
        push,
        /** Both changed since they last matched: the player chooses. */
        ask,
        /** Already the same. */
        nothing,
    }

    fun decide(cloudSavedAt: Double, lastSync: Double, dirtyAt: Double): Decision {
        val cloudNewer = cloudSavedAt > lastSync
        val localChanged = dirtyAt > lastSync
        return when {
            cloudNewer && !localChanged -> Decision.pull
            cloudNewer && localChanged -> Decision.ask
            localChanged -> Decision.push
            else -> Decision.nothing
        }
    }

    fun number(s: String?): Double = s?.toDoubleOrNull() ?: 0.0
}
