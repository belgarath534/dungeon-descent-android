package com.dungeon.descent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.GameStore
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.ValueEventListener
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import kotlin.concurrent.thread

/** Where chat messages come from and go: Firebase in the app, a list in tests. */
interface ChatBackend {
    /** Calls [onList] with the last 50, now and on every change; returns a stop. */
    fun listen(onList: (List<GlobalChat.Message>) -> Unit, onError: () -> Unit): () -> Unit
    fun post(fields: Map<String, Any>, onError: () -> Unit)
}

/** "global_chat" in the Realtime Database. */
class FirebaseChat(private val game: GameModel) : ChatBackend {
    private val ref get() = Online.db(game.context)?.getReference("global_chat")

    override fun listen(onList: (List<GlobalChat.Message>) -> Unit, onError: () -> Unit): () -> Unit {
        val r = ref ?: run { onError(); return {} }
        val q = r.orderByChild("timestamp").limitToLast(50)
        val l = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                onList(snap.children.mapNotNull { c ->
                    GlobalChat.Message(
                        c.key ?: return@mapNotNull null,
                        c.child("username").getValue(String::class.java) ?: "Unknown",
                        c.child("message").getValue(String::class.java) ?: "",
                        (c.child("timestamp").value as? Number)?.toDouble() ?: 0.0,
                        c.child("system").getValue(Boolean::class.java) ?: false,
                    )
                })
            }
            override fun onCancelled(error: DatabaseError) = onError()
        }
        q.addValueEventListener(l)
        return { q.removeEventListener(l) }
    }

    override fun post(fields: Map<String, Any>, onError: () -> Unit) {
        val r = ref ?: run { onError(); return }
        r.push().setValue(fields) { e, _ -> if (e != null) onError() }
    }
}

/**
 * GLOBAL CHAT (GlobalChat.swift): the same room as the iPhone and web
 * players. Every message from someone else has Report and Block.
 */
class GlobalChat(private val store: GameStore, private val backend: ChatBackend) {
    data class Message(val id: String, val username: String, val message: String, val timestamp: Double, val system: Boolean)

    var messages by mutableStateOf(listOf<Message>()); private set
    var status by mutableStateOf("Loading messages..."); private set
    /** Bumped by changes the screen should redraw for (username, blocks, terms). */
    var version by mutableStateOf(0); private set

    private var all = listOf<Message>()
    private val seen = mutableSetOf<String>()
    private var firstLoad = true
    private var stop: (() -> Unit)? = null

    val username: String? get() = store.getItem("dd_chat_username")?.takeIf { it.isNotEmpty() }

    /** chatSetUsername: a problem to read out, or null when it was saved. */
    fun setUsername(raw: String): String? {
        val name = raw.trim()
        if (name.length < 2) return "Username must be at least 2 characters."
        if (name.length > 20) return "Username too long. Max 20 characters."
        if (hasBadWord(name)) return "That username is not allowed. Please choose another."
        store.setItem("dd_chat_username", name)
        version++
        Speech.announce("Username set to $name. You can now chat.")
        return null
    }

    private fun list(key: String): List<String> = try {
        store.getItem(key)?.let { Json.parseToJsonElement(it).jsonArray.map { e -> e.jsonPrimitive.content } } ?: emptyList()
    } catch (_: Exception) { emptyList() }

    private fun setList(key: String, v: List<String>) = store.setItem(key, JsonArray(v.map(::JsonPrimitive)).toString())

    fun isBlocked(name: String) = name.trim().lowercase() in list("dd_blocked_players")

    fun block(name: String) {
        val key = name.trim().lowercase()
        val l = list("dd_blocked_players")
        if (key !in l) setList("dd_blocked_players", l + key)
        refilter()
        Speech.announce("$name is blocked. You will not see their messages or enemies anymore.")
    }

    fun unblockAll() {
        setList("dd_blocked_players", emptyList())
        setList("dd_hidden_content", emptyList())
        refilter()
        Speech.announce("Everyone is unblocked, and hidden messages and enemies are shown again.")
    }

    val blockedCount get() = list("dd_blocked_players").size

    private fun hide(id: String) {
        val l = list("dd_hidden_content")
        if (id !in l) setList("dd_hidden_content", (l + id).takeLast(500))
    }

    /** The one-time Terms of Service agreement before posting. */
    val agreed get() = store.getItem("dd_ugc_terms_ok") == "1"

    fun agree() {
        store.setItem("dd_ugc_terms_ok", "1")
        version++
        Speech.announce("Thank you. You agreed to the Terms of Service.")
    }

    /** chatLoadMessages: the last 50, updated live. */
    fun open() {
        if (stop != null) return
        status = "Loading messages..."
        firstLoad = true
        stop = backend.listen(::received) { status = "Could not load messages. Check your connection." }
    }

    fun close() { stop?.invoke(); stop = null }

    private fun received(list: List<Message>) {
        all = list
        val me = username
        // New messages from others are read out, like the web version's live region.
        if (!firstLoad) for (m in list) if (m.id !in seen && m.username != me && !isBlocked(m.username))
            Speech.announce("${m.username} said ${m.message}")
        firstLoad = false
        seen += list.map { it.id }
        refilter()
    }

    private fun refilter() {
        val hidden = list("dd_hidden_content").toSet()
        messages = all.filter { !isBlocked(it.username) && it.id !in hidden }
        status = if (messages.isEmpty()) "No messages yet. Be the first to say something!" else ""
        version++
    }

    /** chatSend: a problem to read out, or null when it was sent. */
    fun send(raw: String): String? {
        val text = raw.trim()
        val name = username ?: return "Please set a username first."
        if (text.isEmpty()) return "Please type a message first."
        if (text.length > 200) return "Message too long. Maximum 200 characters."
        if (hasBadWord(text)) return "Your message contains inappropriate content and was not sent."
        backend.post(mapOf("username" to name, "message" to text, "timestamp" to System.currentTimeMillis())) {
            Speech.announce("Failed to send message. Check your connection.")
        }
        return null
    }

    /** ugcReport: hidden here right away, and sent to the developer. */
    fun report(m: Message, reason: String) {
        hide(m.id)
        refilter()
        sendReport("message", m.id, m.username, m.message.take(300), reason, username)
    }

    companion object {
        val badWords = listOf("fuck", "shit", "ass", "bitch", "cunt", "dick", "cock", "pussy", "nigger", "nigga", "faggot", "fag",
            "retard", "whore", "slut", "bastard", "piss", "asshole", "motherfucker", "bullshit")

        /** Whole words only, so "class" and "assassin" are fine. */
        fun hasBadWord(text: String) =
            text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).any { it in badWords }

        /** Turn off in tests: no report leaves the machine. */
        var reportsEnabled = Online.enabled

        /** ugcReport's message to the developer, read out when it's sent (or not). */
        fun sendReport(kind: String, id: String, author: String, content: String, reason: String, reporter: String?) {
            if (!reportsEnabled) return
            val body = kotlinx.serialization.json.JsonObject(mapOf(
                "type" to "Content report: $kind",
                "message" to "REPORTED ${kind.uppercase()}\nAuthor: $author\nContent: $content\nID: $id\nReason: ${reason.ifEmpty { "not given" }}\nReported by: ${reporter ?: "no chat username"}\nTime: ${Instant.now()}",
                "email" to "no-reply@dungen-descent.org",
                "platform" to "android-native",
                "gameVersion" to BuildConfig.VERSION_NAME,
            ).mapValues { JsonPrimitive(it.value) }).toString()
            thread {
                val ok = try {
                    val c = URL("https://formspree.io/f/mkjnkenn").openConnection() as HttpURLConnection
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.setRequestProperty("Accept", "application/json")
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toByteArray()) }
                    c.responseCode < 300
                } catch (_: Exception) { false }
                val said = if (ok) "Report sent. Thank you. The developer reviews reports within 24 hours. It is hidden for you now."
                    else "The report could not be sent. Check your connection. It is hidden for you now."
                android.os.Handler(android.os.Looper.getMainLooper()).post { Speech.announce(said) }
            }
        }

        /** chatFormatTime */
        fun ago(ts: Double): String {
            val s = ((System.currentTimeMillis() - ts) / 1000).toInt()
            return when {
                s < 60 -> "just now"
                s < 3600 -> "${s / 60}m ago"
                s < 86400 -> "${s / 3600}h ago"
                else -> "${s / 86400}d ago"
            }
        }
    }
}
