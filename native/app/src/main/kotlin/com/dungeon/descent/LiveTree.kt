package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.ValueEventListener

/**
 * The shared Realtime Database, by path ("pvp_rooms/AB12"), the way the
 * iPhone and web versions use it. Tests use one in memory, so two players
 * can play each other inside one test.
 */
interface LiveTree {
    /** What's at [path] once; ok false when it couldn't be read. */
    fun read(path: String, done: (ok: Boolean, value: Any?) -> Unit)
    fun set(path: String, value: Any?, done: (ok: Boolean) -> Unit = {})
    /** updateChildValues: each key is a child path; null removes it. */
    fun update(path: String, values: Map<String, Any?>, done: (ok: Boolean) -> Unit = {})
    /** childByAutoId: a new child under [path] with a key that sorts after the ones before it. */
    fun push(path: String, value: Any?)
    fun remove(path: String) = set(path, null)
    /** Calls [onValue] now and on every change. Returns a stop. */
    fun observe(path: String, onValue: (Any?) -> Unit): () -> Unit
    /** Removed when this app loses its connection (presence). */
    fun removeOnDisconnect(path: String) {}
    /** The children of [path] whose [child] equals [value], by key; null when it couldn't be read. */
    fun query(path: String, child: String, value: String, done: (Map<String, Any?>?) -> Unit)
    /** Adds one to the number at [path], as a transaction. */
    fun increment(path: String)
    /** [change] gets what's at [path] now and returns its new value, or null to leave it; run again if someone else wrote first. */
    fun transact(path: String, change: (Any?) -> Any?)
}

/** The real one: Firebase, answering on the main thread. */
class FirebaseTree(private val game: GameModel) : LiveTree {
    private val main = Handler(Looper.getMainLooper())
    private fun ref(path: String) = Online.db(game.context)?.getReference(path)

    override fun read(path: String, done: (Boolean, Any?) -> Unit) {
        val r = ref(path) ?: return done(false, null)
        r.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) { main.post { done(true, snap.value) } }
            override fun onCancelled(error: DatabaseError) { main.post { done(false, null) } }
        })
    }

    override fun set(path: String, value: Any?, done: (Boolean) -> Unit) {
        val r = ref(path) ?: return done(false)
        r.setValue(value).addOnCompleteListener { t -> main.post { done(t.isSuccessful) } }
    }

    override fun update(path: String, values: Map<String, Any?>, done: (Boolean) -> Unit) {
        val r = ref(path) ?: return done(false)
        r.updateChildren(values).addOnCompleteListener { t -> main.post { done(t.isSuccessful) } }
    }

    override fun push(path: String, value: Any?) { ref(path)?.push()?.setValue(value) }

    override fun observe(path: String, onValue: (Any?) -> Unit): () -> Unit {
        val r = ref(path) ?: return {}
        val l = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) { main.post { onValue(snap.value) } }
            override fun onCancelled(error: DatabaseError) {}
        }
        r.addValueEventListener(l)
        return { r.removeEventListener(l) }
    }

    override fun removeOnDisconnect(path: String) { ref(path)?.onDisconnect()?.removeValue() }

    override fun query(path: String, child: String, value: String, done: (Map<String, Any?>?) -> Unit) {
        val r = ref(path) ?: return done(null)
        r.orderByChild(child).equalTo(value).addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                val out = snap.children.associate { (it.key ?: "") to it.value }
                main.post { done(out) }
            }
            override fun onCancelled(error: DatabaseError) { main.post { done(null) } }
        })
    }

    override fun increment(path: String) {
        ref(path)?.runTransaction(object : com.google.firebase.database.Transaction.Handler {
            override fun doTransaction(data: com.google.firebase.database.MutableData): com.google.firebase.database.Transaction.Result {
                data.value = ((data.value as? Number)?.toLong() ?: 0L) + 1
                return com.google.firebase.database.Transaction.success(data)
            }
            override fun onComplete(error: DatabaseError?, committed: Boolean, snap: DataSnapshot?) {}
        })
    }

    override fun transact(path: String, change: (Any?) -> Any?) {
        ref(path)?.runTransaction(object : com.google.firebase.database.Transaction.Handler {
            override fun doTransaction(data: com.google.firebase.database.MutableData): com.google.firebase.database.Transaction.Result {
                // Nothing cached yet: send it unchanged, and Firebase runs this again with the server's copy.
                val out = change(data.value) ?: return com.google.firebase.database.Transaction.success(data)
                data.value = out
                return com.google.firebase.database.Transaction.success(data)
            }
            override fun onComplete(error: DatabaseError?, committed: Boolean, snap: DataSnapshot?) {}
        })
    }
}

/** The database's values, read the way Firebase gives them (Long numbers, maps, lists). */
@Suppress("UNCHECKED_CAST")
object Live {
    fun map(v: Any?) = v as? Map<String, Any?>
    fun int(v: Any?, default: Int = 0) = (v as? Number)?.toInt() ?: default
    fun str(v: Any?) = v as? String
    fun bool(v: Any?) = v as? Boolean ?: false
    /** A list written by any client: an array, or a map with number keys. */
    fun lines(v: Any?): List<String> = when (v) {
        is List<*> -> v.filterIsInstance<String>()
        is Map<*, *> -> v.keys.mapNotNull { it as? String }.sortedBy { it.toIntOrNull() ?: 0 }.mapNotNull { v[it] as? String }
        else -> emptyList()
    }
}
