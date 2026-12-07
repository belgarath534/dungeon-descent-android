package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * 12.0 THE HUNTING GROUNDS, TRACKING (Tracking.swift): hunt one beast by
 * sound. The forest is a grid; the beast hides a few steps away and wanders.
 * Listen, read its tracks, and walk or creep toward it. Reach it unseen for an
 * ambush, or set a trap, then fight. Legendary beasts break away once,
 * wounded. Everything the narrator says is a line id in hunt-lines.json.
 */
object Tracking {
    enum class Call { howl, snort, wings, hiss, growl }

    data class Prey(
        val id: String, val name: String, val icon: String, val call: Call, val hp: Int, val atk: IntRange,
        val gold: Int, val xp: Int, val trophy: String,
        /** Chance it moves each turn. */
        val wander: Double,
        /** Charges at you when it hears you (instead of running). */
        val aggressive: Boolean,
        val legendary: Boolean,
        /** The Bounty Rank that lets you hunt it. */
        val rank: Int,
    )

    val prey: List<Prey> = listOf(
        Prey("wolf", "Grey Wolf", "🐺", Call.howl, 70, 8..14, 60, 20, "Wolf Pelt", 0.30, false, false, 1),
        Prey("boar", "Wild Boar", "🐗", Call.snort, 90, 7..13, 55, 18, "Boar Tusk", 0.25, true, false, 1),
        Prey("owl", "Shadow Owl", "🦉", Call.wings, 50, 9..15, 65, 22, "Night Feather", 0.40, false, false, 1),
        Prey("serpent", "Vine Serpent", "🐍", Call.hiss, 60, 10..16, 70, 24, "Serpent Scale", 0.20, false, false, 2),
        Prey("stalker", "Night Stalker", "👁", Call.growl, 100, 13..19, 100, 32, "Stalker Fang", 0.35, true, false, 3),
        Prey("bear", "Cave Bear", "🐻", Call.growl, 130, 12..20, 110, 35, "Bear Claw", 0.20, true, false, 4),
        Prey("greyfang", "The Grey Fang", "🐺", Call.howl, 220, 14..22, 500, 120, "The Grey Fang's Crown", 0.40, false, true, 2),
        Prey("stag", "The White Stag", "🦌", Call.snort, 260, 12..20, 750, 160, "White Antler", 0.50, false, true, 4),
        Prey("swampking", "The Swamp King", "🐊", Call.hiss, 320, 16..26, 1000, 220, "The Swamp King's Eye", 0.30, true, true, 6),
        Prey("nightmother", "The Night Mother", "🦇", Call.wings, 380, 18..28, 1500, 300, "Moonlit Wing", 0.45, false, true, 8),
        Prey("forest", "The Forest Itself", "🌳", Call.growl, 500, 20..32, 3000, 500, "The Heartwood", 0.35, true, true, 10),
    )

    fun prey(id: String): Prey? = prey.firstOrNull { it.id == id }
    val common: List<Prey> get() = prey.filter { !it.legendary }
    val legends: List<Prey> get() = prey.filter { it.legendary }

    /** The forest runs from -size to size each way. */
    const val size = 6
    /** Tracking turns before the trail goes cold. */
    const val maxTurns = 40
    const val bandages = 3

    enum class Phase { tracking, found, fight, won, lost, cold }
    enum class Strike { attack, heavy, defend, bandage }

    @Serializable
    data class Hunt(
        var preyId: String,
        var bounty: Boolean,
        var phase: Phase = Phase.tracking,
        /** You and the beast on the grid (north is -y). */
        var x: Int = 0, var y: Int = 0, var px: Int = 0, var py: Int = 0,
        var noise: Int = 0,
        var turns: Int = 0,
        /** It noticed you before you reached it: no ambush. */
        var seen: Boolean = false,
        var hp: Int, var maxHp: Int, var atkLo: Int, var atkHi: Int, var def: Int,
        var bandages: Int = Tracking.bandages,
        var preyHp: Int, var preyMax: Int,
        /** Turns it stays caught in your trap. */
        var stuck: Int = 0,
        /** A legend breaks away once. */
        var fledOnce: Boolean = false,
    ) {
        val prey: Prey get() = prey(preyId) ?: Tracking.prey[0]
        val dx get() = px - x
        val dy get() = py - y
        val distance get() = maxOf(abs(dx), abs(dy))
    }

    /** Swift's rounded(): halves away from zero. */
    private fun round(d: Double): Int = (if (d < 0) -floor(-d + 0.5) else floor(d + 0.5)).toInt()

    /** The hunter: the character's class, stronger with level. */
    fun start(preyId: String, ch: PlayerCharacter, bounty: Boolean = false, dice: Dice): Hunt {
        val info = GameData.classInfo(ch.cls)
        val lv = maxOf(1, ch.persistLevel ?: 1)
        val p = prey(preyId) ?: prey[0]
        val h = Hunt(preyId = p.id, bounty = bounty, hp = info.maxHp + lv * 10, maxHp = info.maxHp + lv * 10,
            atkLo = info.atk.first + lv, atkHi = info.atk.last + lv, def = info.def, preyHp = p.hp, preyMax = p.hp)
        place(h, 5 + dice.roll(0..2), dice)
        return h
    }

    /** Puts the beast about [away] steps from you. */
    internal fun place(h: Hunt, away: Int, dice: Dice) {
        repeat(50) {
            val ang = dice.roll(0..359) * Math.PI / 180
            val nx = h.x + round(cos(ang) * away); val ny = h.y + round(sin(ang) * away)
            if (abs(nx) <= size && abs(ny) <= size && maxOf(abs(nx - h.x), abs(ny - h.y)) >= 2) {
                h.px = nx; h.py = ny; return
            }
        }
        h.px = if (h.x > 0) -size else size; h.py = if (h.y > 0) -size else size
    }

    private val directions = listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")

    /** One of the eight directions from you to (dx, dy): "north", "northeast" …. */
    fun direction(dx: Int, dy: Int): String {
        if (dx == 0 && dy == 0) return "north"
        val deg = (atan2(dx.toDouble(), (-dy).toDouble()) * 180 / Math.PI + 360) % 360
        return directions[((deg + 22.5) / 45).toInt() % 8]
    }

    fun distanceWord(d: Int) = if (d <= 1) "close" else if (d <= 3) "near" else "far"

    /** The line for hearing it from where you are. */
    fun hearLine(h: Hunt) = "hear_${h.prey.call.name}_${direction(h.dx, h.dy)}_${distanceWord(h.distance)}"

    // MARK: Tracking

    /** Walk (loud) or creep (quiet, but the beast gets an extra move) one step. */
    fun move(h: Hunt, d: Compass, sneak: Boolean, dice: Dice): List<String> {
        if (h.phase != Phase.tracking) return emptyList()
        val nx = h.x + d.dx; val ny = h.y + d.dy
        if (abs(nx) > size || abs(ny) > size) return listOf("tree")
        h.x = nx; h.y = ny
        h.noise += if (sneak) 1 else 3
        val out = mutableListOf((if (sneak) "sneak_" else "walk_") + d.name)
        if (h.dx == 0 && h.dy == 0) return out + reached(h)
        out += passTime(h, sneak, dice)
        return out
    }

    /** Stand still and listen: where the call comes from, and how far. */
    fun listen(h: Hunt, dice: Dice): List<String> {
        if (h.phase != Phase.tracking) return emptyList()
        return listOf(hearLine(h)) + passTime(h, false, dice)
    }

    /** Search the ground: fresh tracks point the way when it's close. */
    fun search(h: Hunt, dice: Dice): List<String> {
        if (h.phase != Phase.tracking) return emptyList()
        val found = dice.chance(if (h.distance <= 3) 0.85 else 0.55)
        val out = if (found) listOf("tracks_${direction(h.dx, h.dy)}_${if (h.distance <= 3) "fresh" else "old"}") else listOf("tracks_none")
        return out + passTime(h, false, dice)
    }

    /** A turn goes by: the noise fades, the beast may move or hear you. */
    internal fun passTime(h: Hunt, extraMove: Boolean, dice: Dice): List<String> {
        val out = mutableListOf<String>()
        h.turns += 1
        val p = h.prey
        val threshold = if (p.legendary) 3 else 4
        if (h.noise >= threshold && h.distance <= 3) {
            h.seen = true
            if (p.aggressive) {
                h.phase = Phase.fight
                h.px = h.x; h.py = h.y
                out += "heard_charge"
                out += preyTurn(h, false, dice)
                return out
            }
            out += "heard_flee"
            place(h, 4, dice)
            h.noise = 0
        } else if (h.noise >= threshold - 1 && h.distance <= 4) {
            out += "noise_warn"
        }
        repeat(if (extraMove) 2 else 1) { if (dice.chance(p.wander)) wander(h, dice) }
        h.noise = maxOf(0, h.noise - 1)
        if (h.turns >= maxTurns && h.phase == Phase.tracking) { h.phase = Phase.cold; out += "cold" }
        return out
    }

    internal fun wander(h: Hunt, dice: Dice) {
        val d = Compass.entries[dice.roll(0..3)]
        val nx = h.px + d.dx; val ny = h.py + d.dy
        if (abs(nx) > size || abs(ny) > size || (nx == h.x && ny == h.y)) return
        h.px = nx; h.py = ny
    }

    internal fun reached(h: Hunt): List<String> {
        h.phase = Phase.found
        // Walking right up to it gives you away.
        if (h.noise >= 3) h.seen = true
        return listOf("found_${h.preyId}")
    }

    // MARK: Found it

    /** Strike from hiding: double and a half damage if it hasn't noticed you. */
    fun ambush(h: Hunt, dice: Dice): List<String> {
        if (h.phase != Phase.found) return emptyList()
        h.phase = Phase.fight
        if (h.seen) return listOf("ambush_seen") + preyTurn(h, false, dice)
        val dmg = (dice.roll(h.atkLo..h.atkHi) * 2.5).toInt()
        return listOf("ambush") + hurtPrey(h, dmg)
    }

    /** Set a trap: it's caught for two turns, or it slips away. */
    fun trap(h: Hunt, dice: Dice): List<String> {
        if (h.phase != Phase.found) return emptyList()
        if (dice.chance(if (h.prey.legendary) 0.5 else 0.7)) {
            h.phase = Phase.fight
            h.stuck = 2
            return listOf("trap_ok")
        }
        h.phase = Phase.tracking
        h.seen = false
        h.noise = 0
        place(h, 2 + dice.roll(0..1), dice)
        return listOf("trap_fail")
    }

    fun face(h: Hunt): List<String> {
        if (h.phase != Phase.found) return emptyList()
        h.phase = Phase.fight
        return listOf("fight")
    }

    // MARK: Fighting

    fun strike(h: Hunt, s: Strike, dice: Dice): List<String> {
        if (h.phase != Phase.fight) return emptyList()
        val out = mutableListOf<String>()
        when (s) {
            Strike.attack -> { val dmg = dice.roll(h.atkLo..h.atkHi); out += "hit"; out += hurtPrey(h, dmg) }
            Strike.heavy -> if (dice.chance(0.25)) out += "miss"
                else { out += "hit_hard"; out += hurtPrey(h, (dice.roll(h.atkLo..h.atkHi) * 1.6).toInt()) }
            Strike.defend -> { out += "defend"; out += hurtPrey(h, maxOf(1, dice.roll(h.atkLo..h.atkHi) / 2)) }
            Strike.bandage -> {
                if (h.bandages <= 0) return listOf("no_bandage")
                h.bandages -= 1
                h.hp = minOf(h.maxHp, h.hp + h.maxHp * 35 / 100)
                out += "bandage"
            }
        }
        if (h.phase == Phase.fight) out += preyTurn(h, s == Strike.defend, dice)
        return out
    }

    /** Your blow lands: it weakens, breaks away (a legend, once) or falls. */
    internal fun hurtPrey(h: Hunt, dmg: Int): List<String> {
        val before = h.preyHp
        h.preyHp = maxOf(0, h.preyHp - dmg)
        if (h.preyHp == 0) {
            h.phase = Phase.won
            val out = mutableListOf("win_${h.preyId}")
            if (h.prey.legendary) out += "legend_done"
            if (h.bounty) out += "bounty_done"
            return out
        }
        if (h.prey.legendary && !h.fledOnce && h.preyHp * 2 <= h.preyMax) {
            h.fledOnce = true
            h.phase = Phase.tracking
            h.stuck = 0
            h.seen = false
            h.noise = 0
            h.turns = maxOf(0, h.turns - 10)
            place(h, 4, SeededDice((h.preyHp * 31 + h.turns).toULong()))
            return listOf("legend_flee")
        }
        if (h.preyHp * 4 <= h.preyMax && before * 4 > h.preyMax) return listOf("prey_dying")
        if (h.preyHp * 2 <= h.preyMax && before * 2 > h.preyMax) return listOf("prey_weak")
        return emptyList()
    }

    /** The beast's turn: caught, or it strikes (a quarter as hard when you defend). */
    internal fun preyTurn(h: Hunt, defending: Boolean, dice: Dice): List<String> {
        if (h.stuck > 0) { h.stuck -= 1; return listOf("its_stuck") }
        val before = h.hp
        var dmg = maxOf(1, dice.roll(h.prey.atk) - h.def)
        if (defending) dmg = maxOf(1, dmg / 4)
        h.hp = maxOf(0, h.hp - dmg)
        val out = mutableListOf(if (defending) "blocked" else if (dmg * 100 >= h.maxHp * 15) "its_hit_hard" else "its_hit")
        if (h.hp == 0) { h.phase = Phase.lost; out += "lost"; return out }
        if (h.hp * 4 <= h.maxHp && before * 4 > h.maxHp) out += "badly_hurt"
        else if (h.hp * 2 <= h.maxHp && before * 2 > h.maxHp) out += "hurt"
        return out
    }

    // MARK: Rewards and records

    data class Reward(val gold: Int, val xp: Int, val trophy: String)

    /** What a won hunt pays: a bounty pays double gold and half again the XP. */
    fun reward(h: Hunt): Reward? {
        if (h.phase != Phase.won) return null
        val p = h.prey
        return Reward(p.gold * (if (h.bounty) 2 else 1), if (h.bounty) p.xp * 3 / 2 else p.xp, p.trophy)
    }

    /**
     * Pays a won hunt into the save: gold, Bounty Rank XP, the trophy, the
     * bounty and the legend. Returns the reward and a new rank, if any.
     */
    fun collect(h: Hunt, store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis()): Pair<Reward, com.dungeon.descent.core.Hunt.Rank?>? {
        val r = reward(h) ?: return null
        wallet.addGold(r.gold)
        val up = com.dungeon.descent.core.Hunt.addXP(r.xp, store)
        val t = trophies(store).toMutableMap()
        t[h.preyId] = (t[h.preyId] ?: 0) + 1
        store.setItem("dd_hunt_trophies", GameJson.encodeToString(trophyMap, t))
        if (h.prey.legendary) {
            val l = legendsSlain(store)
            if (h.preyId !in l) store.setItem("dd_hunt_legends", GameJson.encodeToString(strings, l + h.preyId))
        }
        if (h.bounty) {
            val b = bountyState(store, now)
            if (h.preyId !in b.done) b.done = b.done + h.preyId
            store.setItem("dd_hunt_bounties", GameJson.encodeToString(Bounties.serializer(), b))
        }
        return r to up
    }

    private val trophyMap = MapSerializer(String.serializer(), Int.serializer())
    private val strings = ListSerializer(String.serializer())

    fun trophies(store: GameStore): Map<String, Int> =
        store.getItem("dd_hunt_trophies")?.let { runCatching { GameJson.decodeFromString(trophyMap, it) }.getOrNull() } ?: emptyMap()

    fun legendsSlain(store: GameStore): List<String> =
        store.getItem("dd_hunt_legends")?.let { runCatching { GameJson.decodeFromString(strings, it) }.getOrNull() } ?: emptyList()

    // MARK: Daily bounties

    @Serializable
    data class Bounties(var day: String, var done: List<String> = emptyList())

    internal fun utcDay(now: Long): Pair<String, Int> {
        val n = floor(now / 1000.0 / 86400).toInt()
        val d = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC)
        return "%04d-%02d-%02d".format(d.year, d.monthValue, d.dayOfMonth) to n
    }

    /** Today's three bounties (UTC), the same for everyone: beasts your rank can hunt. */
    fun bounties(rank: Int, now: Long = System.currentTimeMillis()): List<Prey> {
        val n = utcDay(now).second
        val pool = common.filter { it.rank <= maxOf(1, rank) }.toMutableList()
        val out = mutableListOf<Prey>()
        var s = n * 7 + 31_000
        while (out.size < 3 && pool.isNotEmpty()) {
            val i = (Challenges.seeded(s) * pool.size).toInt() % pool.size
            out += pool.removeAt(i)
            s += 1
        }
        return out
    }

    fun bountyState(store: GameStore, now: Long = System.currentTimeMillis()): Bounties {
        val day = utcDay(now).first
        store.getItem("dd_hunt_bounties")?.let { runCatching { GameJson.decodeFromString(Bounties.serializer(), it) }.getOrNull() }
            ?.takeIf { it.day == day }?.let { return it }
        return Bounties(day)
    }
}

/**
 * The narrator's lines (hunt-lines.json, made by swift/tools/hunt-lines.py):
 * each id has English and Portuguese text, and a recording of each.
 */
object HuntLines {
    val all: Map<String, Map<String, String>> by lazy {
        val text = HuntLines::class.java.getResourceAsStream("/hunt-lines.json")?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: return@lazy emptyMap()
        runCatching { GameJson.decodeFromString(MapSerializer(String.serializer(), MapSerializer(String.serializer(), String.serializer())), text) }
            .getOrNull() ?: emptyMap()
    }

    /** The words of a line: Portuguese when [pt], else English (the id when unknown). */
    fun text(id: String, pt: Boolean = false): String {
        val l = all[id] ?: return id
        return (if (pt) l["pt"] else null) ?: l["en"] ?: id
    }
}
