package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** An enemy as the data lists it (EnemyTemplate in Enemy.swift). */
data class EnemyTemplate(
    val name: String,
    val icon: String,
    val hp: Int,
    val atk: IntRange,
    val gold: IntRange,
    val desc: String? = null,
    val coward: Boolean = false,
    val phaseMsg2: String? = null,
    val phaseMsg3: String? = null,
    /** Special-ability fields (burn, dodgeEvery, lifesteal …), as the data writes them. */
    val mechanics: Map<String, JsonElement> = emptyMap(),
) {
    companion object {
        private val baseKeys = setOf("name", "icon", "hp", "atk", "gold", "desc", "coward", "phaseMsg2", "phaseMsg3", "isBoss")

        fun fromJson(e: JsonElement): EnemyTemplate {
            val o = e.jsonObject
            val a = o.ints("atk") ?: listOf(1)
            val lo = a.firstOrNull() ?: 1
            return EnemyTemplate(
                name = o.str("name") ?: "?",
                icon = o.str("icon") ?: "👾",
                hp = o.num("hp")?.toInt() ?: 1,
                atk = lo..maxOf(lo, a.lastOrNull() ?: 1),
                gold = rangeOf(o["gold"]),
                desc = o.str("desc"),
                coward = o.bool("coward") ?: false,
                // 12.1: the Hard Void's own phase lines (phase2Desc / phase3Desc).
                phaseMsg2 = o.str("phaseMsg2") ?: o.str("phase2Desc"),
                phaseMsg3 = o.str("phaseMsg3") ?: o.str("phase3Desc"),
                mechanics = o.filterKeys { it !in baseKeys },
            )
        }
    }
}

/** An enemy in a fight (Enemy.swift). Copy it with copy() for a snapshot. */
@Serializable
data class Enemy(
    var name: String,
    var icon: String,
    var hp: Int,
    var maxHp: Int,
    @Serializable(with = IntRangeSerializer::class) var atk: IntRange,
    @Serializable(with = IntRangeSerializer::class) var gold: IntRange,
    var isBoss: Boolean = false,
    var phase1Hp: Int = 0,
    var phase2Hp: Int = 0,
    var phaseMsg2: String? = null,
    var phaseMsg3: String? = null,
    /** Turns left of a Curse Potion halving its attack. */
    var cursedTurns: Int = 0,
    /** Turns the enemy loses (stuns, sleep, frozen). */
    var stunTurns: Int = 0,
    /** 12.4: corruption from Corruption hits (0–100), and turns of boss madness. */
    var corruptionMeter: Int? = null,
    var maddenedTurns: Int? = null,
    /** Damage over time on the enemy (poison, bleeding, burning). */
    var dotDamage: Int = 0,
    var dotTurns: Int = 0,
    var isElite: Boolean = false,
    /** Flavor text, or an elite's ability. */
    var desc: String? = null,
    /** Ability flags from the data (burn, lifesteal, dodgeChance …). Replace the map to change it. */
    var mechanics: Map<String, JsonElement> = emptyMap(),
    var turnsTaken: Int = 0,
    var hitsTaken: Int = 0,
    var vanished: Boolean = false,
    /** 12.5: a boss's move rotation, its warned big hit, and War Cries used. */
    var moveTurn: Int? = null,
    var windup: Boolean? = null,
    var warCries: Int? = null,
    /** 12.5: Stone Shield, a summoned minion's turns, plundered gold, enrage. */
    var guardUp: Boolean? = null,
    var minionTurns: Int? = null,
    var plundered: Int? = null,
    var enraged: Boolean? = null,
) {
    fun number(key: String): Double? = mechanics[key].asNumber()
    fun flag(key: String): Boolean = mechanics[key].isTruthy()
    fun setMechanic(key: String, value: JsonElement?) {
        mechanics = if (value == null) mechanics - key else mechanics + (key to value)
    }

    val isDead get() = hp <= 0

    /** This turn's attack range, halved while cursed. */
    val currentAtk: IntRange
        get() {
            if (cursedTurns <= 0) return atk
            val lo = jsRound(atk.first * 0.5); val hi = jsRound(atk.last * 0.5)
            return lo..maxOf(lo, hi)
        }

    companion object {
        /**
         * A normal enemy scaled for the run (enterRoom): +9% HP and +6% attack
         * a floor, +8% both a player level, with New Game+ and Endless on top.
         */
        fun spawn(t: EnemyTemplate, floor: Int, playerLevel: Int, ngPlusCount: Int? = null, endless: Boolean = false): Enemy {
            var ng = ngPlusCount?.let { 1.20 + (it - 1) * 0.05 } ?: 1.0
            if (endless && floor > 10) ng *= 1 + ((floor - 10) / 10) * 0.15
            val lvl = if (playerLevel > 1) 1 + (playerLevel - 1) * 0.08 else 1.0
            val f = (floor - 1).toDouble()
            val hp = jsRound(t.hp * (1 + f * 0.09) * ng * lvl)
            val lo = jsRound(t.atk.first * (1 + f * 0.06) * ng * lvl)
            val hi = jsRound(t.atk.last * (1 + f * 0.06) * ng * lvl)
            val e = Enemy(t.name, t.icon, hp, hp, lo..maxOf(lo, hi), t.gold)
            e.mechanics = t.mechanics
            if (t.coward) e.setMechanic("coward", JsonPrimitive(true))
            e.isElite = t.mechanics["isElite"] == JsonPrimitive(true)
            e.desc = (t.mechanics["ability"] ?: t.mechanics["eliteAbility"]).asString() ?: t.desc
            return e
        }

        /**
         * A boss scaled for the run (startCombat): +15% HP and attack a player
         * level, and at least enough HP to take three max-damage hits.
         */
        fun spawnBoss(t: EnemyTemplate, playerLevel: Int, playerMaxAtk: Int, ngPlusCount: Int? = null): Enemy {
            val lvl = 1 + (playerLevel - 1) * 0.15
            val ng = ngPlusCount?.let { 1.20 + (it - 1) * 0.08 } ?: 1.0
            var hp = jsRound(t.hp * lvl * ng)
            hp = maxOf(hp, jsRound(playerMaxAtk * 3 * lvl))
            val lo = jsRound(t.atk.first * lvl)
            val hi = jsRound(t.atk.last * lvl)
            val e = Enemy(
                t.name, t.icon, hp, hp, lo..maxOf(lo, hi), t.gold, isBoss = true,
                phase1Hp = jsRound(hp * 0.66), phase2Hp = jsRound(hp * 0.33),
                phaseMsg2 = t.phaseMsg2, phaseMsg3 = t.phaseMsg3,
            )
            // The Shadow World's boss chain.
            for (k in listOf("isEcho", "isShapeshifter", "phaseMsg4", "fourPhase")) t.mechanics[k]?.let { e.setMechanic(k, it) }
            return e
        }
    }
}

/** A dungeon's enemy tables. */
data class DungeonEnemies(
    val t1: List<EnemyTemplate>,
    val t2: List<EnemyTemplate>,
    val t3: List<EnemyTemplate>,
    val bosses: List<EnemyTemplate>,
    val elites: List<EnemyTemplate>,
) {
    /** Floors 1–3 use tier 1, 4–6 tier 2, 7 and on tier 3. */
    fun pool(floor: Int): List<EnemyTemplate> = if (floor <= 3) t1 else if (floor <= 6) t2 else t3

    companion object {
        fun fromJson(e: JsonElement): DungeonEnemies {
            val o = e.jsonObject
            fun list(k: String) = (o[k] as? kotlinx.serialization.json.JsonArray)?.map(EnemyTemplate::fromJson) ?: emptyList()
            return DungeonEnemies(list("t1"), list("t2"), list("t3"), list("bosses"), list("elites"))
        }
    }
}

/** A named enemy's chance-based special move (the web's ENEMY_SPECIALS). */
data class EnemySpecial(val name: String, val chance: Double, val msg: String, val effect: String)

object Bestiary {
    /** A dungeon's enemy tables. Nightmare uses its own enemies everywhere. */
    fun enemies(dungeon: String, difficulty: Difficulty = Difficulty.WANDERER): DungeonEnemies {
        if (difficulty == Difficulty.NIGHTMARE) GameContent.shared.nightmareEnemies?.let { return it }
        return GameContent.shared.dungeon(dungeon).enemies
    }

    val crypt get() = enemies(GameData.dungeons[0])

    /** Names the Gravedigger profession resists (doFight's undeadNames). */
    val undeadNames = setOf(
        "Hollow Shade", "Brittle Skeleton", "Wailing Wraith", "Armored Skeleton",
        "Bone Colossus", "Death Knight", "Soul Harvester", "Malachar the Undying",
    )
}
