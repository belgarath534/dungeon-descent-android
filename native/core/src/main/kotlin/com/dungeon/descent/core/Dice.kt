package com.dungeon.descent.core

import kotlin.random.Random

/**
 * Source of randomness for the game (Dice.swift). Real play uses the system
 * generator; tests use a seeded one so the same fight plays out the same way.
 */
interface Dice {
    /** A random whole number in the range, both ends included (the web's `rnd(a, b)`). */
    fun roll(range: IntRange): Int
    /** True with the given probability (the web's `Math.random() < p`). */
    fun chance(p: Double): Boolean
}

class SystemDice : Dice {
    override fun roll(range: IntRange): Int = Random.nextInt(range.first, range.last + 1)
    override fun chance(p: Double): Boolean = Random.nextDouble() < p
}

/** Repeatable dice (SplitMix64): the same seed rolls exactly as on the iPhone. */
class SeededDice(seed: ULong) : Dice {
    var state: ULong = seed
        private set

    private fun next(): ULong {
        state += 0x9E3779B97F4A7C15uL
        var z = state
        z = (z xor (z shr 30)) * 0xBF58476D1CE4E5B9uL
        z = (z xor (z shr 27)) * 0x94D049BB133111EBuL
        return z xor (z shr 31)
    }

    private fun unit(): Double = (next() shr 11).toDouble() / (1uL shl 53).toDouble()

    override fun roll(range: IntRange): Int = range.first + (unit() * (range.last - range.first + 1)).toInt()
    override fun chance(p: Double): Boolean = unit() < p
}

/** Dice that give fixed answers, for tests that need an exact outcome. */
class LoadedDice(rolls: List<Int> = emptyList(), chances: List<Boolean> = emptyList()) : Dice {
    val rolls = ArrayDeque(rolls)
    val chances = ArrayDeque(chances)

    override fun roll(range: IntRange): Int {
        val r = rolls.removeFirstOrNull() ?: range.first
        return r.coerceIn(range.first, range.last)
    }

    override fun chance(p: Double): Boolean {
        if (p >= 1) return true
        if (p <= 0) return false
        return chances.removeFirstOrNull() ?: false
    }
}
