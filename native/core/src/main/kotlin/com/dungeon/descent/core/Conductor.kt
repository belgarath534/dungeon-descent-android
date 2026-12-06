package com.dungeon.descent.core

import kotlinx.serialization.Serializable

/** 12.1 THE CONDUCTOR (Conductor.swift): move only while the music plays. */
@Serializable
data class ConductorHall(
    /** How deep it found you: deeper, the song is faster and the silences longer. */
    var floor: Int,
    /** Steps from the entrance to the door. */
    var length: Int = if (floor >= 8) 8 else 7,
    var step: Int = 0,
    /** Times it heard you move in the silence. */
    var caught: Int = 0,
    /** True while the music is stopped. */
    var silent: Boolean = false,
) {
    val left get() = length - step
    /** It plays the closer song for the last 3 steps. */
    val near get() = left <= 3

    enum class Outcome { moved, escaped, caught, taken }

    /** A step forward. In the silence it hears you: pushed back, and the third time it keeps you. */
    fun move(): Outcome {
        if (silent) {
            caught++
            if (caught >= catchesAllowed) return Outcome.taken
            step = maxOf(0, step - pushBack)
            return Outcome.caught
        }
        step++
        return if (step >= length) Outcome.escaped else Outcome.moved
    }

    data class Verse(val play: Double, val drag: Boolean, val stops: Boolean, val silence: Double)

    /** Deeper floors: shorter verses and longer silences; a third of the drags are fake-outs. */
    fun verse(dice: Dice): Verse {
        val deep = minOf(1.0, maxOf(0, floor - 3) / 7.0)
        val play = dice.roll(30..80) / 10.0 * (1 - 0.35 * deep)
        val drag = dice.chance(0.75)
        val stops = if (drag) !dice.chance(0.33) else true
        val silence = dice.roll(25..45) / 10.0 * (1 + 0.4 * deep)
        return Verse(play, drag, stops, silence)
    }

    /** How fast the song plays: 1 normally, a bit faster deeper down. */
    val tempo get() = 1 + minOf(0.25, maxOf(0, floor - 3) * 0.03)

    val status get() = "🎻 Step $step of $length. ${if (silent) "SILENCE — don't move." else "The music plays — move."}  Heard: $caught / $catchesAllowed"

    companion object {
        const val catchesAllowed = 3
        const val pushBack = 2
        /** A step this soon after the music stops still counts as in time. */
        const val grace = 0.6
        /** 12.2: the least time between two steps. */
        const val stepGap = 1.0

        /** From floor 3, not on a boss floor, at most once a floor, 3% of rooms. */
        fun shouldStart(run: Run, bossFloor: Boolean, dice: Dice) =
            run.floor >= 3 && !bossFloor && !run.inCombat && run.stalker == null && run.conductor == null &&
                run.conductorFloor != run.floor && dice.chance(0.03)

        fun start(run: Run): ConductorHall {
            val h = ConductorHall(run.floor)
            run.conductor = h
            run.conductorFloor = run.floor
            return h
        }

        /** Heard: a quarter of your max HP, but it leaves you standing. */
        fun heard(run: Run): Int {
            val dmg = jsRound(run.maxHp * 0.25)
            run.hp = maxOf(1, run.hp - dmg)
            return dmg
        }

        /** The third time: half your max HP, the floor's worth of gold, and you wake up outside. */
        fun taken(run: Run): Pair<Int, Int> {
            run.conductor = null
            val dmg = jsRound(run.maxHp * 0.5)
            run.hp = maxOf(1, run.hp - dmg)
            val gold = minOf(run.gold, 25 * run.floor)
            run.gold -= gold
            return dmg to gold
        }

        /** Through the door: gold, a piece of this dungeon's gear, and a page of its file. */
        fun escaped(run: Run, wallet: Wallet, dice: Dice): Pair<Int, Item?> {
            val h = run.conductor
            run.conductor = null
            val gold = 100 + 20 * run.floor - 15 * (h?.caught ?: 0)
            run.gold += gold
            wallet.addGold(gold)
            val gear = ItemTables.loot(run.dungeon).filter { it.isWeapon || it.isArmor }
            if (gear.isEmpty()) return gold to null
            val item = gear[dice.roll(0..gear.size - 1)]
            run.inventory.add(item)
            return gold to item
        }

        /** Anomaly 0-17's containment file: a new page each time you get through its hall. */
        val files = listOf(
            "Anomaly 0-17, \"The Conductor\". Threat Class: Unknown. It appears in a hall that was not there before. It faces away from you and conducts a lullaby no one is playing. Do not move without music.",
            "Addendum 1: It has never been seen to turn around. Every report says it knew exactly where the explorer was standing when the music stopped.",
            "Addendum 2: The lullaby slows and goes out of tune before it ends. Explorers learned to stop when it drags. Then, sometimes, it played on. It is learning too.",
            "Addendum 3: Explorers it kept were found outside the hall the next morning, unharmed but for the ears. They hum the song. They do not know the words. There are no words.",
            "Addendum 4: Recovered sheet music, one page, unsigned. The final bar is a rest that goes on forever. Someone has written in the margin: 'not yet'.",
            "Final entry: The hall has a door at each end. No one has ever used the one behind it. Do not try. Do not move without music.",
        )
    }
}
