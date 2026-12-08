package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.AFKRun
import com.dungeon.descent.core.BattlePass
import com.dungeon.descent.core.Coop
import com.dungeon.descent.core.Guns
import com.dungeon.descent.core.Legacy
import com.dungeon.descent.core.PlayerCharacter
import com.dungeon.descent.core.Prestige
import com.dungeon.descent.core.Progression
import com.dungeon.descent.core.Run
import com.dungeon.descent.core.SystemDice
import com.dungeon.descent.core.Dice
import com.dungeon.descent.core.asNumber
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

/**
 * CO-OP 2.0 online (CoopModel.swift; the rules are Coop in the core). The room
 * is "pvp_rooms/coop_CODE", kind "coop2": the host's device runs the fight and
 * writes it; everyone (host included) sends their choice to "actions/{id}" and
 * reads every new line of the log aloud. The web and iPhone versions use the
 * same room, so everyone plays together.
 */
class CoopModel(private val game: GameModel, private val dice: Dice = SystemDice(), private val clock: () -> Long = { System.currentTimeMillis() }) {
    enum class Stage { choose, lobby, playing, over }
    data class Line(val n: Int, val text: String)

    var stage by mutableStateOf(Stage.choose); private set
    var status by mutableStateOf("")
    var code by mutableStateOf<String?>(null); private set
    var isHost by mutableStateOf(false); private set
    var roomMax by mutableIntStateOf(Coop.maxPlayers); private set
    var party by mutableStateOf<List<Coop.Player>>(emptyList()); private set
    var foe by mutableStateOf<Coop.Foe?>(null); private set
    var floor by mutableIntStateOf(1); private set
    var dungeon by mutableStateOf(""); private set
    var roomStatus by mutableStateOf("lobby"); private set
    var myAction by mutableStateOf<Coop.Action?>(null); private set
    var fight by mutableIntStateOf(1); private set
    var shopOpen by mutableStateOf(false); private set
    var bought by mutableIntStateOf(0); private set
    var waitingOn by mutableStateOf<List<String>>(emptyList()); private set
    /** The newest first; each line keeps its number, so TalkBack's place stays put. */
    var log by mutableStateOf<List<Line>>(emptyList()); private set
    var raidId by mutableStateOf<String?>(null); private set
    val raid get() = raidId?.let(Coop::raidBoss)

    val myId = "c" + (1..9).map { "abcdefghijklmnopqrstuvwxyz0123456789"[dice.roll(0..35)] }.joinToString("")
    var character: PlayerCharacter? = null; private set
    private val tree get() = game.tree
    private val main = Handler(Looper.getMainLooper())
    private var stopWatch: (() -> Unit)? = null
    private val seenLog = mutableSetOf<String>()
    private var logCount = 0
    private var round = 0
    private var roundStart = 0.0
    private var actions = mapOf<String, String>()
    private var buys = mapOf<String, Int>()
    private var hostId = ""
    private var resolving = false
    private var beats = mapOf<String, Double>()
    private var rewarded = false
    private var stashBrought = 0
    private var potionsSettled = false
    private val room get() = code?.let { "pvp_rooms/coop_$it" }
    private val now get() = clock().toDouble()

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            main.postDelayed(this, 1000)
        }
    }

    private fun say(text: String) {
        status = text
        Speech.announce(text)
    }

    val me get() = party.firstOrNull { it.id == myId }

    // Lobby

    private fun resetRun() {
        rewarded = false; stashBrought = 0; potionsSettled = false; raidId = null; roomStatus = "lobby"
        party = emptyList(); foe = null; floor = 1; round = 0; actions = emptyMap(); myAction = null; fight = 1
        shopOpen = false; bought = 0; buys = emptyMap(); waitingOn = emptyList(); log = emptyList(); seenLog.clear(); status = ""
    }

    /** Your co-op self: the run your character would start a dungeon with, and your gun. */
    private fun makePlayer(ch: PlayerCharacter): Coop.Player {
        val run = Run(ch)
        game.globalInventory.loadInto(run)
        Legacy.start(run, ch)
        if (run.level > 1) Progression.restore(run, Progression.savedSpend(ch))
        Prestige.start(run, ch)
        stashBrought = minOf(Coop.maxPotions, game.globalInventory.potionCount)
        return Coop.player(run, ch, myId, CloudSave.platform, Guns.equipped(game.store), stashBrought)
    }

    fun host(ch: PlayerCharacter, dungeon: String, raid: Coop.RaidBoss? = null) {
        resetRun()
        raidId = raid?.id
        character = ch
        val c = Coop.code(dice)
        code = c
        isHost = true
        hostId = myId
        roomMax = Coop.maxPlayers
        val pd = makePlayer(ch).dict + ("joinedAt" to now)
        val data = mutableMapOf<String, Any?>("kind" to Coop.kind, "version" to 2, "code" to c, "status" to "lobby", "host" to myId,
            "dungeon" to dungeon, "max" to Coop.maxPlayers, "floor" to 1, "round" to 0, "createdAt" to now,
            "players" to mapOf(myId to pd), "beat" to mapOf(myId to now))
        if (raid != null) { data["mode"] = "raid"; data["raid"] = raid.id }
        tree.set(room!!, data) { ok ->
            if (!ok) { say("Couldn't create the room. Check your connection."); return@set }
            stage = Stage.lobby
            Sfx.named("sfx-confirm")
            // 12.2.1: Dungeon Descent Chat's #co-op-rooms hears about it, so others can join.
            game.postLegend("coop", mapOf("code" to c, "dungeon" to dungeon, "raid" to (raid != null)))
            val spaced = c.toList().joinToString(" ")
            say(if (raid != null) "Raid room created: ${raid.name}. Your code is $spaced. Invite up to four friends, then press Start."
                else "Room created. Your code is $spaced. Share it with up to four friends, then press Start when everyone is ready.")
            listen()
        }
    }

    fun join(raw: String, ch: PlayerCharacter) {
        val c = raw.trim().uppercase()
        if (c.length != 4) { say("Enter the 4 character room code."); return }
        resetRun()
        character = ch
        code = c
        val path = room!!
        tree.read(path) { ok, v ->
            if (!ok) { code = null; say("Couldn't reach the room. Check your connection."); return@read }
            val r = Live.map(v)
            if (r == null || r["kind"] != Coop.kind) {
                code = null
                say(if (r?.get("kind") == "coop") "That room is from an older version of Dungeon Descent. Ask the host to update, then make a new room."
                    else "No co-op room with that code. Check it and try again.")
                return@read
            }
            val players = Live.map(r["players"]).orEmpty()
            if (r["status"] != "lobby") { code = null; say("That run has already started."); return@read }
            val limit = Coop.roomMax(r)
            if (players.size >= limit) { code = null; say("That room is full."); return@read }
            roomMax = limit
            tree.set("$path/players/$myId", makePlayer(ch).dict + ("joinedAt" to now))
            tree.set("$path/beat/$myId", now)
            stage = Stage.lobby
            Sfx.named("sfx-confirm")
            say(if (r["mode"] == "raid") "Joined the raid against ${Coop.raidBoss(r["raid"] as? String ?: "").name}. Press Ready when you're set. The host starts the fight."
                else "Joined room $c. Press Ready when you're set. The host starts the run.")
            listen()
        }
    }

    fun ready() {
        val path = room ?: return
        tree.set("$path/players/$myId/ready", true)
        Sfx.named("sfx-select")
        say("Ready.")
    }

    /** The host starts the run once everyone is ready. */
    fun start() {
        if (!isHost) return
        val path = room ?: return
        val notReady = party.filter { !it.ready && it.id != myId }
        if (notReady.isNotEmpty()) { say("Waiting for " + notReady.joinToString(", ") { it.name } + " to be ready."); return }
        val b = raid
        if (b != null) {
            val f = Coop.raidFoe(b, party, dice)
            tree.update(path, mapOf("status" to "playing", "floor" to Coop.floors, "fight" to 1, "round" to 1, "roundStart" to now, "foe" to f.dict))
            addLog(listOf("🐉 RAID BOSS: ${f.icon} ${f.name}, ${f.hp} HP. It changes twice as it's hurt, and after ${Coop.raidEnrageRound} rounds it enrages. Fight together!"))
            return
        }
        val f = Coop.foe(dungeon, 1, party, dice)
        tree.update(path, mapOf("status" to "playing", "floor" to 1, "fight" to 1, "round" to 1, "roundStart" to now, "foe" to f.dict))
        addLog(listOf("⚔ The party descends into $dungeon. Floor 1, fight 1 of ${Coop.fightsPerFloor}: ${f.icon} ${f.name} blocks the way, ${f.hp} HP."))
    }

    /** Your bag after co-op: the potions you brought and drank are gone; ones bought and unused are kept. */
    private fun settlePotions() {
        if (potionsSettled || code == null) return
        potionsSettled = true
        game.globalInventory.changePotions(stashBrought - (me?.potions ?: 0))
        game.refresh()
    }

    fun leave() {
        settlePotions()
        room?.let { path ->
            if (isHost && roomStatus in listOf("lobby", "playing")) tree.set("$path/status", "closed")
            else if (roomStatus == "lobby") tree.remove("$path/players/$myId")
        }
        stop()
        stage = Stage.choose
        code = null
        isHost = false
    }

    fun stop() {
        main.removeCallbacks(ticker)
        stopWatch?.invoke()
        stopWatch = null
    }

    // Playing

    fun act(a: Coop.Action) {
        val m = me ?: return
        if (roomStatus != "playing" || shopOpen || !m.alive || myAction != null) return
        when (a) {
            Coop.Action.Potion, is Coop.Action.Revive -> if (m.potions <= 0) { say("No potions left."); return }
            Coop.Action.Gun -> if (m.shots <= 0) { say("Your gun is empty until the next fight."); return }
            is Coop.Action.Skill -> {
                val s = m.skills.firstOrNull { it.id == a.id } ?: return
                if (m.sp < s.sp) { say("Not enough SP: ${s.name} needs ${s.sp}, you have ${m.sp}."); return }
            }
            else -> {}
        }
        myAction = a
        tree.set("${room ?: return}/actions/$myId", a.raw)
        when (a) {
            Coop.Action.Potion -> Sfx.play(R.raw.sfx_potion)
            Coop.Action.Defend -> Sfx.named("sfx-select")
            else -> Sfx.play(R.raw.sfx_attack)
        }
        Speech.announce("${name(a)} chosen. Waiting for the party.")
    }

    /** What an action is called, for the buttons and TalkBack. */
    fun name(a: Coop.Action): String = when (a) {
        Coop.Action.Attack -> "Attack"
        Coop.Action.Heavy -> "Heavy strike"
        Coop.Action.Defend -> "Defend"
        Coop.Action.Potion -> "Potion"
        Coop.Action.Gun -> me?.gunName?.takeIf { it.isNotEmpty() }?.let { "Fire $it" } ?: "Fire your gun"
        is Coop.Action.Skill -> me?.skills?.firstOrNull { it.id == a.id }?.name ?: "Skill"
        is Coop.Action.Revive -> "Revive ${party.firstOrNull { it.id == a.id }?.name ?: "a friend"}"
        is Coop.Action.Protect -> "Protect ${party.firstOrNull { it.id == a.id }?.name ?: "a friend"}"
    }

    /** The merchant between floors (or the lobby): a potion for your own gold. */
    fun buyPotion() {
        val m = me ?: return
        val path = room ?: return
        if (stage == Stage.lobby) {
            if (m.potions >= Coop.maxPotions) { say("You can carry ${Coop.maxPotions} potions."); return }
            if (!game.wallet.spendGold(Coop.potionPrice)) { say("Not enough gold. A potion is ${Coop.potionPrice} gold, you have ${game.wallet.gold}."); return }
            tree.set("$path/players/$myId/potions", m.potions + 1)
            game.refresh()
            Sfx.named("sfx-purchase")
            say("Potion bought for ${Coop.potionPrice} gold. You have ${m.potions + 1}. ${game.wallet.gold} gold left.")
            return
        }
        if (!shopOpen) return
        if (m.potions + bought >= Coop.maxPotions) { say("You can carry ${Coop.maxPotions} potions."); return }
        if (!game.wallet.spendGold(Coop.potionPrice)) { say("Not enough gold. A potion is ${Coop.potionPrice} gold, you have ${game.wallet.gold}."); return }
        bought++
        tree.set("$path/buys/$myId", bought)
        game.refresh()
        Sfx.named("sfx-purchase")
        say("Potion bought for ${Coop.potionPrice} gold. You'll have ${m.potions + bought}. ${game.wallet.gold} gold left.")
    }

    private fun addLog(lines: List<String>) {
        val path = room ?: return
        for (l in lines) tree.push("$path/log", mapOf("text" to l, "t" to now))
    }

    private fun listen() {
        val path = room ?: return
        stop()
        stopWatch = tree.observe(path) { received(Live.map(it)) }
        main.postDelayed(ticker, 1000)
    }

    private fun received(r: Map<String, Any?>?) {
        if (r == null) {
            if (stage != Stage.choose) say("The room is gone.")
            stage = Stage.over
            stop()
            return
        }
        hostId = r["host"] as? String ?: hostId
        dungeon = r["dungeon"] as? String ?: dungeon
        raidId = if (r["mode"] == "raid") (r["raid"] as? String ?: "colossus") else null
        floor = Live.int(r["floor"], floor)
        val newRound = Live.int(r["round"])
        if (newRound != round) { round = newRound; myAction = null }
        roundStart = (r["roundStart"] as? Number)?.toDouble() ?: roundStart
        fight = maxOf(1, Live.int(r["fight"], 1))
        val shop = r["shop"] as? Boolean ?: false
        if (shop != shopOpen) { shopOpen = shop; if (!shop) bought = 0 }
        buys = Live.map(r["buys"]).orEmpty().mapNotNull { (k, v) -> (v as? Number)?.let { k to it.toInt() } }.toMap()
        val players = Live.map(r["players"]).orEmpty().values.mapNotNull { v ->
            val d = Live.map(v) ?: return@mapNotNull null
            Coop.Player.of(d)?.let { it to ((d["joinedAt"] as? Number)?.toDouble() ?: 0.0) }
        }.sortedBy { it.second }.map { it.first }
        val before = party.map { it.id }.toSet()
        // Only what changed is set again (heartbeats update the room every second).
        if (party != players) party = players
        for (p in players) if (before.isNotEmpty() && p.id !in before && p.id != myId && stage == Stage.lobby) Speech.announce("${p.name} joined the party.")
        val newFoe = Coop.Foe.of(Live.map(r["foe"]))
        if (foe != newFoe) foe = newFoe
        actions = Live.map(r["actions"]).orEmpty().mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
        actions[myId]?.let { raw -> Coop.Action.of(raw)?.let { if (myAction != it) myAction = it } }
        val waiting = party.filter { it.alive && actions[it.id] == null }.map { it.name }
        if (waitingOn != waiting) waitingOn = waiting
        beats = Live.map(r["beat"]).orEmpty().mapNotNull { (k, v) -> (v as? Number)?.let { k to it.toDouble() } }.toMap()
        // New lines, in order, read aloud.
        val fresh = mutableListOf<String>()
        for ((k, v) in Live.map(r["log"]).orEmpty().entries.sortedBy { it.key }) {
            if (!seenLog.add(k)) continue
            (Live.map(v)?.get("text") as? String)?.let { fresh += it }
        }
        if (fresh.isNotEmpty()) {
            val numbered = fresh.map { logCount++; Line(logCount, it) }
            log = (numbered.reversed() + log).take(40)
            Speech.announce(fresh.joinToString(" "))
        }
        val st = r["status"] as? String ?: "lobby"
        if (st != roomStatus) {
            roomStatus = st
            when (st) {
                "playing" -> stage = Stage.playing
                "won", "lost" -> { stage = Stage.over; payOut(st == "won") }
                "closed" -> {
                    stage = Stage.over
                    Speech.announce("The host ended the run.")
                    payOut(false)
                    // The reason stays on screen with the rewards.
                    status = "The host ended the run. $status"
                }
            }
        }
        if (isHost) hostStep()
    }

    private fun tick() {
        val path = room ?: return
        tree.set("$path/beat/$myId", now)
        if (isHost) hostStep()
        // The host's device went quiet: the run can't go on.
        val hb = beats[hostId]
        if (!isHost && roomStatus in listOf("lobby", "playing") && hb != null && now - hb > 60_000) {
            roomStatus = "closed"
            stage = Stage.over
            say("The host left, so the run is over.")
            payOut(false)
            stop()
        }
    }

    // The host runs the fight

    private fun hostStep() {
        val path = room ?: return
        var f = foe ?: return
        if (!isHost || roomStatus != "playing" || resolving || shopOpen || f.hp <= 0 || round <= 0) return
        val standing = party.filter { it.alive }
        val allIn = standing.all { actions[it.id] != null }
        val timedOut = now - roundStart > Coop.roundSeconds * 1000
        if (!allIn && !timedOut) return
        resolving = true
        val r = Coop.resolve(party, f, actions, dice)
        f = r.foe
        val lines = r.lines.toMutableList()
        if (timedOut && !allIn) lines.add(0, "⏱ Time's up — anyone who hadn't chosen attacks.")
        val update = mutableMapOf<String, Any?>("foe" to f.dict, "actions" to null)
        write(r.party, update)
        when {
            r.foeDown -> when {
                raid != null -> { lines += "🏆 ${f.name} falls! The raid is won!"; update["status"] = "won" }
                floor >= Coop.floors -> { lines += "👑 ${f.name} is defeated! The party has conquered $dungeon!"; update["status"] = "won" }
                fight < Coop.fightsPerFloor -> {
                    lines += "✨ Fight won! Everyone catches their breath and heals a little."
                    update["round"] = 0
                    val rested = Coop.rest(r.party, false)
                    val nextFight = fight + 1
                    val fl = floor
                    after(3000) { startFight(fl, nextFight, rested) }
                }
                else -> {
                    lines += "✨ Floor $floor cleared! Everyone heals, and the fallen get back up."
                    lines += "🛒 The merchant is here for 15 seconds: potions are ${Coop.potionPrice} gold each, with your own gold."
                    update["round"] = 0
                    update["shop"] = true
                    write(Coop.rest(r.party, true), update)
                    val next = floor + 1
                    after(15_000) {
                        val p = party.map { it.copy(potions = minOf(Coop.maxPotions, it.potions + (buys[it.id] ?: 0))) }
                        tree.update(path, mapOf("shop" to false, "buys" to null))
                        startFight(next, 1, p)
                    }
                }
            }
            r.partyDown -> { lines += "💀 The whole party has fallen on floor $floor."; update["status"] = "lost" }
            else -> {
                update["round"] = round + 1
                update["roundStart"] = now
                // The raid boss enrages once, after enough rounds.
                if (raid != null && round == Coop.raidEnrageRound) {
                    f = Coop.enrage(f)
                    update["foe"] = f.dict
                    lines += "🔥 ${f.name} is ENRAGED! Its attacks are twice as strong. Finish it!"
                }
            }
        }
        tree.update(path, update) { resolving = false }
        addLog(lines)
    }

    /** The players' changing numbers, as room paths. */
    private fun write(players: List<Coop.Player>, u: MutableMap<String, Any?>) {
        for (p in players) for ((k, v) in listOf("hp" to p.hp, "potions" to p.potions, "sp" to p.sp, "shield" to p.shield, "shots" to p.shots, "dealt" to p.dealt))
            u["players/${p.id}/$k"] = v
    }

    private fun after(ms: Long, f: () -> Unit) = main.postDelayed({ if (roomStatus == "playing") f() }, ms)

    /** The host sets up a fight: its enemy and everyone's numbers. */
    private fun startFight(next: Int, n: Int, party: List<Coop.Player>) {
        val path = room ?: return
        val nf = Coop.foe(dungeon, next, party, dice)
        val u = mutableMapOf<String, Any?>("floor" to next, "fight" to n, "round" to 1, "roundStart" to now, "foe" to nf.dict)
        write(party, u)
        tree.update(path, u)
        addLog(listOf(if (nf.boss) "👑 Floor $next: the boss, ${nf.icon} ${nf.name}, ${nf.hp} HP. It changes when it's hurt. This is it."
            else "⬇ Floor $next, fight $n of ${Coop.fightsPerFloor}: ${nf.icon} ${nf.name}${if (nf.elite) ", an elite," else ""} ${nf.hp} HP."))
    }

    // Rewards, on each player's own device

    /** XP on the Endless Descent curve, for your real level (never lower). */
    private fun addXp(xp: Int): String {
        val ch = character ?: return ""
        val i = game.characters.indexOfFirst { it.created == ch.created }.takeIf { it >= 0 } ?: return ""
        var line = ""
        game.updateCharacter(i) { c ->
            var level = maxOf(1, c.persistLevel ?: 1)
            var have = (c.extra["persistXp"].asNumber()?.toInt() ?: 0) + xp
            val start = level
            while (true) { val need = AFKRun.xpToLevelUp(level) ?: break; if (have < need) break; have -= need; level++ }
            if (level >= AFKRun.maxLevel) have = 0
            c.persistLevel = level
            c.extra["persistXp"] = JsonPrimitive(have.toDouble())
            if (level > start) line = " ${c.name} reaches level $level!"
        }
        return line
    }

    /** Gold and XP every time; diamonds and raid gear on each character's first raid win of the day. */
    private fun payRaid(b: Coop.RaidBoss, won: Boolean) {
        val day = LocalDate.now().toString()
        val key = "raid_day_${character?.created?.toLong() ?: 0}"
        val prefs = game.context.getSharedPreferences("coop", android.content.Context.MODE_PRIVATE)
        val daily = won && prefs.getString(key, null) != day
        val r = Coop.raidReward(b, won, daily, dice)
        if (daily) prefs.edit().putString(key, day).apply()
        game.wallet.addGold(r.gold)
        if (r.diamonds > 0) game.wallet.addDiamonds(r.diamonds)
        r.item?.let { game.globalInventory.add(it) }
        val levelLine = addXp(r.xp)
        if (won) { game.pass(BattlePass.Event.Kill(false, true)); Sfx.play(R.raw.sfx_victory) }
        game.refresh()
        var text = if (won) "Victory! ${b.name} is defeated. You earn ${r.gold} gold and ${r.xp} XP" else "The raid failed. You earn ${r.gold} gold and ${r.xp} XP for trying"
        if (r.diamonds > 0) text += ", ${r.diamonds} diamonds"
        r.item?.let { text += ", and ${it.name}${it.statSpoken?.let { s -> ", $s" } ?: ""}. It's in your inventory at the Blacksmith" }
        text += ".$levelLine"
        if (won && !daily) text += " Diamonds and raid gear come once a day; this character already earned today's."
        status = text
        Speech.announce(text, 1.5)
        tidyLater()
    }

    private fun payOut(won: Boolean) {
        if (rewarded) return
        rewarded = true
        settlePotions()
        raid?.let { payRaid(it, won); return }
        val cleared = if (won) Coop.floors else maxOf(0, floor - 1)
        val gold = Coop.gold(cleared, won)
        if (gold > 0) game.wallet.addGold(gold)
        val xp = Coop.xp(cleared, won)
        val levelLine = if (xp > 0) addXp(xp) else ""
        if (cleared > 0) {
            repeat(if (won) cleared - 1 else cleared) { game.pass(BattlePass.Event.Kill(false, false)) }
            repeat(cleared) { game.pass(BattlePass.Event.Floor) }
        }
        if (won) {
            game.pass(BattlePass.Event.Kill(false, true))
            game.pass(BattlePass.Event.DungeonCleared)
            Sfx.play(R.raw.sfx_victory)
        }
        game.refresh()
        val text = when {
            won -> "Victory! The party cleared all ${Coop.floors} floors. You earn $gold gold and $xp XP.$levelLine"
            cleared > 0 -> "The run is over after $cleared floor${if (cleared == 1) "" else "s"}. You earn $gold gold and $xp XP.$levelLine"
            else -> "The run is over."
        }
        status = text
        Speech.announce(text, 1.5)
        tidyLater()
    }

    /** The host tidies up the room a little later. */
    private fun tidyLater() {
        if (!isHost) return
        val path = room ?: return
        main.postDelayed({ tree.remove(path) }, 120_000)
    }
}
