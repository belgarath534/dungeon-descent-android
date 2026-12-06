package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject

/** A compass direction in 3D Mode's room grid (Room3D.swift). North is "ahead". */
@Serializable
enum class Compass {
    north, south, east, west;

    val dx get() = if (this == east) 1 else if (this == west) -1 else 0
    val dy get() = if (this == south) 1 else if (this == north) -1 else 0
    val opposite get() = when (this) { north -> south; south -> north; east -> west; west -> east }
}

/** 3D MODE: the floor as a connected grid of rooms with real walls and doors. */
@Serializable
data class RoomGraph(
    var cells: MutableMap<String, Cell> = mutableMapOf(),
    var gx: Int = 0,
    var gy: Int = 0,
    /** The way you last walked; the way you're facing. */
    var lastMove: Compass? = null,
) {
    @Serializable
    data class Cell(val gx: Int, val gy: Int, var doors: List<Compass> = emptyList(), var visited: Boolean = false) {
        fun has(d: Compass) = d in doors
    }

    /** A copy that shares nothing with this one. */
    fun copyDeep() = copy(cells = cells.mapValues { it.value.copy() }.toMutableMap())

    val here get() = cells[key(gx, gy)] ?: Cell(gx, gy)
    fun cell(x: Int, y: Int) = cells[key(x, y)]
    fun neighbor(d: Compass) = if (here.has(d)) cell(gx + d.dx, gy + d.dy) else null
    val unvisited get() = cells.values.count { !it.visited }

    fun extend(n: Int, dice: Dice) = grow(n, dice)

    private fun grow(n: Int, dice: Dice) {
        val order = cells.keys.sorted().toMutableList()
        var added = 0; var guard = 0
        while (added < n && guard < 2000) {
            guard++
            val fromKey = order[dice.roll(0..order.size - 1)]
            val from = cells[fromKey] ?: continue
            val dirs = Compass.entries.toMutableList()
            for (i in dirs.size - 1 downTo 1) { val j = dice.roll(0..i); val t = dirs[i]; dirs[i] = dirs[j]; dirs[j] = t }
            for (d in dirs) {
                val k = key(from.gx + d.dx, from.gy + d.dy)
                if (cells[k] != null) continue
                cells[k] = Cell(from.gx + d.dx, from.gy + d.dy, listOf(d.opposite))
                cells[fromKey] = from.copy(doors = from.doors + d)
                order.add(k)
                added++
                break
            }
        }
    }

    sealed interface Step {
        data object Wall : Step
        data class Entered(val firstVisit: Boolean) : Step
    }

    /** moveRoom3D: a door takes you through; a wall doesn't. */
    fun move(d: Compass): Step {
        if (!here.has(d)) return Step.Wall
        val target = cell(gx + d.dx, gy + d.dy) ?: return Step.Wall
        val first = !target.visited
        gx = target.gx; gy = target.gy; lastMove = d
        cells[key(gx, gy)] = target.copy(visited = true)
        return Step.Entered(first)
    }

    /** A room you walked into that didn't count stays new. */
    fun unvisitHere() { cells[key(gx, gy)]?.let { cells[key(gx, gy)] = it.copy(visited = false) } }

    /** Never run out of new rooms before the floor is done. */
    fun ensureRooms(needed: Int, dice: Dice) { if (unvisited < needed) grow(needed - unvisited, dice) }

    val exitsText get() = exitsText(here)

    /** 12.1: the first step toward the nearest room you haven't been in. */
    fun wayToNew(): Compass? {
        val seen = mutableSetOf(key(gx, gy))
        val queue = mutableListOf<Triple<Int, Int, Compass>>()
        for (d in Compass.entries) {
            if (!here.has(d)) continue
            val k = key(gx + d.dx, gy + d.dy)
            val c = cells[k] ?: continue
            if (k in seen) continue
            if (!c.visited) return d
            seen.add(k); queue.add(Triple(c.gx, c.gy, d))
        }
        var i = 0
        while (i < queue.size) {
            val (x, y, first) = queue[i++]
            val c = cell(x, y) ?: continue
            for (d in Compass.entries) {
                if (!c.has(d)) continue
                val k = key(x + d.dx, y + d.dy)
                val n = cells[k] ?: continue
                if (k in seen) continue
                if (!n.visited) return first
                seen.add(k); queue.add(Triple(n.gx, n.gy, first))
            }
        }
        return null
    }

    val wayToNewText: String
        get() {
            val d = wayToNew() ?: return ""
            return if (here.has(d) && cell(gx + d.dx, gy + d.dy)?.visited == false)
                " A new room is right through the ${d.name} door." else " The way to a new room is ${d.name}."
        }

    /** _corridorDepth: how many rooms run straight on through doors that way. */
    fun corridorDepth(d: Compass, max: Int = 3): Int {
        var depth = 0; var cur: Cell? = here; var x = gx; var y = gy
        while (depth < max) {
            val c = cur ?: break
            if (!c.has(d)) break
            x += d.dx; y += d.dy
            cur = cell(x, y) ?: break
            depth++
        }
        return depth
    }

    enum class Ahead { danger, good, mystery }

    data class Echo(val open: MutableList<Open> = mutableListOf(), val walls: MutableList<Compass> = mutableListOf(), var summary: String = "") {
        data class Open(val dir: Compass, val depth: Int, val ahead: Ahead?)
    }

    /** echoLocate: open doors, walls, and what stirs beyond the new ones. */
    fun echo(ahead: Ahead?): Echo {
        val e = Echo()
        val beyond = linkedMapOf<Ahead, MutableList<String>>()
        for (d in Compass.entries) {
            if (here.has(d)) {
                val a = if (neighbor(d)?.visited == false) ahead else null
                e.open.add(Echo.Open(d, corridorDepth(d), a))
                if (a != null) beyond.getOrPut(a) { mutableListOf() }.add(d.name)
            } else e.walls.add(d)
        }
        var s = if (e.open.isEmpty()) "Echo-location: walls on every side."
        else "Echo-location: open to the ${e.open.joinToString(", ") { it.dir.name }}." +
            (if (e.walls.isEmpty()) "" else " Wall to the ${e.walls.joinToString(", ") { it.name }}.")
        beyond[Ahead.danger]?.let { s += " Something dangerous stirs beyond the ${it.joinToString(", ")}." }
        beyond[Ahead.good]?.let { s += " Something promising lies beyond the ${it.joinToString(", ")}." }
        beyond[Ahead.mystery]?.let { s += " Something uncertain waits beyond the ${it.joinToString(", ")}." }
        e.summary = s
        return e
    }

    companion object {
        fun key(x: Int, y: Int) = "$x,$y"

        /** generate3DRoomGraph: a random walk from (0,0); the start room is one more than the floor needs. */
        fun generate(roomsNeeded: Int, dice: Dice): RoomGraph {
            val g = RoomGraph()
            g.cells[key(0, 0)] = Cell(0, 0, visited = true)
            g.grow(maxOf(2, roomsNeeded + 1) - 1, dice)
            return g
        }

        fun exitsText(cell: Cell): String {
            val exits = Compass.entries.filter { cell.has(it) }.map { it.name }
            return when (exits.size) {
                0 -> "No other doors from here."
                1 -> "A door to the ${exits[0]}."
                else -> "Doors to the ${exits.dropLast(1).joinToString(", ")} and ${exits.last()}."
            }
        }

        /** What the next new room holds, read from the floor's plan. */
        fun ahead(run: Run): Ahead? = when (run.roomPlan.getOrNull(run.roomsOnFloor)) {
            "cursed" -> Ahead.danger
            "treasure", "rest", "merchant" -> Ahead.good
            "secret" -> Ahead.mystery
            else -> null
        }
    }
}

/** The Beta Features switch and 3D Settings, in the web version's keys. */
object ThreeDMode {
    fun isOn(store: GameStore) = beta(store)["3dmode"] == true

    fun setOn(on: Boolean, store: GameStore) {
        val f = beta(store).toMutableMap(); f["3dmode"] = on
        store.setItem("dd_beta_features", GameJson.encodeToString(f))
    }

    fun beta(store: GameStore): Map<String, Boolean> {
        val s = store.getItem("dd_beta_features") ?: return mapOf("3dmode" to false)
        val o = runCatching { GameJson.parseToJsonElement(s).jsonObject }.getOrNull() ?: return mapOf("3dmode" to false)
        return o.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull?.let { k to it } }.toMap()
    }

    @Serializable
    data class Settings(var shadows: Boolean = false, var torchFlicker: Boolean = true, var fpsCounter: Boolean = false, var minimap: Boolean = true)

    fun settings(store: GameStore): Settings {
        val raw = store.getItem("dd_3d_settings") ?: return Settings()
        val o = runCatching { GameJson.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return Settings()
        val s = Settings()
        o.bool("shadows")?.let { s.shadows = it }
        o.bool("torchFlicker")?.let { s.torchFlicker = it }
        o.bool("fpsCounter")?.let { s.fpsCounter = it }
        o.bool("minimap")?.let { s.minimap = it }
        return s
    }

    fun save(s: Settings, store: GameStore) = store.setItem("dd_3d_settings", GameJson.encodeToString(s))
}
