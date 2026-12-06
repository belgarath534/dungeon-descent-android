package com.dungeon.descent.core

/** The fight (Combat.swift). Being ported; helpers other files need come first. */
object Combat {
    /** The New Game+ count for enemy scaling, or null outside New Game+. */
    fun ngCount(run: Run): Int? {
        if (!run.ngPlus) return null
        val n = run.ngPlusCount ?: 1
        return if (n == 0) 1 else n
    }
}
