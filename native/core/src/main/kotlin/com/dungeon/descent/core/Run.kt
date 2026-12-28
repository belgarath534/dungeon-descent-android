package com.dungeon.descent.core

import kotlinx.serialization.Serializable

/**
 * The state of one dungeon run, the web version's DS object (Run.swift).
 *
 * Swift's Run is a value: assigning it copies it. Here it is an object, so
 * code that needs a separate copy (a snapshot, an undo) calls [snapshot].
 * Saved runs from older builds load with every missing field at its default.
 */
@Serializable
class Run(
    var name: String = "",
    var cls: String = "Warrior",
    var race: String = "Human",
    var prof: String = "Blacksmith",
    var dungeon: String = "Crypt of Malachar",
    var difficulty: Difficulty = Difficulty.WANDERER,

    var floor: Int = 1,
    var roomsOnFloor: Int = 0,
    var totalRooms: Int = 0,
    var floorRoomsNeeded: Int = 6,

    var maxHp: Int = 100,
    var hp: Int = 100,
    var maxLives: Int = 3,
    var lives: Int = 3,
    @Serializable(with = IntRangeSerializer::class) var atk: IntRange = 6..12,
    var def: Int = 0,
    var atkBonus: Int = 0,
    var defBonus: Int = 0,
    var critBonus: Double = 0.0,

    var gold: Int = 0,
    var xp: Int = 0,
    var level: Int = 1,
    var levelCap: Int = 10,
    var levelPoints: Int = 0,
    /** 12.4: a second class whose skills are mixed in (the Character menu). */
    var secondClass: String? = null,
    /** 12.5: each class's own level (Multiclass); null for a single-class hero. */
    var classLevels: Map<String, Int>? = null,
    /** The class that took the last level (its skills are on offer). */
    var levelClass: String? = null,
    /** The second class's path (subclass), chosen at its level 5. */
    var subclass2: String? = null,
    /** 12.5: skills forgotten in the Character menu, still to be chosen again. */
    var skillRepicks: Int? = null,
    var sp: Int = 20,
    var maxSp: Int = 20,
    var kills: Int = 0,
    var luckBonus: Double = 0.0,
    var fleeBonus: Double = 0.0,
    /** The Golden Dream: gold from kills × 1.30 this run. */
    var dreamGoldMult: Double = 1.0,
    /** The captured enemy fighting beside you (Home → Minions). */
    var minion: Minion? = null,
    /** One-off lines for the log when the run begins (dream buffs). */
    var startNotes: List<String> = emptyList(),
    /** Home skill upgrades ("Warrior_Shield_Bash": 3). */
    var skillLevels: Map<String, Int> = emptyMap(),
    var subclass: String? = null,
    var warlordAtk: Int = 0,
    var battleHymnTurns: Int = 0,
    var smiterCount: Int = 0,
    var bombReady: Boolean = false,
    var undyingUsed: Boolean = false,
    var beast: Int = 0,
    /** The spirit companion's id. */
    var spirit: String? = null,
    /** 12.3: The Sky Ruins' state (null outside it). */
    var sky: SkyRuins.State? = null,
    /** 12.4: what the player has learned about each enemy's weaknesses this run. */
    var learnedAffinities: Map<String, Map<String, Double>>? = null,
    /** 12.4: Darkness (0–100) from dealing Corruption, its peak, breakouts, enemies Consumed. */
    var darkness: Int? = null,
    var peakDarkness: Int? = null,
    var darknessPeaks: Int? = null,
    var consumedKills: Int? = null,
    /** 12.4: Rubies found this run (already in the wallet). */
    var rubiesFound: Int? = null,
    /** Shadow Corruption stacks (The Shadow World). */
    var shadowCorruption: Int = 0,
    /** The rest of an ambush: enemies fighting alongside `enemy`, your target. */
    var foes: List<Enemy> = emptyList(),
    /** Shadow World enemies killed this run, for echo ambushes (newest last). */
    var shadowKilled: List<Enemy> = emptyList(),
    /** The Stalker Floor in progress. */
    var stalker: StalkerFloor? = null,
    /** 12.1: The Conductor's hall in progress, and the floor it last appeared on. */
    var conductor: ConductorHall? = null,
    var conductorFloor: Int? = null,
    /** 12.1: Insane Mode's sanity bar, 0–100 (null: full, or not Insane). */
    var sanity: Int? = null,
    /** 12.1: the community dungeon this run is playing, if any. */
    var communityDungeon: CommunityDungeons.Dungeon? = null,
    var dddiDefeated: Boolean? = null,
    var founderFloor: Int? = null,
    var bossRetryUsed: Boolean? = null,
    /** The Void Reaper wasn't stopped: enemies are 50% stronger. */
    var worldCurse: Boolean = false,
    var learnedSpells: List<String> = emptyList(),
    var spellCooldown: Int = 0,
    var spellsThisCooldown: Int = 0,
    var voidCurse: Boolean = false,
    var legendShield: Boolean = false,
    var abyssCursed: Boolean = false,
    var hungerKills: Int = 0,
    var hungerDrain: Int = 0,
    /** Firelord: the next enemy walks into burning ground. */
    var burningGround: Boolean = false,
    var dailyMods: List<String> = emptyList(),
    var dailyKey: String? = null,
    var dailyStart: Double = 0.0,
    var gauntletStage: Int? = null,
    var hunter: Hunter.State? = null,
    var corruption: Int? = null,
    var guide: String? = null,
    var roomGraph: RoomGraph? = null,
    var event: String? = null,
    var xpBoostMult: Double = 1.0,
    var xpBoostFloors: Int = 0,
    var spiritBoost: Boolean = false,
    var sparkler: Boolean = false,

    var potionMult: Double = 1.0,
    var undeadRes: Boolean = false,
    var pilgrimProf: Boolean = false,
    var graveRobberLoot: Boolean = false,
    var hardcore: Boolean = false,
    var ngPlus: Boolean = false,
    var ngPlusCount: Int? = null,

    var inCombat: Boolean = false,
    var defending: Boolean = false,
    var markedKill: Boolean = false,
    var enemy: Enemy? = null,
    var bossPhase: Int = 1,

    var inventory: MutableList<Item> = mutableListOf(),
    var equippedWeapon: Item? = null,
    var equippedArmor: Item? = null,

    var tempAtk: Int = 0,
    var tempAtkTurns: Int = 0,
    var tempDef: Int = 0,
    var tempDefTurns: Int = 0,
    var swiftTurns: Int = 0,
    var runeSpeed: Boolean = false,
    var runeFortune: Boolean = false,
    var luckKills: Int = 0,
    var shadowNotes: Boolean = false,
    var forestCorruption: Int = 0,
    var medusa: Medusa.Arc = Medusa.Arc(),
    var weepingChildSoothed: Boolean = false,
    var timeDescenderMet: Boolean = false,
    var npcMet: Boolean = false,
    var blackBoxFloor: Int = 0,
    var weather: Weather? = null,
    var modifier: String? = null,
    var weeklyKey: String? = null,
    var brews: Alchemy.Brews = Alchemy.Brews(),
    var raceTraits: Boolean = false,
    var classTraits: Boolean = false,
    var undyingResolve: Boolean = false,
    var raised: Enemy? = null,
    var festivalGhost: Enemy? = null,
    var devAmbush: Boolean = false,
    var cursedModifier: Boolean = false,
    var freedomTurns: Int = 0,
    var wardingBell: Int = 0,
    var preBossWaves: Int = 0,
    var preBossDone: Int = 0,
    var maskUsed: Boolean = false,
    var legacyTier: Int = 1,
    var prestige: Int? = null,
    var wardenFloor: Int = 0,
    var spiritHealFloor: Int = 0,
    var crownUsed: Boolean = false,
    var devMedusa: Boolean = false,
    var dailyChallenge: String? = null,
    var poisonTurns: Int = 0,
    var poisonDamage: Int = 0,
    var frozen: Boolean = false,

    var unlockedSkills: List<String> = emptyList(),
    var skillPool: List<String> = emptyList(),
    var skillChoices: List<String> = emptyList(),
    var lastSkill: String? = null,
    var freeSkills: Int = 0,
    var skillDamageBonus: Double = 0.0,
    var allDamageBonus: Double = 0.0,
    var halfCostSkills: Boolean = false,
    var resurrection: Boolean = false,
    var debuffImmune: Boolean = false,
    var usedOncePerRun: List<String> = emptyList(),
    var gearSavedThisFloor: Boolean = false,

    var fight: FightEffects = FightEffects(),

    var searched: Boolean = false,
    var firstSearchDone: Boolean = false,
    var upcomingRooms: List<Rooms.Outcome> = emptyList(),
    var roomPlan: List<String> = emptyList(),
    var pendingEvent: String? = null,
    var graves: List<Graves.Grave>? = null,
    /** 12.6 Heist Mode: the raid this run is playing. */
    var lairRaid: Lair.Raid? = null,
    var echo: EchoChamber.Game? = null,

    var startedAt: Double = System.currentTimeMillis() / 1000.0,
    var diedThisRun: Boolean = false,
    var usedPotion: Boolean = false,
    var floorStats: FloorStats = FloorStats(),
    var bestHit: Int = 0,
    var potionsUsed: Int = 0,
    var guardianDone: Boolean = false,
    var backstory: String? = null,
    var backstoryXPBonus: Double = 0.0,
    var backstorySPBonus: Int = 0,
    var skillsUsed: List<String> = emptyList(),
    var hpAtFloorStart: Int = 0,

    var coinUpgrades: Set<String> = emptySet(),
    var secondWind: Boolean = false,
    var deathsBargain: Boolean = false,
    var gamblerUsed: Boolean = false,
    var luckyDescentUsed: Boolean = false,
    var bargainStrike: Int = 0,

    var journalLog: List<JournalEntry> = emptyList(),
) {
    /** Starts a run for a character, like initDungeon(). */
    constructor(character: PlayerCharacter, gold: Int = 0) : this() {
        val ch = character
        val info = GameData.classInfo(ch.cls)
        name = ch.name; cls = ch.cls; race = ch.race; prof = ch.prof; dungeon = ch.dungeon
        difficulty = ch.difficultyLevel
        floor = maxOf(ch.floor, 1)
        maxHp = info.maxHp; hp = info.maxHp
        maxLives = difficulty.lives; lives = difficulty.lives
        atk = info.atk; def = info.def
        levelCap = ch.levelCap
        secondClass = CharacterTuning.secondClass(ch)
        potionMult = if (ch.prof == "Herbalist") 2.0 else 1.0
        // The character's spirit, or the first starter (pickSpirit fallback).
        spirit = Spirits.spirit(ch.lastSpirit)?.id ?: "ember-fox"
        undeadRes = ch.prof == "Gravedigger"
        pilgrimProf = ch.prof == "Pilgrim"
        // Mercenary's starting blade (the 15 starting gold is in applyStartBonuses).
        if (ch.prof == "Mercenary") atkBonus += 3
        if (ch.prof == "Warden") defBonus += 3
        if (ch.race == "Halfling") {
            luckBonus += 0.15
            atk = maxOf(1, atk.first - 2)..maxOf(2, atk.last - 2)
        }
        this.gold = maxOf(0, gold)
        hardcore = ch.hardcoreMode
        if (ch.hunterMode) hunter = Hunter.State()
        if (ch.corruptionMode) corruption = ch.corruption.coerceIn(0, 100)
        if (ch.guideEnabled) guide = ch.guidePersonality
        ngPlus = ch.ngPlusActive
        ch.extra["ngPlusCount"].asNumber()?.let { ngPlusCount = it.toInt() }
        // Continue Journey carries level and XP into the next dungeon.
        ch.extra["carryLevel"].asNumber()?.let { level = maxOf(1, it.toInt()) }
        ch.extra["carryXp"].asNumber()?.let { xp = maxOf(0, it.toInt()) }
        ch.extra["backstory"].asString()?.let { backstory = it }
    }

    /** Both paths, main first. */
    val paths get() = listOfNotNull(subclass, subclass2)

    fun has(upgrade: String) = upgrade in coinUpgrades

    val isDead get() = hp <= 0

    /** Attack from the equipped weapon: the middle of its range, as initDungeon() adds it. */
    val weaponBonus: Int get() = equippedWeapon?.weaponAttack?.let { (it.first + it.last) / 2 } ?: 0

    /** Defense from the equipped armor. */
    val armorDef: Int get() = equippedArmor?.armorDefense ?: 0

    /** Everything added on top of the class's attack roll. */
    val totalAtkBonus: Int
        get() = atkBonus + weaponBonus + tempAtk + fight.atk + (if (fight.buffTurns > 0) fight.buffAtk else 0) -
            (if (equippedArmor?.armorType == "heavy") 1 else 0)

    /** Total defense, before the +4 for defending. */
    val totalDef: Int
        get() = def + defBonus + armorDef + tempDef + fight.def + (if (fight.buffTurns > 0) fight.buffDef else 0) + ShadowWorld.armorDefense(this)

    val hasFleeRing get() = inventory.any { it.effect == "flee" }

    /** A separate copy (Swift's value semantics). */
    fun snapshot(): Run = GameJson.decodeFromString(serializer(), GameJson.encodeToString(serializer(), this))

    /** applyMilestoneBuffs: permanent rewards from bestiary milestones and Hall of Records awards. */
    fun applyMilestoneBuffs(effects: Map<String, Int>) {
        fun has(k: String) = (effects[k] ?: 0) > 0
        if (has("hpUp")) { maxHp += 5; hp = minOf(maxHp, hp + 5) }
        if (has("hpUpBig")) { maxHp += 10; hp = minOf(maxHp, hp + 10) }
        if (has("hpUpBig2")) { maxHp += 15; hp = minOf(maxHp, hp + 15) }
        if (has("hpUpNM")) { maxHp += 20; hp = minOf(maxHp, hp + 20) }
        if (has("defUp")) defBonus += 3
        if (has("spUp")) { maxSp += 5; sp = minOf(maxSp, sp + 5) }
    }

    /** Run-start effects that touch the shared wallet. Call once when a run begins. */
    fun applyStartBonuses(wallet: Wallet) {
        if (prof == "Grave Robber") { gold += 50; wallet.addGold(50); graveRobberLoot = true }
        if (prof == "Mercenary") { gold += 15; wallet.addGold(15) }
        when (backstory) {
            "exiled-noble", "debt-collector" -> {
                val g = if (backstory == "exiled-noble") 15 else 25
                gold += g; wallet.addGold(g)
            }
            "cursed-wanderer" -> { maxHp += 10; hp = minOf(maxHp, hp + 10) }
            "former-soldier" -> defBonus += 2
            "lost-scholar" -> backstoryXPBonus = 0.2
            "true-believer" -> { lives += 1; maxLives += 1 }
            "last-hope" -> { backstorySPBonus = 5; maxSp += 5; sp = minOf(maxSp, sp + 5) }
        }
    }

    companion object {
        /** Reads a saved run; fields an older build didn't save take their defaults. */
        fun decodeSaved(text: String): Run? = runCatching { GameJson.decodeFromString(serializer(), text) }.getOrNull()
    }
}

/** One line of a character's journal: "10/26 Floor 3" and what happened. */
@Serializable
data class JournalEntry(val time: String, val text: String) {
    companion object {
        /** 12.8: the entries a character's saved "journal" holds (an array of {time, text}, or the web's single string). */
        fun list(v: kotlinx.serialization.json.JsonElement?): List<JournalEntry> = when (v) {
            is kotlinx.serialization.json.JsonArray -> v.mapNotNull { e ->
                val o = e as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
                val t = (o["text"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
                if (t.isNullOrEmpty()) null else JournalEntry((o["time"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content ?: "", t)
            }
            is kotlinx.serialization.json.JsonPrimitive -> if (v.isString && v.content.isNotEmpty()) listOf(JournalEntry("", v.content)) else emptyList()
            is kotlinx.serialization.json.JsonObject -> (v["text"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.let { listOf(JournalEntry("", it.content)) } ?: emptyList()
            else -> emptyList()
        }

        /** The most a journal keeps (the oldest go first, except the very first: the backstory). */
        const val keep = 300

        fun trimmed(list: List<JournalEntry>): List<JournalEntry> =
            if (list.size <= keep) list else listOf(list.first()) + list.takeLast(keep - 1)
    }
}

/** What happened on the current floor (showFloorCompleteScreen). */
@Serializable
data class FloorStats(
    var kills: Int = 0, var damageDealt: Int = 0, var damageTaken: Int = 0, var bestHit: Int = 0,
    var hpHealed: Int = 0, var goldStart: Int = 0,
)

/** Skill effects that last only for the current fight (reset when a new one starts). */
@Serializable
data class FightEffects(
    /** 12.5: skills that don't use your turn, already used this turn. */
    var freeThisTurn: List<String>? = null,
    var teslaShots: Int? = null,
    var quakeHits: Int? = null,
    var riddleAsked: Boolean = false,
    var sunderStacks: Int? = null,
    var secondWindUsed: Boolean? = null,
    var openingShot: Boolean = false,
    var firstBlood: Boolean = false,
    /** The Necromancer's risen enemy, striking beside you. */
    var ally: Enemy? = null,
    var gazeTurns: Int = 0,
    var stolenGold: Int = 0,
    var phantomCrit: Boolean = false,
    /** Damage absorbed before HP (Mana Shield, Bone Shield …). */
    var shield: Int = 0,
    /** Stacking skills already used this fight: each works once per fight. */
    var permanentSkillsUsed: List<String> = emptyList(),
    var dodges: Int = 0,
    var enemyMiss: Double = 0.0,
    var reduce: Double = 0.0,
    var reduceTurns: Int = 0,
    var cap: Int = 0,
    var capTurns: Int = 0,
    var soften: Double = 1.0,
    var softenHits: Int = 0,
    var vulnerable: Double = 0.0,
    var vulnerableTurns: Int = 0,
    var empower: Double = 1.0,
    var empowerCount: Int = 0,
    var unstoppableTurns: Int = 0,
    var regen: Int = 0,
    var regenTurns: Int = 0,
    var thorns: Double = 0.0,
    var thornsTurns: Int = 0,
    var retaliate: Int = 0,
    var crusadeHeal: Int = 0,
    var crusadeTurns: Int = 0,
    var confuse: Double = 0.0,
    var confuseTurns: Int = 0,
    var atk: Int = 0,
    var def: Int = 0,
    var buffAtk: Int = 0,
    var buffDef: Int = 0,
    var buffTurns: Int = 0,
    var stickyBomb: Int = 0,
    var lethalTempo: Double = 0.0,
    var firstHitDone: Boolean = false,
    var warlord: Boolean = false,
    var decay: Int = 0,
    var decayTurns: Int = 0,
    var damageTaken: Int = 0,
    var recentHits: List<Int> = emptyList(),
    var huntersMarkReady: Boolean = false,
    var subFirstStrike: Boolean = false,
    var paradoxUsed: Boolean = false,
    var gritoUsed: Boolean = false,
    var medusaGuard: Boolean = false,
    var fearTurns: Int = 0,
    var nullShieldUsed: Boolean = false,
    var rhythmDue: Boolean = false,
    var mask: String = "",
    var maskGrow: Int = 0,
    var maskToggle: Boolean = false,
    var maskFear: Int = 0,
    var maskCorrupt: Int = 0,
    var darkCurse: Int = 0,
    var playerBurn: Int = 0,
    var playerBurnTurns: Int = 0,
    var fireballReturn: Int = 0,
    var controlled: Int = 0,
    var gravePact: Int = 0,
    var gravePactHp: Int = 0,
    var soulDrain: Int = 0,
    var lastAttack: Int = 0,
    var noItems: Int = 0,
    var phantom: Int = 0,
    var bloodOath: Int = 0,
    var soulLeash: Boolean = false,
    var curseEchoes: Int = 0,
    var voidMirror: Int = 0,
    var forgotten: Int = 0,
    var loseRealityUntil: Double = 0.0,
)
