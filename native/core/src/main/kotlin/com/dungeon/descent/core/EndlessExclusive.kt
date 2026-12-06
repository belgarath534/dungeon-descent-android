package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/** Endless Descent's own enemies from floor 20 (EndlessExclusive in AFK.swift). */
object EndlessExclusive {
    data class Foe(val name: String, val icon: String, val hp: Int, val atk: IntRange, val special: String)

    /** AFKRun.exclusive */
    val exclusive: Map<String, List<Foe>> = mapOf(
        "t3" to listOf(
            Foe("The Hydra", "🐉", 95, 14..22, "hydra"),
            Foe("The Minotaur", "🐂", 110, 12..18, "minotaur"),
            Foe("The Colossus Spider", "🕷️", 80, 11..17, "spider"),
            Foe("The Watcher", "👁️", 70, 8..12, "watcher"),
            Foe("The Accumulator", "🔮", 88, 10..16, "accumulator"),
            Foe("Void Leech", "🌑", 75, 12..19, "void-leech"),
            Foe("The Eternal", "♾️", 100, 11..17, "eternal"),
            Foe("Soul Collector", "💜", 85, 13..20, "soul-collector"),
        ),
        "t4" to listOf(
            Foe("The Endless Knight", "💀", 130, 16..24, "endless-knight"),
            Foe("The Void Titan", "🌀", 150, 18..28, "void-titan"),
            Foe("The Dread Hydra", "🐲", 140, 15..22, "dread-hydra"),
            Foe("The Labyrinth Guard", "🗿", 160, 14..20, "labyrinth"),
        ),
    )

    private val descs = mapOf(
        "The Hydra" to "Attacks 3 times per turn. Each head is a separate strike.",
        "The Minotaur" to "Charges every 3 rounds for a devastating 3x damage strike.",
        "The Colossus Spider" to "Poisons AND freezes simultaneously. Hard to deal with.",
        "The Watcher" to "Does not attack. Gets 50% stronger every round you survive.",
        "The Accumulator" to "Absorbs damage dealt to it and reflects 20% back next turn.",
        "Void Leech" to "Drains 5 HP from you each turn regardless of combat outcome.",
        "The Eternal" to "Cannot be killed below 1 HP more than once per combat.",
        "Soul Collector" to "Steals 10 SP from you on each hit. High SP players beware.",
        "The Endless Knight" to "Respawns with 50% HP the first time you kill it.",
        "The Void Titan" to "HP and ATK scale with your current floor. Always a challenge.",
        "The Dread Hydra" to "Four heads. Four hits per turn. Deep floor terror.",
        "The Labyrinth Guard" to "Cannot be one-shot. Always survives at least 2 rounds.",
    )

    fun encounter(run: Run, dice: Dice): Enemy? {
        if (run.difficulty != Difficulty.ENDLESS || run.floor < 20) return null
        val pool = exclusive[if (run.floor >= 31) "t4" else "t3"] ?: return null
        if (pool.isEmpty() || !dice.chance(if (run.floor >= 31) 0.35 else 0.20)) return null
        val b = pool[dice.roll(0..pool.size - 1)]
        val scale = 1 + (run.floor - 1) * 0.06
        val hp = jsRound(b.hp * scale)
        val lo = jsRound(b.atk.first * scale); val hi = jsRound(b.atk.last * scale)
        val e = Enemy(name = b.name, icon = b.icon, hp = hp, maxHp = hp, atk = lo..maxOf(lo, hi), gold = (8 + run.floor)..(16 + run.floor))
        e.desc = "⚠ Special Endless Enemy. " + (descs[b.name] ?: "")
        e.setMechanic("endlessExclusive", JsonPrimitive(true))
        return e
    }
}
