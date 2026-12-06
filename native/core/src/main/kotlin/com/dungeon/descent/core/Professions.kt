package com.dungeon.descent.core

/** Profession bonuses (Professions.swift). */
object Professions {
    /** The start of a run, after the saved items are loaded into the bag. */
    fun start(run: Run, prof: String): List<String> = when (prof) {
        "Street Rat" -> {
            run.fleeBonus += 0.20
            if ("smoke-bomb" !in run.unlockedSkills) run.unlockedSkills = run.unlockedSkills + "smoke-bomb"
            listOf("🐀 Street Rat — Smoke Bomb learned, and +20% flee chance.")
        }
        "Tinkerer" -> {
            repeat(2) { run.inventory.add(Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "Restores 40 HP.", heal = 40)) }
            listOf("🔧 Tinkerer — 2 Health Potions packed, and skills cost 2 less SP.")
        }
        else -> emptyList()
    }

    /** Tinkerer: every skill costs 2 less SP. */
    fun skillCostCut(run: Run) = if (run.prof == "Tinkerer") 2 else 0

    /** Warden: the first debuff each floor slides off. True when it does. */
    fun wardenBlocks(run: Run, log: MutableList<String>): Boolean {
        if (run.prof != "Warden" || run.wardenFloor == run.floor) return false
        run.wardenFloor = run.floor
        log.add("🛡 Warden — you shrug off the effect. (Once a floor.)")
        return true
    }
}
