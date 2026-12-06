package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * Boss Rush (BossRush.swift, BOSS RUSH ENGINE): nine bosses back to back with
 * a small heal between fights, Mystery Coins after the 3rd, 6th and 9th.
 */
@Serializable
class BossRush(
    var bossIndex: Int = 0,
    var bossHp: Int,
    var hp: Int,
    val maxHp: Int,
    @Serializable(with = IntRangeSerializer::class) val atk: IntRange,
    val def: Int,
    val atkBonus: Int,
    var defBonus: Int = 0,
    var sp: Int,
    val maxSp: Int,
    var potions: Int,
    var defending: Boolean = false,
    var markedKill: Boolean = false,
    var coinsEarned: Int = 0,
    val cls: String,
    var done: Boolean = false,
    var won: Boolean = false,
    val startedAt: Double,
) {
    @Serializable
    data class Boss(val name: String, val icon: String, val hp: Int, @Serializable(with = IntRangeSerializer::class) val atk: IntRange, val dungeon: String)

    val boss: Boss get() = bosses[minOf(bossIndex, bosses.size - 1)]

    class Turn {
        val log = mutableListOf<String>()
        val spoken = mutableListOf<String>()
        val sounds = mutableListOf<String>()
        var bossDefeated: String? = null
        var coins = 0
        var acted = true
    }

    /** The boss's counter-attack (inside brFight's timeout). */
    private fun bossStrikes(t: Turn, dice: Dice, wasDefending: Boolean) {
        val raw = dice.roll(boss.atk)
        val blocked = minOf(def + defBonus + (if (wasDefending) 4 else 0), raw * 55 / 100)
        val taken = maxOf(1, raw - blocked)
        hp = maxOf(0, hp - taken)
        t.sounds += "sfx-hurt"
        t.log += "${boss.name} strikes for $taken. HP: $hp/$maxHp."
        t.spoken += "${boss.name} dealt $taken. HP: $hp."
        if (hp <= 0) {
            done = true
            t.sounds += "sfx-gameover"
        }
    }

    /** A boss falls: coins at 3, 6 and 9, then a heal before the next one. */
    private fun bossDown(t: Turn) {
        t.sounds += "sfx-victory"
        t.bossDefeated = boss.name
        t.log += "${boss.name} defeated!"
        t.spoken += "${boss.name} defeated! Boss ${bossIndex + 1} of 9 down!"
        bossIndex += 1
        val coins = when (bossIndex) { 3 -> 1; 6 -> 2; 9 -> 3; else -> 0 }
        if (coins > 0) {
            coinsEarned += coins
            t.coins = coins
            val s = if (coins > 1) "s" else ""
            t.log += "✦ $coins Mystery Coin$s earned!"
            t.spoken += "$coins Mystery Coin$s earned!"
        }
        if (bossIndex >= bosses.size) {
            done = true
            won = true
            return
        }
        val heal = jsRound(maxHp * 0.25)
        hp = minOf(maxHp, hp + heal)
        sp = minOf(maxSp, sp + 5)
        defending = false
        bossHp = boss.hp
        t.log += "You recover $heal HP and 5 SP before the next battle."
        t.spoken += "Recovered $heal HP. Next boss: ${boss.name}."
        t.log += "Boss ${bossIndex + 1} of 9: ${boss.name} emerges!"
        t.spoken += "Boss ${bossIndex + 1} of 9: ${boss.name}. HP: ${boss.hp}. Fight!"
    }

    enum class Action { attack, heavy, defend, potion }

    /** brFight */
    fun fight(action: Action, dice: Dice): Turn {
        val t = Turn()
        if (done) { t.acted = false; return t }
        val base = dice.roll(atk) + atkBonus
        val wasDefending = defending
        defending = false
        var dmg = 0
        when (action) {
            Action.attack -> {
                val crit = dice.chance(0.10) || markedKill
                if (markedKill) { markedKill = false; t.log += "Marked Kill activates!" }
                dmg = if (crit) jsRound(base * 1.8) else base
                t.sounds += if (crit) "sfx-crit" else "sfx-attack"
                t.log += if (crit) "CRITICAL HIT for $dmg!" else "You attack for $dmg."
            }
            Action.heavy -> {
                if (dice.chance(0.30)) {
                    t.sounds += "sfx-heavy-miss"
                    t.log += "Heavy strike misses!"
                } else {
                    dmg = jsRound(base * 1.7)
                    t.sounds += "sfx-heavy-hit"
                    t.log += "Heavy strike: $dmg!"
                }
            }
            Action.defend -> {
                defending = true
                dmg = jsRound(base * 0.5)
                t.log += "You defend, dealing $dmg."
            }
            Action.potion -> {
                if (potions <= 0) {
                    defending = wasDefending
                    t.acted = false
                    t.log += "No potions!"
                    t.spoken += "No potions."
                    return t
                }
                val heal = jsRound(maxHp * 0.35)
                hp = minOf(maxHp, hp + heal)
                potions -= 1
                t.sounds += "sfx-potion"
                t.log += "Potion: +$heal HP. Potions left: $potions."
                t.spoken += "Healed $heal. HP: $hp. Potions: $potions."
                return t
            }
        }
        if (dmg > 0) bossHp = maxOf(0, bossHp - dmg)
        if (bossHp <= 0) { bossDown(t); return t }
        bossStrikes(t, dice, wasDefending)
        return t
    }

    /** Boss Rush offers the class's first two common skills (getBRSkills). */
    val skills: List<Skill> get() {
        val all = Skills.all(cls)
        val common = all.filter { it.tier == "common" }.take(2)
        return common.ifEmpty { all.take(2) }
    }

    /** brUseSkill: a few skills have their own effect; the rest hit for normal damage. */
    fun useSkill(index: Int, dice: Dice): Turn {
        val t = Turn()
        val list = skills
        if (done || index !in list.indices) { t.acted = false; return t }
        val s = list[index]
        if (sp < s.spCost) {
            t.acted = false
            t.spoken += "Not enough SP."
            return t
        }
        sp -= s.spCost
        val base = dice.roll(atk) + atkBonus
        var dmg = 0
        val msg: String
        when (s.effect) {
            "shield-bash" -> { dmg = jsRound(base * 0.9); defBonus += 3; msg = "Shield Bash! $dmg dmg!" }
            "swift-strike" -> { dmg = base + dice.roll(atk); msg = "Swift Strike! $dmg!" }
            "holy-strike" -> { dmg = base; hp = minOf(maxHp, hp + 20); msg = "Holy Strike! $dmg dmg +20 HP!" }
            "backstab" -> if (dice.chance(0.35)) msg = "Backstab missed!" else { dmg = base * 3; msg = "BACKSTAB! $dmg!" }
            "entangle" -> {
                // The boss loses its attack (the web version's damage line never runs).
                t.log += "Entangle roots the boss!"
                t.spoken += "Boss cannot attack this turn!"
                return t
            }
            "arcane-bolt" -> { dmg = jsRound(base * 1.8); msg = "Arcane Bolt! $dmg!" }
            else -> { dmg = base; msg = "${s.name}! $dmg damage!" }
        }
        if (dmg > 0) bossHp = maxOf(0, bossHp - dmg)
        t.log += msg
        t.spoken += msg
        if (bossHp <= 0) { bossDown(t); return t }
        // Skills don't count the defend bonus.
        bossStrikes(t, dice, false)
        return t
    }

    companion object {
        /** ALL_BOSSES */
        val bosses: List<Boss> = listOf(
            Boss("Malachar the Undying", "👑", 140, 15..25, "crypt"),
            Boss("The Bone Sovereign", "💀", 130, 14..23, "crypt"),
            Boss("The Void Walker", "🌑", 135, 15..24, "crypt"),
            Boss("The Eternal Pyre", "🔥", 160, 16..26, "ashbound"),
            Boss("The Ashen Throne", "👑", 150, 15..25, "ashbound"),
            Boss("The Cinder Colossus", "🌋", 170, 14..24, "ashbound"),
            Boss("The Eternal Winter", "❄️", 165, 15..26, "frosthold"),
            Boss("The Frozen King", "👑", 155, 14..25, "frosthold"),
            Boss("The Void Below", "🌑", 170, 14..24, "frosthold"),
        )

        /** beginBossRush: stats from the character's level, saved gear and coin upgrades. */
        fun start(ch: PlayerCharacter, weapon: Item?, armor: Item?, upgrades: Set<String>,
                  now: Double = System.currentTimeMillis() / 1000.0): BossRush {
            val info = GameData.classInfo(ch.cls)
            val level = ch.persistLevel ?: 1
            val maxHp = info.maxHp + (if ("cu-hp-boost" in upgrades) 10 else 0) + (level - 1) * 10
            var weaponBonus = if ("cu-starting-blade" in upgrades) 2 else 0
            if (weapon != null) weaponBonus += (weapon.weaponAttack.first + weapon.weaponAttack.last) / 2
            return BossRush(
                bossHp = bosses[0].hp, hp = maxHp, maxHp = maxHp, atk = info.atk,
                def = info.def + (armor?.armorDefense ?: 0),
                atkBonus = weaponBonus + (level - 1) / 2,
                // The SP boost raises current SP above the maximum, like the web version.
                sp = 20 + (level - 1) * 2 + (if ("cu-sp-boost" in upgrades) 5 else 0),
                maxSp = 20 + (level - 1) * 2,
                potions = 2 + level / 3, cls = ch.cls, startedAt = now,
            )
        }
    }
}

/** The ten best Boss Rush runs ("dd_br_scores"): most bosses, then fastest. */
@Serializable
data class BossRushScore(var bosses: Int, var time: Int, var timeStr: String, var cls: String, var date: String) {
    companion object {
        private val list = ListSerializer(serializer())

        fun save(entry: BossRushScore, store: GameStore) {
            val all = (load(store) + entry).sortedWith(compareByDescending<BossRushScore> { it.bosses }.thenBy { it.time })
            store.setItem("dd_br_scores", GameJson.encodeToString(list, all.take(10)))
        }

        fun load(store: GameStore): List<BossRushScore> =
            store.getItem("dd_br_scores")?.let { runCatching { GameJson.decodeFromString(list, it) }.getOrNull() } ?: emptyList()
    }
}
