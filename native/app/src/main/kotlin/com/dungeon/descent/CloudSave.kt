package com.dungeon.descent

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.CloudSync
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.util.UUID

/**
 * The cloud save (CloudAccount.swift's sync): the same "saves/{uid}" document
 * the iPhone and web versions read and write. A newer save from another device
 * comes down by itself, this device's progress goes up, and only when both
 * changed does the player choose, so a save is never silently replaced.
 */
object CloudSave {
    /** The "saves" collection: one document per account. */
    interface Backend {
        /** The document's fields, null when there's none; ok false when it couldn't be read. */
        fun get(uid: String, done: (ok: Boolean, doc: Map<String, Any?>?) -> Unit)
        fun set(uid: String, fields: Map<String, Any?>, done: (ok: Boolean) -> Unit)
    }

    class Firestore(private val game: GameModel) : Backend {
        private val db get() = Online.db(game.context)?.let { FirebaseFirestore.getInstance(it.app, "dungeon-descent") }
        override fun get(uid: String, done: (Boolean, Map<String, Any?>?) -> Unit) {
            val d = db ?: return done(false, null)
            d.collection("saves").document(uid).get().addOnCompleteListener { t ->
                if (t.isSuccessful) done(true, t.result?.takeIf { it.exists() }?.data) else done(false, null)
            }
        }
        override fun set(uid: String, fields: Map<String, Any?>, done: (Boolean) -> Unit) {
            val d = db ?: return done(false)
            d.collection("saves").document(uid).set(fields, SetOptions.merge()).addOnCompleteListener { done(it.isSuccessful) }
        }
    }

    /** The older fields, kept for the web version and older apps. */
    val fields = listOf(
        "chars" to "dd_chars", "unlocks" to "dd_unlocks", "achievements" to "dd_achievements",
        "globalStats" to "dd_global_stats", "coinUpgrades" to "dd_coin_upgrades", "raidData" to "dd_raid",
        "medusa" to "dd_medusa", "voidReaper" to "dd_void_reaper", "username" to "dd_username",
        "titleTag" to "dd_title_tag", "srPromptSeen" to "dd_sr_prompt_seen", "accessSettings" to "dd_access",
    )

    const val platform = "android"

    /** Both this device and another one changed since they last matched. */
    var choosing by mutableStateOf(false)

    /** The account's id; tests set their own. */
    var uid: () -> String? = { Account.user?.uid }

    private var lastCheck = 0L
    private var lastAutoSync = 0L
    private var warnedSize = false
    var now: () -> Long = { System.currentTimeMillis() }

    /** This install's id, kept outside the save so it never syncs. */
    fun deviceId(context: Context): String {
        val p = context.getSharedPreferences("device", Context.MODE_PRIVATE)
        return p.getString("device_id", null) ?: UUID.randomUUID().toString().also { p.edit().putString("device_id", it).apply() }
    }

    /** What happened, for the Account page; Account shows and speaks it. */
    var report: (text: String, color: Long, spoken: Boolean) -> Unit = { _, _, _ -> }

    private fun num(v: Any?) = (v as? Number)?.toDouble() ?: 0.0

    /** After signing in, at launch and on coming back (at most every 5 minutes). */
    fun check(game: GameModel, launch: Boolean) {
        val id = uid() ?: return
        if (!launch && now() - lastCheck < 300_000) return
        lastCheck = now()
        game.saveBackend.get(id) { ok, cloud ->
            if (!ok) { if (launch) report("Couldn't reach your cloud save.", 0xFFFF4444, false); return@get }
            if (cloud == null || (cloud["chars"] == null && cloud["full"] == null)) { sync(game, silent = true); return@get }
            val store = game.store
            val savedAt = num(cloud["savedAt"])
            var last = CloudSync.number(store.getItem(CloudSync.lastKey))
            // The newest cloud save is this device's own (its note of sending it was lost): never ask about it.
            if (savedAt > last && cloud["savedDevice"] == deviceId(game.context)) {
                last = savedAt
                store.setItem(CloudSync.lastKey, savedAt.toLong().toString())
            }
            var dirty = CloudSync.number(store.getItem(CloudSync.dirtyKey))
            // Nothing played here yet: nothing to lose.
            if (game.characters.isEmpty() && last == 0.0) dirty = 0.0
            // An old cloud save (no savedAt) and a device that never synced.
            val cloudAt = if (savedAt > 0) savedAt else if (last == 0.0) 1.0 else 0.0
            when (CloudSync.decide(cloudAt, last, dirty)) {
                CloudSync.Decision.pull -> {
                    restore(game, cloud, quiet = !launch)
                    Speech.announce("Loaded your newer save from your other device.", 1.0)
                }
                CloudSync.Decision.ask -> if (launch) {
                    choosing = true
                    Speech.announce("This device and your cloud account both have newer progress. Choose which one to keep.")
                }
                CloudSync.Decision.push -> sync(game, silent = true)
                CloudSync.Decision.nothing -> {}
            }
        }
    }

    fun keepCloud(game: GameModel) {
        choosing = false
        val id = uid() ?: return
        game.saveBackend.get(id) { ok, cloud ->
            if (ok && cloud != null) restore(game, cloud) else report("Load failed. Check your connection.", 0xFFFF4444, true)
        }
    }

    fun keepDevice(game: GameModel) {
        choosing = false
        sync(game, silent = false)
    }

    /** Load from Cloud. */
    fun load(game: GameModel) {
        val id = uid() ?: run { report("Not signed in. Please sign in first.", 0xFFFFAA44, true); return }
        Speech.announce("Loading your save data from the cloud. Please wait.")
        game.saveBackend.get(id) { ok, cloud ->
            when {
                !ok -> report("Load failed. Check your connection.", 0xFFFF4444, true)
                cloud == null -> report("No cloud save found. Starting fresh.", 0xFFFFAA44, true)
                else -> restore(game, cloud)
            }
        }
    }

    fun restore(game: GameModel, cloud: Map<String, Any?>, quiet: Boolean = false) {
        // The whole save, then the old fields on top: an older app may have written only those since.
        val data = (CloudSync.decode(cloud["full"] as? String) ?: emptyMap()).toMutableMap()
        for ((field, key) in fields) (cloud[field] as? String)?.takeIf { it.isNotEmpty() }?.let { data[key] = it }
        game.importSave(data)
        // Loading isn't progress: this device now matches the cloud.
        val mark = num(cloud["savedAt"]).toLong().toString()
        game.store.setItem(CloudSync.lastKey, mark)
        game.store.setItem(CloudSync.dirtyKey, mark)
        game.saveNow()
        if (!quiet) report("Load complete. Your save data has been restored from the cloud.", 0xFF44FF88, true)
    }

    /** Sync to Cloud. Silent syncs don't speak. */
    fun sync(game: GameModel, silent: Boolean, done: (Boolean) -> Unit = {}) {
        val id = uid() ?: run {
            if (!silent) report("Not signed in. Please sign in first.", 0xFFFFAA44, true)
            done(false); return
        }
        val store = game.store
        if (!silent) {
            report("⏳ Syncing...", 0xFFFFAA44, false)
            Speech.announce("Syncing your save data to the cloud. Please wait.")
        }
        val data = mutableMapOf<String, Any?>()
        for ((field, key) in fields) data[field] = store.getItem(key)
        val savedAt = now()
        val full = CloudSync.encode(CloudSync.full(store.snapshot()))
        if (full != null) {
            data["full"] = full
            data["savedAt"] = savedAt
            data["savedBy"] = platform
            data["savedDevice"] = deviceId(game.context)
        }
        val bytes = data.values.sumOf { (it as? String)?.toByteArray()?.size ?: 0 }
        if (bytes > 850_000 && !warnedSize) {
            warnedSize = true
            Speech.announce("Your save is close to the cloud's size limit. Delete characters you don't play any more, or the cloud backup will stop working.", 1.0)
        }
        game.saveBackend.set(id, data) { ok ->
            if (ok) {
                if (full != null) {
                    store.setItem(CloudSync.lastKey, savedAt.toString())
                    game.saveNow()
                }
                lastAutoSync = now()
                if (!silent) report("✓ Synced to cloud! Your save data is backed up.", 0xFF44FF88, true)
            } else if (bytes > 1_000_000) {
                report("✗ Your save is too big for the cloud (${bytes / 1000} KB of 1,000). Delete characters you don't play any more, then sync again.", 0xFFFF4444, true)
            } else if (!silent) report("✗ Sync failed. Check your connection and try again.", 0xFFFF4444, true)
            done(ok)
        }
    }

    private fun hasProgress(game: GameModel) =
        CloudSync.number(game.store.getItem(CloudSync.dirtyKey)) > CloudSync.number(game.store.getItem(CloudSync.lastKey))

    /** Leaving the app: send any progress now. */
    fun syncOnLeave(game: GameModel) {
        if (uid() == null || !hasProgress(game)) return
        sync(game, silent = true)
    }

    /** The silent background sync, at most every 2 minutes. */
    fun autoSync(game: GameModel) {
        if (uid() == null || now() - lastAutoSync < 120_000 || !hasProgress(game)) return
        lastAutoSync = now()
        sync(game, silent = true)
    }

    /** For tests. */
    fun reset() { choosing = false; lastCheck = 0; lastAutoSync = 0; warnedSize = false; uid = { Account.user?.uid }; now = { System.currentTimeMillis() } }
}
