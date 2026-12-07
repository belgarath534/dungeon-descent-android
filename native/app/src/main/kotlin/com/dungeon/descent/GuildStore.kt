package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.CommunityEnemies
import com.dungeon.descent.core.GameStore
import com.dungeon.descent.core.Guilds
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions

/** A guild, its chat and its boss hits, wherever they're kept (Firestore; tests keep them in memory). */
interface GuildBackend {
    /** Every guild (id → fields), or null when it couldn't be reached. */
    fun all(done: (Map<String, Map<String, Any?>>?) -> Unit)
    /** The guild [uid] is a member of: (reached, its id and fields). */
    fun mine(uid: String, done: (ok: Boolean, guild: Pair<String, Map<String, Any?>>?) -> Unit)
    fun nameTaken(key: String, done: (Boolean?) -> Unit)
    /** The guild and its reserved name, together; its new id, or null. */
    fun create(key: String, uid: String, fields: Map<String, Any?>, done: (String?) -> Unit)
    /** Sets a member's name, or removes them when [name] is null. */
    fun setMember(gid: String, uid: String, name: String?, done: (Boolean) -> Unit)
    fun update(gid: String, fields: Map<String, Any?>, done: (Boolean) -> Unit)
    fun disband(gid: String, key: String, done: (Boolean) -> Unit)
    /** The last 60 messages (id → fields), now and on every change. Returns a stop. */
    fun chat(gid: String, onList: (List<Pair<String, Map<String, Any?>>>) -> Unit): () -> Unit
    fun send(gid: String, fields: Map<String, Any?>, done: (Boolean) -> Unit)
    fun deleteMessage(gid: String, id: String)
    /** A week's hits: account → (name, damage), or null. */
    fun hits(gid: String, week: String, done: (Map<String, Pair<String, Int>>?) -> Unit)
    fun addHit(gid: String, week: String, uid: String, name: String, damage: Int, done: () -> Unit)
}

class FirestoreGuilds(private val game: GameModel) : GuildBackend {
    private val main = Handler(Looper.getMainLooper())
    private val db get() = Online.db(game.context)?.let { FirebaseFirestore.getInstance(it.app, "dungeon-descent") }
    private val col get() = db?.collection("guilds")

    override fun all(done: (Map<String, Map<String, Any?>>?) -> Unit) {
        val c = col ?: return done(null)
        c.limit(300).get().addOnSuccessListener { s -> done(s.documents.associate { it.id to (it.data ?: emptyMap()) }) }.addOnFailureListener { done(null) }
    }

    override fun mine(uid: String, done: (Boolean, Pair<String, Map<String, Any?>>?) -> Unit) {
        val c = col ?: return done(false, null)
        c.whereGreaterThan(FieldPath.of("members", uid), "").limit(1).get()
            .addOnSuccessListener { s -> done(true, s.documents.firstOrNull()?.let { it.id to (it.data ?: emptyMap()) }) }
            .addOnFailureListener { done(false, null) }
    }

    override fun nameTaken(key: String, done: (Boolean?) -> Unit) {
        val d = db ?: return done(null)
        d.collection("guildNames").document(key).get().addOnSuccessListener { done(it.exists()) }.addOnFailureListener { done(null) }
    }

    override fun create(key: String, uid: String, fields: Map<String, Any?>, done: (String?) -> Unit) {
        val d = db ?: return done(null)
        val ref = d.collection("guilds").document()
        d.batch().set(d.collection("guildNames").document(key), mapOf("gid" to ref.id, "uid" to uid)).set(ref, fields)
            .commit().addOnCompleteListener { done(if (it.isSuccessful) ref.id else null) }
    }

    override fun setMember(gid: String, uid: String, name: String?, done: (Boolean) -> Unit) {
        val c = col ?: return done(false)
        c.document(gid).update(FieldPath.of("members", uid), name ?: FieldValue.delete()).addOnCompleteListener { done(it.isSuccessful) }
    }

    override fun update(gid: String, fields: Map<String, Any?>, done: (Boolean) -> Unit) {
        val c = col ?: return done(false)
        c.document(gid).update(fields).addOnCompleteListener { done(it.isSuccessful) }
    }

    override fun disband(gid: String, key: String, done: (Boolean) -> Unit) {
        val d = db ?: return done(false)
        d.batch().delete(d.collection("guildNames").document(key)).delete(d.collection("guilds").document(gid))
            .commit().addOnCompleteListener { done(it.isSuccessful) }
    }

    override fun chat(gid: String, onList: (List<Pair<String, Map<String, Any?>>>) -> Unit): () -> Unit {
        val c = col ?: return {}
        val l: ListenerRegistration = c.document(gid).collection("chat").orderBy("timestamp").limitToLast(60)
            .addSnapshotListener { s, _ -> s?.let { snap -> main.post { onList(snap.documents.map { it.id to (it.data ?: emptyMap()) }) } } }
        return { l.remove() }
    }

    override fun send(gid: String, fields: Map<String, Any?>, done: (Boolean) -> Unit) {
        val c = col ?: return done(false)
        c.document(gid).collection("chat").add(fields).addOnCompleteListener { done(it.isSuccessful) }
    }

    override fun deleteMessage(gid: String, id: String) { col?.document(gid)?.collection("chat")?.document(id)?.delete() }

    private fun hitsRef(gid: String, week: String) = col?.document(gid)?.collection("boss")?.document(week)?.collection("hits")

    override fun hits(gid: String, week: String, done: (Map<String, Pair<String, Int>>?) -> Unit) {
        val h = hitsRef(gid, week) ?: return done(null)
        h.get().addOnSuccessListener { s ->
            done(s.documents.associate { it.id to ((it.getString("name") ?: "Unknown") to ((it.get("damage") as? Number)?.toInt() ?: 0)) })
        }.addOnFailureListener { done(null) }
    }

    override fun addHit(gid: String, week: String, uid: String, name: String, damage: Int, done: () -> Unit) {
        val h = hitsRef(gid, week) ?: return done()
        val ref = col!!.document(gid)
        h.document(uid).set(mapOf("damage" to FieldValue.increment(damage.toLong()), "name" to name, "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
        ref.get().addOnCompleteListener { t ->
            val same = t.result?.getString("week") == week
            (if (same) ref.update("weekDamage", FieldValue.increment(damage.toLong())) else ref.update(mapOf("week" to week, "weekDamage" to damage)))
                .addOnCompleteListener { done() }
        }
    }
}

/**
 * 12.2 Guilds online (GuildStore.swift): the "guilds" collection, the same as
 * the iPhone version's. A guild is one document: its name, description,
 * leader, members (account → name, up to 20) and this week's Guild Boss
 * damage. Its chat and each member's boss damage are under it. Guilds need
 * an account, so the database rules know who's who.
 */
object GuildStore {
    data class Guild(val id: String, val name: String, val desc: String, val leader: String, val leaderName: String,
                     val members: Map<String, String>, val week: String, val weekDamage: Int) {
        /** This week's damage, for the rankings (0 when it's from an older week). */
        val thisWeek get() = if (week == Guilds.week().key) weekDamage else 0
        /** Members by name, the leader first. */
        val roster get() = members.entries.map { it.key to it.value }
            .sortedWith(compareBy<Pair<String, String>> { it.first != leader }.thenBy { it.second.lowercase() })
    }
    data class Message(val id: String, val uid: String, val username: String, val message: String, val timestamp: Double)
    data class Hit(val uid: String, val name: String, val damage: Int)

    var mine by mutableStateOf<Guild?>(null); private set
    var checked by mutableStateOf(false); private set
    var all by mutableStateOf<List<Guild>>(emptyList()); private set
    var chat by mutableStateOf<List<Message>>(emptyList()); private set
    var hits by mutableStateOf<List<Hit>>(emptyList()); private set
    var bossTotal by mutableStateOf<Int?>(null); private set

    /** The account's id; tests set their own. */
    var uid: () -> String? = { Account.user?.uid }
    val signedIn get() = uid() != null
    val isLeader get() = mine != null && mine?.leader == uid()

    private var stopChat: (() -> Unit)? = null
    private val seen = mutableSetOf<String>()
    private var firstChat = true

    /** The name members see: your chat username, else your account's, else "Adventurer". */
    fun myName(store: GameStore): String =
        listOf(store.getItem("dd_chat_username"), store.getItem("dd_username")).mapNotNull { it?.trim() }.firstOrNull { it.isNotEmpty() }?.take(20) ?: "Adventurer"

    @Suppress("UNCHECKED_CAST")
    fun decode(id: String, v: Map<String, Any?>): Guild? {
        val name = v["name"] as? String ?: return null
        val leader = v["leader"] as? String ?: return null
        val members = (v["members"] as? Map<String, Any?>).orEmpty().mapNotNull { (k, n) -> (n as? String)?.let { k to it } }.toMap()
        return Guild(id, name, v["desc"] as? String ?: "", leader, v["leaderName"] as? String ?: "", members,
            v["week"] as? String ?: "", (v["weekDamage"] as? Number)?.toInt() ?: 0)
    }

    // Finding guilds

    fun loadMine(game: GameModel, done: () -> Unit = {}) {
        val id = uid() ?: run { mine = null; checked = true; done(); return }
        game.guilds.mine(id) { ok, g ->
            if (ok) mine = g?.let { decode(it.first, it.second) }
            checked = true
            done()
        }
    }

    /** Every guild, the strongest this week first. False when it couldn't be reached. */
    fun loadAll(game: GameModel, done: (Boolean) -> Unit) = game.guilds.all { found ->
        if (found == null) return@all done(false)
        all = found.mapNotNull { (id, v) -> decode(id, v) }.sortedWith(compareByDescending<Guild> { it.thisWeek }
            .thenByDescending { it.members.size }.thenBy { it.name.lowercase() })
        done(true)
    }

    // Joining, leaving, leading. Each calls back with a problem to read, or null.

    private const val SIGN_IN = "Sign in first (Settings, Account). Guilds need an account."

    fun create(game: GameModel, rawName: String, rawDesc: String, done: (String?) -> Unit) {
        val id = uid() ?: return done(SIGN_IN)
        val name = rawName.trim()
        val desc = rawDesc.trim()
        (Guilds.nameProblem(name) ?: Guilds.descProblem(desc))?.let { return done(it) }
        loadMine(game) {
            if (mine != null) return@loadMine done("You're already in a guild. Leave it first.")
            val key = Guilds.key(name)
            game.guilds.nameTaken(key) { taken ->
                if (taken == true) return@nameTaken done("A guild called $name already exists. Choose another name.")
                val me = myName(game.store)
                val week = Guilds.week().key
                game.guilds.create(key, id, mapOf("name" to name, "nameKey" to key, "desc" to desc, "leader" to id, "leaderName" to me,
                    "members" to mapOf(id to me), "createdAt" to System.currentTimeMillis(), "week" to week, "weekDamage" to 0)) { gid ->
                    if (gid == null) return@create done("Couldn't create the guild. The name may have just been taken, or you're offline. Try again.")
                    mine = Guild(gid, name, desc, id, me, mapOf(id to me), week, 0)
                    done(null)
                }
            }
        }
    }

    fun join(game: GameModel, g: Guild, done: (String?) -> Unit) {
        val id = uid() ?: return done(SIGN_IN)
        loadMine(game) {
            if (mine != null) return@loadMine done("You're already in a guild. Leave it first.")
            if (g.members.size >= Guilds.maxMembers) return@loadMine done("${g.name} is full: ${Guilds.maxMembers} members.")
            game.guilds.setMember(g.id, id, myName(game.store)) { ok ->
                if (!ok) return@setMember done("Couldn't join ${g.name}. It may have just filled up, or you're offline.")
                loadMine(game) { done(null) }
            }
        }
    }

    /** A leader hands the guild to someone first, or, alone, disbands it. */
    fun leave(game: GameModel, done: (String?) -> Unit) {
        val id = uid() ?: return done(null)
        val g = mine ?: return done(null)
        if (g.leader == id) {
            if (g.members.size > 1) return done("You lead ${g.name}. Make another member the leader first, or disband the guild.")
            return disband(game, null, done)
        }
        game.guilds.setMember(g.id, id, null) { ok ->
            if (!ok) return@setMember done("Couldn't leave the guild. Check your connection.")
            closeChat(); mine = null; done(null)
        }
    }

    fun remove(game: GameModel, member: String, done: (String?) -> Unit) {
        val g = mine ?: return done(null)
        if (!isLeader || member == uid()) return done(null)
        game.guilds.setMember(g.id, member, null) { ok ->
            if (!ok) return@setMember done("Couldn't remove them. Check your connection.")
            mine = g.copy(members = g.members - member); done(null)
        }
    }

    fun makeLeader(game: GameModel, member: String, done: (String?) -> Unit) {
        val g = mine ?: return done(null)
        val name = g.members[member] ?: return done(null)
        if (!isLeader) return done(null)
        game.guilds.update(g.id, mapOf("leader" to member, "leaderName" to name)) { ok ->
            if (!ok) return@update done("Couldn't change the leader. Check your connection.")
            mine = g.copy(leader = member, leaderName = name); done(null)
        }
    }

    fun setDesc(game: GameModel, raw: String, done: (String?) -> Unit) {
        val g = mine ?: return done(null)
        if (!isLeader) return done(null)
        val desc = raw.trim()
        Guilds.descProblem(desc)?.let { return done(it) }
        game.guilds.update(g.id, mapOf("desc" to desc)) { ok ->
            if (!ok) return@update done("Couldn't save it. Check your connection.")
            mine = g.copy(desc = desc); done(null)
        }
    }

    /** The leader ends the guild (the developer can end any, for moderation). */
    fun disband(game: GameModel, target: Guild?, done: (String?) -> Unit) {
        val g = target ?: mine ?: return done(null)
        game.guilds.disband(g.id, Guilds.key(g.name)) { ok ->
            if (!ok) return@disband done("Couldn't disband the guild. Check your connection.")
            if (g.id == mine?.id) { closeChat(); mine = null }
            all = all.filter { it.id != g.id }
            done(null)
        }
    }

    // Guild chat

    fun openChat(game: GameModel) {
        val g = mine ?: return
        if (stopChat != null) return
        firstChat = true
        val blocks = GlobalChat(game.store, game.chatBackend)
        stopChat = game.guilds.chat(g.id) { list ->
            val msgs = list.map { (id, v) -> Message(id, v["uid"] as? String ?: "", v["username"] as? String ?: "Unknown",
                v["message"] as? String ?: "", (v["timestamp"] as? Number)?.toDouble() ?: 0.0) }
            val me = uid()
            val shown = msgs.filter { !blocks.isBlocked(it.username) }
            if (!firstChat) for (m in shown) if (m.id !in seen && m.uid != me) Speech.announce("Guild. ${m.username} said ${m.message}")
            firstChat = false
            seen += msgs.map { it.id }
            chat = shown
        }
    }

    fun closeChat() {
        stopChat?.invoke()
        stopChat = null
        chat = emptyList()
        seen.clear()
    }

    fun send(game: GameModel, raw: String): String? {
        val text = raw.trim()
        val id = uid()
        val g = mine
        if (id == null || g == null) return "Join a guild first."
        if (text.isEmpty()) return "Please type a message first."
        if (text.length > 200) return "Message too long. Maximum 200 characters."
        if (CommunityEnemies.hasBadWord(text)) return "Your message contains inappropriate content and was not sent."
        game.guilds.send(g.id, mapOf("uid" to id, "username" to myName(game.store), "message" to text, "timestamp" to System.currentTimeMillis())) { ok ->
            if (!ok) Speech.announce("Failed to send message. Check your connection.")
        }
        return null
    }

    /** Your own message, or any message for the leader. */
    fun canDelete(m: Message) = m.uid == uid() || isLeader

    fun delete(game: GameModel, m: Message) { mine?.let { game.guilds.deleteMessage(it.id, m.id) } }

    // The Guild Boss

    fun loadBoss(game: GameModel, week: Guilds.Week, done: () -> Unit = {}) {
        val g = mine ?: run { bossTotal = null; done(); return }
        game.guilds.hits(g.id, week.key) { found ->
            if (found == null) { bossTotal = null; done(); return@hits }
            hits = found.map { (u, nd) -> Hit(u, nd.first, nd.second) }.sortedByDescending { it.damage }
            bossTotal = hits.sumOf { it.damage }
            done()
        }
    }

    /** Another week's total (for last week's reward). */
    fun total(game: GameModel, week: Guilds.Week, done: (Int?) -> Unit) {
        val g = mine ?: return done(null)
        game.guilds.hits(g.id, week.key) { found -> done(found?.values?.sumOf { it.second }) }
    }

    /** Sends one strike's damage: your share, and the guild's total for the rankings. */
    fun record(game: GameModel, damage: Int, week: Guilds.Week, done: () -> Unit = {}) {
        val id = uid() ?: return done()
        val g = mine ?: return done()
        bossTotal = (bossTotal ?: 0) + damage
        game.guilds.addHit(g.id, week.key, id, myName(game.store), damage, done)
    }

    // Reports

    fun report(g: Guild, reason: String, reporter: String?) =
        GlobalChat.sendReport("guild", g.id, g.leaderName, "${g.name}: ${g.desc}", reason, reporter)

    fun report(m: Message, reason: String, reporter: String?) {
        chat = chat.filter { it.id != m.id }
        GlobalChat.sendReport("guild message", m.id, m.username, m.message.take(300), reason, reporter)
    }

    /** For tests. */
    fun reset() { closeChat(); mine = null; checked = false; all = emptyList(); hits = emptyList(); bossTotal = null; uid = { Account.user?.uid } }
}
