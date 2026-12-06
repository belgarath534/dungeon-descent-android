package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/** The fight (Combat.swift). Being ported; picking enemies comes first. */
object Combat {
    /** The New Game+ count for enemy scaling, or null outside New Game+. */
    fun ngCount(run: Run): Int? {
        if (!run.ngPlus) return null
        val n = run.ngPlusCount ?: 1
        return if (n == 0) 1 else n
    }

    private fun scale(e: Enemy, m: Double) {
        e.hp = jsRound(e.hp * m)
        e.maxHp = e.hp
        val lo = jsRound(e.atk.first * m); val hi = jsRound(e.atk.last * m)
        e.atk = lo..maxOf(lo, hi)
    }

    /** The Void Curse (a Void Reaper left standing): 50% more HP and attack. */
    internal fun cursed(e: Enemy) = scale(e, 1.5)

    /** A special enemy that takes the room: the Void Curse and the run's challenges shape it. */
    private fun special(e: Enemy, run: Run): Enemy {
        if (run.worldCurse) cursed(e)
        Challenges.shape(e, run)
        return e
    }

    /** Picks and scales the next normal enemy for the current floor. */
    fun nextEnemy(run: Run, dice: Dice): Enemy {
        val tables = Bestiary.enemies(run.dungeon, run.difficulty)
        // 15% elite chance from floor 4 (enterRoom).
        val elite = run.floor >= 4 && tables.elites.isNotEmpty() &&
            dice.chance(if (run.difficulty == Difficulty.IMPOSSIBLE) 0.30 else 0.15)
        val pool = if (elite) tables.elites else tables.pool(run.floor)
        if (!elite) {
            // 12.1: Insane Mode's own enemies.
            Sanity.encounter(run, dice)?.let { return it }
            EndlessExclusive.encounter(run, dice)?.let { return it }
            NewFoes.encounter(run, dice)?.let { return it }
            TimeDescender.encounter(run, dice)?.let { return special(it, run) }
            Medusa.encounter(run, dice)?.let { return special(it, run) }
            WhisperingForest.shade(run, dice)?.let { return special(it, run) }
            Corruption.hunter(run, dice)?.let { return special(it, run) }
            DailyChallenge.nightmareEnemy(run, dice)?.let { return special(it, run) }
            if (run.communityDungeon == null) {
                CommunityEnemies.spawn(run, dice)?.let { Legacy.shape(it, run); Prestige.shape(it, run); return it }
            }
            Events.seasonalEnemy(run, dice)?.let { Challenges.shape(it, run); return it }
        }
        val t = pool[dice.roll(0..pool.size - 1)]
        val e = Enemy.spawn(t, run.floor, run.level, ngCount(run), run.difficulty == Difficulty.ENDLESS)
        // The event's enemy strength scales normal enemies too.
        if (!elite) Events.bonuses(run.event)?.enemyMult?.let { if (it != 1.0) scale(e, it) }
        // The Hollow's Full Moon: 20% stronger.
        run.weather?.enemyMult?.let { if (it != 1.0) scale(e, it) }
        if (!elite) DailyChallenge.shape(e, run)
        if (!elite) CommunityDungeons.dress(e, run, dice)
        // 12.1: The Nameless hides its name until you land a hit.
        if (e.flag("hiddenName") && e.mechanics["trueName"] == null) {
            e.setMechanic("trueName", JsonPrimitive(e.name))
            e.name = "Something Without a Name"
        }
        SecretCodes.shape(e, dice)
        if (run.worldCurse) cursed(e)
        Challenges.shape(e, run)
        Legacy.shape(e, run); Prestige.shape(e, run)
        return HollowAbyssal.prepare(e, run)
    }

    /**
     * Floor 10's Elite Guardian before the boss (startEliteGauntlet): a tier 3
     * enemy of the dungeon with 50% more HP and 30% more attack.
     */
    fun eliteGuardian(run: Run, dice: Dice): Enemy {
        val pool = Bestiary.enemies(run.dungeon, run.difficulty).t3
        val t = pool[dice.roll(0..pool.size - 1)]
        val ng = if (run.ngPlus) 1.20 else 1.0
        val diff = when (run.difficulty) {
            Difficulty.NIGHTMARE -> 1.5
            Difficulty.FORSAKEN -> 1.3
            Difficulty.CONDEMNED -> 1.15
            else -> 1.0
        }
        val hp = jsRound(t.hp * 1.5 * ng * diff)
        val lo = jsRound(t.atk.first * 1.3 * ng); val hi = jsRound(t.atk.last * 1.3 * ng)
        val e = Enemy(name = t.name, icon = t.icon, hp = hp, maxHp = hp, atk = lo..maxOf(lo, hi), gold = t.gold)
        e.isElite = true
        e.setMechanic("guardian", JsonPrimitive(true))
        Challenges.shape(e, run)
        Legacy.shape(e, run); Prestige.shape(e, run)
        return e
    }

    /** Picks and scales the boss for the run's dungeon. */
    fun nextBoss(run: Run, dice: Dice): Enemy {
        var pool = Bestiary.enemies(run.dungeon, run.difficulty).bosses
        // The Shadow World's floor 10 is The Echo; The Shapeshifter comes after it.
        if (run.dungeon == ShadowWorld.name) {
            val echoes = pool.filter { it.mechanics["isEcho"] == JsonPrimitive(true) }
            if (echoes.isNotEmpty()) pool = echoes
        }
        val t = pool[dice.roll(0..pool.size - 1)]
        val b = Enemy.spawnBoss(t, run.level, run.atk.last, ngCount(run))
        CommunityDungeons.dressBoss(b, run)
        // The web version's secret boss: 2% of the time the Grand Overseer comes for the audit instead.
        if (run.dddiDefeated != true && run.communityDungeon == null && run.dungeon != ShadowWorld.name &&
            run.dungeon != SkyRuins.name && dice.chance(0.02)) DDDI.dress(b)
        if (run.worldCurse) cursed(b)
        Challenges.shape(b, run)
        Legacy.shape(b, run)
        return b
    }
}
