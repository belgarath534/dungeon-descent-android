package com.dungeon.descent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.CommunityEnemies

/**
 * Community enemies (CommunityEnemyStore.swift): the shared Firestore list
 * "community_enemies" every version loads, the 50 approved ones, so enemies
 * players made turn up in everyone's dungeons.
 */
object CommunityEnemyStore {
    const val collection = "community_enemies"
    var entries by mutableStateOf<List<CommunityEnemies.Entry>>(emptyList()); private set
    var mine by mutableStateOf<List<CommunityEnemies.Entry>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    private var loadedAt = 0L

    private fun num(v: Any?) = (v as? Number)?.toInt() ?: 0

    fun decode(id: String, v: Map<String, Any?>): CommunityEnemies.Entry? {
        val name = v["name"] as? String ?: return null
        return CommunityEnemies.Entry(id = id, name = name, desc = v["desc"] as? String ?: "", type = v["type"] as? String ?: "common",
            dungeon = v["dungeon"] as? String ?: "all", music = v["music"] as? String, creator = v["creator"] as? String ?: "Unknown",
            icon = v["icon"] as? String ?: "👤", hp = num(v["hp"]), atk = num(v["atk"]), def = num(v["def"]), kills = num(v["kills"]))
            .ownedBy(v["ownerUid"] as? String).withRegen(num(v["regen"]))
    }

    /** The ones not blocked or hidden on this device. */
    fun visible(game: GameModel): List<CommunityEnemies.Entry> {
        val chat = GlobalChat(game.store, game.chatBackend)
        val hidden = chat.list("dd_hidden_content").toSet()
        return entries.filter { !chat.isBlocked(it.creator) && it.id !in hidden }
    }

    fun refreshPool(game: GameModel) { CommunityEnemies.pool = visible(game) }

    /** Cached for five minutes, like the web version. Updates the dungeon's pool. */
    fun load(game: GameModel, force: Boolean = false, done: () -> Unit = {}) {
        if (!force && System.currentTimeMillis() - loadedAt < 300_000 && entries.isNotEmpty()) { refreshPool(game); done(); return }
        loading = true
        game.cloud.query(collection, whereIn = "approved" to listOf(true), limit = 50) { docs ->
            loading = false
            if (docs == null) failed = true
            else {
                entries = docs.filter { it.second["approved"] == true }.mapNotNull { (id, v) -> decode(id, v) }
                loadedAt = System.currentTimeMillis()
                failed = false
            }
            refreshPool(game)
            done()
        }
    }

    /** Who new enemies belong to: the signed-in account, else this install. */
    fun ownerId(game: GameModel): String = Account.user?.uid ?: CloudSave.deviceId(game.context)

    /** ecSubmit: fire and forget, like the web version; it remembers who made it, so they can edit it. */
    fun submit(game: GameModel, e: CommunityEnemies.Entry) {
        game.cloud.add(collection, mapOf(
            "name" to e.name, "desc" to e.desc, "type" to e.type, "dungeon" to e.dungeon, "music" to e.music,
            "creator" to e.creator, "icon" to e.icon, "hp" to e.hp, "atk" to e.atk, "def" to e.def, "kills" to 0, "regen" to e.regen,
            "createdAt" to System.currentTimeMillis(), "approved" to true, "ownerUid" to ownerId(game),
        ))
        loadedAt = 0
    }

    /** Yours: made while signed in to your account, or any enemy for the developer. */
    fun isMine(e: CommunityEnemies.Entry): Boolean {
        if (Account.isDeveloper) return true
        val uid = Account.user?.uid ?: return false
        return e.owner == uid
    }

    /** Every live enemy that's yours (not just the 50 the dungeon loads). */
    fun loadMine(game: GameModel, done: () -> Unit = {}) {
        val filter: Pair<String, List<Any>> = if (Account.isDeveloper) "approved" to listOf(true)
            else "ownerUid" to listOf(Account.user?.uid ?: run { mine = emptyList(); done(); return })
        game.cloud.query(collection, whereIn = filter) { docs ->
            mine = docs.orEmpty().filter { it.second["approved"] == true }.mapNotNull { (id, v) -> decode(id, v) }
                .filter(::isMine).sortedBy { it.name.lowercase() }
            done()
        }
    }

    /** Saves your changes; the enemy stays with whoever made it. A problem, or null. */
    fun save(game: GameModel, e: CommunityEnemies.Entry, done: (String?) -> Unit) {
        if (!isMine(e)) return done("That enemy isn't yours.")
        game.cloud.update(collection, e.id, mapOf("name" to e.name, "desc" to e.desc, "type" to e.type, "icon" to e.icon,
            "hp" to e.hp, "atk" to e.atk, "def" to e.def, "regen" to e.regen, "editedAt" to System.currentTimeMillis())) { ok ->
            if (!ok) return@update done("Couldn't save it. Check your connection and try again.")
            loadedAt = 0
            mine = mine.map { if (it.id == e.id) e else it }
            done(null)
        }
    }

    /** Takes it out of every dungeon; kept so moderation can still see it. */
    fun delete(game: GameModel, e: CommunityEnemies.Entry, done: (String?) -> Unit) {
        if (!isMine(e)) return done("That enemy isn't yours.")
        game.cloud.update(collection, e.id, mapOf("approved" to false, (if (Account.isDeveloper) "deletedByDeveloper" else "deletedByOwner") to true,
            "moderatedAt" to System.currentTimeMillis())) { ok ->
            if (!ok) return@update done("Couldn't delete it. Check your connection and try again.")
            loadedAt = 0
            mine = mine.filter { it.id != e.id }
            entries = entries.filter { it.id != e.id }
            done(null)
        }
    }

    /** incrementCommunityKill */
    fun killed(game: GameModel, id: String) = game.cloud.increment(collection, id, "kills")

    /** Hidden here at once, and sent to the developer. */
    fun report(game: GameModel, e: CommunityEnemies.Entry, reason: String) {
        val chat = GlobalChat(game.store, game.chatBackend)
        chat.hide(e.id)
        refreshPool(game)
        entries = entries.toList()
        GlobalChat.sendReport("enemy", e.id, e.creator, "${e.name}: ${e.desc}", reason, chat.username)
    }

    /** For tests. */
    fun reset() { entries = emptyList(); mine = emptyList(); loadedAt = 0; failed = false; CommunityEnemies.pool = emptyList() }
}
