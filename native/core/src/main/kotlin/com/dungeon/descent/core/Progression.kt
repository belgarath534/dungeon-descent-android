package com.dungeon.descent.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * XP, level-ups, level points, kill rewards and lives (Progression.swift).
 * So far: the XP table, enemy tiers, gaining XP and level points. rewardKill and
 * handleDeath come with the systems they call.
 */
object Progression {
    /** XP needed to go from each level to the next (XP_TABLE). */
    val xpTable = listOf(0, 100, 220, 380, 580, 820, 1100, 1430, 1810, 2240, 9999)

    enum class Tier { T1, T2, T3, BOSS }

    /** Endless Descent's XP table (AFKRun.xpTable) and its level cap. */
    private val afkXpTable = listOf(0, 100, 220, 380, 580, 820, 1100, 1430, 1810, 2240)
    private const val afkMaxLevel = 50

    /**
     * The same curve as Endless Descent: the table to level 10, then 500
     * more a level (12.0.2; levels 10 to 25 used to need 9999 each).
     */
    /** Endless Descent's XP to the next level, or null at level 50 (AFKRun.xpToLevelUp). */
    fun afkXpToLevelUp(level: Int): Int? {
        if (level < 1 || level >= afkMaxLevel) return null
        return if (level < afkXpTable.size) afkXpTable[level] else afkXpTable.last() + (level - 9) * 500
    }

    const val afkLevelCap = 50

    fun xpNeeded(level: Int): Int {
        val l = maxOf(1, level)
        if (l >= afkMaxLevel) return 9999
        return if (l < afkXpTable.size) afkXpTable[l] else afkXpTable.last() + (l - 9) * 500
    }

    /**
     * Adds XP and levels up as far as it reaches. Returns how many levels
     * were gained. Each batch of level-ups gives 3 level points, once.
     */
    fun gainXP(run: Run, amount: Int): Int {
        if (amount <= 0) return 0
        var a = amount
        if (run.pilgrimProf) a = jsRound(a * 1.15)
        // Ancient Knowledge: the web version sold it but never applied it.
        if (run.has("cu-xp-boost")) a = jsRound(a * 1.15)
        if (run.backstoryXPBonus > 0) a = jsRound(a * (1 + run.backstoryXPBonus))
        Events.bonuses(run.event)?.let { if (it.xpMult != 1.0) a = jsRound(a * it.xpMult) }
        if (DailyChallenge.xpMult(run) != 1.0) a = jsRound(a * DailyChallenge.xpMult(run))
        if (run.xpBoostFloors > 0) a = jsRound(a * run.xpBoostMult)
        run.xp += a
        if (run.level >= run.levelCap) return 0
        var needed = xpNeeded(run.level)
        var gained = 0
        while (run.xp >= needed && run.level < run.levelCap) {
            run.xp -= needed
            run.level += 1
            gained += 1
            needed = xpNeeded(run.level)
        }
        if (gained > 0) run.levelPoints += 3
        // 12.8: gear from a friend grows back toward its full level.
        if (gained > 0) FriendGifts.release(run)
        Races.onLevelUp(run, gained)
        if (gained > 0 && run.backstorySPBonus > 0) {
            run.maxSp += run.backstorySPBonus * gained
            run.sp = minOf(run.maxSp, run.sp + run.backstorySPBonus * gained)
        }
        return gained
    }

    fun xp(tier: Tier) = when (tier) { Tier.T1 -> 15; Tier.T2 -> 28; Tier.T3 -> 45; Tier.BOSS -> 120 }

    /** Like getEnemyTier(): anything not in tier 1, tier 2 or the bosses counts as tier 3. */
    fun tier(name: String, dungeon: String, difficulty: Difficulty = Difficulty.WANDERER): Tier {
        val pool = Bestiary.enemies(dungeon, difficulty)
        return when {
            pool.t1.any { it.name == name } -> Tier.T1
            pool.t2.any { it.name == name } -> Tier.T2
            pool.bosses.any { it.name == name } -> Tier.BOSS
            else -> Tier.T3
        }
    }

    /** Stats a level point can be spent on (LP_STATS). */
    enum class Stat(val id: String, val label: String, val summary: String) {
        STRENGTH("strength", "Strength", "+2 ATK — hit harder"),
        STAMINA("stamina", "Stamina", "+10 max HP — survive longer"),
        DEFENSE("defense", "Defense", "+2 DEF — reduce damage taken"),
        INTELLIGENCE("intelligence", "Intelligence", "+5 max SP — more skill energy"),
        AGILITY("agility", "Agility", "+3% crit chance and +5% flee chance"),
        LUCK("luck", "Luck", "+10% gold drops and better loot");

        companion object { fun of(id: String) = entries.firstOrNull { it.id == id } }
    }

    /** 12.0.2: the level points a character has spent (extra["lpSpent"], stat → count). */
    fun savedSpend(ch: PlayerCharacter): Map<Stat, Int> {
        val o = ch.extra["lpSpent"] as? JsonObject ?: return emptyMap()
        val out = mutableMapOf<Stat, Int>()
        for ((k, v) in o) { val s = Stat.of(k); val n = v.asNumber(); if (s != null && n != null && n > 0) out[s] = n.toInt() }
        return out
    }

    fun recordSpend(ch: PlayerCharacter, stat: Stat) {
        val o = (ch.extra["lpSpent"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
        val n = o[stat.id].asNumber() ?: 0.0
        o[stat.id] = JsonPrimitive(n + 1)
        ch.extra["lpSpent"] = JsonObject(o)
    }

    /** The points a run at this level has: 3 a level past 1. Spent ones go back on their stats. Returns how many. */
    fun restore(run: Run, spent: Map<Stat, Int>): Int {
        val budget = 3 * maxOf(0, run.level - 1)
        var used = 0
        for (stat in Stat.entries) {
            val n = minOf(spent[stat] ?: 0, budget - used)
            repeat(maxOf(0, n)) { run.levelPoints += 1; spend(run, stat) }
            used += maxOf(0, n)
        }
        run.levelPoints += budget - used
        return used
    }

    /** Spends one level point. Returns false if there are none left. */
    fun spend(run: Run, stat: Stat): Boolean {
        if (run.levelPoints <= 0) return false
        when (stat) {
            Stat.STRENGTH -> run.atkBonus += 2
            Stat.STAMINA -> { run.maxHp += 10; run.hp = minOf(run.maxHp, run.hp + 10) }
            Stat.DEFENSE -> run.defBonus += 2
            Stat.INTELLIGENCE -> { run.maxSp += 5; run.sp = minOf(run.maxSp, run.sp + 5) }
            Stat.AGILITY -> { run.fleeBonus += 0.05; run.critBonus += 0.03 }
            Stat.LUCK -> run.luckBonus += 0.10
        }
        run.levelPoints -= 1
        return true
    }

    data class KillReward(
        val gold: Int, val xp: Int, val levelsGained: Int, val message: String,
        /** Lunar New Year's red envelopes can hold a Mystery Coin (the app adds it). */
        val mysteryCoins: Int = 0,
    )

    /** Pays out for a defeated enemy: gold into the run and the shared wallet, then XP. */
    fun rewardKill(run: Run, enemy: Enemy, dice: Dice, wallet: Wallet): KillReward {
        var g = dice.roll(enemy.gold)
        if (run.race == "Goblin") g = jsRound(g * 1.25)
        if (run.graveRobberLoot) g = jsRound(g * 1.20)
        if (run.luckBonus != 0.0) g = jsRound(g * (1 + run.luckBonus))
        if (run.runeFortune) g = jsRound(g * 1.25)
        if (run.weaponEffect == "fortune") g = jsRound(g * 1.25)
        g = SecretCodes.gold(g, dice)
        if (run.has("cu-night-blessing") && CoinShop.isNightNow()) g = jsRound(g * 1.10)
        if (run.dreamGoldMult != 1.0) g = jsRound(g * run.dreamGoldMult)
        // Event gold bonuses: the web version listed them but never paid them.
        Events.bonuses(run.event)?.let { if (it.goldMult != 1.0) g = jsRound(g * it.goldMult) }
        g = Challenges.gold(g, run) * Corruption.goldMult(run)
        run.weather?.let { if (it.goldMult != 1.0) g = jsRound(g * it.goldMult) }
        val mg = RunModifiers.goldMult(run)
        if (mg != 1.0) g = jsRound(g * mg)
        g += WeaponForge.gold(run)
        g = CustomSpirits.gold(run, g, dice, mutableListOf())
        if (run.weaponEffect == "soulbound") run.sp = minOf(run.maxSp, run.sp + 5)
        var luckNote = ""
        if (run.luckKills > 0) {
            g *= 2
            run.luckKills -= 1
            if (run.luckKills == 0) luckNote = " 🍀 Lucky Potion wore off."
        }
        if (run.difficulty == Difficulty.IMPOSSIBLE) g *= 2 // 12.3: double gold on Impossible
        run.gold += g
        wallet.addGold(g)
        // 12.5: a boss gives back the gold it stole.
        enemy.plundered?.let { p -> if (p > 0) { run.gold += p; g += p } }
        var xp = xp(tier(enemy.name, run.dungeon, run.difficulty))
        if (run.difficulty == Difficulty.IMPOSSIBLE) xp *= 2
        if (Challenges.has(run, "double-xp")) xp *= 2
        xp *= RunModifiers.xpMult(run)
        xp = CustomSpirits.xp(run, xp)
        val drain = Races.onKill(run) + ClassTraits.onKill(run, enemy, dice)
        val fest = Festival.onKill(run, enemy, dice)
        if (fest.gold > 0) { run.gold += fest.gold; wallet.addGold(fest.gold); g += fest.gold }
        xp += fest.xp
        val levels = gainXP(run, xp)
        return KillReward(g, xp, levels, "${enemy.name} is defeated! You gain $g gold and $xp XP.$luckNote$drain${fest.note}",
            if (fest.mysteryCoin) 1 else 0)
    }

    sealed class DeathOutcome {
        /** A Phoenix Feather burned instead; the fight goes on at 30% HP. */
        data object Phoenix : DeathOutcome()
        /** A resurrection skill brought you back at 50% HP. */
        data object Resurrected : DeathOutcome()
        /** An Undying weapon or Sanctuary armor refused death; you're at 1 HP. */
        data object GearSaved : DeathOutcome()
        /** Malachar's Crown Fragment: back at 20% HP. */
        data object Crown : DeathOutcome()
        /** Came back at 40% HP with this many lives left. */
        data class Revived(val livesLeft: Int) : DeathOutcome()
        /** Second Wind (Coin Shop): back at 1 HP with one life, once per run. */
        data object SecondWind : DeathOutcome()
        data object RunOver : DeathOutcome()
    }

    /** Loses a life. Revives at 40% HP if any are left, after every cheat-death is tried. */
    fun handleDeath(run: Run, dice: Dice = SystemDice()): DeathOutcome {
        run.diedThisRun = true
        // 12.1: Insane Mode — at zero sanity the dungeon keeps your mind; nothing brings you back.
        // 12.4.1 Impossible: no revives of any kind. The first death is the last.
        if ((Sanity.active(run) && Sanity.value(run) <= 0) || run.difficulty == Difficulty.IMPOSSIBLE) {
            run.lives = 0
            run.inCombat = false
            return DeathOutcome.RunOver
        }
        if (!run.gearSavedThisFloor && (run.weaponEffect == "undying" || run.armorEffect == "sanctuary")) {
            run.gearSavedThisFloor = true
            run.hp = 1
            return DeathOutcome.GearSaved
        }
        if (BossRelics.crownSaves(run, dice)) return DeathOutcome.Crown
        if (Inventory.usePhoenixFeather(run)) return DeathOutcome.Phoenix
        if (run.resurrection) {
            run.resurrection = false
            run.hp = jsRound(run.maxHp * 0.5)
            return DeathOutcome.Resurrected
        }
        // Hardcore: once every cheat-death is spent, the first death is the last.
        if (run.hardcore) {
            run.lives = 0
            run.inCombat = false
            return DeathOutcome.RunOver
        }
        run.lives = maxOf(0, run.lives - 1)
        run.inCombat = false
        run.bargainStrike = 0
        // Second Wind: once per run, back at 1 HP with one life.
        if (run.lives <= 0 && run.secondWind) {
            run.secondWind = false
            run.lives = 1
            run.hp = 1
            run.enemy = null
            return DeathOutcome.SecondWind
        }
        // Death's Bargain: one last strike for twice your top attack.
        val e = run.enemy
        if (run.lives <= 0 && run.deathsBargain && e != null && e.hp > 0) {
            run.deathsBargain = false
            val dmg = run.atk.last * 2
            run.enemy = e.copy(hp = maxOf(0, e.hp - dmg))
            run.bargainStrike = dmg
        }
        if (run.lives <= 0) return DeathOutcome.RunOver
        run.hp = jsRound(run.maxHp * 0.4)
        run.enemy = null
        return DeathOutcome.Revived(run.lives)
    }
}
