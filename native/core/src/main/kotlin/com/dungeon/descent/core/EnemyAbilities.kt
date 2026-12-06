package com.dungeon.descent.core

import kotlinx.serialization.json.JsonObject

/**
 * Enemy abilities (EnemyAbilities.swift): the ENEMY_SPECIALS moves by enemy
 * name, and the ability flags in the enemy tables.
 */
object EnemyAbilities {
    /** Adjusts your damage as it lands on the enemy. [basic] is false for skills. */
    fun onPlayerHit(run: Run, dmg: Int, basic: Boolean, dice: Dice, log: MutableList<String>): Int {
        val e = run.enemy
        if (dmg <= 0 || e == null) return dmg
        var d = dmg
        e.hitsTaken += 1
        if (e.vanished) { e.vanished = false; log.add("${e.name} isn't there to hit!"); return 0 }
        if (e.guardUp == true) { e.guardUp = null; log.add("🛡️ ${e.name}'s Stone Shield blocks your hit, and shatters."); return 0 }
        if (e.flag("immuneFirstHit") && e.hitsTaken == 1) { log.add("${e.name} absorbs the first blow! Immune to the opening strike."); return 0 }
        e.number("dodgeEvery")?.let { every ->
            if (every > 0 && e.hitsTaken % every.toInt() == 0) { log.add("${e.name} phases out of reality — your attack passes through!"); return 0 }
        }
        e.number("dodgeChance")?.let { p -> if (dice.chance(p)) { log.add("${e.name} dodges the attack!"); return 0 } }
        if (e.flag("hollowGhost") && dice.chance(0.30)) { log.add("👻 ${e.name} phases through your attack. It is not entirely here."); return 0 }
        Chimera.reflect(run, d, log)
        if (basic) e.number("physResist")?.let { d = jsRound(d * (1 - it)) }
        if (e.flag("grows")) e.atk = jsRound(e.atk.first * 1.05)..jsRound(e.atk.last * 1.05)
        if (e.flag("hollowVampire")) { e.hp = minOf(e.maxHp, e.hp + 8); log.add("🧛 ${e.name} drinks deep. +8 HP restored.") }
        return d
    }

    /** Cowards run when you look strong. Returns the gold they drop, or null if they stay. */
    fun cowardFlees(run: Run, dice: Dice, log: MutableList<String>): Int? {
        if (HolidayFoes.goldFlees(run, dice, log)) return 0
        if (NewFoes.flees(run, log)) return 0
        val e = run.enemy ?: return null
        if (!e.flag("coward") || run.hp < run.maxHp * 0.80) return null
        val g = dice.roll(e.gold)
        log.add("💨 ${e.name} takes one look at you and runs! It drops $g gold in its panic.")
        return g
    }

    data class Move(
        var multiplier: Double = 1.0,
        var extra: Int = 0,
        var ignoreDefense: Boolean = false,
        var skipAttack: Boolean = false,
        /** O Papagaio: the hit is at least this. */
        var minimum: Int = 0,
    )

    /** Before the enemy attacks: first-turn buffs and its special move, if it rolls one. */
    fun beforeAttack(run: Run, dice: Dice, log: MutableList<String>): Move {
        val e = run.enemy ?: return Move()
        val m = Move()
        e.turnsTaken += 1
        if (e.flag("buffsOnTurn1") && e.turnsTaken == 1) {
            e.atk = jsRound(e.atk.first * 1.5)..jsRound(e.atk.last * 1.5)
            log.add("${e.name} gathers itself. Its attacks grow stronger!")
        }
        Chimera.beforeAttack(run, log)
        HolidayFoes.beforeAttack(run, m, dice, log)
        if (m.skipAttack) return m
        NewFoes.beforeAttack(run, m, dice, log)
        if (m.skipAttack) return m
        if (HollowEvents.melody(run, dice, log)) { m.skipAttack = true; return m }
        if (Medusa.gaze(run, dice, log)) { m.skipAttack = true; return m }
        if (WhisperingForest.shadeTriple(run, dice, log)) { m.multiplier = 2.0; return m }
        // 12.5: bosses' move rotation and big hits, and a move for every enemy.
        if (EnemyMoves.boss(run, m, dice, log)) return m
        if (EnemyMoves.normal(run, m, dice, log)) return m
        val s = GameContent.shared.enemySpecials[e.name] ?: return m
        if (!dice.chance(s.chance)) return m
        log.add("⚡ " + s.msg)
        when (s.effect) {
            "ignore-def" -> m.ignoreDefense = true
            "double-dmg" -> m.multiplier = 2.0
            "spawn" -> { m.extra = 5; log.add("A tiny spider joins the fight! +5 extra damage this turn.") }
            "vanish" -> { m.skipAttack = true; e.vanished = true }
            "sp-drain" -> run.sp = maxOf(0, run.sp - 6)
            "weaken" -> { run.fight.atk -= 2; log.add("Your attack is weakened by 2 for this fight.") }
            "freeze-player" -> if (!run.debuffImmune && run.armorEffect != "juggernaut" && !Races.immune(run) && !Professions.wardenBlocks(run, log)) {
                run.frozen = true; log.add("You are frozen! Your next action will fail.")
            }
            "reduce-maxhp" -> { run.maxHp = maxOf(20, run.maxHp - 15); run.hp = minOf(run.hp, run.maxHp) }
        }
        return m
    }

    /** After the enemy's hit lands. */
    fun afterAttack(run: Run, taken: Int, dice: Dice, log: MutableList<String>) {
        SpecialEncounters.steal(run, dice, log)
        val e = run.enemy ?: return
        e.number("lifesteal")?.let { p ->
            if (taken > 0) {
                val heal = jsRound(taken * p)
                e.hp = minOf(e.maxHp, e.hp + heal)
                if (heal > 0) log.add("${e.name} drains $heal HP from you.")
            }
        }
        (e.number("drainsSP") ?: e.number("spDrain"))?.let { sp ->
            run.sp = maxOf(0, run.sp - sp.toInt())
            log.add("${e.name} drains ${sp.toInt()} SP.")
        }
        e.number("drainHpSp")?.let { n ->
            val d = n.toInt()
            run.hp = maxOf(1, run.hp - d); run.sp = maxOf(0, run.sp - d); e.hp = minOf(e.maxHp, e.hp + d)
            log.add("${e.name} drains $d HP and SP.")
        }
        e.number("burn")?.let { burn ->
            if (taken > 0 && !run.debuffImmune && !Professions.wardenBlocks(run, log)) {
                run.poisonDamage = burn.toInt()
                run.poisonTurns = maxOf(run.poisonTurns, (e.number("burnTurns") ?: 2.0).toInt())
                log.add("🔥 You are burning: ${burn.toInt()} damage per turn.")
            }
        }
        e.number("poisonChance")?.let { p ->
            if (taken > 0 && !run.debuffImmune && !Races.immune(run) && dice.chance(p) && !Professions.wardenBlocks(run, log)) {
                run.poisonDamage = maxOf(run.poisonDamage, 6)
                run.poisonTurns = maxOf(run.poisonTurns, 3)
                log.add("☠️ You are poisoned.")
            }
        }
        e.number("stunChance")?.let { p ->
            if (taken > 0 && !run.debuffImmune && run.armorEffect != "juggernaut" && dice.chance(p) && !Professions.wardenBlocks(run, log)) {
                run.frozen = true
                log.add("You are stunned! Your next action will fail.")
            }
        }
        if (e.flag("slowAtk") && e.turnsTaken % 2 == 0) e.atk = maxOf(1, e.atk.first - 1)..maxOf(1, e.atk.last - 1)
        (e.mechanics["healPerTurns"] as? JsonObject)?.num("amount")?.let { amount ->
            val every = (e.number("every") ?: 3.0).toInt()
            if (every > 0 && e.turnsTaken % every == 0) {
                e.hp = minOf(e.maxHp, e.hp + amount.toInt())
                log.add("${e.name} recovers ${amount.toInt()} HP.")
            }
        }
    }

    /** Doubles the hit for enemies that strike twice. */
    fun secondStrike(e: Enemy, dice: Dice, log: MutableList<String>): Int {
        if (!e.flag("doubleStrike")) return 0
        val bonus = dice.roll(e.currentAtk)
        log.add("${e.name} strikes TWICE! Extra $bonus damage!")
        return bonus
    }
}
