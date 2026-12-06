package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * The Shadow World (dungeon 9): Shadow Corruption, its enemies' tricks,
 * The Echo that becomes The Shapeshifter, and its loot.
 */
object ShadowWorld {
    const val name = "The Shadow World"
    const val purgeCost = 4

    internal fun inShadow(run: Run) = run.dungeon == name

    /** isShadowWorldUnlocked: finishing The Abyssal Deep breaks the seal. */
    fun unlocked(store: GameStore): Boolean {
        if (store.getItem("dd_dev_mode") == "1" || store.getItem("dd_shadowworld_unlocked") == "1") return true
        if (store.getItem("dd_cleared_dungeons")?.contains("The Abyssal Deep") == true) {
            store.setItem("dd_shadowworld_unlocked", "1")
            return true
        }
        return false
    }

    // Corruption

    /** addShadowCorruption */
    internal fun corrupt(run: Run, stacks: Int, source: String, log: MutableList<String>) {
        if (!inShadow(run) || stacks <= 0) return
        run.shadowCorruption += stacks
        log.add("🌑 Shadow Corruption +$stacks ($source). Stacks: ${run.shadowCorruption}." +
            if (run.shadowCorruption >= 3) " Your attacks deal half damage. Use Purge to clear it." else "")
    }

    /** getCorruptionDamageMult: half damage from 3 stacks, a quarter from 9. */
    internal fun damageMultiplier(run: Run) = if (run.shadowCorruption >= 9) 0.25 else if (run.shadowCorruption >= 3) 0.5 else 1.0

    /** purgeCorruption: 4 SP clears every stack. A free action. */
    fun purge(run: Run): String {
        if (run.shadowCorruption <= 0) return "No corruption to purge."
        if (run.sp < purgeCost) return "Not enough SP to purge. Need $purgeCost SP."
        run.sp -= purgeCost
        val n = run.shadowCorruption
        run.shadowCorruption = 0
        return "✨ Shadow Purge — $n corruption stack${if (n > 1) "s" else ""} cleared! Costs $purgeCost SP."
    }

    // Your attacks

    /** Fear and corruption on your attack roll (doFight). */
    internal fun attackRoll(run: Run, base: Int, log: MutableList<String>): Int {
        var a = base
        if (run.fight.fearTurns > 0) {
            a = jsRound(a * 0.8)
            run.fight.fearTurns -= 1
            log.add(if (run.fight.fearTurns == 0) "😤 The fear fades. Your damage returns to normal."
                else "😨 Sorrow Hound fear — damage reduced 20%. ${run.fight.fearTurns} turn${if (run.fight.fearTurns != 1) "s" else ""} remaining.")
        }
        if (inShadow(run) && run.shadowCorruption >= 3) {
            a = jsRound(a * damageMultiplier(run))
            log.add("🌑 Corrupted — half damage! Use Purge to clear stacks.")
        }
        return a
    }

    /** Damage landing on a Shadow World enemy. */
    internal fun onHit(run: Run, dmg: Int, basic: Boolean, heavy: Boolean, log: MutableList<String>): Int {
        val e = run.enemy
        if (dmg <= 0 || e == null) return dmg
        var d = dmg.toDouble()
        // The Unborn never existed in the physical world: weapons do half.
        if (basic && e.flag("spiritOnly")) d *= 0.5
        if (run.equippedWeapon?.name == "Shadow Blade") d += (e.maxHp - e.hp) * 0.10
        if ((e.flag("isEcho") || e.flag("isShapeshifter") || e.name.startsWith("Echo of")) &&
            run.inventory.any { it.extra["shadowItem"] == JsonPrimitive("echoBone") }) d *= 1.25
        if (heavy && e.mechanics["webActive"] == JsonPrimitive(true)) {
            e.setMechanic("webActive", JsonPrimitive(false))
            log.add("🕸️ Your heavy strike tears the shadow web apart!")
        }
        return jsRound(d)
    }

    // The enemy's turn

    data class Turn(var skip: Boolean = false, var multiplier: Double = 1.0)

    /** applyShadowEnemyMechanics, before the enemy swings. */
    internal fun beforeAttack(run: Run, log: MutableList<String>): Turn {
        val e = run.enemy ?: return Turn()
        val t = Turn()
        val first = e.turnsTaken == 1
        // Void Weaver: the web burns until a Heavy Strike tears it.
        if (e.flag("corruptWeb") && first) {
            e.setMechanic("webActive", JsonPrimitive(true))
            log.add("🕸️ ${e.name} weaves a shadow web! 8 passive damage per turn until destroyed by Heavy Strike.")
        }
        if (e.mechanics["webActive"] == JsonPrimitive(true)) {
            run.hp = maxOf(0, run.hp - 8)
            log.add("🕸️ Void Web deals 8 shadow damage!")
        }
        if (e.flag("fearHowl") && first) {
            run.fight.fearTurns = 3
            log.add("🐕 ${e.name} howls! Your damage is reduced 20% for 3 turns.")
        }
        if (e.flag("mimicSurprise") && first) {
            t.multiplier *= 2
            log.add("📦 The Mimic reveals itself! A surprise attack!")
        }
        // The Lurker hides on its first turn and strikes with a critical on the second.
        if (e.flag("lurkerHide")) {
            if (first) {
                log.add("👁️ ${e.name} hides in the shadows. It will strike with full power next turn.")
                t.skip = true
                return t
            }
            if (e.turnsTaken == 2) {
                t.multiplier *= 2.5
                log.add("👁️ The Lurker strikes from the shadows! Critical hit!")
            }
        }
        // The Reflection mirrors a defend by healing instead of attacking.
        if (e.flag("reflection") && run.defending) {
            e.hp = minOf(e.maxHp, e.hp + 15)
            log.add("🪞 The Reflection mirrors your defense — it heals 15 HP!")
            t.skip = true
            return t
        }
        if (e.flag("shadowCommand")) t.multiplier *= 1.15
        return t
    }

    /** After the enemy's hit: corruption. */
    internal fun afterAttack(run: Run, log: MutableList<String>) {
        val e = run.enemy ?: return
        var stacks = (e.number("corruptOnHit") ?: 0.0).toInt()
        if (e.name == "Null Sovereign") stacks = 2
        corrupt(run, stacks, e.name, log)
    }

    /**
     * Shadow armor against a hit: the Shadow Cloak's phase and the Null
     * Shield's first-hit block. Returns true when the hit is avoided.
     */
    internal fun armorAvoids(run: Run, dice: Dice, log: MutableList<String>): Boolean {
        val a = run.equippedArmor ?: return false
        if (a.name == "Shadow Cloak" && dice.chance(0.25)) {
            log.add("🌫️ Your Shadow Cloak phases you through the attack!")
            return true
        }
        if (a.name == "The Null Shield" && !run.fight.nullShieldUsed) {
            run.fight.nullShieldUsed = true
            log.add("🛡️ The Null Shield absorbs the first hit completely!")
            return true
        }
        return false
    }

    /** Void Cloth: +1 defense per corruption stack. */
    fun armorDefense(run: Run) = if (run.equippedArmor?.name == "Void Cloth") run.shadowCorruption else 0

    // Deaths that don't stay

    /**
     * When a Shadow World enemy reaches 0 HP: The Twice Dead and The Hollow
     * Echo come back, a Shadow Pup's pair takes its place, and The Echo gives
     * way to The Shapeshifter. Returns log lines if the fight goes on.
     */
    internal fun refusesDeath(run: Run): List<String>? {
        val e = run.enemy ?: return null
        if (!e.isDead || !inShadow(run)) return null
        if (e.flag("twiceDead") && e.mechanics["revived"] == null) {
            e.setMechanic("revived", JsonPrimitive(true))
            e.hp = jsRound(e.maxHp * 0.5)
            return listOf("💀 ${e.name} refuses to stay dead! Returns at ${e.hp} HP!")
        }
        if (e.name == "The Hollow Echo" && e.mechanics["revived"] == null) {
            e.setMechanic("revived", JsonPrimitive(true))
            e.hp = e.maxHp
            return listOf("🔄 The Hollow Echo returns from the dark at full strength!")
        }
        // Shadow Pups come in pairs (the web version had no way to field two).
        if (e.flag("spawnsPair") && e.mechanics["pairDone"] == null) {
            e.setMechanic("pairDone", JsonPrimitive(true))
            e.hp = e.maxHp
            e.turnsTaken = 0
            return listOf("🐾 A second Shadow Pup leaps out of the dark!")
        }
        if (e.isBoss && e.flag("isEcho")) {
            val t = Bestiary.enemies(name, run.difficulty).bosses.firstOrNull { it.mechanics["isShapeshifter"] == JsonPrimitive(true) }
            if (t != null) {
                val s = Enemy.spawnBoss(t, run.level, run.atk.last)
                s.setMechanic("isShapeshifter", JsonPrimitive(true))
                run.enemy = s
                run.bossPhase = 1
                run.inCombat = true
                return listOf("🌑 The Echo dissolves... but something else stirs in the dark.",
                    "🌑 THE SHAPESHIFTER EMERGES — wearing your face. Using your name.")
            }
        }
        return null
    }

    /** The Shapeshifter's four phases: your weapon at 75% HP, your HP at 50%, then everything you have. */
    internal fun shapeshifterPhase(run: Run): String? {
        val e = run.enemy ?: return null
        if (!e.flag("isShapeshifter") || e.isDead) return null
        if (run.bossPhase == 1 && e.hp <= jsRound(e.maxHp * 0.75)) {
            run.bossPhase = 2
            e.atk = (run.atk.first + 5)..(run.atk.last + 8)
            return "🌑 PHASE 2 — " + (e.phaseMsg2 ?: "The Shapeshifter copies your equipped weapon — attacks now deal your weapon damage!")
        }
        if (run.bossPhase == 2 && e.hp <= jsRound(e.maxHp * 0.50)) {
            run.bossPhase = 3
            e.hp = maxOf(1, run.hp)
            e.maxHp = maxOf(1, run.hp)
            return "🌑 PHASE 3 — " + (e.phaseMsg3 ?: "Phase 3 — The Shapeshifter matches your current HP. It will not let you outlast it.")
        }
        if (run.bossPhase == 3 && e.hp <= jsRound(e.maxHp * 0.50)) {
            run.bossPhase = 4
            e.setMechanic("corruptOnHit", JsonPrimitive(2.0))
            e.atk = jsRound(e.atk.first * 1.5)..jsRound(e.atk.last * 1.5)
            return "💀 FINAL FORM — " + (e.mechanics["phaseMsg4"].asString()
                ?: "Final Form — The Shapeshifter uses ALL your skills. Fight yourself.") + " Every hit adds 2 corruption. Use Purge."
        }
        return null
    }

    /** The Shapeless (elite) copies your weapon's damage. */
    internal fun combatStart(run: Run, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (!inShadow(run)) return
        val w = run.equippedWeapon
        if (e.name == "The Shapeless" && w != null) {
            e.atk = w.weaponAttack
            log.add("🌫️ The Shapeless copies your ${w.name}!")
        }
    }

    // Items

    /** Null Potion and Mirror Fragment clear corruption. */
    fun cleanses(item: Item) = item.name == "Null Potion" || item.extra["shadowItem"] == JsonPrimitive("mirrorFragment")
}
