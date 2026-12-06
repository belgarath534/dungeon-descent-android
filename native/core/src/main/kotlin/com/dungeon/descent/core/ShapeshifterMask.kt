package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * The Shapeshifter's Mask (ShapeshifterMask.swift): once a run, in a fight, it
 * copies the enemy's ability for the rest of that fight. 
 */
object ShapeshifterMask {
    fun isMask(item: Item) = item.extra["shadowItem"] == JsonPrimitive("shapeshifterMask")

    /** (key on the enemy, ability, what it does) */
    val abilities = listOf(
        Triple("immuneFirstHit", "immunity to first hit", "You are now immune to the next hit this combat."),
        Triple("corruptOnHit", "corruption on hit", "Your next attack will add corruption to the enemy."),
        Triple("fearHowl", "fear howl", "The enemy is filled with fear — their damage is reduced 20% for 3 turns."),
        Triple("twiceDead", "second life", "You will return at 50% HP if you die this combat. Once."),
        Triple("grows", "growing power", "You gain +4 ATK every turn for the rest of this combat."),
        Triple("dodgeEvery", "phase dodge", "You will dodge every other hit this combat."),
        Triple("corruptWeb", "void web", "You weave a shadow web — the enemy takes 8 damage every turn until combat ends."),
        Triple("reflection", "reflection", "The enemy's next attack will be reflected back at them for full damage."),
        Triple("lurkerHide", "lurker strike", "Your next attack is a guaranteed critical hit dealing 2.5x damage."),
        Triple("mimicSurprise", "mimic surprise", "Your next attack deals double damage — the enemy never saw it coming."),
        Triple("shadowCommand", "shadow command", "You command the shadows — your ATK is increased by 15% for the rest of this combat."),
        Triple("spiritOnly", "spirit form", "You enter spirit form — you take half damage from all physical attacks this combat."),
    )

    internal fun use(run: Run, index: Int): Inventory.Outcome {
        val e = run.enemy
        if (!run.inCombat || e == null || e.isDead)
            return Inventory.Outcome("The Mask can only be used in combat — face an enemy first.", used = false)
        if (run.maskUsed) return Inventory.Outcome("The Mask has already been used this run. Its power is spent.", used = false)
        val ability: String
        val what: String
        val a = abilities.firstOrNull { e.flag(it.first) }
        if (a != null) {
            ability = a.second
            what = a.third
            run.fight.mask = a.first
            if (a.first == "fearHowl") run.fight.maskFear = 3
            if (a.first == "corruptOnHit") run.fight.maskCorrupt = maxOf(1, (e.number("corruptOnHit") ?: 1.0).toInt())
        } else {
            ability = "shadow essence"
            what = "The Mask absorbs the enemy's shadow essence — you heal 30 HP."
            run.hp = minOf(run.maxHp, run.hp + 30)
        }
        run.maskUsed = true
        run.inventory.removeAt(index)
        return Inventory.Outcome("🎭 The Mask melts into your face. You copy: $ability! $what")
    }

    /** doFight: growing power, lurker strike, mimic surprise, shadow command, corruption. */
    fun attackRoll(run: Run, base: Int, log: MutableList<String>): Int {
        var a = base
        when (run.fight.mask) {
            "grows" -> {
                run.fight.maskGrow += 4
                a += run.fight.maskGrow
                log += "🎭 Mask: Growing Power — +${run.fight.maskGrow} ATK this turn."
            }
            "lurkerHide" -> { run.fight.mask = ""; a = jsRound(a * 2.5); log += "🎭 Mask: Lurker Strike — guaranteed 2.5x critical hit!" }
            "mimicSurprise" -> { run.fight.mask = ""; a *= 2; log += "🎭 Mask: Mimic Surprise — double damage!" }
            "shadowCommand" -> a = jsRound(a * 1.15)
            "corruptOnHit" -> {
                run.fight.mask = ""
                val extra = run.fight.maskCorrupt * 10
                a += extra
                log += "🎭 Mask: Corruption spreads to the enemy — +$extra damage."
            }
        }
        return a
    }

    /** The Void Web, before the enemy acts. */
    fun enemyTurn(run: Run, log: MutableList<String>) {
        if (run.fight.mask != "corruptWeb") return
        val e = run.enemy ?: return
        if (e.isDead) return
        e.hp = maxOf(0, e.hp - 8)
        run.enemy = e
        log += "🕸️ Your void web tightens on ${e.name} for 8 damage."
    }

    /** enemyAttack: immunity, phase dodge, reflection, spirit form, second life, fear. */
    fun incoming(run: Run, taken: Int, log: MutableList<String>): Int {
        if (taken <= 0) return taken
        var t = taken
        when (run.fight.mask) {
            "immuneFirstHit" -> {
                run.fight.mask = ""
                log += "🎭 Mask absorbs the hit — immunity triggered!"
                return 0
            }
            "dodgeEvery" -> {
                run.fight.maskToggle = !run.fight.maskToggle
                if (run.fight.maskToggle) { log += "🎭 Mask: Phase Dodge — you slip through the attack!"; return 0 }
            }
            "reflection" -> {
                run.fight.mask = ""
                run.enemy?.let { it.hp = maxOf(0, it.hp - t) }
                log += "🎭 Mask: Reflection — $t damage reflected back at the enemy!"
                return 0
            }
            "spiritOnly" -> { t = maxOf(1, jsRound(t * 0.5)); log += "🎭 Mask: Spirit Form — physical damage halved!" }
        }
        if (run.fight.maskFear > 0) {
            t = maxOf(1, jsRound(t * 0.8))
            run.fight.maskFear -= 1
            log += "😨 Enemy is afraid — damage reduced 20%. ${run.fight.maskFear} turn${if (run.fight.maskFear != 1) "s" else ""} left."
        }
        if (run.fight.mask == "twiceDead" && run.hp - t <= 0) {
            run.fight.mask = ""
            run.hp = jsRound(run.maxHp * 0.5)
            log += "🎭 Mask: Second Life — you refuse to die! Revived at 50% HP!"
            return 0
        }
        return t
    }
}
