package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * Hide and Seek, single player (HideAndSeek.swift): a 7×7 house, you start in
 * one corner and the way out is in the other, and the Darkness Swallower
 * closes in one room on every move unless a Hide works.
 */
@Serializable
class HideAndSeek(
    var active: Boolean = true,
    var moves: Int = 0,
    var px: Int = 0,
    var py: Int = 0,
    val ex: Int = size - 1,
    val ey: Int = size - 1,
    var mx: Int = size - 1,
    var my: Int = 0,
    var hideCooldown: Int = 0,
    var hidSuccessPending: Boolean = false,
    var items: Int = 0,
) {
    data class HideItem(val name: String, val icon: String, val desc: String)

    enum class Outcome { none, wall, caught, escaped }

    class Step {
        var outcome = Outcome.none
        var desc = ""
        var event = ""
        var spoken = ""
    }

    enum class Direction { north, south, east, west }

    companion object {
        const val size = 7
        /** HS_CHASE_THRESHOLD: this close or closer, the chase music plays. */
        const val chaseDistance = 4

        val roomDescs = listOf(
            "A narrow hallway stretches ahead. The air is cold.",
            "You pass a door hanging off one hinge.",
            "Something scratches at the walls, far off.",
            "The floorboards creak with every step. You wince.",
            "A broken window lets in a sliver of moonlight.",
            "You hear breathing that is not yours.",
            "Dust hangs in the air, undisturbed until now.",
            "A hallway splits ahead. You pick one at random.",
            "Something moved, just at the edge of your hearing.",
            "The silence presses in on you.",
            "A chair lies on its side. You do not remember knocking it over.",
            "The walls narrow here. There is not much room to run.",
        )

        val hideItems = listOf(
            HideItem("Torn Curtain", "🧥", "Something to pull over yourself."),
            HideItem("Loose Floorboard", "🪵", "A gap just big enough to slip into."),
            HideItem("Old Coat Closet", "🚪", "Cracked open. Room for one."),
        )

        private val monsterStarts = listOf(size - 1 to 0, 0 to size - 1, size - 1 to size - 1, size - 1 to size / 2, size / 2 to size - 1)

        fun start(dice: Dice): HideAndSeek {
            val m = monsterStarts[dice.roll(0..monsterStarts.size - 1)]
            return HideAndSeek(mx = m.first, my = m.second)
        }

        private val warnings = mapOf(6 to "You can hear it somewhere behind you.", 4 to "It is getting closer. You should move faster.",
            2 to "It is right behind you. Hide, or run.", 1 to "It is almost on you.")
    }

    /** Rooms between you and it. */
    val distance get() = abs(px - mx) + abs(py - my)
    val chasing get() = distance <= chaseDistance

    /** Which way it is, for the growl's left-right panning (-1 left, 1 right). */
    val pan: Double
        get() {
            val dx = mx - px; val dy = my - py
            if (dx == 0 && dy == 0) return 0.0
            if (abs(dx) < abs(dy)) return 0.0
            return if (dx > 0) 0.8 else -0.8
        }

    /** How loud it sounds: closer is louder. */
    val volume get() = maxOf(0.15, 1 - distance * 0.08)

    /** hsMonsterAdvance: one room closer on the longer axis. */
    internal fun advance() {
        val dx = px - mx; val dy = py - my
        if (dx == 0 && dy == 0) return
        if (abs(dx) >= abs(dy)) mx += if (dx > 0) 1 else -1 else my += if (dy > 0) 1 else -1
    }

    /** hsMove */
    fun move(dir: Direction, dice: Dice): Step {
        val s = Step()
        if (!active) return s
        if (hideCooldown > 0) hideCooldown -= 1
        val moved = when (dir) {
            Direction.north -> if (py > 0) { py -= 1; true } else false
            Direction.south -> if (py < size - 1) { py += 1; true } else false
            Direction.west -> if (px > 0) { px -= 1; true } else false
            Direction.east -> if (px < size - 1) { px += 1; true } else false
        }
        if (!moved) {
            s.outcome = Outcome.wall
            s.spoken = "There is a wall that way. Try a different direction."
            return s
        }
        moves += 1
        if (hidSuccessPending) hidSuccessPending = false else advance()
        s.desc = roomDescs[dice.roll(0..roomDescs.size - 1)]
        var found: HideItem? = null
        if (items < 2 && dice.chance(0.20)) {
            val item = hideItems[dice.roll(0..hideItems.size - 1)]
            items += 1
            found = item
            s.event = "${item.icon} You spot a ${item.name}. ${item.desc}"
        }
        if (distance <= 0) {
            active = false
            s.outcome = Outcome.caught
            return s
        }
        if (px == ex && py == ey) {
            active = false
            s.outcome = Outcome.escaped
            return s
        }
        s.spoken = "Moving ${dir.name}. ${s.desc}" + (found?.let { " You spot a ${it.name}. ${it.desc} It will help you hide." } ?: "")
        warnings[distance]?.let { s.spoken += " $it" }
        return s
    }

    /** hsHide: 55%, or 80% using something you found. A good hide makes your next move safe. */
    fun hide(dice: Dice): Step {
        val s = Step()
        if (!active) return s
        if (hideCooldown > 0) {
            s.event = "⏳ Still catching your breath from last time."
            s.spoken = "You just hid. Give it a moment before trying again."
            return s
        }
        hideCooldown = 1
        val usedItem = items > 0
        if (usedItem) items -= 1
        if (dice.chance(0.55 + if (usedItem) 0.25 else 0.0)) {
            hidSuccessPending = true
            s.event = if (usedItem) "🫥 You duck out of sight and wait. It passes right by, unaware."
            else "🫥 You hold your breath. It passes by, closer than you'd like."
            s.spoken = (if (usedItem) "You hid using what you found. " else "You hid successfully. ") + "It lost your trail — your next move is safe."
        } else {
            advance()
            s.event = "🫥 You hide, but it senses you anyway."
            s.spoken = "It sensed you. Now $distance ${if (distance == 1) "room" else "rooms"} away."
            if (distance <= 0) {
                active = false
                s.outcome = Outcome.caught
            }
        }
        return s
    }
}
