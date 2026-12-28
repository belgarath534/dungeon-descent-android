package com.dungeon.descent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.Lair
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * 12.6 Heist Mode online (LairStore.swift): every published Lair lives in the
 * shared database the co-op rooms and community dungeons use
 * ("pvp_rooms/<lair id>", kind "lair"), with the raids on it under "raids".
 * The owner's device keeps the real vault ([Lair.Save]); the copy online is
 * what raiders see, and the owner's device corrects it each time it syncs.
 * iPhone and Android Lairs are the same, so players raid each other.
 */
object LairStore {
    const val kind = "lair"
    var all by mutableStateOf<List<Lair.Listing>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    /** Raids on your Lair found by the last sync, newest first. */
    var news by mutableStateOf<List<Lair.Report>>(emptyList()); private set

    private val now get() = System.currentTimeMillis() / 1000.0
    private fun num(v: Any?) = (v as? Number)?.toDouble() ?: 0.0

    fun decode(id: String, v: Map<String, Any?>): Lair.Listing? {
        if (v["kind"] != kind) return null
        val plan = (v["plan"] as? String)?.let { Lair.planFromJson(it) } ?: return null
        return Lair.Listing(id, v["owner"] as? String ?: "Someone", com.dungeon.descent.core.jsRound(num(v["level"])), plan,
            com.dungeon.descent.core.jsRound(num(v["stored"])), num(v["since"]), num(v["shieldUntil"]))
    }

    fun load(game: GameModel, done: () -> Unit = {}) {
        loading = true
        game.tree.query("pvp_rooms", "kind", kind) { found ->
            loading = false
            if (found == null) { failed = true; done(); return@query }
            failed = false
            all = found.mapNotNull { (id, v) -> Live.map(v)?.let { decode(id, it) } }
            done()
        }
    }

    /** Lairs this player can raid: not from blocked players. */
    fun targets(game: GameModel, level: Int): List<Lair.Listing> {
        val chat = GlobalChat(game.store, game.chatBackend)
        return Lair.targets(all.filter { !chat.isBlocked(it.owner) }, Lair.load(game.store).id, level, now)
    }

    // Your Lair

    /** Puts your Lair online (or updates it), keeping the raids already reported. */
    fun publish(game: GameModel, s: Lair.Save, owner: String, level: Int, done: (String?) -> Unit) {
        val plan = s.plan ?: return done("Build your Lair first.")
        val values = mapOf<String, Any?>("kind" to kind, "owner" to owner, "level" to level, "plan" to Lair.planJson(plan),
            "stored" to s.stored, "since" to s.since, "shieldUntil" to s.shieldUntil, "updatedAt" to (now * 1000).roundToLong())
        game.tree.update("pvp_rooms/${s.id}", values) { ok ->
            if (ok) load(game)
            done(if (ok) null else "Couldn't put your Lair online. Check your connection and try again.")
        }
    }

    /** Reads the raids on your Lair, settles them into your vault, and puts the corrected vault and shield back online. */
    fun sync(game: GameModel, done: (List<Lair.Report>) -> Unit = {}) {
        val s = Lair.load(game.store)
        if (s.plan == null) return done(emptyList())
        game.tree.read("pvp_rooms/${s.id}/raids") { ok, value ->
            if (!ok) return@read done(emptyList())
            val reports = (Live.map(value) ?: emptyMap()).mapNotNull { (id, raw) ->
                val v = Live.map(raw) ?: return@mapNotNull null
                Lair.Report(id, v["raider"] as? String ?: "Someone", v["won"] as? Boolean ?: false,
                    num(v["gold"]).toInt(), num(v["at"]), v["note"] as? String ?: "", decodeLog(v["log"]))
            }
            val save = Lair.load(game.store)
            val fresh = Lair.receive(reports, save, now)
            Lair.save(save, game.store)
            if (fresh.isNotEmpty()) {
                news = fresh
                game.tree.update("pvp_rooms/${save.id}", mapOf("stored" to save.stored, "since" to save.since, "shieldUntil" to save.shieldUntil))
            }
            // Settled raids are kept on this device; online they can go.
            for (r in reports) game.tree.remove("pvp_rooms/${save.id}/raids/${r.id}")
            done(fresh)
        }
    }

    /** The vault was emptied into your wallet: online too. */
    fun vaultChanged(game: GameModel, s: Lair.Save) {
        if (s.plan == null) return
        game.tree.update("pvp_rooms/${s.id}", mapOf("stored" to s.stored, "since" to s.since))
    }

    /** Takes your Lair offline. */
    fun remove(game: GameModel, s: Lair.Save) {
        game.tree.remove("pvp_rooms/${s.id}")
        load(game)
    }

    fun clearNews() { news = emptyList() }

    // Raiding

    /**
     * Tells the owner how the raid went, and keeps the copy online honest until
     * their device settles it: a theft empties part of the vault and raises the
     * shield; a fall leaves the fee in the vault.
     */
    fun report(game: GameModel, raid: Lair.Raid, raider: String, won: Boolean, killedBy: String?) {
        val id = "r" + UUID.randomUUID().toString().replace("-", "").lowercase().take(14)
        val r = Lair.report(raid, raider, won, killedBy, id, now)
        val path = "pvp_rooms/${raid.lairId}"
        val values = mutableMapOf<String, Any>("raider" to r.raider, "won" to r.won, "gold" to r.gold, "at" to r.at, "note" to r.note)
        // 12.7: the raid, room by room, for the owner's Raid Story (a JSON string, like the plan).
        r.log?.let { values["log"] = com.dungeon.descent.core.GameJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(com.dungeon.descent.core.Beat.serializer()), it) }
        game.tree.set("$path/raids/$id", values)
        val update = mutableMapOf<String, Any?>("stored" to max(0, raid.vault + if (won) -r.gold else Lair.entryFee), "since" to r.at)
        if (won) update["shieldUntil"] = r.at + Lair.shieldHours * 3600
        game.tree.update(path, update)
    }

    /** A raid's log as stored online (a JSON string); null when there's none or it doesn't read. */
    fun decodeLog(value: Any?): List<com.dungeon.descent.core.Beat>? {
        val json = value as? String ?: return null
        return runCatching { com.dungeon.descent.core.GameJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(com.dungeon.descent.core.Beat.serializer()), json) }.getOrNull()
    }
}
