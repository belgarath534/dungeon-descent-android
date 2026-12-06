package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * THE TIME DESCENDER (TimeDescender.swift): a rare two-phase fight.
 */
object TimeDescender {
    fun encounter(run: Run, dice: Dice): Enemy? {
        if (run.timeDescenderMet || run.floor < 6 || !dice.chance(0.15)) return null
        val hp = 70 + run.floor * 4
        val e = Enemy(name = "The Time Descender", icon = "⏳", hp = hp, maxHp = hp, atk = 14..24, gold = 0..0)
        e.desc = "Unbound by the dungeon's usual rules. Defeat it to force its second phase, The Clock."
        e.setMechanic("timeDescender", JsonPrimitive(true))
        return e
    }

    fun isDescender(e: Enemy) = e.flag("timeDescender")
    fun isClock(e: Enemy) = e.flag("clock")

    /** timeDescenderPhaseTwo */
    val clock: Enemy
        get() {
            val e = Enemy(name = "The Clock", icon = "🕰️", hp = 79, maxHp = 79, atk = 18..28, gold = 0..0)
            e.desc = "Your actions are locked while it ticks. One window to strike per cycle."
            e.setMechanic("timeDescender", JsonPrimitive(true))
            e.setMechanic("clock", JsonPrimitive(true))
            return e
        }

    fun hasChronoArmor(run: Run) = run.inventory.any { it.type == "chronoarmor" }

    /** One tick of the clock: 18–28, half while bracing. */
    fun tick(run: Run, dice: Dice): Int {
        var d = dice.roll(18..28)
        if (run.defending) d = maxOf(1, jsRound(d * 0.5))
        run.hp = maxOf(0, run.hp - d)
        return d
    }

    /** Your strike in the window. A heavy strike hits 60% harder but misses 30% of the time. */
    fun strike(run: Run, heavy: Boolean, defend: Boolean, dice: Dice): String {
        val e = run.enemy ?: return ""
        run.defending = defend
        if (defend) return "You brace yourself for the next cycle."
        if (heavy && dice.chance(0.30)) return "Miss! Your heavy strike missed the clock. It resumes."
        val bonus = run.totalAtkBonus
        var d = dice.roll((bonus + 8)..(bonus + 18))
        if (heavy) d = jsRound(d * 1.6)
        e.hp = maxOf(0, e.hp - d)
        run.enemy = e
        return "You strike the clock for $d. Clock HP: ${e.hp} of ${e.maxHp}."
    }

    /** timeDescenderVictory: 80–140 gold and 120 XP; the first win ever (dd_time_descender) leaves Chrono Armor. */
    fun victory(run: Run, store: GameStore, dice: Dice): Pair<Int, Boolean> {
        val gold = dice.roll(80..140)
        run.gold += gold
        run.enemy = null
        run.inCombat = false
        Progression.gainXP(run, 120)
        val first = !(store.getItem("dd_time_descender") ?: "").contains("\"defeated\":true")
        if (first) {
            store.setItem("dd_time_descender", "{\"defeated\":true}")
            run.inventory.add(Item(name = "Chrono Armor", icon = "⏳", type = "chronoarmor",
                desc = "Legendary. Negates the Time Descender clock cycle in all future encounters."))
        }
        return gold to first
    }
}
