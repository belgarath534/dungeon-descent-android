package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * The boss timer: when a dungeon's boss appears you have 5 minutes (3 in The
 * Hollow, one less in Insane) to bring it below half its HP. Run out and the
 * boss's attack grows 25% and a minion joins the fight.
 */
object BossTimer {
    fun seconds(run: Run): Int {
        var minutes = if (run.dungeon == "The Hollow") 3 else 5
        if (run.difficulty == Difficulty.INSANE) minutes = maxOf(2, minutes - 1)
        return minutes * 60
    }

    /** Below half its HP: you beat the clock. */
    fun beaten(run: Run): Boolean {
        val e = run.enemy ?: return false
        return e.isBoss && e.hp <= jsRound(e.maxHp * 0.5)
    }

    internal fun minionName(dungeon: String) = when (dungeon) {
        "The Hollow" -> "Hollow Shade"
        "The Ashbound Wastes" -> "Ash Wraith"
        "Frosthold Abyss" -> "Frost Revenant"
        "The Sunken Archives" -> "Drowned Scholar"
        else -> "Crypt Stalker"
    }

    /** Time's up. Returns the line to log. */
    fun enrage(run: Run, dice: Dice): String? {
        val e0 = run.enemy
        if (!run.inCombat || e0 == null || !e0.isBoss || e0.isDead) return null
        val lo = jsRound(e0.atk.first * 1.25); val hi = jsRound(e0.atk.last * 1.25)
        val e = e0.copy(atk = lo..maxOf(lo, hi))
        run.enemy = e
        // The minion: one of the dungeon's own first-tier enemies at this floor's strength.
        val pool = Bestiary.enemies(run.dungeon, run.difficulty).t1
        val name = minionName(run.dungeon)
        if (pool.isNotEmpty()) {
            val m = Enemy.spawn(pool[dice.roll(0..pool.size - 1)], floor = run.floor, playerLevel = run.level)
            m.name = name
            // It falls with its boss, so killing the boss still wins the dungeon.
            m.setMechanic("bossMinion", JsonPrimitive(true))
            run.foes = run.foes + m
        }
        return "⚠ TIME'S UP — ${e.name} grows impatient. Attack +25%. $name joins the fight!"
    }
}

/**
 * BOSS RETRY: killed by a final boss, you get one more try a run, for 15% of
 * your gold: back at half HP with one life, the boss back to full HP and its
 * first phase. Not in Hardcore or on Impossible.
 */
object BossRetry {
    fun offer(run: Run): Int? {
        val e = run.enemy ?: return null
        if (!e.isBoss || e.isDead || run.bossRetryUsed == true || run.hardcore || run.difficulty == Difficulty.IMPOSSIBLE ||
            run.lives > 0 || (Sanity.active(run) && Sanity.value(run) <= 0)) return null
        return run.gold * 15 / 100
    }

    fun retry(run: Run, wallet: Wallet): Int {
        val penalty = run.gold * 15 / 100
        run.bossRetryUsed = true
        run.gold = maxOf(0, run.gold - penalty)
        wallet.spendGold(minOf(penalty, wallet.gold))
        run.hp = maxOf(1, jsRound(run.maxHp * 0.5))
        run.lives = 1
        run.inCombat = true
        run.bossPhase = 1
        run.enemy?.let { run.enemy = it.copy(hp = it.maxHp) }
        return penalty
    }
}

/**
 * The pre-boss gauntlet: after the floor 10 Elite Guardian, one or two waves
 * of the dungeon's tier 2 enemies stand between you and the boss.
 */
object PreBossGauntlet {
    fun waves(dice: Dice) = if (dice.chance(0.5)) 1 else 2

    fun minion(run: Run, wave: Int, total: Int, dice: Dice): Enemy? {
        val pool = Bestiary.enemies(run.dungeon, run.difficulty).t2
        if (pool.isEmpty()) return null
        val t = pool[dice.roll(0..pool.size - 1)]
        val diff = when (run.difficulty) {
            Difficulty.NIGHTMARE -> 1.4; Difficulty.FORSAKEN -> 1.2; Difficulty.CONDEMNED -> 1.1; else -> 1.0
        }
        val ng = if (run.ngPlus) 1.15 else 1.0
        val hp = jsRound(t.hp * 1.2 * diff * ng)
        val lo = jsRound(t.atk.first * 1.1 * ng); val hi = jsRound(t.atk.last * 1.1 * ng)
        val e = Enemy(name = t.name, icon = t.icon, hp = hp, maxHp = hp, atk = lo..maxOf(lo, hi), gold = t.gold)
        e.mechanics = t.mechanics + ("preBossWave" to JsonPrimitive(wave.toDouble())) - "isElite"
        e.desc = t.desc
        return e
    }
}
