package com.dungeon.descent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.FriendGifts
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date

/**
 * 12.8 FRIENDS (AccountFriends.swift): friends from Dungeon Descent accounts,
 * found by username; who's online ("presence/{uid}", stamped every two
 * minutes); and gifts (FriendGifts), five a day, waiting in "friendGifts"
 * until the friend opens them. The same collections and server rules as the
 * iPhone and the website, so all three are friends with each other.
 */
object Friends {
    data class Friend(val id: String, val name: String, val lastSeen: Long = 0, val off: Boolean = true, val activity: String = "") {
        val online get() = !off && System.currentTimeMillis() - lastSeen < 300_000
    }
    data class Request(val id: String, val from: String, val to: String, val fromName: String, val toName: String)
    data class Waiting(val id: String, val gift: FriendGifts.Gift)
    data class Profile(val about: String = "", val favoriteClass: String = "", val inChat: Boolean = false)

    var uid by mutableStateOf<String?>(null); private set
    var friends by mutableStateOf(listOf<Friend>()); private set
    var incoming by mutableStateOf(listOf<Request>()); private set
    var outgoing by mutableStateOf(listOf<Request>()); private set
    var waiting by mutableStateOf(listOf<Waiting>()); private set
    var online by mutableStateOf(listOf<Friend>()); private set
    var onlineLoaded by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf("")

    private var game: GameModel? = null
    private val listeners = mutableListOf<ListenerRegistration>()
    private val presenceListeners = mutableMapOf<String, ListenerRegistration>()
    private var activity = "in the menus"
    private val announcedGifts = mutableSetOf<String>()
    private val announcedRequests = mutableSetOf<String>()
    private val outgoingAccepted = mutableSetOf<String>()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val beatLoop = object : Runnable { override fun run() { beat(); main.postDelayed(this, 120_000) } }

    private val db: FirebaseFirestore? get() = game?.let { g -> Online.db(g.context)?.let { FirebaseFirestore.getInstance(it.app, "dungeon-descent") } }
    private val myName get() = Account.displayName.take(40)

    /** Called whenever the account changes. */
    fun signedIn(id: String?, game: GameModel) {
        this.game = game
        if (id == uid) return
        stop()
        uid = id
        val me = id ?: return
        val d = db ?: return
        main.post(beatLoop)
        listeners += d.collection("friendships").whereArrayContains("members", me).addSnapshotListener { s, _ ->
            gotFriendships(s?.documents?.map { it.id to (it.data ?: emptyMap()) } ?: emptyList(), me)
        }
        listeners += d.collection("friendRequests").whereEqualTo("to", me).addSnapshotListener { s, _ ->
            gotRequests(s?.documents?.map { it.id to (it.data ?: emptyMap()) } ?: emptyList(), true)
        }
        listeners += d.collection("friendRequests").whereEqualTo("from", me).addSnapshotListener { s, _ ->
            gotRequests(s?.documents?.map { it.id to (it.data ?: emptyMap()) } ?: emptyList(), false)
        }
        listeners += d.collection("friendGifts").whereEqualTo("to", me).whereEqualTo("claimed", false).addSnapshotListener { s, _ ->
            gotGifts(s?.documents?.map { it.id to (it.data ?: emptyMap()) } ?: emptyList())
        }
    }

    private fun stop() {
        uid?.let { me -> db?.collection("presence")?.document(me)?.set(mapOf("n" to myName, "a" to "", "t" to FieldValue.serverTimestamp(), "off" to true)) }
        listeners.forEach { it.remove() }; listeners.clear()
        presenceListeners.values.forEach { it.remove() }; presenceListeners.clear()
        main.removeCallbacks(beatLoop)
        friends = emptyList(); online = emptyList(); onlineLoaded = false
        incoming = emptyList(); outgoing = emptyList(); waiting = emptyList()
    }

    // Who's online

    fun beat(off: Boolean = false) {
        val me = uid ?: return
        db?.collection("presence")?.document(me)?.set(mapOf(
            "n" to myName, "a" to if (off) "" else activity.take(60), "t" to FieldValue.serverTimestamp(), "off" to off))
    }

    fun doing(what: String) {
        if (what == activity) return
        activity = what
        beat()
    }

    fun wentToBackground() = beat(off = true)
    fun cameBack() = beat()

    private fun millis(v: Any?) = (v as? Timestamp)?.toDate()?.time ?: 0L

    private fun watchPresence(id: String) {
        if (presenceListeners.containsKey(id)) return
        val d = db ?: return
        presenceListeners[id] = d.collection("presence").document(id).addSnapshotListener { s, _ ->
            val x = s?.data ?: emptyMap()
            friends = friends.map { f ->
                if (f.id != id) f else f.copy(lastSeen = millis(x["t"]), off = x["off"] as? Boolean ?: true, activity = (x["a"] as? String ?: "").take(60))
            }
        }
    }

    private fun gotFriendships(docs: List<Pair<String, Map<String, Any?>>>, me: String) {
        val out = mutableListOf<Friend>()
        for ((_, d) in docs) {
            val other = (d["members"] as? List<*>)?.filterIsInstance<String>()?.firstOrNull { it != me } ?: continue
            val name = ((d["names"] as? Map<*, *>)?.get(other) as? String ?: "Friend").take(40)
            out += friends.firstOrNull { it.id == other } ?: Friend(other, name)
        }
        (friends.map { it.id }.toSet() - out.map { it.id }.toSet()).forEach { presenceListeners.remove(it)?.remove() }
        val fresh = out.filter { f -> friends.none { it.id == f.id } }
        friends = out.sortedBy { it.name.lowercase() }
        out.forEach { watchPresence(it.id) }
        for (f in fresh) if (outgoingAccepted.remove(f.id)) Speech.announce("${f.name} accepted your friend request.")
    }

    private fun gotRequests(docs: List<Pair<String, Map<String, Any?>>>, isIncoming: Boolean) {
        val list = docs.mapNotNull { (id, d) ->
            val from = d["from"] as? String ?: return@mapNotNull null
            val to = d["to"] as? String ?: return@mapNotNull null
            Request(id, from, to, (d["fromName"] as? String ?: "Someone").take(40), (d["toName"] as? String ?: "Someone").take(40))
        }
        if (isIncoming) {
            val blocked = blockedIds
            incoming = list.filter { it.from !in blocked }
            for (r in incoming) if (announcedRequests.add(r.id)) {
                Sfx.named("sfx-confirm")
                Speech.announce("${r.fromName} sent you a friend request. Open Friends to answer.")
            }
        } else {
            outgoingAccepted += outgoing.map { it.to }.toSet() - list.map { it.to }.toSet()
            outgoing = list
        }
    }

    private fun gotGifts(docs: List<Pair<String, Map<String, Any?>>>) {
        waiting = docs.mapNotNull { (id, d) -> FriendGifts.Gift.decode(d["gift"] as? String)?.let { Waiting(id, it) } }
        val fresh = waiting.filter { it.id !in announcedGifts }
        if (fresh.isEmpty()) return
        fresh.forEach { announcedGifts += it.id }
        Sfx.named("sfx-ach-silver")
        Speech.announce(if (fresh.size == 1) "${fresh[0].gift.from} sent you a gift. Open Friends to open it."
            else "You have ${waiting.size} gifts from friends. Open Friends to open them.")
    }

    fun isFriend(id: String) = friends.any { it.id == id }
    fun asked(id: String) = outgoing.any { it.to == id }

    /** Everyone who stamped their presence in the last five minutes. */
    fun loadOnline(done: () -> Unit = {}) {
        val me = uid ?: return done()
        val d = db ?: run { onlineLoaded = true; return done() }
        d.collection("presence").whereGreaterThanOrEqualTo("t", Timestamp(Date(System.currentTimeMillis() - 300_000))).limit(100).get()
            .addOnSuccessListener { snap ->
                val blocked = blockedIds
                online = snap.documents.mapNotNull { doc ->
                    val x = doc.data ?: return@mapNotNull null
                    if (doc.id == me || doc.id in blocked || x["off"] != false) return@mapNotNull null
                    Friend(doc.id, (x["n"] as? String ?: "Player").take(40), millis(x["t"]), false, (x["a"] as? String ?: "").take(60))
                }.sortedBy { it.name.lowercase() }
                onlineLoaded = true; done()
            }
            .addOnFailureListener { onlineLoaded = true; done() }
    }

    fun profile(id: String, done: (Profile) -> Unit) {
        val d = db ?: return done(Profile())
        d.collection("chat_members").document(id).get().addOnSuccessListener { s ->
            if (!s.exists()) return@addOnSuccessListener done(Profile())
            done(Profile((s.getString("bio") ?: "").take(160), s.getString("favClass") ?: "", true))
        }.addOnFailureListener { done(Profile()) }
    }

    // Requests

    private fun request(them: String, theirName: String) {
        val me = uid ?: return
        db?.collection("friendRequests")?.document("${me}_$them")?.set(mapOf(
            "from" to me, "to" to them, "fromName" to myName, "toName" to theirName.take(40), "t" to FieldValue.serverTimestamp()))
            ?.addOnSuccessListener {
                busy = false
                Sfx.named("sfx-confirm")
                say("Friend request sent to $theirName.", good = true)
                notifyChat("friend", """{"to":"$them"}""")
            }
            ?.addOnFailureListener { busy = false; say("Couldn't send the request. They may have blocked requests, or check your connection.") }
    }

    fun add(p: Friend) {
        if (uid == null) return say("Sign in to your Dungeon Descent account first.")
        if (isFriend(p.id)) return say("${p.name} is already your friend.")
        incoming.firstOrNull { it.from == p.id }?.let { return accept(it) }
        busy = true
        request(p.id, p.name)
    }

    fun add(username: String) {
        val name = username.trim()
        val me = uid ?: return say("Sign in to your Dungeon Descent account first.")
        if (name.isEmpty()) return say("Type their username.")
        if ((game?.store?.getItem("dd_username") ?: "").isEmpty()) return say("Pick a username first, in Account, so your friends can find you.")
        val d = db ?: return say("Cloud not ready. Check your connection.")
        busy = true
        d.collection("usernames").document(name.lowercase()).get().addOnSuccessListener { snap ->
            val them = snap.getString("uid")
            val theirName = snap.getString("username") ?: name
            when {
                them == null -> { busy = false; say("No player is called $name. Check the spelling.") }
                them == me -> { busy = false; say("That's you!") }
                isFriend(them) -> { busy = false; say("$theirName is already your friend.") }
                else -> incoming.firstOrNull { it.from == them }?.let { busy = false; accept(it) } ?: request(them, theirName)
            }
        }.addOnFailureListener { busy = false; say("Couldn't look them up. Check your connection.") }
    }

    fun accept(r: Request) {
        val me = uid ?: return
        val d = db ?: return
        val members = listOf(me, r.from).sorted()
        val b = d.batch()
        b.set(d.collection("friendships").document(members.joinToString("_")),
            mapOf("members" to members, "names" to mapOf(me to myName, r.from to r.fromName), "since" to FieldValue.serverTimestamp()))
        b.delete(d.collection("friendRequests").document(r.id))
        if (outgoing.any { it.to == r.from }) b.delete(d.collection("friendRequests").document("${me}_${r.from}"))
        b.commit().addOnSuccessListener {
            Sfx.named("sfx-unlock")
            say("You and ${r.fromName} are friends now.", good = true)
            notifyChat("friend", """{"to":"${r.from}"}""")
        }.addOnFailureListener { say("Couldn't accept. Check your connection.") }
    }

    fun decline(r: Request) {
        db?.collection("friendRequests")?.document(r.id)?.delete()
        say(if (r.from == uid) "Request to ${r.toName} cancelled." else "Request from ${r.fromName} declined.", good = true)
    }

    fun remove(f: Friend) {
        val me = uid ?: return
        db?.collection("friendships")?.document(listOf(me, f.id).sorted().joinToString("_"))?.delete()
            ?.addOnSuccessListener { say("${f.name} was removed from your friends.", good = true) }
            ?.addOnFailureListener { say("Couldn't remove them. Check your connection.") }
    }

    private const val blockedKey = "swift_account_friends_blocked"
    private val blockedIds: Set<String> get() = game?.store?.getItem(blockedKey)?.split(",")?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()

    fun block(id: String, name: String) {
        val me = uid ?: return
        val d = db ?: return
        game?.store?.setItem(blockedKey, (blockedIds + id).joinToString(","))
        incoming = incoming.filter { it.from != id }
        d.collection("friendBlocks").document(me).collection("blocked").document(id).set(mapOf("t" to FieldValue.serverTimestamp()))
        d.collection("friendships").document(listOf(me, id).sorted().joinToString("_")).delete()
        d.collection("friendRequests").document("${id}_$me").delete()
        Speech.announce("$name is blocked. They can't send you friend requests or gifts.")
    }

    // Gifts

    fun leftToday() = game?.let { FriendGifts.leftToday(it.store) } ?: 0

    /**
     * Takes the gift out of your save, then sends it. If the server says no
     * (a slot already used from another device), the next slot is tried; if
     * none works, the gift comes back.
     */
    fun send(raw: FriendGifts.Gift, to: Friend, done: (Boolean) -> Unit = {}) {
        val me = uid ?: return done(false)
        val g0 = game ?: return done(false)
        val d = db ?: return done(false)
        val g = raw.copy(from = myName)
        FriendGifts.problem(g, g0.store, g0.wallet)?.let { say(it); return done(false) }
        val text = g.encoded()
        if (text.length > 6000) { say("That gift is too big to send."); return done(false) }
        busy = true
        FriendGifts.take(g, g0.store, g0.wallet)
        g0.refresh()
        val day = FriendGifts.day()
        fun attempt(slot: Int) {
            if (slot > FriendGifts.perDay) {
                busy = false
                FriendGifts.refund(g, g0.store, g0.wallet)
                g0.refresh()
                say("Couldn't send the gift, so it's back with you. You may have used today's gifts on another device, or check your connection.")
                return done(false)
            }
            val id = "${me}_${day}_$slot"
            d.collection("friendGifts").document(id).set(mapOf(
                "from" to me, "to" to to.id, "fromName" to myName, "gift" to text,
                "day" to day, "n" to slot, "t" to FieldValue.serverTimestamp(), "claimed" to false))
                .addOnSuccessListener {
                    busy = false
                    if (slot != FriendGifts.sentToday(g0.store)) g0.store.setItem("swift_friend_gifts_sent", "$day:$slot")
                    notifyChat("gift", """{"id":"$id"}""")
                    Sfx.named("sfx-loot")
                    val left = leftToday()
                    say("Sent ${g.spoken} to ${to.name}. $left gift${if (left == 1) "" else "s"} left today.", good = true)
                    CloudSave.sync(g0, silent = true)
                    done(true)
                }
                .addOnFailureListener { attempt(slot + 1) }
        }
        attempt(FriendGifts.sentToday(g0.store))
    }

    /** Opens the waiting gifts: into your save first (each once), then marked claimed. */
    fun openGifts(): List<String> {
        val g0 = game ?: return emptyList()
        if (waiting.isEmpty() || CloudSave.choosing) return emptyList()
        val list = waiting
        val lines = FriendGifts.receive(list.map { it.id to it.gift }, g0.store, g0.wallet)
        g0.refresh()
        list.forEach { w -> db?.collection("friendGifts")?.document(w.id)?.update("claimed", true) }
        if (lines.isNotEmpty()) {
            Sfx.named("sfx-unlock")
            CloudSave.sync(g0, silent = true)
        }
        return lines
    }

    /** DD Chat 1.2: tells the chat server about a request or gift, so the other player gets a notification. */
    private fun notifyChat(path: String, body: String) {
        val g = game ?: return
        val app = Online.db(g.context)?.app ?: return
        FirebaseAuth.getInstance(app).currentUser?.getIdToken(false)?.addOnSuccessListener { r ->
            val token = r.token ?: return@addOnSuccessListener
            Thread {
                runCatching {
                    val c = URL("https://us-central1-dungeon-descent-fbaf2.cloudfunctions.net/chatPush/$path").openConnection() as HttpURLConnection
                    c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10_000; c.readTimeout = 10_000
                    c.setRequestProperty("Authorization", "Bearer $token")
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toByteArray()) }
                    c.responseCode
                    c.disconnect()
                }
            }.start()
        }
    }

    private fun say(text: String, good: Boolean = false) {
        message = text
        Speech.announce(text)
        if (!good) Sfx.named("sfx-error")
    }
}
