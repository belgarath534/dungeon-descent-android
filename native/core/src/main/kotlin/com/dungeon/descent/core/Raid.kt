package com.dungeon.descent.core

import kotlinx.serialization.Serializable

/**
 * The Daily Raid (Raid.swift, RAID ENGINE): five waves of enemies, the last
 * ending with The Undying Legion. Winning pays Mystery Coins by raid tier,
 * once a day.
 */
@Serializable
class Raid(
    var wave: Int = 1,
    var hp: Int,
    val maxHp: Int,
    @Serializable(with = IntRangeSerializer::class) val atk: IntRange,
    val def: Int,
    val atkBonus: Int,
    var defBonus: Int,
    var defending: Boolean = false,
    var gold: Int = 0,
    var potions: Int,
    var sp: Int,
    val maxSp: Int,
    var enemies: List<Enemy> = emptyList(),
    var markedKill: Boolean = false,
    var divineShield: Boolean = false,
    var manaShield: Int = 0,
    var venomTurns: Int = 0,
    val hard: Boolean,
    val cls: String,
    var done: Boolean = false,
    var won: Boolean = false,
) {
    /** An RPOOL entry or RAID_BOSS_TEMPLATE. */
    @Serializable
    data class Foe(val name: String, val icon: String, val hp: Int, val atk: List<Int>, val gold: List<Int>)

    /** One enemy in the current wave. */
    @Serializable
    data class Enemy(
        val name: String, val icon: String, var hp: Int, val maxHp: Int,
        @Serializable(with = IntRangeSerializer::class) val atk: IntRange,
        @Serializable(with = IntRangeSerializer::class) val gold: IntRange,
    ) {
        val alive get() = hp > 0
    }

    /** startWave: 5–7 enemies (5–10 on Hard), 18% stronger each wave, the Legion closing wave 5. */
    fun startWave(dice: Dice) {
        defending = false
        val count = if (hard) dice.roll(5..10) else dice.roll(5..7)
        val scale = 1 + (wave - 1) * 0.18
        val pool = GameContent.shared.raidPool
        enemies = (0 until count).map { i ->
            if (wave == 5 && i == count - 1) {
                val b = GameContent.shared.raidBoss
                Enemy(b.name, b.icon, b.hp, b.hp, b.atk[0]..b.atk[1], b.gold[0]..b.gold[1])
            } else {
                val f = pool[dice.roll(0..pool.size - 1)]
                val hp = jsRound(f.hp * scale)
                val lo = jsRound(f.atk[0] * scale); val hi = jsRound(f.atk[1] * scale)
                Enemy(f.name, f.icon, hp, hp, lo..maxOf(lo, hi), f.gold[0]..f.gold[1])
            }
        }
    }

    /** The first enemy still standing (getActiveEnemy). */
    val current: Int? get() = enemies.indexOfFirst { it.alive }.takeIf { it >= 0 }
    val remaining: Int get() = enemies.count { it.alive }

    class Turn {
        val log = mutableListOf<String>()
        val spoken = mutableListOf<String>()
        val sounds = mutableListOf<String>()
        val kills = mutableListOf<String>()
        var newWave = false
        var acted = true
    }

    enum class Action { attack, heavy, defend, potion }

    /** raidFight */
    fun fight(action: Action, dice: Dice): Turn {
        val t = Turn()
        if (done) { t.acted = false; return t }
        val i = current ?: run { waveComplete(t, dice); return t }
        val base = dice.roll(atk) + atkBonus
        val wasDefending = defending
        defending = false
        var dmg = 0
        val name = enemies[i].name
        when (action) {
            Action.attack -> {
                // Like raidFight, an attack ignores Marked Kill.
                val crit = dice.chance(0.10)
                dmg = if (crit) jsRound(base * 1.8) else base
                t.sounds += if (crit) "sfx-crit" else "sfx-attack"
                t.log += if (crit) "CRITICAL HIT on $name for $dmg!" else "You attack $name for $dmg."
            }
            Action.heavy -> {
                if (dice.chance(0.30)) {
                    t.sounds += "sfx-heavy-miss"
                    t.log += "Heavy strike misses $name!"
                } else {
                    dmg = jsRound(base * 1.7)
                    t.sounds += "sfx-heavy-hit"
                    t.log += "Heavy strike hits $name for $dmg!"
                }
            }
            Action.defend -> {
                defending = true
                dmg = jsRound(base * 0.4)
                t.log += "You defend, striking $name for $dmg."
            }
            Action.potion -> {
                defending = wasDefending
                if (potions <= 0) {
                    t.acted = false
                    t.log += "No potions left!"
                    t.spoken += "No potions remaining."
                    return t
                }
                val heal = jsRound(maxHp * 0.35)
                hp = minOf(maxHp, hp + heal)
                potions -= 1
                t.sounds += "sfx-potion"
                t.log += "You drink a potion. +$heal HP. Potions left: $potions."
                t.spoken += "Healed $heal HP. HP: $hp. Potions: $potions."
                return t
            }
        }
        if (dmg > 0) enemies[i].hp = maxOf(0, enemies[i].hp - dmg)
        if (!enemies[i].alive) {
            enemyDown(i, t, dice, hardBonus = true)
            return t
        }
        strike(i, t, dice, def + defBonus + (if (wasDefending) 4 else 0))
        return t
    }

    private fun enemyDown(i: Int, t: Turn, dice: Dice, hardBonus: Boolean) {
        val e = enemies[i]
        t.sounds += "sfx-enemy-die"
        t.kills += e.name
        var g = dice.roll(e.gold)
        if (hardBonus && hard) g = jsRound(g * 1.5)
        gold += g
        t.log += "${e.name} falls! +${g}g"
        if (remaining == 0) {
            waveComplete(t, dice)
        } else {
            current?.let { n ->
                val next = enemies[n]
                t.log += "$remaining ${if (remaining == 1) "enemy" else "enemies"} remaining. Now facing ${next.name}!"
                t.spoken += "${e.name} defeated. $remaining remaining. Now facing ${next.name}. HP: ${next.hp}."
            }
        }
    }

    private fun strike(i: Int, t: Turn, dice: Dice, block: Int) {
        val e = enemies[i]
        val raw = dice.roll(e.atk)
        var taken = maxOf(1, raw - minOf(block, raw * 55 / 100))
        if (manaShield > 0) {
            val absorbed = minOf(manaShield, taken)
            taken -= absorbed
            manaShield -= absorbed
            t.log += "Mana Shield absorbs $absorbed. You take $taken."
        }
        hp = maxOf(0, hp - taken)
        t.sounds += "sfx-hurt"
        t.log += "${e.name} strikes you for $taken damage. HP: $hp/$maxHp."
        t.spoken += "${e.name} dealt $taken. Your HP: $hp."
        if (hp <= 0) {
            done = true
            t.sounds += "sfx-gameover"
        }
    }

    /** waveComplete: a heal and a potion between waves; wave 5 wins the raid. */
    private fun waveComplete(t: Turn, dice: Dice) {
        if (remaining != 0) return
        t.log += "Wave $wave cleared! All enemies defeated."
        t.spoken += "Wave $wave cleared!"
        if (wave >= 5) {
            done = true
            won = true
            return
        }
        wave += 1
        val heal = jsRound(maxHp * 0.20)
        hp = minOf(maxHp, hp + heal)
        potions += 1
        t.log += "Wave cleared. You recover $heal HP and find a potion. Wave $wave incoming..."
        t.spoken += "Healed $heal HP and received 1 potion. Potions: $potions."
        startWave(dice)
        t.newWave = true
        t.log += "Wave $wave begins! ${enemies.size} enemies surge forward."
        t.spoken += "Wave $wave of 5. ${enemies.size} enemies in this wave. Currently facing: ${enemies[0].name}."
    }

    /** Raids offer the class's first three common skills. */
    val skills: List<Skill> get() {
        val all = Skills.all(cls)
        val common = all.filter { it.tier == "common" }.take(3)
        return common.ifEmpty { all.take(3) }
    }

    /** raidUseSkill */
    fun useSkill(index: Int, dice: Dice): Turn {
        val t = Turn()
        val list = skills
        if (done || index !in list.indices) { t.acted = false; return t }
        val s = list[index]
        if (sp < s.spCost) { t.acted = false; t.spoken += "Not enough SP."; return t }
        sp -= s.spCost
        val i = current ?: run { waveComplete(t, dice); return t }
        val base = dice.roll(atk) + atkBonus
        var dmg = 0
        var skip = false
        val msg: String
        fun only(log: String, say: String) = Turn().also { it.log += log; it.spoken += say }
        when (s.effect) {
            "shield-bash" -> { dmg = jsRound(base * 0.9); defBonus += 3; msg = "Shield Bash! $dmg damage, +3 defense!" }
            "war-cry" -> { dmg = base * 2; msg = "War Cry! $dmg damage!" }
            "last-stand" -> { dmg = if (hp <= maxHp * 0.30) base * 3 else base; msg = "Last Stand! $dmg damage!" }
            "swift-strike" -> {
                val h2 = dice.roll(atk) + atkBonus
                dmg = base + h2
                msg = "Swift Strike! $base+$h2=$dmg!"
            }
            "inner-focus" -> {
                hp = minOf(maxHp, hp + 15)
                sp = minOf(maxSp, sp + 10)
                return only("Inner Focus. +15 HP, +10 SP.", "Inner Focus. HP: $hp. SP: $sp.")
            }
            "pressure-point" -> { dmg = base + def + defBonus; msg = "Pressure Point! $dmg ignoring defense!" }
            "backstab" -> if (dice.chance(0.35)) msg = "Backstab missed!" else { dmg = base * 3; msg = "BACKSTAB! $dmg!" }
            "smoke-bomb" -> return only("Smoke Bomb! But you cannot flee a raid!", "Smoke Bomb has no effect in raids.")
            "marked-kill" -> { markedKill = true; return only("Marked Kill set.", "Next attack guaranteed crit.") }
            "holy-strike" -> { dmg = base; hp = minOf(maxHp, hp + 20); msg = "Holy Strike! $dmg damage +20 HP!" }
            "divine-shield" -> { divineShield = true; return only("Divine Shield raised.", "Divine Shield active.") }
            "smite" -> { dmg = jsRound(base * 2.5); msg = "SMITE! $dmg!" }
            "entangle" -> { skip = true; dmg = jsRound(base * 0.5); msg = "Entangle! $dmg enemy cannot counterattack!" }
            "venom" -> { venomTurns = 3; return only("Venom applied, 3 turns.", "Venom active.") }
            "call-wild" -> { dmg = base * 2; msg = "Call of Wild! $dmg!" }
            "arcane-bolt" -> { dmg = jsRound(base * 1.8); msg = "Arcane Bolt! $dmg!" }
            "mana-shield" -> { manaShield = 25; return only("Mana Shield raised.", "Mana Shield active.") }
            "obliterate" -> { dmg = sp * 4 + base; sp = 0; msg = "OBLITERATE! $dmg!" }
            // The web version had no rule for most skills, so they cost SP and did nothing.
            else -> { dmg = base; msg = "${s.name}! $dmg damage!" }
        }
        if (dmg > 0) enemies[i].hp = maxOf(0, enemies[i].hp - dmg)
        t.log += msg
        t.spoken += msg
        if (!enemies[i].alive) {
            enemyDown(i, t, dice, hardBonus = false)
            return t
        }
        if (skip) {
            t.log += "Enemy rooted, cannot attack!"
            return t
        }
        if (divineShield) {
            divineShield = false
            t.log += "Divine Shield absorbs!"
            t.spoken += "Shield blocked all."
            return t
        }
        if (venomTurns > 0) {
            enemies[i].hp = maxOf(0, enemies[i].hp - 8)
            venomTurns -= 1
            if (!enemies[i].alive) {
                t.kills += enemies[i].name
                waveComplete(t, dice)
                return t
            }
        }
        strike(i, t, dice, def + defBonus)
        return t
    }

    companion object {
        /** beginRaid. Armor counts twice, in defense and in the defense bonus, exactly like the web version. */
        fun start(ch: PlayerCharacter, weapon: Item?, armor: Item?, upgrades: Set<String>, hard: Boolean, dice: Dice): Raid {
            val info = GameData.classInfo(ch.cls)
            val level = ch.persistLevel ?: 1
            val maxHp = info.maxHp + (level - 1) * 10
            val armorDef = armor?.armorDefense ?: 0
            val weaponBonus = weapon?.let { (it.weaponAttack.first + it.weaponAttack.last) / 2 } ?: 0
            val sp = 20 + (level - 1) * 2
            return Raid(
                hp = maxHp, maxHp = maxHp, atk = info.atk, def = info.def + armorDef, defBonus = armorDef,
                atkBonus = weaponBonus + (level - 1) / 2,
                potions = 4 + (if ("cu-raid-boost" in upgrades) 1 else 0),
                sp = sp, maxSp = sp, hard = hard, cls = ch.cls,
            ).also { it.startWave(dice) }
        }
    }
}
