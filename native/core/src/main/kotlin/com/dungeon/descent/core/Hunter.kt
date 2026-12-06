package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * HUNTER MODE: something follows you through the dungeon, a room closer every
 * time you move or finish a fight. At two rooms you choose: fight it or
 * sprint away. If it reaches you, you lose a life.
 */
object Hunter {
    @Serializable
    data class State(
        /** Rooms behind you. */
        var dist: Int = 10,
        /** 2 from floor 2: it found your trail and moves faster. */
        var phase: Int = 1,
        /** Turns taken, for phase 2's extra step every third turn. */
        var turns: Int = 0,
    )

    sealed class Step {
        /** It came closer; the line to speak. */
        data class Closer(val dist: Int, val line: String) : Step()
        /** Two rooms or less, and you're not in a fight: fight or run. */
        data class Choose(val dist: Int, val line: String) : Step()
        /** It reached you. */
        data object Caught : Step()
    }

    /** hunterAnnounce's lines. */
    fun line(dist: Int): String = when {
        dist >= 8 -> "🏹 The hunter is far behind. $dist rooms away."
        dist == 7 -> "🏹 You hear distant footsteps. The hunter is 7 rooms away."
        dist == 6 -> "🏹 The hunter draws closer. 6 rooms away."
        dist == 5 -> "🏹 You can hear breathing in the dark. 5 rooms away."
        dist == 4 -> "🏹 The hunter is close. 4 rooms away. Keep moving."
        dist == 3 -> "🏹 THREE rooms away. You need to move. NOW."
        dist == 2 -> "🏹 TWO rooms. It can almost smell you. Fight or run."
        else -> "🏹 ONE room. It is right behind you. FIGHT OR RUN — NOW."
    }

    /** hunterTurn: one room closer; in its second phase an extra step every third turn. */
    fun advance(run: Run): Step? {
        val h = run.hunter?.copy() ?: return null
        h.turns += 1
        val steps = if (h.phase == 2 && h.turns % 3 == 0) 2 else 1
        h.dist = maxOf(0, h.dist - steps)
        run.hunter = h
        if (h.dist <= 0) return Step.Caught
        if (h.dist <= 2 && !run.inCombat) return Step.Choose(h.dist, line(h.dist))
        return Step.Closer(h.dist, line(h.dist))
    }

    /** advanceFloor: it falls 3 rooms behind on the stairs (at most 10), and from floor 2 it's on your trail. */
    fun newFloor(run: Run): String? {
        val h = run.hunter?.copy() ?: return null
        var said = ""
        if (run.floor >= 2 && h.phase == 1) {
            h.phase = 2
            said = "🏹 The hunter has found your trail. It is moving faster now. "
        }
        h.dist = minOf(10, h.dist + 3)
        run.hunter = h
        return said + "🏹 New floor. The hunter resets — now ${h.dist} rooms behind you."
    }

    /** hunterRun: you buy one more turn; it's right behind you. */
    fun sprint(run: Run): String {
        run.hunter = run.hunter?.copy(dist = 1)
        return "🏃 You sprint away! The hunter is ONE room behind you. Do NOT stop moving."
    }

    /** hunterFight: The Hunter, scaled to your level. It's a boss: no fleeing. */
    fun enemy(level: Int): Enemy {
        val hp = 60 + level * 20
        val g = 50 + level * 15
        val e = Enemy(name = "The Hunter", icon = "🏹", hp = hp, maxHp = hp, atk = (8 + level * 3)..(14 + level * 4), gold = g..g, isBoss = true)
        e.setMechanic("hunter", JsonPrimitive(true))
        return e
    }

    fun isHunter(e: Enemy) = (e.mechanics["hunter"] as? JsonPrimitive)?.let { !it.isString && it.content == "true" } == true

    /** hunterCatch: a life lost and it circles back to 8 rooms, or the run ends. False when that was your last life. */
    fun caught(run: Run): Boolean {
        run.inCombat = false
        run.enemy = null
        run.foes = emptyList()
        if (run.lives <= 1) {
            run.lives = 0
            run.hunter = null
            return false
        }
        run.lives -= 1
        run.hunter = run.hunter?.copy(dist = 8)
        return true
    }

    /** hunterSlain: Hunter Mode ends for the run, with its trophy and XP and gold. */
    fun slain(run: Run): Pair<Int, Int> {
        run.hunter = null
        run.inventory.add(Item(name = "Hunter's Trophy", icon = "🏹", type = "material",
            desc = "You killed the hunter. Proof that you are something the dungeon fears.", cost = 200))
        return (200 + run.level * 30) to (100 + run.level * 15)
    }

    /** The heartbeat's pace once it's 5 rooms or closer, in seconds between beats. */
    fun heartbeat(dist: Int): Double? = when {
        dist > 5 -> null; dist <= 1 -> 0.4; dist <= 2 -> 0.6; dist <= 3 -> 0.9; else -> 1.2
    }
}
