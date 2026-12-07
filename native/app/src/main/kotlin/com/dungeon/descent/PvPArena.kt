package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.PlayerCharacter
import kotlin.random.Random

/**
 * The PVP Arena (PvPArena.swift): pvp_rooms in the shared Realtime Database,
 * in exactly the web version's layout, so an Android player can fight an
 * iPhone or web player.
 */
class PvPArena(private val tree: LiveTree, private val random: Random = Random.Default) {
    enum class Stage { lobby, room, battle, over }
    enum class Action { attack, heavy, skill, defend, taunt }

    data class Fighter(val id: String, val name: String, val cls: String, val hp: Int, val maxHp: Int,
                       val defending: Boolean, val alive: Boolean, val isMe: Boolean)

    var stage by mutableStateOf(Stage.lobby); private set
    var status by mutableStateOf("")
    var code by mutableStateOf<String?>(null); private set
    var fighters by mutableStateOf<List<Fighter>>(emptyList()); private set
    var log by mutableStateOf<List<String>>(emptyList()); private set
    var myTurn by mutableStateOf(false); private set
    var readyPressed by mutableStateOf(false); private set
    var mySp by mutableIntStateOf(20); private set
    var character by mutableStateOf<PlayerCharacter?>(null); private set

    val myId = (1..8).map { "abcdefghijklmnopqrstuvwxyz0123456789"[random.nextInt(36)] }.joinToString("")
    private var role: String? = null
    private var stop: (() -> Unit)? = null
    private var hadBattle = false
    private var lastLog: List<String> = emptyList()
    private val main = Handler(Looper.getMainLooper())
    private val room get() = code?.let { "pvp_rooms/$it" }

    private fun say(text: String) {
        status = text
        Speech.announce(text)
    }

    fun select(ch: PlayerCharacter) {
        character = ch
        Sfx.named("sfx-select")
        Speech.announce("${ch.name} selected. Create a room or join a friend.")
    }

    /** mpGetCharData: the class's base stats. */
    private fun charData(ch: PlayerCharacter): Map<String, Any?> {
        val info = GameData.classInfo(ch.cls)
        return mapOf(
            "name" to ch.name.ifEmpty { "Warrior" }, "cls" to ch.cls, "race" to ch.race, "level" to (ch.persistLevel ?: 1),
            "maxHp" to info.maxHp, "hp" to info.maxHp, "maxSp" to 20, "sp" to 20,
            "atk" to (info.atk.first + info.atk.last) / 2, "def" to info.def,
            "alive" to true, "defending" to false, "dungeon" to ch.dungeon,
        )
    }

    // Rooms

    /** mpCreateRoom: a 4-character code to share. */
    fun create() {
        val ch = character ?: run { say("Select a character first."); return }
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val c = (1..4).map { chars[random.nextInt(chars.length)] }.joinToString("")
        code = c
        role = "p1"
        val path = "pvp_rooms/$c"
        tree.set(path, mapOf("code" to c, "status" to "waiting",
            "p1" to mapOf("id" to myId, "char" to charData(ch), "ready" to false), "createdAt" to System.currentTimeMillis())) { ok ->
            if (!ok) { say("Failed to create room. Check your connection."); return@set }
            stage = Stage.room
            Sfx.named("sfx-confirm")
            say("Room created! Share code ${c.toList().joinToString(" ")} with your opponent. Then both press Ready.")
            listen()
            // An unused room is removed after 10 minutes, like the web version.
            main.postDelayed({
                tree.read(path) { _, v -> if (Live.str(Live.map(v)?.get("status")) == "waiting") tree.remove(path) }
            }, 600_000)
        }
    }

    /** mpJoinRoom */
    fun join(raw: String) {
        val ch = character ?: run { say("Select a character first."); return }
        val c = raw.trim().uppercase()
        if (c.length != 4) { say("Enter a valid 4 character room code."); return }
        val path = "pvp_rooms/$c"
        tree.read(path) { ok, v ->
            if (!ok) { say("Failed to join room. Check your connection."); return@read }
            val r = Live.map(v) ?: run { say("Room not found. Check the code and try again."); return@read }
            if (Live.str(r["status"]) != "waiting" || Live.map(r["p2"]) != null) { say("Room is already full or in progress."); return@read }
            code = c
            role = "p2"
            tree.set("$path/p2", mapOf("id" to myId, "char" to charData(ch), "ready" to false))
            tree.set("$path/status", "full")
            stage = Stage.room
            Sfx.named("sfx-confirm")
            say("Joined room $c! Press Ready when prepared to fight!")
            listen()
        }
    }

    private fun listen() {
        val path = room ?: return
        stop?.invoke()
        stop = tree.observe(path) { v ->
            val r = Live.map(v)
            if (r == null) { if (stage != Stage.lobby) say("Room no longer exists."); return@observe }
            update(r)
        }
    }

    /** Before the battle an entry is {id, char, ready}; during it the numbers sit right on the entry. */
    private fun fighter(entry: Any?, isMe: Boolean): Fighter? {
        val e = Live.map(entry) ?: return null
        val c = Live.map(e["char"]) ?: e
        return Fighter(Live.str(e["id"]) ?: if (isMe) "me" else "them", Live.str(c["name"]) ?: "Player", Live.str(c["cls"]) ?: "",
            Live.int(c["hp"]), Live.int(c["maxHp"], 100), Live.bool(c["defending"]), (c["alive"] as? Boolean) ?: true, isMe)
    }

    /** mpHandleRoomUpdate */
    private fun update(r: Map<String, Any?>) {
        val role = role ?: return
        val other = if (role == "p1") "p2" else "p1"
        val roomStatus = Live.str(r["status"])
        val started = Live.bool(r["battleStarted"])
        fighters = listOfNotNull(fighter(r[role], true), fighter(r[other], false))
        Live.map(r[role])?.let { me -> mySp = Live.int((Live.map(me["char"]) ?: me)["sp"], 20) }

        val lines = Live.lines(r["log"])
        // The opponent's moves and emotes are read out as they arrive.
        if (stage == Stage.battle || stage == Stage.over) for (l in added(lastLog, lines)) Speech.announce(l)
        lastLog = lines
        log = lines

        val p1 = Live.map(r["p1"])
        val p2 = Live.map(r["p2"])
        if (roomStatus == "full" && p1 != null && p2 != null && !started && Live.bool(p1["ready"]) && Live.bool(p2["ready"])) {
            // Only p1 starts the battle, so the two players can't both do it.
            if (role == "p1") {
                val a = (Live.map(p1["char"]) ?: emptyMap()) + mapOf("id" to p1["id"], "ready" to true)
                val b = (Live.map(p2["char"]) ?: emptyMap()) + mapOf("id" to p2["id"], "ready" to true)
                tree.update(room!!, mapOf("battleStarted" to true, "turn" to (if (random.nextBoolean()) p1["id"] else p2["id"]),
                    "log" to listOf("⚔️ The battle begins!"), "p1" to a, "p2" to b))
            }
            return
        }
        if (roomStatus == "over") { if (stage != Stage.over) over(r); return }
        if (started) {
            if (stage != Stage.battle) {
                stage = Stage.battle
                hadBattle = true
                Speech.announce("The battle begins!")
            }
            val mine = Live.str(r["turn"]) == myId
            if (mine && !myTurn) Speech.announce("Your turn! Attack, Heavy Attack, Skill, Defend or Taunt.")
            myTurn = mine
            return
        }
        if (roomStatus == "full") {
            val them = fighters.firstOrNull { !it.isMe }
            if (hadBattle && stage != Stage.room) {
                stage = Stage.room
                readyPressed = false
                myTurn = false
                say("Your opponent wants a rematch! Press Ready when you are prepared to fight again.")
            } else if (them != null && status.startsWith("Room created")) {
                say("${them.name} the ${them.cls} joined. Press Ready when prepared to fight!")
            }
        }
    }

    /** mpReady */
    fun ready() {
        val role = role
        val path = room
        if (role == null || path == null) { Speech.announce("Not in a room."); return }
        readyPressed = true
        tree.set("$path/$role/ready", true)
        Sfx.named("sfx-confirm")
        say("Ready! Waiting for opponent...")
    }

    // Fighting

    /** mpAction: reads the room, works out the hit, writes both fighters, the log and the next turn back. */
    fun act(action: Action) {
        if (!myTurn) { status = "Not your turn!"; Speech.announce("Not your turn!"); return }
        val role = role ?: return
        val path = room ?: return
        val ch = character ?: return
        if (action == Action.skill && mySp < 5) { Speech.announce("Not enough SP. A skill costs 5."); return }
        myTurn = false
        val other = if (role == "p1") "p2" else "p1"
        tree.read(path) { ok, v ->
            if (!ok) { myTurn = true; say("Action failed — check your connection and try again."); return@read }
            val r = Live.map(v) ?: return@read
            val me = Live.map(r[role])?.toMutableMap() ?: return@read
            val them = Live.map(r[other])?.toMutableMap() ?: return@read
            val atk = GameData.classInfo(ch.cls).atk
            val dmg = random.nextInt(atk.first, atk.last + 1)
            val theyDefend = Live.bool(them["defending"])
            val myName = Live.str(me["name"]) ?: ch.name
            var theirHp = Live.int(them["hp"])
            fun hit(d: Int) = if (theyDefend) d * 4 / 10 else d
            val line = when (action) {
                Action.attack -> hit(dmg).let { f -> theirHp = maxOf(0, theirHp - f); "⚔️ $myName attacks for $f damage!" + if (theyDefend) " (blocked!)" else "" }
                Action.heavy -> hit(dmg * 18 / 10).let { f -> theirHp = maxOf(0, theirHp - f); "💥 $myName heavy strikes for $f!" }
                Action.skill -> hit(dmg * 2).let { f ->
                    theirHp = maxOf(0, theirHp - f)
                    me["sp"] = maxOf(0, Live.int(me["sp"]) - 5)
                    "✨ $myName uses a skill for $f damage!"
                }
                Action.defend -> { me["defending"] = true; "🛡️ $myName braces for the next hit." }
                Action.taunt -> "😤 $myName taunts: \"You have been defeated!\""
            }
            if (action != Action.defend) { me["defending"] = false; them["defending"] = false }
            them["hp"] = theirHp
            val lines = (Live.lines(r["log"]) + line).toMutableList()
            val updates = mutableMapOf<String, Any?>(role to me, other to them)
            if (theirHp <= 0) {
                them["alive"] = false
                lines += "💀 ${Live.str(them["name"]) ?: "Your opponent"} has been defeated!"
                updates["status"] = "over"
                updates["winnerId"] = myId
                updates["winnerName"] = myName
                updates["loserName"] = them["name"] ?: "Your opponent"
            } else updates["turn"] = them["id"] ?: ""
            updates["log"] = lines.takeLast(30)
            // Our own line is read out here, not again when it comes back.
            lastLog = lines.takeLast(30)
            Speech.announce(line)
            when (action) {
                Action.attack -> Sfx.play(R.raw.sfx_attack)
                Action.heavy -> Sfx.play(R.raw.sfx_heavy_hit)
                Action.skill -> Sfx.named("sfx-crit")
                else -> Sfx.named("sfx-select")
            }
            tree.update(path, updates)
        }
    }

    /** mpEmote */
    fun emote(text: String) {
        val path = room?.let { "$it/log" } ?: return
        val name = character?.name ?: "Player"
        tree.read(path) { ok, v -> if (ok) tree.set(path, Live.lines(v) + "💬 $name: $text") }
        Sfx.named("sfx-select")
    }

    /** mpHandleBattleOver. Leaving mid-battle counts as the leaver's loss. */
    private fun over(r: Map<String, Any?>) {
        stage = Stage.over
        myTurn = false
        if (Live.bool(r["opponentLeft"]) && r["winnerId"] == null) {
            Sfx.play(R.raw.sfx_victory)
            say("Your opponent left the arena. You win!")
        } else if (Live.str(r["winnerId"]) == myId) {
            Sfx.play(R.raw.sfx_victory)
            say("🏆 YOU WIN! ${Live.str(r["loserName"]) ?: "Your opponent"} has been defeated!")
        } else {
            Sfx.play(R.raw.sfx_death)
            say("💀 You have been defeated by ${Live.str(r["winnerName"]) ?: "your opponent"}...")
        }
    }

    /** mpRematch: both entries go back to the pre-battle shape, full health. */
    fun rematch() {
        val role = role ?: return
        val path = room ?: return
        val ch = character ?: return
        val other = if (role == "p1") "p2" else "p1"
        tree.read(path) { ok, v ->
            val r = Live.map(v) ?: return@read
            if (!ok) return@read
            val updates = mutableMapOf<String, Any?>(
                role to mapOf("id" to myId, "char" to charData(ch), "ready" to false),
                "status" to "full", "battleStarted" to false, "turn" to null,
                "log" to listOf("🔄 Rematch requested! Both players press Ready to begin."),
                "winnerId" to null, "winnerName" to null, "loserName" to null,
            )
            Live.map(r[other])?.let { e ->
                val c = (Live.map(e["char"]) ?: e).toMutableMap()
                c["hp"] = c["maxHp"] ?: 100
                c["sp"] = c["maxSp"] ?: 20
                c["alive"] = true
                c["defending"] = false
                c.remove("id"); c.remove("ready")
                updates[other] = mapOf("id" to (e["id"] ?: ""), "char" to c, "ready" to false)
            }
            tree.update(path, updates)
        }
        stage = Stage.room
        readyPressed = false
        myTurn = false
        hadBattle = false
        Sfx.named("sfx-confirm")
        say("Rematch! Press Ready when you are prepared to fight again.")
    }

    /** mpLeave: an unstarted or finished room is removed; mid-battle the opponent is told you left. */
    fun leave() {
        val path = room
        stop?.invoke()
        stop = null
        if (path != null) tree.read(path) { ok, v ->
            val r = Live.map(v) ?: return@read
            if (!ok) return@read
            if (!Live.bool(r["battleStarted"]) || Live.str(r["status"]) == "over") tree.remove(path)
            else tree.update(path, mapOf("status" to "over", "opponentLeft" to true))
        }
        code = null
        role = null
        stage = Stage.lobby
    }

    companion object {
        /** The lines at the end of [new] that weren't in [old]; the log keeps only its last 30. */
        fun added(old: List<String>, new: List<String>): List<String> {
            if (old.isEmpty()) return new
            for (k in minOf(old.size, new.size) downTo 1) if (old.takeLast(k) == new.take(k)) return new.drop(k)
            return new
        }
    }
}
