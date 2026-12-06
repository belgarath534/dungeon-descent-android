package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * The Hollow's and the Abyssal Deep's one-off enemy mechanics (HollowAbyssal.swift).
 * Their counters live on the enemy, so they end with the fight.
 */
object HollowAbyssal {
    fun count(e: Enemy, key: String) = (e.number(key) ?: 0.0).toInt()
    fun set(e: Enemy, key: String, n: Int) = e.setMechanic(key, JsonPrimitive(n.toDouble()))

    /** spawnTwin: the Twin takes your HP and your attack. Returns a separate enemy. */
    fun prepare(enemy: Enemy, run: Run): Enemy {
        val e = enemy.copy()
        if (e.flag("isTwin")) {
            e.hp = run.maxHp; e.maxHp = run.maxHp
            e.atk = (run.atkBonus + 5)..(run.atkBonus + 12)
        }
        return e
    }

    fun combatStart(run: Run, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (e.flag("isUninvited")) log.add("You search the room. Nothing. You turn around. It is behind you. It was not there before. It is there now. It has always been there.")
        if (e.flag("isTwin")) log.add("👤 ${e.name} has your face, your strength, your ${e.maxHp} HP. It knows exactly what you will do next.")
        if (e.flag("hollowZombie")) log.add("🧟 Something dead stands up. It should not be able to do that. Warning — it will rise once when killed.")
        if (e.flag("preventFlee")) log.add("⚠ ${e.name} blocks every exit. You cannot flee this fight.")
    }

    /** Flee attempts fail while it lives. */
    fun blocksFlee(run: Run): String? {
        val e = run.enemy ?: return null
        if (!e.flag("preventFlee")) return null
        return "You try to flee — but ${e.name} blocks every exit. There is no escape."
    }

    /** Your turn begins: the silence wears off. */
    fun playerTurnStart(run: Run) {
        val e = run.enemy ?: return
        val s = count(e, "silenced")
        if (s > 0) set(e, "silenced", s - 1)
    }

    fun silenced(run: Run) = run.enemy?.let { count(it, "silenced") > 0 } ?: false

    /** applyAbyssalPlayerMechanics and the Eel's shock. Null when your attack is lost. */
    fun attackRoll(run: Run, base: Int, dice: Dice, log: MutableList<String>): Int? {
        val e = run.enemy ?: return base
        var atk = base
        val shock = count(e, "shock")
        if (shock > 0) { set(e, "shock", shock - 1); atk = maxOf(1, atk - 2) }
        if (count(e, "blinded") > 0) {
            set(e, "blinded", 0)
            if (dice.chance(0.40)) { log.add("😵 You are blinded — your attack misses!"); return null }
        }
        if (e.flag("charmed")) {
            e.setMechanic("charmed", JsonPrimitive(false))
            if (dice.chance(0.30)) {
                run.hp = maxOf(1, run.hp - atk)
                log.add("🧜 Siren charm — you strike yourself for $atk damage!")
                return null
            }
        }
        if (count(e, "shellArmor") > 0) {
            atk = jsRound(atk * 0.70)
            log.add("🦀 Shell armor absorbs some damage!")
        }
        return atk
    }

    data class Move(var skip: Boolean = false, var multiplier: Double = 1.0, var maxRoll: Boolean = false, var ignoreDefense: Boolean = false)

    fun beforeAttack(run: Run, dice: Dice, log: MutableList<String>): Move {
        val e = run.enemy ?: return Move()
        val m = Move()
        val turn = e.turnsTaken
        // The Hollow
        if (e.flag("hollowWatch")) {
            val stacks = count(e, "watchStacks") + 2
            set(e, "watchStacks", stacks)
            e.atk = (e.atk.first + 2)..(e.atk.last + 2)
            if (stacks <= 6) log.add("🖼️ The Portrait watches. Its gaze sharpens. +2 ATK ($stacks stacks).")
        }
        if (e.flag("hollowBell") && turn == 2) { run.frozen = true; log.add("🔔 THE BELL RINGS. Your next turn is skipped!") }
        if (e.flag("hollowCrawl")) {
            val n = count(e, "crawlTurn") + 1
            set(e, "crawlTurn", n)
            if (n % 2 == 0) {
                m.multiplier *= 1.5; m.ignoreDefense = true
                log.add("🧱 The Wall Crawler attacks from above — defense bypassed! +50% damage.")
            }
        }
        if (e.flag("hollowGround") && e.hp > 0 && e.hp < e.maxHp) {
            e.hp = minOf(e.maxHp, e.hp + 5)
            log.add("⚰️ The Groundskeeper tends to its wounds. +5 HP.")
        }
        if (e.flag("hollowMatron") && run.dungeon == "The Hollow") m.multiplier *= 1.1
        // The Abyssal Deep
        if (e.flag("tidePhase") && run.defending) { run.defending = false; log.add("🌊 ${e.name} phases through your defense!") }
        e.number("silenceTimer")?.takeIf { it > 0 }?.let { every ->
            val n = count(e, "silenceCount") + 1
            if (n >= every.toInt()) {
                set(e, "silenceCount", 0); set(e, "silenced", 2)
                log.add("⚓ ${e.name} screams — your skills are silenced!")
            } else set(e, "silenceCount", n)
        }
        e.number("blindChance")?.let { p ->
            if (dice.chance(p)) { set(e, "blinded", 1); log.add("🐙 ${e.name} sprays ink — you are blinded! Next attack may miss.") }
        }
        if (e.flag("pressureStacks")) {
            val n = count(e, "pressure") + 1
            set(e, "pressure", n)
            m.multiplier *= 1 + 0.10 * n
            log.add("🌊 The pressure builds. ${e.name} hits ${n * 10}% harder.")
        }
        val shell = count(e, "shellArmor")
        if (shell > 0) set(e, "shellArmor", shell - 1)
        e.number("sirenCharm")?.let { p ->
            if (dice.chance(p)) { e.setMechanic("charmed", JsonPrimitive(true)); log.add("🧜 ${e.name} sings. Your next attack may turn on you.") }
        }
        if (e.flag("stalkerStudy")) {
            if (turn == 1) {
                log.add("👁️ ${e.name} circles you, studying every move. It does not attack — yet.")
                m.skip = true
            } else if (turn == 2) {
                m.multiplier *= 2
                log.add("👁️ ${e.name} has learned you. It strikes for double damage!")
            }
        }
        if (e.flag("anglerFirst") && turn == 1) {
            m.maxRoll = true
            log.add("🎣 The light was a lure. ${e.name} strikes at full force!")
        }
        return m
    }

    /** The Abyssal Eel's shock: −2 attack for your next two turns. */
    fun afterAttack(run: Run, taken: Int, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (taken <= 0 || !e.flag("shockATK")) return
        set(e, "shock", 2)
        log.add("⚡ ${e.name} shocks you — your attack drops by 2 for 2 turns.")
    }

    /** hollowZombie: The Risen rises once at 20% HP. */
    fun rises(run: Run): String? {
        val e = run.enemy ?: return null
        if (!e.isDead || !e.flag("hollowZombie") || e.flag("zombieRevived")) return null
        e.setMechanic("zombieRevived", JsonPrimitive(true))
        e.hp = maxOf(1, jsRound(e.maxHp * 0.20))
        return "🧟 ${e.name} falls — then rises again at 20 percent HP. It will not stay down."
    }
}
