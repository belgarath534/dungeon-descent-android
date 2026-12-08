package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.GameStore
import com.dungeon.descent.core.SystemDice
import com.dungeon.descent.core.VoidReaper
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

/** One shared record in the database, changed only by transactions. A map in tests. */
interface SharedRecord {
    /** Calls [onValue] now and on every change (null: nothing there). Returns a stop. */
    fun observe(onValue: (Map<String, Any?>?) -> Unit): () -> Unit
    /** [change] gets what's there now and returns the new record, or null to change nothing. */
    fun transact(change: (Map<String, Any?>) -> Map<String, Any?>?, done: (error: Boolean, committed: Boolean, after: Map<String, Any?>?) -> Unit)
    /** Writes only if nothing is there (seeding). */
    fun seedIfEmpty(value: Map<String, Any?>)
}

@Suppress("UNCHECKED_CAST")
class FirebaseRecord(private val game: GameModel, private val path: String) : SharedRecord {
    private val ref get() = Online.db(game.context)?.getReference(path)

    override fun observe(onValue: (Map<String, Any?>?) -> Unit): () -> Unit {
        val r = ref ?: return {}
        val l = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) = onValue(snap.value as? Map<String, Any?>)
            override fun onCancelled(error: DatabaseError) {}
        }
        r.addValueEventListener(l)
        return { r.removeEventListener(l) }
    }

    override fun transact(change: (Map<String, Any?>) -> Map<String, Any?>?, done: (Boolean, Boolean, Map<String, Any?>?) -> Unit) {
        val r = ref ?: run { done(true, false, null); return }
        r.runTransaction(object : Transaction.Handler {
            override fun doTransaction(data: MutableData): Transaction.Result {
                // Nothing cached yet: send it unchanged, and Firebase runs this again with the server's copy.
                val d = data.value as? Map<String, Any?> ?: return Transaction.success(data)
                val out = change(d) ?: return Transaction.abort()
                data.value = out
                return Transaction.success(data)
            }
            override fun onComplete(error: DatabaseError?, committed: Boolean, snap: DataSnapshot?) {
                val after = snap?.value as? Map<String, Any?>
                Handler(Looper.getMainLooper()).post { done(error != null, committed, after) }
            }
        }, false)
    }

    override fun seedIfEmpty(value: Map<String, Any?>) {
        val r = ref ?: return
        r.get().addOnSuccessListener { if (it.value == null) r.setValue(value) }
    }
}

/**
 * The shared Void Reaper (VoidReaperView.swift's VoidReaperLive): every
 * player on every platform fights the same boss. Every change is a
 * transaction worked out from what's in the database at that moment, and
 * only the client whose write went in posts to the chat.
 */
object VoidReaperLive {
    var state by mutableStateOf<VoidReaper.State?>(null); private set
    private var stop: (() -> Unit)? = null
    private var record: SharedRecord? = null
    private var game: GameModel? = null
    private val dice = SystemDice()
    private var advancing = false

    val now get() = System.currentTimeMillis().toDouble()
    val platform get() = "Android ${BuildConfig.VERSION_NAME}"

    /** Everyone who struck in the cycle that fell: gold and Mystery Coins, once. */
    var onReward: ((Int, Int) -> Unit)? = null

    /** initVoidReaper: listen once, from the main menu. */
    fun start(game: GameModel, record: SharedRecord) {
        this.game = game
        if (this.record === record && stop != null) return
        stop?.invoke()
        this.record = record
        stop = record.observe(::received)
    }

    /** Tests: forget everything. */
    fun reset() { stop?.invoke(); stop = null; record = null; state = null; advancing = false }

    private fun received(d: Map<String, Any?>?) {
        if (d == null) {
            state = null
            val fields = VoidReaper.clean(VoidReaper.restartFields(now, note = VoidReaper.ResetNote("seeded", platform, now), dice = dice)).toMutableMap()
            fields["punishmentUntil"] = 0
            record?.seedIfEmpty(fields)
            return
        }
        val s = VoidReaper.State.of(d)
        state = s
        if (VoidReaper.transition(s, now) != VoidReaper.Transition.none) advance()
        collectReward(s)
    }

    private fun advance() {
        val r = record ?: return
        if (advancing) return
        advancing = true
        var did = VoidReaper.Transition.none
        val by = platform
        r.transact({ d ->
            val (rec, t) = VoidReaper.advanced(d, now, by, SystemDice()) ?: return@transact null
            did = t
            rec
        }) { error, committed, after ->
            advancing = false
            if (error || !committed) return@transact
            val a = after?.let { VoidReaper.State.of(it) }
            when (did) {
                VoidReaper.Transition.wake -> {
                    systemChat(VoidReaper.message(VoidReaper.Post.awake, hp = a?.totalHp ?: 0))
                    legend(VoidReaper.Post.awake, a?.countdownStart ?: 0.0)
                }
                VoidReaper.Transition.expire -> {
                    systemChat(VoidReaper.message(VoidReaper.Post.cursed))
                    legend(VoidReaper.Post.cursed, a?.countdownStart ?: 0.0)
                }
                else -> {}
            }
        }
    }

    /** DD Chat's #hall-of-legends: the chat's server checks the record and posts each one once. */
    private fun legend(p: VoidReaper.Post, cycle: Double) {
        game?.postLegend("voidreaper", mapOf("kind" to p.name, "cycle" to cycle))
    }

    private fun systemChat(msg: String) {
        game?.chatBackend?.post(mapOf("username" to "⚔ VOID EVENT", "message" to msg, "timestamp" to System.currentTimeMillis(), "system" to true)) {}
    }

    /** The Void Curse is on: enemies everywhere are 50% stronger. */
    val cursed get() = state?.cursed(now) ?: false
    val awake get() = state?.isAwake(now) ?: false

    sealed class Strike {
        data class Hit(val newHp: Int, val posts: List<VoidReaper.Post>) : Strike()
        data object KillingBlow : Strike()
        data object Gone : Strike()
        data object Failed : Strike()
    }

    /** A strike on the shared HP. [damage] below zero heals it. */
    fun strike(damage: Int, username: String, done: (Strike) -> Unit) {
        val r = record ?: run { done(Strike.Failed); return }
        val cycle = state?.countdownStart ?: 0.0
        var posts = listOf<VoidReaper.Post>()
        var killed = false
        r.transact({ d ->
            when (val o = VoidReaper.struck(d, damage, username, now)) {
                VoidReaper.StrikeOutcome.Abort -> null
                is VoidReaper.StrikeOutcome.Write -> { posts = o.posts; killed = o.killed; o.record }
            }
        }) { error, committed, after ->
            if (error) { done(Strike.Failed); return@transact }
            if (!committed) { done(Strike.Gone); return@transact }
            // You struck in this cycle: you're owed the reward if it falls.
            game?.store?.setItem("dd_vr_struck_cycle", cycle.toLong().toString())
            val s = after?.let { VoidReaper.State.of(it) }
            for (p in posts) { systemChat(VoidReaper.message(p, hp = s?.currentHp ?: 0, killer = username)); legend(p, cycle) }
            done(if (killed) Strike.KillingBlow else Strike.Hit(s?.currentHp ?: 0, posts))
        }
    }

    private fun collectReward(s: VoidReaper.State) {
        val store: GameStore = game?.store ?: return
        val struck = store.getItem("dd_vr_struck_cycle") ?: return
        if (s.lastDefeatedCycle <= 0 || struck.toDoubleOrNull() != s.lastDefeatedCycle) return
        if (store.getItem("dd_vr_rewarded_cycle") == struck) return
        store.setItem("dd_vr_rewarded_cycle", struck)
        onReward?.invoke(VoidReaper.goldReward, VoidReaper.coinReward)
    }

    /** The menu banner (updateVRMenuBanner). */
    val banner: String?
        get() {
            if (record == null) return null
            val s = state ?: return "🌑 The Void — Initializing..."
            val n = now
            if (s.cursed(n)) {
                val mins = ceil((s.punishmentUntil - n) / 60000).toInt()
                return "💀 VOID CURSE ACTIVE — All enemies +50% stronger for " + (if (mins > 60) "${ceil(mins / 60.0).toInt()}h" else "${mins}m") + " more."
            }
            if (s.defeated) return "🌑 The Void — Dormant. The cycle resets."
            if (s.isAwake(n)) return "🌑 THE VOID REAPER AWAKENS — ${s.hoursLeft(n)}h remaining. Global HP: ${"%,d".format(s.currentHp)} / ${"%,d".format(s.totalHp)}. Fight together!"
            val date = if (s.targetWakeDate > 0) DateTimeFormatter.ofPattern("MMM d", Locale.US)
                .format(Instant.ofEpochMilli(s.targetWakeDate.toLong()).atZone(ZoneId.systemDefault())) else "soon"
            val d = s.daysLeft(n)
            return "🌑 The Void Stirs — ${s.pct(n)}% awakened. $d day${if (d == 1) "" else "s"} until it wakes ($date)."
        }
}
