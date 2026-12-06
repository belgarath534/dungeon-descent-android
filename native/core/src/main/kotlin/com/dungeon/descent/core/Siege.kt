package com.dungeon.descent.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.floor
import kotlin.math.pow

/**
 * THE SIEGE (Siege.swift) — fortress defense: ten waves, one enemy each,
 * getting 20% stronger every wave. Below 50 HP the enemy turns on your
 * fortress; if its durability hits zero you lose. The fortress is kept in
 * "dd_siege_data".
 */
object Siege {
    const val maxWaves = 10

    enum class Difficulty(val id: String, val blurb: String) {
        easy("easy", "Crypt and Ashbound enemies."),
        normal("normal", "Ashbound to Hollow enemies."),
        nightmare("nightmare", "Hollow to Abyssal Deep enemies.");

        companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } }
    }

    internal data class Foe(val name: String, val hp: Int, val atk: IntRange, val def: Int, val gold: Int)

    internal val pools: Map<Difficulty, List<Foe>> = mapOf(
        Difficulty.easy to listOf(Foe("Crypt Rat", 40, 4..8, 0, 30), Foe("Brittle Skeleton", 55, 6..10, 1, 35),
            Foe("Tomb Bat", 35, 5..9, 0, 28), Foe("Grave Crawler", 60, 7..11, 1, 40),
            Foe("Ashen Wisp", 45, 8..12, 0, 38), Foe("Cinder Wraith", 65, 9..14, 1, 45),
            Foe("Ash Crawler", 70, 8..13, 2, 48), Foe("Scorched Husk", 80, 10..15, 2, 52),
            Foe("Char Bat", 55, 9..13, 1, 42), Foe("Wailing Wraith", 75, 11..16, 1, 55)),
        Difficulty.normal to listOf(Foe("Scorched Husk", 90, 12..18, 3, 65), Foe("Flame Wraith", 100, 14..20, 3, 70),
            Foe("Molten Knight", 120, 15..22, 4, 80), Foe("Hollow Bride", 95, 13..19, 3, 68),
            Foe("The Portrait", 85, 14..20, 2, 72), Foe("Creaking Step", 80, 12..18, 3, 65),
            Foe("The Reflection", 110, 15..21, 4, 78), Foe("The Twin", 100, 14..20, 3, 75),
            Foe("Char Stalker", 130, 16..23, 5, 85), Foe("Blighted Overseer", 140, 17..25, 5, 90)),
        Difficulty.nightmare to listOf(Foe("The Door Warden", 160, 18..26, 6, 110), Foe("The Music Box", 150, 20..28, 5, 105),
            Foe("Void Shadow", 170, 22..30, 6, 120), Foe("Infernal Ember", 155, 20..28, 7, 115),
            Foe("Tide Wraith", 175, 21..30, 6, 125), Foe("Ink Fiend", 165, 22..32, 6, 118),
            Foe("Deep Stalker", 180, 23..33, 7, 130), Foe("Pressure Beast", 200, 24..35, 8, 140),
            Foe("Abyssal Eye", 190, 25..36, 7, 145), Foe("Void Sentinel", 210, 26..38, 8, 155)),
    )

    // MARK: The fortress

    data class Fortress(
        var level: Int = 1,
        var durability: Double = 50.0,
        var wavePoints: Int = 0,
        var difficulty: Difficulty = Difficulty.easy,
        var extraPotions: Int = 0,
        var stationed: List<Minion> = emptyList(),
    ) {
        val maxDurability get() = 40 + level * 10
        val minionAtk get() = stationed.sumOf { maxOf(1, it.atk) }
    }

    private val minionList = ListSerializer(Minion.serializer())

    fun load(store: GameStore): Fortress {
        val v = CoinShop.readObject(store, "dd_siege_data")
        if (v.isEmpty()) return Fortress()
        return Fortress(
            level = v["baseLevel"].asNumber()?.toInt() ?: 1,
            durability = v["baseDur"].asNumber() ?: 50.0,
            wavePoints = v["wavePoints"].asNumber()?.toInt() ?: 0,
            difficulty = Difficulty.of(v["difficulty"].asString()) ?: Difficulty.easy,
            extraPotions = v["extraPotions"].asNumber()?.toInt() ?: 0,
            stationed = v["stationedMinions"]?.let { runCatching { GameJson.decodeFromJsonElement(minionList, it) }.getOrNull() } ?: emptyList(),
        )
    }

    fun save(f: Fortress, store: GameStore) {
        val v = CoinShop.readObject(store, "dd_siege_data").toMutableMap()
        v["baseLevel"] = numJson(f.level.toDouble())
        v["baseDur"] = numJson(f.durability)
        v["wavePoints"] = numJson(f.wavePoints.toDouble())
        v["difficulty"] = JsonPrimitive(f.difficulty.id)
        v["extraPotions"] = numJson(f.extraPotions.toDouble())
        v["stationedMinions"] = GameJson.encodeToJsonElement(minionList, f.stationed)
        store.setItem("dd_siege_data", kotlinx.serialization.json.JsonObject(v).toString())
    }

    data class Upgrade(val id: String, val name: String, val icon: String, val desc: String, val gold: Int, val wavePoints: Int)

    val upgrades: List<Upgrade> = listOf(
        Upgrade("repair", "Repair Kit", "🔧", "Restore base durability to current level maximum.", 600, 500),
        Upgrade("reinforce", "Reinforce Base", "🧱", "Upgrade base to next level. +10% max durability per level.", 800, 0),
        Upgrade("station", "Station Minion", "👾", "Deploy one of your captured minions to defend the base.", 300, 200),
        Upgrade("stockpile", "Extra Potion", "🧪", "Stock one extra health potion for the battle ahead.", 200, 0),
    )

    /** The upgrades on offer now (no Reinforce at level 5, no Station without a minion left to send). */
    fun offered(f: Fortress, minions: List<Minion>): List<Upgrade> = upgrades.filter {
        when (it.id) {
            "reinforce" -> f.level < 5
            "station" -> nextMinion(f, minions) != null
            else -> true
        }
    }

    /** The first captured minion not already stationed. */
    internal fun nextMinion(f: Fortress, minions: List<Minion>): Minion? = minions.firstOrNull { m -> f.stationed.none { it.id == m.id } }

    /** buySiegeUpgrade. Returns (ok, message); the caller takes the gold. */
    fun buy(id: String, f: Fortress, gold: Int, minions: List<Minion>): Pair<Boolean, String> {
        val u = upgrades.firstOrNull { it.id == id } ?: return false to ""
        if (gold < u.gold) return false to "Not enough gold. Need ${u.gold} gold."
        if (f.wavePoints < u.wavePoints) return false to "Not enough Wave Points. Need ${u.wavePoints}."
        return when (id) {
            "repair" -> {
                f.durability = f.maxDurability.toDouble()
                f.wavePoints -= u.wavePoints
                true to "Base repaired. Durability restored to ${f.maxDurability} percent."
            }
            "reinforce" -> {
                if (f.level >= 5) return false to "Base is already at maximum level."
                f.level += 1
                f.durability = minOf(f.durability + 10, f.maxDurability.toDouble())
                true to "Base reinforced to level ${f.level}. Maximum durability is now ${f.maxDurability} percent."
            }
            "station" -> {
                val m = nextMinion(f, minions) ?: return false to "No minions available to station."
                f.stationed = f.stationed + m
                f.wavePoints -= u.wavePoints
                true to "${m.name} stationed at your fortress. They will fight alongside you."
            }
            else -> {
                f.extraPotions += 1
                true to "Extra health potion added to your supplies."
            }
        }
    }

    // MARK: The battle

    data class Enemy(var name: String, var hp: Int, var maxHp: Int, var atk: IntRange, var def: Int, var gold: Int)

    class Battle(
        var name: String, var hp: Int, var maxHp: Int, var atk: IntRange, var def: Int, var potions: Int,
        var enemy: Enemy, var fortress: Fortress,
    ) {
        var wave = 1
        var gold = 0
        var damageThisWave = 0
        var won = false
        /** "fallen" or "base". */
        var lost: String? = null
        val baseUnderAttack get() = hp <= 50
    }

    /**
     * startSiege: your class's HP +50% and attack + 0.8 a level, defense from
     * your saved bonus + 0.3 a level, 4 potions plus stocked ones.
     */
    fun start(ch: PlayerCharacter, fortress: Fortress): Battle {
        val info = GameData.classInfo(ch.cls)
        val lvl = maxOf(1, ch.persistLevel ?: 1)
        val hp = jsRound(info.maxHp * 1.5)
        val bonus = floor(lvl * 0.8).toInt()
        val defBonus = ch.extra["defBonus"].asNumber()?.toInt() ?: 0
        return Battle(ch.name, hp, hp, (info.atk.first + bonus)..(info.atk.last + bonus),
            defBonus + floor(lvl * 0.3).toInt(), 4 + fortress.extraPotions, enemy(1, fortress.difficulty), fortress.copy())
    }

    /** startSiegeWave: the pool's nth enemy, tougher each wave. */
    fun enemy(wave: Int, d: Difficulty): Enemy {
        val pool = pools[d] ?: pools.getValue(Difficulty.easy)
        val b = pool[minOf(wave - 1, pool.size - 1)]
        val m = 1.2.pow(wave - 1)
        // Attack grows 10% a wave, not 20% like everything else (see MIGRATION.md).
        val ma = 1.1.pow(wave - 1)
        fun s(n: Int) = jsRound(n * m)
        fun sa(n: Int) = jsRound(n * ma)
        return Enemy(b.name, s(b.hp), s(b.hp), sa(b.atk.first)..sa(b.atk.last), s(b.def), s(b.gold))
    }

    sealed class Action {
        data object Attack : Action()
        data object Heavy : Action()
        data object Minion : Action()
        data class Gun(val damage: Int) : Action()
    }

    class Step {
        var log = mutableListOf<String>()
        var acted = true
        var enemyDied = false
        var nextWave = false
    }

    /** siegeAttack / siegeCallMinion / siegeGunAction, then the enemy's turn. Calling the minion takes your turn. */
    fun act(b: Battle, a: Action, dice: Dice): Step {
        val s = Step()
        if (b.won || b.lost != null) { s.acted = false; return s }
        var dmg = 0
        when (a) {
            Action.Attack, Action.Heavy -> {
                val heavy = a == Action.Heavy
                if (heavy && dice.chance(0.30)) {
                    s.log += "You swing and miss!"
                } else {
                    var raw = dice.roll(b.atk)
                    if (heavy) raw = jsRound(raw * 1.6)
                    dmg = maxOf(1, raw - b.enemy.def)
                    val crit = dice.chance(0.10)
                    if (crit) dmg = jsRound(dmg * 1.8)
                    s.log += (if (crit) "CRITICAL! " else "") + "You deal $dmg damage to ${b.enemy.name}."
                }
            }
            Action.Minion -> {
                if (b.fortress.stationed.isEmpty()) { s.acted = false; s.log = mutableListOf("No minions stationed."); return s }
                dmg = maxOf(4, b.fortress.minionAtk + dice.roll(0..5))
                s.log += "Your stationed minion attacks for $dmg damage!"
            }
            is Action.Gun -> {
                dmg = a.damage
                s.log += "🔫 Your gun fires! $dmg damage on ${b.enemy.name}!"
            }
        }
        b.enemy.hp = maxOf(0, b.enemy.hp - dmg)
        b.damageThisWave += dmg
        if (b.enemy.hp <= 0) {
            enemyDead(b, s)
            return s
        }
        s.log[s.log.size - 1] += " (${b.enemy.hp} HP left)"
        enemyTurn(b, s, dice)
        return s
    }

    /** siegeUsePotion: half your HP back; it costs no turn. */
    fun potion(b: Battle): String {
        if (b.potions <= 0) return "No potions left."
        b.potions -= 1
        val heal = jsRound(b.maxHp * 0.5)
        b.hp = minOf(b.maxHp, b.hp + heal)
        return "Potion used. Restored $heal HP. Now at ${b.hp} HP. ${b.potions} potions left." +
            (if (b.hp > 50) " HP above 50 — the enemy targets you again." else "")
    }

    internal fun enemyTurn(b: Battle, s: Step, dice: Dice) {
        val hit = maxOf(1, dice.roll(b.enemy.atk) - b.def)
        if (b.baseUnderAttack) {
            val baseHit = jsRound(hit * 0.4)
            b.fortress.durability -= baseHit
            s.log += "⚠️ YOUR BASE IS UNDER ATTACK! ${b.enemy.name} hits the fortress for $baseHit durability damage! Heal up fast!"
            if (b.fortress.durability <= 0) {
                b.fortress.durability = 0.0
                b.lost = "base"
                s.log += "Your fortress has been destroyed! The siege is lost."
            }
            return
        }
        b.hp = maxOf(0, b.hp - hit)
        s.log += "${b.enemy.name} attacks you for $hit damage. (${b.hp} HP left)"
        if (b.hp <= 0) {
            b.lost = "fallen"
            s.log += "You have fallen. The siege is lost."
        } else if (b.hp <= 50) {
            s.log += "⚠️ HP dropped below 50! The enemy will now target your base!"
        }
    }

    /** siegeEnemyDead: its gold, 500 Wave Points for every 50 damage dealt, then the next wave or victory. */
    internal fun enemyDead(b: Battle, s: Step) {
        s.enemyDied = true
        b.gold += b.enemy.gold
        val wp = (b.damageThisWave / 50) * 500
        b.fortress.wavePoints += wp
        s.log += "${b.enemy.name} defeated! +${b.enemy.gold} gold" + (if (wp > 0) ", +$wp Wave Points" else "") + "."
        if (b.wave >= maxWaves) {
            b.won = true
            s.log += "All 10 waves defeated! The Siege is won!"
            return
        }
        b.wave += 1
        // A breather between waves: 20% of your HP back.
        val rest = jsRound(b.maxHp * 0.2)
        b.hp = minOf(b.maxHp, b.hp + rest)
        s.log += "You catch your breath between waves: +$rest HP. HP: ${b.hp}."
        b.enemy = enemy(b.wave, b.fortress.difficulty)
        b.damageThisWave = 0
        s.nextWave = true
        s.log += "--- Wave ${b.wave} incoming --- ${b.enemy.name} approaches! HP: ${b.enemy.hp}."
    }

    /** showSiegeResult: the fortress keeps at least 10% durability. */
    fun finish(b: Battle): Fortress = b.fortress.copy(durability = maxOf(b.fortress.durability, 10.0))
}
