package com.dungeon.descent.core

import kotlin.math.abs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/** THE STALKER FLOOR (Stalker.swift): the Darkness Swallower hunts you across a dark room. */
@Serializable
data class StalkerFloor(
    var px: Int = 2, var py: Int = 2,
    var ex: Int, var ey: Int,
    var escapes: Int = 0,
    /** 3D Mode's bigger room (7×7). Null is the web version's 5×5. */
    var grid: Int? = null,
) {
    val side get() = grid ?: size
    private val mid get() = side / 2

    val distance get() = abs(px - ex) + abs(py - ey)

    /** getStalkerDirection: which way it is, from you. */
    val direction: String
        get() {
            val dx = ex - px; val dy = ey - py
            if (abs(dx) >= abs(dy)) return if (dx > 0) "right" else "left"
            return if (dy > 0) "ahead" else "behind"
        }

    val pan get() = if (direction == "left") -0.8 else if (direction == "right") 0.8 else 0.0
    val growlVolume get() = maxOf(0.2, 1 - distance * 0.15)
    val stepVolume get() = maxOf(0.1, 1 - distance * 0.12)

    enum class Outcome { moved, escapedOnce, escaped, caught }

    /** stalkerMove: you step (a wall keeps you in place, but it still comes), then it closes in. */
    fun move(dir: String): Outcome {
        when (dir) {
            "north" -> py = maxOf(0, py - 1)
            "south" -> py = minOf(side - 1, py + 1)
            "west" -> px = maxOf(0, px - 1)
            "east" -> px = minOf(side - 1, px + 1)
        }
        if (distance == 0) return Outcome.caught
        closeIn()
        if (distance == 0) return Outcome.caught
        if (px == 0 || px == side - 1 || py == 0 || py == side - 1) {
            escapes++
            if (escapes >= escapesNeeded) return Outcome.escaped
            if (grid != null) {
                ex = if (px < mid) side - 1 else 0
                ey = if (py < mid) side - 1 else 0
            }
            px = mid; py = mid
            return Outcome.escapedOnce
        }
        return Outcome.moved
    }

    private fun closeIn() {
        val dx = px - ex; val dy = py - ey
        if (abs(dx) >= abs(dy)) ex += if (dx > 0) 1 else -1 else ey += if (dy > 0) 1 else -1
    }

    /** 3D Mode: every few seconds it takes a step on its own. True when that step reaches you. */
    fun creep(): Boolean {
        if (distance <= 0) return true
        closeIn()
        return distance == 0
    }

    private fun steps(n: Int) = "$n step${if (n != 1) "s" else ""}"

    val status get() = "🌑 ${steps(distance)} away — $direction.  Escapes: $escapes / $escapesNeeded"

    fun report(dir: String): String {
        val hint = if (direction == "ahead" || direction == "behind") " — $direction of you" else ""
        return when (distance) {
            1 -> "💀 The Darkness Swallower is right next to you. You can hear it breathe."
            2 -> "⚠️ It is 2 steps away$hint."
            else -> "👣 $dir. The Darkness Swallower is ${steps(distance)} away$hint."
        }
    }

    companion object {
        const val size = 5
        const val escapesNeeded = 3

        fun start(dice: Dice, threeD: Boolean = false): StalkerFloor {
            if (threeD) {
                val corners = listOf(0 to 0, 6 to 0, 0 to 6, 6 to 6)
                val e = corners[dice.roll(0..3)]
                return StalkerFloor(3, 3, e.first, e.second, grid = 7)
            }
            val edges = listOf(0 to 0, 4 to 0, 0 to 4, 4 to 4, 2 to 0, 2 to 4, 0 to 2, 4 to 2)
            val e = edges[dice.roll(0..edges.size - 1)]
            return StalkerFloor(ex = e.first, ey = e.second)
        }

        /** checkStalkerFloor: in The Shadow World from floor 3, 10% of rooms. */
        fun shouldStart(run: Run, dice: Dice) =
            run.dungeon == ShadowWorld.name && run.floor >= 3 && !run.inCombat && run.stalker == null && dice.chance(0.10)

        /** stalkerCaught: 35% of your max HP, but it leaves you standing. */
        fun caught(run: Run): Int {
            val dmg = jsRound(run.maxHp * 0.35)
            run.hp = maxOf(1, run.hp - dmg)
            run.stalker = null
            return dmg
        }

        /** stalkerEscaped: 150 gold and a Shadow World weapon or armor. */
        fun escaped(run: Run, wallet: Wallet, dice: Dice): Item? {
            run.stalker = null
            run.gold += 150
            wallet.addGold(150)
            val gear = ItemTables.loot(ShadowWorld.name).filter { it.isWeapon || it.isArmor }
            if (gear.isEmpty()) return null
            val item = gear[dice.roll(0..gear.size - 1)]
            run.inventory.add(item)
            return item
        }

        /** stalkerChooseFight: face it when it's one step away. */
        fun fight(run: Run): Enemy {
            run.stalker = null
            val hp = jsRound(run.maxHp * 1.5)
            val top = run.atk.last
            val e = Enemy("The Darkness Swallower", "🌑", hp, hp, jsRound(top * 1.2)..jsRound(top * 1.8), 80..150)
            e.setMechanic("corruptOnHit", JsonPrimitive(2.0))
            e.desc = "It has been waiting in this room for 3000 years. You chose to fight it. That was very brave. Possibly very stupid."
            return e
        }
    }
}
