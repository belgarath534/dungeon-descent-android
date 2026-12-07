package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.HideAndSeek
import kotlin.math.abs
import kotlin.random.Random

/**
 * Hide and Seek with up to 5 players (HideSeekMultiplayer.swift): hs_rooms in
 * the shared database, the web version's layout, so Android, iPhone and web
 * players share a house. Every move and hide is a transaction on the shared
 * state, so two players moving at once can't overwrite each other.
 */
class HideSeekMultiplayer(private val tree: LiveTree, private val random: Random = Random.Default) {
    enum class Stage { lobby, room, playing, ended }
    data class Player(val id: String, val name: String, val x: Int, val y: Int, val caught: Boolean, val escaped: Boolean)
    data class LobbyPlayer(val id: String, val name: String, val ready: Boolean)

    var stage by mutableStateOf(Stage.lobby); private set
    var status by mutableStateOf("")
    var code by mutableStateOf<String?>(null); private set
    var isHost by mutableStateOf(false); private set
    var lobby by mutableStateOf<List<LobbyPlayer>>(emptyList()); private set
    var readyPressed by mutableStateOf(false); private set
    var players by mutableStateOf<List<Player>>(emptyList()); private set
    var items by mutableIntStateOf(0); private set
    var monster by mutableStateOf(6 to 6); private set
    var desc by mutableStateOf("You stand still, listening.")

    val myId = (1..8).map { "abcdefghijklmnopqrstuvwxyz0123456789"[random.nextInt(36)] }.joinToString("")
    var myName = "Player${random.nextInt(100, 1000)}"
    private var stopWatch: (() -> Unit)? = null
    private var lastSeq = -1
    private var lobbyNames = mapOf<String, String>()
    private var soloConfirmed = false
    private val main = Handler(Looper.getMainLooper())
    private val room get() = code?.let { "hs_rooms/$it" }

    private fun say(text: String) {
        status = text
        Speech.announce(text)
    }

    val me get() = players.firstOrNull { it.id == myId }

    /** Rooms between you and it, and where it is, for the growl. */
    val distance get() = me?.let { abs(it.x - monster.first) + abs(it.y - monster.second) } ?: 99
    val pan: Float get() {
        val m = me ?: return 0f
        val dx = monster.first - m.x
        val dy = monster.second - m.y
        if ((dx == 0 && dy == 0) || abs(dx) < abs(dy)) return 0f
        return if (dx > 0) 0.8f else -0.8f
    }
    val volume: Float get() = maxOf(0.15f, 1f - distance * 0.08f)

    // Lobby

    /** hsMpCreateRoom */
    fun create() {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val c = (1..4).map { chars[random.nextInt(chars.length)] }.joinToString("")
        code = c
        isHost = true
        val path = "hs_rooms/$c"
        tree.set(path, mapOf("code" to c, "hostId" to myId, "createdAt" to System.currentTimeMillis(), "status" to "waiting",
            "lobby" to mapOf(myId to mapOf("name" to myName, "ready" to false)))) { ok ->
            if (!ok) { code = null; say("Failed to create room. Check your connection."); return@set }
            stage = Stage.room
            Sfx.named("sfx-confirm")
            say("Room created. Your code is ${c.toList().joinToString(" ")}. Share it with up to four friends.")
            listen()
            main.postDelayed({ tree.read(path) { _, v -> if (Live.map(v)?.get("status") == "waiting") tree.remove(path) } }, 600_000)
        }
    }

    /** hsMpJoinRoom */
    fun join(raw: String) {
        val c = raw.trim().uppercase()
        if (c.length != 4) { say("Enter a valid 4 character room code."); return }
        tree.read("hs_rooms/$c") { ok, v ->
            if (!ok) { say("Failed to join room. Check your connection."); return@read }
            val r = Live.map(v) ?: run { say("Room not found."); return@read }
            if (r["status"] != "waiting") { say("That run already started."); return@read }
            if (Live.map(r["lobby"]).orEmpty().size >= 5) { say("Room is full (5 players)."); return@read }
            code = c
            isHost = false
            tree.set("hs_rooms/$c/lobby/$myId", mapOf("name" to myName, "ready" to false))
            stage = Stage.room
            Sfx.named("sfx-confirm")
            say("Joined room $c.")
            listen()
        }
    }

    private fun listen() {
        val path = room ?: return
        stopWatch?.invoke()
        stopWatch = tree.observe(path) { update(Live.map(it)) }
    }

    fun ready() {
        tree.set("${room ?: return}/lobby/$myId/ready", true)
        readyPressed = true
        Sfx.named("sfx-confirm")
    }

    /** hsMpHostStart: everyone starts in the corner; starting alone takes a second press. */
    fun start() {
        val path = room ?: return
        if (!isHost) return
        if (lobby.size == 1 && !soloConfirmed) {
            soloConfirmed = true
            say("Starting alone. Hide and Seek is built for playing with friends. Press Start again to go anyway.")
            return
        }
        val ps = lobby.associate { it.id to mapOf("name" to it.name, "x" to 0, "y" to 0, "caught" to false, "escaped" to false, "hiddenUntil" to 0, "hideCooldownUntil" to 0) }
        val m = listOf(6 to 0, 0 to 6, 6 to 6, 6 to 3, 3 to 6)[random.nextInt(5)]
        tree.update(path, mapOf("status" to "started",
            "state" to mapOf("players" to ps, "monster" to mapOf("x" to m.first, "y" to m.second), "items" to 0, "moveSeq" to 0, "status" to "active")))
    }

    /** hsMpLeaveLobby / leaving mid-run. */
    fun leave() {
        room?.let { path ->
            stopWatch?.invoke()
            tree.remove("$path/lobby/$myId")
            if (isHost) tree.read(path) { _, v -> if (Live.map(v)?.get("status") == "waiting") tree.remove(path) }
        }
        stopWatch = null
        code = null
        stage = Stage.lobby
        players = emptyList()
        lobby = emptyList()
        readyPressed = false
        lastSeq = -1
        Sfx.stopLoop()
    }

    // Room updates

    /** hsMpHandleRoomUpdate */
    private fun update(r: Map<String, Any?>?) {
        if (r == null) { if (stage != Stage.lobby) { say("The room was closed."); leave() }; return }
        if (r["status"] == "waiting") {
            val l = Live.map(r["lobby"]).orEmpty()
            val list = l.keys.sorted().mapNotNull { id -> Live.map(l[id])?.let { LobbyPlayer(id, it["name"] as? String ?: "Player", Live.bool(it["ready"])) } }
            for (p in list) if (p.id != myId && p.id !in lobbyNames) Speech.announce("${p.name} joined the lobby.")
            for ((id, name) in lobbyNames) if (id != myId && list.none { it.id == id }) Speech.announce("$name left the lobby.")
            lobbyNames = list.associate { it.id to it.name }
            lobby = list
            status = "${list.size} of 5 players — ${list.count { it.ready }} ready."
            return
        }
        val state = Live.map(r["state"]) ?: return
        val ps = Live.map(state["players"]).orEmpty()
        players = ps.keys.sorted().mapNotNull { id ->
            Live.map(ps[id])?.let { Player(id, it["name"] as? String ?: "A player", Live.int(it["x"]), Live.int(it["y"]), Live.bool(it["caught"]), Live.bool(it["escaped"])) }
        }
        items = Live.int(state["items"])
        Live.map(state["monster"])?.let { monster = Live.int(it["x"]) to Live.int(it["y"]) }
        if (stage == Stage.room || stage == Stage.lobby) {
            stage = Stage.playing
            Sfx.named("sfx-select")
            Speech.announce("Hide and Seek begins. ${players.size} players. Find the way out together — walk onto a caught teammate to rescue them.")
            main.postDelayed({ if (stage == Stage.playing) Sfx.startLoop(R.raw.monster_growl, volume, pan) }, 1500)
        }
        if (state["status"] == "over") { if (stage != Stage.ended) end(); return }
        Live.map(state["lastEvent"])?.let(::event)
        Sfx.moveLoop(volume, pan)
    }

    private fun name(id: String?) = players.firstOrNull { it.id == id }?.name ?: "A player"

    /** hsMpHandleNewEvent: what happened, read out. */
    private fun event(ev: Map<String, Any?>) {
        val seq = Live.int(ev["seq"])
        if (seq == lastSeq) return
        lastSeq = seq
        val by = ev["by"] as? String
        val isMe = by == myId
        val said = mutableListOf<String>()
        when (ev["type"]) {
            "wall" -> if (isMe) said += "There is a wall that way."
            "move" -> {
                if (isMe) {
                    desc = HideAndSeek.roomDescs[random.nextInt(HideAndSeek.roomDescs.size)]
                    said += "Moving ${ev["dir"] as? String ?: "on"}. $desc"
                    if (Live.bool(ev["foundItem"])) said += "You spot something that will help you hide."
                    if (Live.bool(ev["escaped"])) said += "You made it to the exit! You escaped."
                    else mapOf(6 to "You can hear it somewhere behind you.", 4 to "It is getting closer.",
                        2 to "It is right behind you. Hide, or run.", 1 to "It is almost on you.")[distance]?.let { said += it }
                } else if (Live.bool(ev["escaped"])) said += "${name(by)} escaped!"
                (ev["rescued"] as? String)?.let { rescued ->
                    said += if (rescued == myId) "You were rescued${if (isMe) "" else " by ${name(by)}"}."
                        else "${name(rescued)} was rescued${if (isMe) "" else " by ${name(by)}"}."
                }
            }
            "hide-cooldown" -> if (isMe) said += "Still catching your breath from last time."
            "hide-success" -> if (isMe) said += "You hid successfully. The next advance will pass you by."
            "hide-fail" -> if (isMe) said += "It sensed you."
        }
        for (id in Live.lines(ev["caught"])) said += if (id == myId) "It caught you! Wait for a teammate to reach you." else "${name(id)} was caught!"
        if (said.isNotEmpty()) Speech.announce(said.joinToString(" "))
    }

    private fun end() {
        stage = Stage.ended
        Sfx.stopLoop()
        val escaped = players.count { it.escaped }
        if (escaped == 0) Sfx.play(R.raw.sfx_death) else Sfx.named("sfx-confirm")
        Speech.announce((if (escaped == 0) "Everyone was caught. " else "Run over. ") + "$escaped of ${players.size} players escaped.")
    }

    // Moving and hiding: the shared state transactions

    fun move(dir: HideAndSeek.Direction) {
        val path = room?.let { "$it/state" } ?: return
        if (stage != Stage.playing) return
        me?.let { if (it.caught || it.escaped) return }
        Sfx.named("sfx-footstep")
        val found = random.nextDouble() < 0.20
        tree.transact(path) { v -> moved(Live.map(v), myId, dir, found) }
    }

    fun hide() {
        val path = room?.let { "$it/state" } ?: return
        if (stage != Stage.playing) return
        Sfx.named("sfx-select")
        val roll = random.nextDouble()
        tree.transact(path) { v -> hid(Live.map(v), myId, roll) }
    }

    companion object {
        private fun mut(v: Any?): MutableMap<String, Any?> = Live.map(v)?.toMutableMap() ?: mutableMapOf()

        /** _hsMpComputeNearestTarget + _hsMpAdvanceMonsterToward on the raw state. */
        internal fun advance(state: MutableMap<String, Any?>, seq: Int): List<String> {
            val ps = mut(state["players"])
            val mo = mut(state["monster"])
            var mx = Live.int(mo["x"]); var my = Live.int(mo["y"])
            var target: Pair<Int, Int>? = null
            var best = Int.MAX_VALUE
            for (id in ps.keys.sorted()) {
                val p = Live.map(ps[id]) ?: continue
                if (Live.bool(p["caught"]) || Live.bool(p["escaped"]) || Live.int(p["hiddenUntil"]) > seq) continue
                val d = abs(Live.int(p["x"]) - mx) + abs(Live.int(p["y"]) - my)
                if (d < best) { best = d; target = Live.int(p["x"]) to Live.int(p["y"]) }
            }
            val t = target ?: return emptyList()
            val dx = t.first - mx; val dy = t.second - my
            if (dx != 0 || dy != 0) { if (abs(dx) >= abs(dy)) mx += if (dx > 0) 1 else -1 else my += if (dy > 0) 1 else -1 }
            mo["x"] = mx; mo["y"] = my
            state["monster"] = mo
            val caught = mutableListOf<String>()
            for (id in ps.keys.toList()) {
                val p = mut(ps[id])
                if (!Live.bool(p["escaped"]) && !Live.bool(p["caught"]) && Live.int(p["x"]) == mx && Live.int(p["y"]) == my) {
                    p["caught"] = true; ps[id] = p; caught += id
                }
            }
            state["players"] = ps
            return caught
        }

        private fun stillPlaying(state: Map<String, Any?>) = Live.map(state["players"]).orEmpty().values.any {
            val p = Live.map(it) ?: return@any false
            !Live.bool(p["caught"]) && !Live.bool(p["escaped"])
        }

        /** hsMpMove: the new state, or null to leave it. */
        internal fun moved(v: Map<String, Any?>?, myId: String, dir: HideAndSeek.Direction, found: Boolean): Map<String, Any?>? {
            val state = v?.toMutableMap() ?: return null
            val ps = mut(state["players"])
            val me = Live.map(ps[myId])?.toMutableMap() ?: return null
            if (state["status"] == "over" || Live.bool(me["caught"]) || Live.bool(me["escaped"])) return null
            var nx = Live.int(me["x"]); var ny = Live.int(me["y"])
            val ok = when (dir) {
                HideAndSeek.Direction.north -> (ny > 0).also { if (it) ny-- }
                HideAndSeek.Direction.south -> (ny < 6).also { if (it) ny++ }
                HideAndSeek.Direction.west -> (nx > 0).also { if (it) nx-- }
                HideAndSeek.Direction.east -> (nx < 6).also { if (it) nx++ }
            }
            val seq = Live.int(state["moveSeq"]) + 1
            state["moveSeq"] = seq
            if (!ok) { state["lastEvent"] = mapOf("type" to "wall", "by" to myId, "seq" to seq); return state }
            me["x"] = nx; me["y"] = ny
            var rescued: String? = null
            for (id in ps.keys.toList()) {
                if (id == myId) continue
                val p = mut(ps[id])
                if (Live.bool(p["caught"]) && !Live.bool(p["escaped"]) && Live.int(p["x"]) == nx && Live.int(p["y"]) == ny) {
                    p["caught"] = false; ps[id] = p; rescued = id
                }
            }
            val gotItem = Live.int(state["items"]) < 5 && found
            if (gotItem) state["items"] = Live.int(state["items"]) + 1
            val escaped = nx == 6 && ny == 6
            if (escaped) me["escaped"] = true
            ps[myId] = me
            state["players"] = ps
            val caught = advance(state, seq)
            if (!stillPlaying(state)) state["status"] = "over"
            val ev = mutableMapOf<String, Any?>("type" to "move", "by" to myId, "dir" to dir.name, "seq" to seq,
                "foundItem" to gotItem, "escaped" to escaped, "caught" to caught)
            rescued?.let { ev["rescued"] = it }
            state["lastEvent"] = ev
            return state
        }

        /** hsMpHide: shared hiding spots; a good hide skips you on the next advance. */
        internal fun hid(v: Map<String, Any?>?, myId: String, roll: Double): Map<String, Any?>? {
            val state = v?.toMutableMap() ?: return null
            val ps = mut(state["players"])
            val me = Live.map(ps[myId])?.toMutableMap() ?: return null
            if (state["status"] == "over" || Live.bool(me["caught"]) || Live.bool(me["escaped"])) return null
            val current = Live.int(state["moveSeq"])
            val cooldown = Live.int(me["hideCooldownUntil"])
            if (cooldown >= current && cooldown > 0) {
                state["lastEvent"] = mapOf("type" to "hide-cooldown", "by" to myId, "seq" to current)
                return state
            }
            val seq = current + 1
            state["moveSeq"] = seq
            me["hideCooldownUntil"] = seq
            val usedItem = Live.int(state["items"]) > 0
            if (usedItem) state["items"] = Live.int(state["items"]) - 1
            if (roll < 0.55 + if (usedItem) 0.25 else 0.0) {
                me["hiddenUntil"] = seq + 1
                ps[myId] = me
                state["players"] = ps
                state["lastEvent"] = mapOf("type" to "hide-success", "by" to myId, "usedItem" to usedItem, "seq" to seq)
            } else {
                ps[myId] = me
                state["players"] = ps
                val caught = advance(state, seq)
                state["lastEvent"] = mapOf("type" to "hide-fail", "by" to myId, "seq" to seq, "caught" to caught)
            }
            if (!stillPlaying(state)) state["status"] = "over"
            return state
        }
    }
}
