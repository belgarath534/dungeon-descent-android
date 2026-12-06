package com.dungeon.descent.core

import kotlinx.serialization.Serializable

/**
 * Boss riddles: once a boss fight, 22% of your turns against a boss still
 * standing, it asks a riddle. 30 seconds to choose one of three answers:
 * right heals 59 HP, wrong (or too slow) makes its attack 25% stronger.
 * The answers are shuffled.
 */
object BossRiddles {
    @Serializable
    data class Riddle(val question: String, /** In the order shown. */ val answers: List<String>, val correct: Int)

    internal val all: List<Pair<String, List<String>>> = listOf(
        "I have cities, but no houses live there. I have mountains, but no trees grow there. I have water, but no fish swim there. What am I?" to listOf("A map", "A dream", "A mirror"),
        "The more you take, the more you leave behind. What am I?" to listOf("Footsteps", "Memories", "Gold"),
        "I speak without a mouth and hear without ears. I have no body, but I come alive with wind. What am I?" to listOf("An echo", "A shadow", "A flame"),
        "I have hands but cannot clap. I have a face but no eyes. I tell you something important, but I never speak. What am I?" to listOf("A clock", "A statue", "A corpse"),
        "What can run but never walks, has a mouth but never talks, has a head but never weeps, has a bed but never sleeps?" to listOf("A river", "A shadow", "The wind"),
        "I am always hungry and must always be fed. The finger I touch will soon turn red. What am I?" to listOf("Fire", "Poison", "A blade"),
        "The man who makes it does not need it. The man who buys it does not use it. The man who uses it does not know it. What is it?" to listOf("A coffin", "A weapon", "A crown"),
        "What has roots as nobody sees, is taller than trees, up, up, up it goes, and yet never grows?" to listOf("A mountain", "A dungeon", "A grave"),
        "I am not alive, but I grow. I have no lungs, but I need air. I have no mouth, but water kills me. What am I?" to listOf("Fire", "Darkness", "Stone"),
        "What gets stronger the more you take away from it?" to listOf("A hole", "A wound", "A shadow"),
        "I have no eyes, no ears, no mouth — yet I see everything that enters this place. What am I?" to listOf("The dungeon", "The dark", "The door"),
        "Alive without breath, cold as death, never thirsty, ever drinking. What am I?" to listOf("A fish", "A ghost", "The hollow"),
    )

    const val seconds = 30
    const val heal = 59

    /** After your turn: maybe a riddle (rollBossRiddle). */
    fun roll(run: Run, dice: Dice): Riddle? {
        val e = run.enemy
        if (!run.inCombat || e == null || !e.isBoss || e.isDead || run.fight.riddleAsked || !dice.chance(0.22)) return null
        run.fight.riddleAsked = true
        val (q, a) = all[dice.roll(0..all.size - 1)]
        // Shuffle the three answers; the first in the table is the right one.
        val order = mutableListOf(0, 1, 2)
        for (i in 2 downTo 1) { val j = dice.roll(0..i); val t = order[i]; order[i] = order[j]; order[j] = t }
        return Riddle(q, order.map { a[it] }, order.indexOf(0))
    }

    /** The line the boss speaks (showBossRiddle). */
    fun spoken(r: Riddle): String =
        "The boss pauses. It speaks. ${r.question} " +
            r.answers.withIndex().joinToString(" ") { "Answer ${it.index + 1}: ${it.value}." } +
            " You have $seconds seconds."

    /** answerBossRiddle: null for running out of time. */
    fun answer(run: Run, r: Riddle, choice: Int?): Pair<Boolean, String> {
        if (choice == r.correct) {
            run.hp = minOf(run.maxHp, run.hp + heal)
            return true to "✓ Correct. The boss is silent. You feel stronger. +$heal HP."
        }
        run.enemy?.let { e ->
            val lo = jsRound(e.atk.first * 1.25); val hi = jsRound(e.atk.last * 1.25)
            run.enemy = e.copy(atk = lo..maxOf(lo, hi))
        }
        return false to (if (choice == null) "Time is up. " else "") + "✗ Wrong. The boss grows furious. Its attack increased by 25%."
    }
}
