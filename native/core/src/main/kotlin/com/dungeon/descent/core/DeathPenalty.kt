package com.dungeon.descent.core

/**
 * 12.2: losing a normal dungeon run costs half the gold you carry. Gold in
 * your Home safe is never touched. Challenges and co-op don't count.
 */
object DeathPenalty {
    const val share = 0.5

    /** Takes half the carried gold; returns how much was lost. */
    fun apply(run: Run, wallet: Wallet): Int {
        val lost = (wallet.gold * share).toInt()
        if (lost <= 0 || !wallet.spendGold(lost)) return 0
        run.gold = maxOf(0, run.gold - lost)
        return lost
    }

    fun line(lost: Int, safe: Int): String =
        "💰 You drop half the gold you carried: $lost gold is lost in the dungeon." +
            if (safe > 0) " The $safe gold in your Home safe is safe." else " Gold kept in your Home safe is never lost."
}
