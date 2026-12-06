package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/** The DDDI SECRET BOSS (DDDI.swift): the Grand Overseer, in three phases. */
object DDDI {
    const val name = "Grand Overseer of the DDDI"

    fun dress(b: Enemy) {
        b.name = name
        b.icon = "🏛️"
        b.hp = maxOf(280, b.hp)
        b.maxHp = b.hp
        b.desc = "THE DEPARTMENT OF DUNGEON DESCENT INCORPORATED HAS ARRIVED. The Grand Overseer materializes from a cloud of paperwork. Your dungeon record shows compliance violations."
        b.phaseMsg2 = "The Grand Overseer adjusts their robes. \"Your compliance record is insufficient.\" They hit harder."
        b.phaseMsg3 = "The Grand Overseer produces a 47-page document. \"Article IV, Section 12.\" The dungeon shakes."
        b.setMechanic("dddi", JsonPrimitive(true))
    }

    fun isOverseer(e: Enemy) = e.flag("dddi")

    /** The reward: 175 to 225 gold, +10 max HP and SP for the run (and 20 HP and 10 SP back). */
    fun defeated(run: Run, dice: Dice): Int {
        run.dddiDefeated = true
        val gold = 175 + dice.roll(0..50)
        run.gold += gold
        run.maxHp += 10
        run.hp = minOf(run.maxHp, run.hp + 20)
        run.maxSp += 10
        run.sp = minOf(run.maxSp, run.sp + 10)
        return gold
    }

    const val victoryLine = "COMPLIANCE ACHIEVED. You have defeated the Grand Overseer of the Department of Dungeon Descent Incorporated. The Department does not acknowledge this defeat. The Department does not care. Your suspension has been reduced to 358,999,999 years."
}
