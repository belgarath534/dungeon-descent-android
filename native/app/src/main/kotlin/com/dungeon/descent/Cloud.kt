package com.dungeon.descent

import com.dungeon.descent.core.GameJson
import com.dungeon.descent.core.Graves
import com.dungeon.descent.core.Item
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.DateFormat
import java.util.Date

/** A document: its id and fields. */
typealias Doc = Pair<String, Map<String, Any?>>

/** The shared lists in Firestore (the "dungeon-descent" database). A map of lists in tests. */
interface CloudStore {
    /** Null when it can't be reached. */
    fun query(collection: String, orderBy: String? = null, descending: Boolean = true, limit: Long? = null,
              whereIn: Pair<String, List<Any>>? = null, done: (List<Doc>?) -> Unit)
    /** The new document's id, or null when it failed. */
    fun add(collection: String, fields: Map<String, Any?>, done: (String?) -> Unit = {})
    /** Changes some fields of one document; false when it failed. */
    fun update(collection: String, id: String, fields: Map<String, Any?>, done: (Boolean) -> Unit = {})
    /** Adds one to a number field (FieldValue.increment). */
    fun increment(collection: String, id: String, field: String)
}

class FirestoreCloud(private val game: GameModel) : CloudStore {
    private val db: FirebaseFirestore? get() = Online.db(game.context)?.let {
        FirebaseFirestore.getInstance(it.app, "dungeon-descent")
    }

    override fun query(collection: String, orderBy: String?, descending: Boolean, limit: Long?,
                       whereIn: Pair<String, List<Any>>?, done: (List<Doc>?) -> Unit) {
        var q: Query = db?.collection(collection) ?: run { done(null); return }
        if (whereIn != null) q = q.whereIn(FieldPath.of(whereIn.first), whereIn.second)
        if (orderBy != null) q = q.orderBy(orderBy, if (descending) Query.Direction.DESCENDING else Query.Direction.ASCENDING)
        if (limit != null) q = q.limit(limit)
        q.get().addOnSuccessListener { snap -> done(snap.documents.map { it.id to (it.data ?: emptyMap()) }) }
            .addOnFailureListener { done(null) }
    }

    override fun add(collection: String, fields: Map<String, Any?>, done: (String?) -> Unit) {
        val c = db?.collection(collection) ?: run { done(null); return }
        c.add(fields).addOnSuccessListener { done(it.id) }.addOnFailureListener { done(null) }
    }

    override fun update(collection: String, id: String, fields: Map<String, Any?>, done: (Boolean) -> Unit) {
        val c = db?.collection(collection) ?: run { done(false); return }
        c.document(id).update(fields).addOnCompleteListener { done(it.isSuccessful) }
    }

    override fun increment(collection: String, id: String, field: String) {
        db?.collection(collection)?.document(id)?.update(field, com.google.firebase.firestore.FieldValue.increment(1))
    }
}

/**
 * The shared lists everyone can read without an account (CloudAccount.swift):
 * the Obituary, other players' graves and the gifts left at yours, and the
 * leaderboards behind the World Boss and the Tournament.
 */
object Cloud {
    data class Obituary(val id: String, val name: String, val dungeon: String, val killedBy: String, val floor: Int,
                        val timestamp: Double, val isLocal: Boolean)
    data class Entry(val id: String, val username: String, val score: Int)
    data class DeathNotice(val name: String, val cls: String, val dungeon: String, val killedBy: String, val floor: Int, val kills: Int, val gold: Int)

    /** An older entry holds a real email address: only a made-up name is shown ("Abc#x1z"). */
    fun fallbackName(email: String?, uid: String): String {
        val letters = (email ?: "").substringBefore("@").filter { it.code < 128 && it.isLetter() }
        val prefix = when {
            letters.length >= 3 -> letters.take(1).uppercase() + letters.drop(1).take(2).lowercase()
            letters.isNotEmpty() -> letters.take(1).uppercase() + letters.drop(1).lowercase()
            else -> "Anon"
        }
        return prefix + "#" + uid.takeLast(3)
    }

    private fun num(v: Any?) = (v as? Number)?.toDouble()

    /** Launch: the graves a run can find, and the gifts left at yours. */
    fun start(game: GameModel) {
        loadGraves(game)
        collectGraveGifts(game)
    }

    /** loadObituary: the 15 newest deaths worldwide. Null when offline. */
    fun obituary(game: GameModel, done: (List<Obituary>?) -> Unit) =
        game.cloud.query("deaths", "timestamp", limit = 15) { docs ->
            done(docs?.map { (id, x) ->
                Obituary(id, x["name"] as? String ?: "Unknown Hero", x["dungeon"] as? String ?: "an unknown dungeon",
                    x["killedBy"] as? String ?: "unknown causes", num(x["floor"])?.toInt() ?: 1, num(x["timestamp"]) ?: 0.0, false)
            })
        }

    fun postDeath(game: GameModel, d: DeathNotice) {
        game.cloud.add("deaths", mapOf(
            "name" to d.name.ifEmpty { "Unknown" }, "cls" to d.cls.ifEmpty { "Warrior" }, "floor" to maxOf(1, d.floor),
            "dungeon" to d.dungeon.ifEmpty { "Unknown" }, "killedBy" to d.killedBy.ifEmpty { "unknown causes" },
            "kills" to d.kills, "gold" to d.gold, "date" to DateFormat.getDateInstance(DateFormat.SHORT).format(Date()),
            "timestamp" to System.currentTimeMillis(),
        )) { id -> id?.let { Graves.rememberMine(it, game.store) } }
    }

    /** Recent deaths worldwide become the graves a run can find. Names with a bad word are left out. */
    fun loadGraves(game: GameModel) = game.cloud.query("deaths", "timestamp", limit = 60) { docs ->
        docs ?: return@query
        Graves.savePool(docs.mapNotNull { (id, x) ->
            val name = x["name"] as? String ?: ""
            val killedBy = x["killedBy"] as? String ?: "unknown causes"
            if (name.isEmpty() || name == "Unknown" || GlobalChat.hasBadWord(name) || GlobalChat.hasBadWord(killedBy)) null
            else Graves.Grave(id, name.take(40), x["cls"] as? String ?: "Warrior", x["dungeon"] as? String ?: "",
                killedBy.take(80), num(x["floor"])?.toInt() ?: 1)
        }, game.store)
    }

    /** A gift left at another player's grave. */
    fun sendGraveGift(game: GameModel, g: Graves.Gift) {
        val data = mutableMapOf<String, Any?>("graveId" to g.graveId, "from" to g.from.take(40), "gold" to g.gold,
            "coins" to g.coins, "timestamp" to System.currentTimeMillis())
        g.item?.let { data["item"] = GameJson.encodeToString(Item.serializer(), it) }
        game.cloud.add("graveGifts", data)
    }

    /** Gifts left at this device's graves since last time, checked and capped by Graves.receive. */
    fun collectGraveGifts(game: GameModel) {
        val mine = Graves.mine(game.store)
        if (mine.isEmpty()) return
        // Firestore's "in" takes at most 30 values: the newest graves.
        game.cloud.query("graveGifts", limit = 100, whereIn = "graveId" to mine.takeLast(30)) { docs ->
            val gifts = docs?.mapNotNull { (id, x) ->
                val grave = x["graveId"] as? String ?: return@mapNotNull null
                val from = (x["from"] as? String ?: "").let { if (GlobalChat.hasBadWord(it)) "" else it }
                val item = (x["item"] as? String)?.let { runCatching { GameJson.decodeFromString(Item.serializer(), it) }.getOrNull() }
                id to Graves.Gift(grave, from, num(x["gold"])?.toInt() ?: 0, num(x["coins"])?.toInt() ?: 0, item)
            } ?: return@query
            val lines = Graves.receive(gifts, game.store, game.wallet)
            if (lines.isEmpty()) return@query
            game.refresh()
            game.graveGiftNotes = game.graveGiftNotes + lines
        }
    }

    /** A season's scores: the top [limit], or all of them. */
    fun scores(game: GameModel, season: String, limit: Long? = 10, done: (List<Entry>?) -> Unit) =
        game.cloud.query("tournament/$season/scores", if (limit != null) "score" else null, limit = limit) { docs ->
            done(docs?.map { (id, x) ->
                var name = x["email"] as? String ?: "Anonymous"
                if ("@" in name) name = fallbackName(name, (x["uid"] as? String) ?: id)
                Entry(x["uid"] as? String ?: id, name, num(x["score"])?.toInt() ?: 0)
            })
        }

    /** Everyone's World Boss damage in a season, added up. Null when offline. */
    fun seasonTotal(game: GameModel, season: String, done: (Int?) -> Unit) =
        scores(game, season, null) { list -> done(list?.sumOf { it.score }) }
}
