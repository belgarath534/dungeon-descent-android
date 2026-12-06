package com.dungeon.descent.core

/**
 * 12.4: Corruption as a weapon (CorruptionDamage.swift). Each Corruption hit
 * fills the enemy's meter (Unsettled 25, Maddened 50, Consumed 100) and adds to
 * your Darkness, which makes you hit harder and, past half, lose control.
 */
object CorruptionDamage {
    const val unsettled = 25
    const val maddened = 50
    const val consumed = 100
    const val bossMaddenedTurns = 3
    const val bossBurst = 0.15

    /** A skill adds 15–35 by its SP cost, an enchanted attack 10. Twice as much on the very weak. */
    fun gain(sp: Int?, veryWeak: Boolean): Int {
        val base = sp?.let { 15 + minOf(20, Math.round(it * 0.67).toInt()) } ?: 10
        return if (veryWeak) base * 2 else base
    }

    fun stage(meter: Int): String? =
        if (meter >= consumed) "Consumed" else if (meter >= maddened) "Maddened" else if (meter >= unsettled) "Unsettled" else null

    /** After a Corruption hit of [dealt] lands on [e] (before its HP drops). */
    fun onHit(run: Run, e: Enemy, dealt: Int, sp: Int?, veryWeak: Boolean, log: MutableList<String>) {
        if (dealt <= 0 || e.hp <= 0) return
        val before = e.corruptionMeter ?: 0
        val now = before + gain(sp, veryWeak)
        e.corruptionMeter = now
        addDarkness(run, 5, log)
        if (now >= consumed) {
            if (e.isBoss) {
                val burst = maxOf(1, jsRound(e.maxHp * bossBurst))
                e.hp = maxOf(1, e.hp - burst)
                e.maddenedTurns = bossMaddenedTurns
                e.corruptionMeter = 0
                log.add("🌀 The corruption floods ${e.name}! It tears at itself for $burst corrupted damage and goes mad.")
            } else {
                val left = maxOf(0, e.hp - dealt)
                e.hp = 0
                log.add("💀 The corruption consumes ${e.name}. $left corrupted damage.")
                run.consumedKills = (run.consumedKills ?: 0) + 1
            }
        } else if (before < maddened && now >= maddened) {
            log.add("🌀 ${e.name} is Maddened. Corruption $now.")
        } else if (before < unsettled && now >= unsettled) {
            log.add("🌑 ${e.name} is Unsettled. Corruption $now.")
        }
    }

    /** The enemy's turn under corruption. True when it doesn't attack you. */
    fun enemyActs(run: Run, dice: Dice, log: MutableList<String>): Boolean {
        val e = run.enemy ?: return false
        if (e.isDead) return false
        val meter = e.corruptionMeter ?: 0
        val mad = meter >= maddened || (e.maddenedTurns ?: 0) > 0
        e.maddenedTurns?.let { if (it > 0) e.maddenedTurns = it - 1 }
        if (mad) {
            if (dice.chance(0.25)) {
                val selfHit = dice.roll(e.currentAtk)
                e.hp = maxOf(0, e.hp - selfHit)
                log.add("🌀 ${e.name} claws at itself in madness for $selfHit!")
                return true
            }
            if (dice.chance(0.15)) { log.add("🌀 ${e.name} screams at something only it can see."); return true }
        } else if (meter >= unsettled && dice.chance(0.20)) {
            log.add("🌑 ${e.name} flinches at a shadow and misses.")
            return true
        }
        return false
    }

    fun darkness(run: Run) = run.darkness ?: 0

    /** +10% damage at 25, +20% at 50, +30% at 75. */
    fun damageBonus(run: Run): Double { val d = darkness(run); return if (d >= 75) 1.3 else if (d >= 50) 1.2 else if (d >= 25) 1.1 else 1.0 }

    /** Chance an attack of yours turns on you: 10% at 50, 20% at 75. */
    fun loseControlChance(run: Run): Double { val d = darkness(run); return if (d >= 75) 0.20 else if (d >= 50) 0.10 else 0.0 }

    fun addDarkness(run: Run, n: Int, log: MutableList<String>) {
        val add = maxOf(1, Math.round(n * Enchantments.darknessRate(run)).toInt())
        val before = darkness(run)
        var now = minOf(100, before + add)
        if (now >= 100) {
            val hurt = maxOf(1, jsRound(run.maxHp * 0.25))
            run.hp = maxOf(1, run.hp - hurt)
            now = 50
            run.darknessPeaks = (run.darknessPeaks ?: 0) + 1
            log.add("🌑 The darkness breaks out of you! You take $hurt damage. Darkness falls back to 50.")
        } else {
            for ((mark, line) in listOf(25 to "You feel the darkness in you. You hit harder.",
                50 to "The darkness is strong now. You hit much harder, but it pulls at your hands.",
                75 to "The darkness is almost all of you. Drink a potion to clear it.")) {
                if (before < mark && now >= mark) log.add("🌑 Darkness $mark. $line")
            }
        }
        run.darkness = now
        run.peakDarkness = maxOf(run.peakDarkness ?: 0, now)
    }

    /** Before your hit: the darkness may turn it on you (5% of your max HP). Never below 1 HP. */
    fun loseControl(run: Run, dice: Dice, log: MutableList<String>) {
        val p = loseControlChance(run)
        if (p <= 0 || !dice.chance(p)) return
        val hurt = maxOf(1, jsRound(run.maxHp * 0.05))
        run.hp = maxOf(1, run.hp - hurt)
        log.add("🌑 You lose control for a moment. The darkness bites you for $hurt.")
    }

    /** Any potion clears it. */
    fun clear(run: Run): String? {
        if (darkness(run) <= 0) return null
        run.darkness = 0
        return "The potion burns the darkness out of you. Your mind is clear."
    }
}
