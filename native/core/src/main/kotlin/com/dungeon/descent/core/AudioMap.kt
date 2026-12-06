package com.dungeon.descent.core

import kotlin.math.abs

/**
 * 12.0 AUDIO MAP (AudioMap.swift): the floor played as sounds placed around
 * you, then a spoken summary. In 3D Mode each room you know of sounds from
 * where it really is (north in front, east to the right). Otherwise the floor
 * plays left to right like a progress bar: the rooms behind you, you, the
 * rooms still ahead, then the stairs (or the boss).
 */
object AudioMap {
    enum class Kind { you, explored, unexplored, stairs, boss, enemy, hunter }

    /** One sound. [x] is meters to the east, [z] meters to the south (negative is in front of you). */
    data class Cue(val kind: Kind, val x: Double, val z: Double, val delay: Double = 0.0)

    data class Map(val cues: List<Cue>, val summary: String)

    /** The most sounds a map plays. */
    const val maxCues = 18
    /** Seconds between sounds. */
    const val gap = 0.22

    const val legend = "A soft low note is a room you've been in, a brighter blip is a room you haven't entered, falling notes are the stairs and a deep growl is the boss."

    private fun s(n: Int) = if (n == 1) "" else "s"

    /** The map for the run as it stands. */
    fun build(run: Run, bossFloor: Int = 10, hunterFrom: Compass = Compass.south): Map {
        val isBossFloor = run.floor >= bossFloor && run.difficulty != Difficulty.ENDLESS
        val left = maxOf(0, run.floorRoomsNeeded - run.roomsOnFloor)
        var cues = mutableListOf(Cue(Kind.you, 0.0, 0.0))
        var summary = "Audio map. Floor ${run.floor}."
        val g = run.roomGraph

        if (g != null) {
            // Rooms you've seen, and the ones their doors lead to.
            val known = mutableListOf<Pair<RoomGraph.Cell, Boolean>>()
            val seen = mutableSetOf<String>()
            val all = g.cells.values.sortedWith(compareBy({ it.gy }, { it.gx }))
            for (c in all) if (c.visited && seen.add("${c.gx},${c.gy}")) known.add(c to true)
            for (c in all) {
                if (!c.visited) continue
                for (d in c.doors) {
                    val n = g.cell(c.gx + d.dx, c.gy + d.dy) ?: continue
                    if (!n.visited && seen.add("${n.gx},${n.gy}")) known.add(n to false)
                }
            }
            val here = g.here
            fun dist(c: RoomGraph.Cell) = abs(c.gx - here.gx) + abs(c.gy - here.gy)
            val others = known.filter { !(it.first.gx == here.gx && it.first.gy == here.gy) }
                .sortedWith(compareBy({ dist(it.first) }, { it.first.gx }, { it.first.gy }))
            for ((c, visited) in others.take(maxCues - 3)) {
                cues.add(Cue(if (visited) Kind.explored else Kind.unexplored, (c.gx - here.gx) * 2.0, (c.gy - here.gy) * 2.0))
            }
            val explored = known.count { it.second }
            val open = known.count { !it.second }
            summary += " $explored room${s(explored)} explored, $open you haven't entered yet."
            summary += " " + RoomGraph.exitsText(here)
        } else {
            // Left to right: done, you, ahead, the end.
            val total = minOf(maxCues - 3, maxOf(1, run.floorRoomsNeeded))
            val done = minOf(run.roomsOnFloor, total)
            val slots = total + 2
            fun x(i: Int) = if (slots <= 1) 0.0 else -4 + 8.0 * i / (slots - 1)
            cues = mutableListOf()
            for (i in 0 until done) cues.add(Cue(Kind.explored, x(i), 0.0))
            cues.add(Cue(Kind.you, x(done), 0.0))
            for (i in done until total) cues.add(Cue(Kind.unexplored, x(i + 1), 0.0))
        }

        // The end of the floor: at the far right of the line, or (3D Mode) right here once the floor is done.
        val endKind = if (isBossFloor) Kind.boss else Kind.stairs
        if (g == null) cues.add(Cue(endKind, 4.0, 0.0))
        else if (left == 0) cues.add(Cue(endKind, 0.0, -1.0))
        val end = if (isBossFloor) "the boss" else "the stairs"
        summary += when {
            left == 0 -> if (isBossFloor) " The boss is here." else " The floor is done: the stairs are open."
            g == null -> " ${run.roomsOnFloor} room${s(run.roomsOnFloor)} behind you, $left ahead, then $end."
            else -> " $left more room${s(left)} to find before $end."
        }

        // Who's here.
        run.enemy?.takeIf { it.hp > 0 }?.let { e ->
            cues.add(Cue(Kind.enemy, 0.0, -2.0))
            summary += " ${e.name} is in front of you."
        }
        run.hunter?.let { h ->
            val m = minOf(10, maxOf(1, h.dist)).toDouble()
            cues.add(Cue(Kind.hunter, hunterFrom.dx * m, hunterFrom.dy * m))
            summary += " " + Hunter.line(h.dist)
        }

        return Map(cues.mapIndexed { i, c -> c.copy(delay = i * gap) }.take(maxCues), summary)
    }
}
