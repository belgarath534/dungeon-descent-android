package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * The Whispering Forest's corruption (WhisperingForest.swift): a meter that
 * creeps up while you explore and jumps when The Shade hits you. At 100% the
 * forest takes a life. A Music Box every third floor clears it.
 */
object WhisperingForest {
    const val name = "The Whispering Forest"
    const val tickSeconds = 8.0
    /** 12.8: the meter climbs 3% per room walked into, not per second. */
    const val perRoom = 3
    const val potionCleanse = 10

    fun here(run: Run) = run.dungeon == name

    /** addCorruption: warnings at 50, 75 and 90; at 100 the forest takes you, then the meter empties. */
    fun corrupt(run: Run, amount: Int): List<String> {
        if (!here(run) || amount <= 0) return emptyList()
        val prev = run.forestCorruption
        val now = minOf(100, prev + amount)
        run.forestCorruption = now
        return when {
            now >= 100 -> {
                run.hp = 0; run.forestCorruption = 0
                listOf("🌲 Fully corrupted. The corruption consumes you. The forest claims another soul.")
            }
            prev < 90 && now >= 90 -> listOf("🌲 WARNING. Corruption at 90 percent. You are almost lost.")
            prev < 75 && now >= 75 -> listOf("🌲 Danger. Corruption at 75 percent. Find the Music Box or use a potion.")
            prev < 50 && now >= 50 -> listOf("🌲 Warning. Corruption at 50 percent.")
            else -> emptyList()
        }
    }

    /** Every third floor (3, 6 and 9) a Music Box waits on the path. */
    fun onFloor(run: Run): String? {
        if (!here(run) || run.floor % 3 != 0 || run.floor >= 10) return null
        run.inventory.add(musicBox)
        return "🎵 A Music Box was left on the path. It is in your inventory. Use it to clear corruption."
    }

    val musicBox: Item
        get() = Item(name = "Music Box", icon = "🎵", type = "keyitem",
            desc = "A small music box. In the Whispering Forest, its melody purges all corruption. Use it from your inventory.",
            extra = mapOf("isWhisperMusicBox" to JsonPrimitive(true)))

    fun isMusicBox(i: Item) = i.extra["isWhisperMusicBox"] == JsonPrimitive(true)

    /** spawnTheShade: 8% of fights from floor 9, in any dungeon. */
    fun shade(run: Run, dice: Dice): Enemy? {
        if (run.floor < 9 || !dice.chance(0.08)) return null
        val e = Enemy("The Shade", "🌑", 289, 289, 18..28, 40..70)
        e.desc = "Something darker than darkness. Sometimes strikes three times."
        e.setMechanic("shade", JsonPrimitive(true))
        return e
    }

    /** applyShadeSpecialHit: 30% of its attacks land three times. */
    fun shadeTriple(run: Run, dice: Dice, log: MutableList<String>): Boolean {
        val e = run.enemy ?: return false
        if (!e.flag("shade")) return false
        val triple = dice.chance(0.30)
        e.setMechanic("shadeTriple", JsonPrimitive(triple))
        if (triple) log.add("🌑 The Shade strikes THREE times!")
        return triple
    }

    /** In the forest, The Shade's hits corrupt: 12%, or 20% for a triple strike. */
    fun afterAttack(run: Run, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (!e.flag("shade") || !here(run)) return
        val n = if (e.mechanics["shadeTriple"] == JsonPrimitive(true)) 20 else 12
        log.add("🌲 +$n% corruption.")
        log.addAll(corrupt(run, n))
    }
}
