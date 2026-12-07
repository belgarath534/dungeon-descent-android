package com.dungeon.descent

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.CommunityDungeons
import java.util.UUID

/**
 * 12.1 community dungeons online (CommunityDungeonStore.swift): in the shared
 * database the co-op rooms use ("pvp_rooms/cdun_<id>", kind "cdungeon"), so
 * every version reads them. Plays, clears and likes are counted with transactions.
 */
object CommunityDungeonStore {
    const val kind = "cdungeon"
    var all by mutableStateOf<List<CommunityDungeons.Dungeon>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    /** Bumped when this device's likes or hidden list change. */
    var version by mutableIntStateOf(0); private set

    private fun num(v: Any?) = (v as? Number)?.toInt() ?: 0

    fun decode(id: String, v: Map<String, Any?>): CommunityDungeons.Dungeon? {
        if (v["kind"] != kind) return null
        val name = v["name"] as? String ?: return null
        val base = v["base"] as? String ?: return null
        return CommunityDungeons.Dungeon(id, name, v["desc"] as? String ?: "", v["creator"] as? String ?: "Unknown", base,
            Live.lines(v["enemies"]), v["boss"] as? String, v["rule"] as? String, v["music"] as? String,
            likes = num(v["likes"]), plays = num(v["plays"]), clears = num(v["clears"]),
            createdAt = (v["createdAt"] as? Number)?.toDouble() ?: 0.0, approved = v["approved"] as? Boolean ?: true)
    }

    fun load(game: GameModel, done: () -> Unit = {}) {
        loading = true
        game.tree.query("pvp_rooms", "kind", kind) { found ->
            loading = false
            if (found == null) { failed = true; done(); return@query }
            failed = false
            all = found.mapNotNull { (id, v) -> Live.map(v)?.let { decode(id, it) } }.filter { it.approved }
                .sortedWith(compareByDescending<CommunityDungeons.Dungeon> { it.plays + 3 * it.likes }.thenByDescending { it.createdAt })
            done()
        }
    }

    // This device's own lists.
    private fun prefs(game: GameModel) = game.context.getSharedPreferences("community", Context.MODE_PRIVATE)
    private fun list(game: GameModel, key: String) = prefs(game).getStringSet(key, emptySet()).orEmpty()
    private fun add(game: GameModel, key: String, id: String) { prefs(game).edit().putStringSet(key, list(game, key) + id).apply(); version++ }

    /** Dungeons from blocked creators, or reported here, are left out. */
    fun visible(game: GameModel): List<CommunityDungeons.Dungeon> {
        val chat = GlobalChat(game.store, game.chatBackend)
        val hidden = list(game, "hidden")
        return all.filter { !chat.isBlocked(it.creator) && it.id !in hidden }
    }

    /** Publishes a dungeon; calls back with a problem, or null. */
    fun submit(game: GameModel, d: CommunityDungeons.Dungeon, done: (String?) -> Unit) {
        val id = "cdun_" + UUID.randomUUID().toString().replace("-", "").lowercase().take(12)
        val data = mutableMapOf<String, Any?>("kind" to kind, "name" to d.name, "desc" to d.desc, "creator" to d.creator, "base" to d.base,
            "enemies" to d.enemies, "likes" to 0, "plays" to 0, "clears" to 0, "createdAt" to System.currentTimeMillis(), "approved" to true)
        d.boss?.let { data["boss"] = it }
        d.rule?.let { data["rule"] = it }
        d.music?.let { data["music"] = it }
        game.tree.set("pvp_rooms/$id", data) { ok ->
            if (ok) { add(game, "mine", id); load(game) }
            done(if (ok) null else "Couldn't publish it. Check your connection and try again.")
        }
    }

    fun played(game: GameModel, id: String) = game.tree.increment("pvp_rooms/$id/plays")
    fun cleared(game: GameModel, id: String) = game.tree.increment("pvp_rooms/$id/clears")

    fun isLiked(game: GameModel, id: String) = id in list(game, "liked")
    fun isMine(game: GameModel, id: String) = id in list(game, "mine")

    /** One like per dungeon on this device. */
    fun like(game: GameModel, d: CommunityDungeons.Dungeon) {
        if (isLiked(game, d.id)) { Speech.announce("You already liked ${d.name}."); return }
        add(game, "liked", d.id)
        game.tree.increment("pvp_rooms/${d.id}/likes")
        all = all.map { if (it.id == d.id) it.copy(likes = it.likes + 1) else it }
        Sfx.named("sfx-confirm")
        Speech.announce("You liked ${d.name}.")
    }

    /** Hidden here at once, and sent to the developer. */
    fun report(game: GameModel, d: CommunityDungeons.Dungeon) {
        add(game, "hidden", d.id)
        GlobalChat.sendReport("dungeon", d.id, d.creator, "${d.name}: ${d.desc}", "", null)
    }

    /** For tests. */
    fun reset(context: Context) {
        all = emptyList(); failed = false
        context.getSharedPreferences("community", Context.MODE_PRIVATE).edit().clear().apply()
    }
}
