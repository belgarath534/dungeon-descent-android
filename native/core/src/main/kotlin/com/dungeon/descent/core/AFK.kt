package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.sqrt

/**
 * Endless Descent, the AFK mode (AFK.swift, AFKPlus.swift, AFKSpirit.swift):
 * one automatic fight every 15 seconds (20 with Steady Rhythm) until the
 * champion falls. The run is serializable so it survives the app being closed,
 * and [fight] is a pure step so time spent away can be caught up fight by fight.
 * Times here are seconds since 1970, as the iPhone version saves them.
 */
@Serializable
class AFKRun(
    var charIndex: Int = 0,
    var charName: String = "",
    var cls: String = "",
    var floor: Int = 1,
    var hp: Int = 0,
    var maxHp: Int = 0,
    var atk: Int = 0,
    var def: Int = 0,
    var points: Int = 0,
    /** 12.4.2: Descent Points and XP multipliers. */
    var pointsMult: Double? = null,
    var xpMult: Double? = null,
    var potions: Int = 0,
    var fightSeconds: Double = 15.0,
    var level: Int = 1,
    var xp: Int = 0,
    var levelsGainedThisRun: Int = 0,
    var skills: List<String> = emptyList(),
    var battleScrollActive: Boolean = false,
    var xpBoostFights: Int = 0,
    var xpBoostMult: Double = 1.0,
    var bandages: Int = 0,
    var luckyCharm: Boolean = false,
    var deathWard: Boolean = false,
    var deathWardUsed: Boolean = false,
    var classPassive: String? = null,
    var totalDmgDealt: Int = 0,
    var totalDmgTaken: Int = 0,
    var enemiesDefeated: Int = 0,
    var bossesDefeated: Int = 0,
    var running: Boolean = true,
    /** The run's dice (SeededDice state), so fights planned ahead come out the same. */
    var diceState: ULong? = null,
    var startedAt: Double = 0.0,
    var lastFightAt: Double = 0.0,
    /** Newest first, at most 50. */
    var log: MutableList<Line> = mutableListOf(),
    var stance: String? = null,
    var weaponEnchants: List<String>? = null,
    var armorEnchants: List<String>? = null,
    var fights: Int? = null,
    internal var sunder: Int? = null,
    var rubiesFound: Int? = null,
    var diamondsFound: Int? = null,
    var chests: Int? = null,
    /** 12.5: the character's spirit. */
    var spirit: String? = null,
    internal var chestFloor: Int? = null,
    var bestFind: String? = null,
    internal var bestFindRank: Int? = null,
    /** 12.4.1: a climb of the Spire Beyond (floors from 1801) on this engine. */
    var beyond: Boolean? = null,
) {
    @Serializable
    data class Line(val text: String, val color: Int)

    internal data class Foe(val name: String, val icon: String, val hp: Int, val atk: IntRange, val special: String?)

    /** AFK_SHOP_ITEMS */
    data class ShopItem(val id: String, val name: String, val icon: String, val cost: Int, val desc: String, val max: Int)

    /** What one step did, for the screen, TalkBack and notifications. */
    class Step {
        val spoken: MutableList<String> = mutableListOf()
        var ended = false
        /** Something worth a notification: a boss, a level, the end. */
        var alert: String? = null
        var leveledUp = false
        /** 12.4.1: Rubies and diamonds for the wallet (the app adds them). */
        var rubies = 0
        var diamonds = 0
    }

    internal data class Boss(
        val name: String, val icon: String, val hpMult: Double, val atkMult: Double,
        val pts: Int, val color: Int, val msg: String,
    )

    internal data class Loot(val id: String, val name: String, val floor: Int, val weight: Int)

    /** The foe's side of one fight, which spirits change. */
    class Bout(var hp: Int, val max: Int, var atk: IntRange)

    /** One fight's spirit state. */
    class SpiritFight {
        var shield = 0
        var burn = 0
        var burnTurns = 0
        var guardUp = false
        var defBonus = 0
    }

    data class Hit(val dmg: Int, val stun: Boolean)

    enum class Stance {
        aggressive, balanced, careful;

        val title: String get() = name.replaceFirstChar { it.uppercase() }
        val summary: String get() = when (this) {
            aggressive -> "Hit 25% harder and earn 20% more points, but take 20% more damage and drink potions late."
            balanced -> "No change."
            careful -> "Take 20% less damage and drink potions early, but hit 15% softer and earn 15% fewer points."
        }
        internal val dealt get() = if (this == aggressive) 1.25 else if (this == careful) 0.85 else 1.0
        internal val taken get() = if (this == aggressive) 1.20 else if (this == careful) 0.80 else 1.0
        /** Drink a potion after a fight below this share of max HP. */
        val potionAt get() = if (this == aggressive) 0.20 else if (this == careful) 0.45 else 0.30
        internal val pointsMult get() = if (this == aggressive) 1.20 else if (this == careful) 0.85 else 1.0
    }

    /** Counts for the away report: a snapshot before, then [report]. */
    data class Tally(
        val floor: Int, val level: Int, val points: Int, val kills: Int, val bosses: Int,
        val rubies: Int, val diamonds: Int, val chests: Int, val best: String?,
    )

    companion object {
        val shop: List<ShopItem> = listOf(
            ShopItem("afk-extra-potion", "Extra Potion", "🧪", 50, "Start each run with 1 extra Health Potion.", 3),
            ShopItem("afk-hp-boost", "Resilience", "❤️", 80, "+20 max HP in Endless Descent runs.", 5),
            ShopItem("afk-atk-boost", "Sharpened Blade", "⚔️", 80, "+5 attack in Endless Descent runs.", 5),
            ShopItem("afk-slow-fight", "Steady Rhythm", "⏱️", 120, "Auto-fight timer slows by 3 seconds.", 1),
            ShopItem("afk-bandages", "Bandages", "🩹", 100, "Passively regenerate 8 HP after every floor.", 3),
            ShopItem("afk-lucky-charm", "Lucky Charm", "🍀", 150, "15% chance to dodge any boss attack completely.", 1),
            ShopItem("afk-iron-will", "Iron Will", "🛡️", 180, "Start every AFK run with +80 max HP bonus.", 1),
            ShopItem("afk-death-save", "Death Ward", "✨", 250, "Once per run, survive a killing blow with 1 HP.", 1),
            ShopItem("afk-mystery-coins", "Coin Cache", "🪙", 200, "Convert 200 Descent Points to 2 Mystery Coins.", 99),
            ShopItem("afk-plating", "Plated Armor", "🛡️", 100, "+3 defense in Endless Descent runs.", 5),
            ShopItem("afk-heavy-hands", "Heavy Hands", "🔨", 160, "+8 attack in Endless Descent runs.", 5),
            ShopItem("afk-point-sense", "Point Sense", "💠", 150, "+10% Descent Points in Endless Descent runs.", 5),
            ShopItem("afk-fast-learner", "Fast Learner", "📖", 120, "+10% XP in Endless Descent runs.", 3),
            ShopItem("afk-title-void", "Title: TheEndless", "⬇", 300, "Unlock the \"TheEndless\" leaderboard title.", 1),
            ShopItem("afk-title-fallen", "Title: TheFallen", "💀", 300, "Unlock the \"TheFallen\" leaderboard title.", 1),
            ShopItem("afk-daily-fury", "Daily: Battle Fury", "🔥", 150, "Today only: +15% attack in Endless Descent. Back tomorrow.", 1),
            ShopItem("afk-daily-ward", "Daily: Iron Skin", "🪨", 150, "Today only: +15% max HP in Endless Descent. Back tomorrow.", 1),
            ShopItem("afk-daily-fortune", "Daily: Fortune", "💎", 200, "Today only: +25% Descent Points. Back tomorrow.", 1),
            ShopItem("afk-daily-tonic", "Daily: Tonic", "🧃", 100, "Today only: start each run with 2 more Health Potions. Back tomorrow.", 1),
            ShopItem("afk-daily-scholar", "Daily: Scholar", "🎓", 150, "Today only: +25% XP in Endless Descent. Back tomorrow.", 1),
        )

        /** 12.5: the Daily Supplies, which reset each day. */
        fun isDaily(id: String) = id.startsWith("afk-daily-")

        internal val passives: Map<String, String> = mapOf(
            "Warrior" to "warrior", "Assassin" to "assassin", "Necromancer" to "necromancer", "Paladin" to "paladin",
            "Berserker" to "berserker", "Monk" to "monk", "Druid" to "druid", "Sorcerer" to "sorcerer", "Bard" to "bard",
            "Alchemist" to "alchemist", "BloodKnight" to "bloodknight", "Naturalist" to "naturalist", "Warlock" to "warlock",
            "DeathKnight" to "deathknight", "Dragonborn" to "dragonborn", "Cleric" to "cleric", "Wizard" to "wizard",
        )

        internal val exclusive: Map<String, List<Foe>> =
            EndlessExclusive.exclusive.mapValues { (_, l) -> l.map { Foe(it.name, it.icon, it.hp, it.atk, it.special) } }

        internal val bosses = listOf(
            Boss("The Hollow Warden", "🕯️", 1.8, 1.2, 50, 0xaaaaff, "A guardian stirs in the dark."),
            Boss("The Ashen Colossus", "🔥", 2.2, 1.4, 75, 0xff8844, "The floor trembles. Something massive descends."),
            Boss("The Void Sentinel", "🌑", 2.6, 1.6, 100, 0x8888ff, "The void takes shape."),
            Boss("The Eternal Revenant", "💀", 3.0, 1.8, 150, 0xff4444, "It has been waiting."),
            Boss("The Deep Architect", "🏛️", 3.5, 2.0, 250, 0xffdd44, "Something ancient notices your descent."),
        )

        private val xpTable = listOf(0, 100, 220, 380, 580, 820, 1100, 1430, 1810, 2240)

        /** The Endless level cap: 50 since 12.0.1. Past level 9 each level needs 500 more XP than the last. */
        const val maxLevel = 50

        fun xpToLevelUp(from: Int): Int? {
            if (from < 1 || from >= maxLevel) return null
            return if (from < xpTable.size) xpTable[from] else xpTable.last() + (from - 9) * 500
        }

        /** AFK_LOOT_ITEMS, weighted common 4, uncommon 2, rare 1, legendary 0.3 (×10 here). */
        internal val loot = listOf(
            Loot("potion", "Health Potion", 1, 40),
            Loot("big-potion", "Mega Potion", 20, 20),
            Loot("rusty-blade", "Rusty Blade", 1, 40),
            Loot("sharp-edge", "Sharp Edge", 10, 20),
            Loot("void-blade", "Void Blade", 30, 10),
            Loot("iron-fragment", "Iron Fragment", 1, 40),
            Loot("heavy-stone", "Heavy Stone", 5, 20),
            Loot("void-armor", "Void Plate", 40, 10),
            Loot("blood-vial", "Blood Vial", 5, 20),
            Loot("herb-bundle", "Herb Bundle", 3, 40),
            Loot("descent-gem", "Descent Gem", 10, 20),
            Loot("battle-scroll", "Battle Scroll", 15, 20),
            Loot("void-shard", "Void Shard", 25, 10),
            Loot("elixir", "Elixir of Power", 50, 3),
        )

        /** Ranks for the loot table, for "best find". */
        internal val lootRank = mapOf(
            "elixir" to 6, "void-blade" to 5, "void-armor" to 5, "void-shard" to 4, "big-potion" to 3,
            "sharp-edge" to 3, "battle-scroll" to 3, "descent-gem" to 2, "heavy-stone" to 2,
        )

        internal const val dungeon = "Endless Descent"

        internal fun foe(name: String, icon: String, hp: Int, atk: IntRange) =
            Enemy(name = name, icon = icon, hp = hp, maxHp = hp, atk = atk, gold = 0..0)

        /** The Spire Beyond's enemies hit and last half again as much. */
        internal const val beyondMult = 1.5

        /** The Spire's highest enemies, past the summit. */
        internal val beyondFoes: List<Foe> by lazy {
            (Spire.tiers[3] + Spire.tiers[4]).map {
                Foe("Beyond " + it.name, it.icon, it.hp / 3, maxOf(1, it.atk.first / 3)..maxOf(1, it.atk.last / 3), null)
            }
        }

        /** Every 25th floor Beyond: an echo of one of the Spire's bosses, stronger each time. */
        internal fun beyondBoss(depth: Int): Boss {
            val b = Spire.bosses[(depth / 25) % Spire.bosses.size]
            return Boss("Echo of " + b.name.replace("The ", "the "), b.icon, 2.5 + depth / 200.0, 1.7 + depth / 400.0, 150,
                0xffcc66, "Something from the Spire below followed you up.")
        }

        /** The best floor reached in the Spire Beyond ("dd_spire_beyond"). */
        fun beyondBest(store: GameStore): Int = store.getItem("dd_spire_beyond")?.toIntOrNull() ?: Spire.top

        fun saveBeyondBest(floor: Int, store: GameStore) {
            store.setItem("dd_spire_beyond", maxOf(beyondBest(store), floor).toString())
        }

        /** The opening line for the run's log. */
        internal fun spiritLine(sp: Spirit) = "${sp.icon} ${sp.name} descends with you. ${sp.ability}"

        /**
         * startAFKRun: 1000 HP plus shop boosts and the character's saved level,
         * attack from the level, shop and equipped weapon, and the class passive.
         */
        fun start(
            character: PlayerCharacter, index: Int, save: AFKSave, weapon: Item?, armor: Item?,
            now: Double = System.currentTimeMillis() / 1000.0, beyond: Boolean = false,
            zone: ZoneId = ZoneId.systemDefault(),
        ): AFKRun {
            val ch = character
            val up = save.upgrades
            fun u(k: String) = up[k] ?: 0
            val baseHp = 1000 + u("afk-hp-boost") * 50 + (if (u("afk-iron-will") > 0) 200 else 0)
            val lvl = ch.persistLevel ?: 1
            val r = AFKRun(charIndex = index, charName = ch.name, cls = ch.cls)
            r.maxHp = baseHp + (lvl - 1) * 10
            r.hp = r.maxHp
            val weaponBonus = weapon?.let { (it.weaponAttack.first + it.weaponAttack.last) / 2 } ?: 0
            val armorBonus = armor?.let { it.defBase ?: it.defBonus ?: 0 } ?: 0
            fun num(k: String) = ch.extra[k].asNumber()?.toInt() ?: 0
            val chLevel = num("level")
            r.atk = 28 + jsRound(num("atkBonus") * 0.7) + (if (chLevel > 0) (chLevel - 1) * 2 else 0) +
                u("afk-atk-boost") * 5 + (lvl - 1) + weaponBonus
            r.def = num("defBonus") + armorBonus
            r.atk += u("afk-heavy-hands") * 8
            r.def += u("afk-plating") * 3
            if (u("afk-point-sense") > 0) r.pointsMult = 1 + 0.10 * u("afk-point-sense")
            if (u("afk-fast-learner") > 0) r.xpMult = 1 + 0.10 * u("afk-fast-learner")
            // The stat points spent at the end of earlier runs.
            val t = AFKStats.trained(ch)
            r.maxHp += t.hp * AFKStats.Stat.hp.amount
            r.atk += t.atk * AFKStats.Stat.atk.amount
            r.def += t.def * AFKStats.Stat.def.amount
            r.hp = r.maxHp
            r.potions = 5 + u("afk-extra-potion")
            r.fightSeconds = if (u("afk-slow-fight") > 0) 20.0 else 15.0
            r.level = lvl
            r.xp = num("persistXp")
            r.skills = (ch.extra["persistSkills"] as? JsonArray)?.mapNotNull { it.asString() } ?: emptyList()
            r.bandages = u("afk-bandages")
            r.luckyCharm = u("afk-lucky-charm") > 0
            r.deathWard = u("afk-death-save") > 0
            r.classPassive = passives[ch.cls]
            r.weaponEnchants = weapon?.let { Enchantments.list(it) }
            r.armorEnchants = armor?.let { Enchantments.list(it) }
            r.startedAt = now
            r.lastFightAt = now
            when (r.classPassive) {
                "berserker" -> { r.atk = jsRound(r.atk * 1.20); r.def = maxOf(0, r.def - 2) }
                "sorcerer" -> { r.atk = jsRound(r.atk * 1.25); r.maxHp = jsRound(r.maxHp * 0.85); r.hp = r.maxHp }
                "wizard" -> { r.atk = jsRound(r.atk * 1.30); r.maxHp = jsRound(r.maxHp * 0.80); r.hp = r.maxHp }
                "dragonborn" -> r.atk = jsRound(r.atk * 1.15)
                "naturalist" -> r.def += 3
            }
            // 12.5: today's Daily Supplies.
            if (save.dailyDay == AFKSave.dayKey(now, zone)) {
                if (u("afk-daily-fury") > 0) r.atk = jsRound(r.atk * 1.15)
                if (u("afk-daily-ward") > 0) { r.maxHp = jsRound(r.maxHp * 1.15); r.hp = r.maxHp }
                if (u("afk-daily-fortune") > 0) r.pointsMult = (r.pointsMult ?: 1.0) + 0.25
                if (u("afk-daily-tonic") > 0) r.potions += 2
                if (u("afk-daily-scholar") > 0) r.xpMult = (r.xpMult ?: 1.0) + 0.25
            }
            r.spirit = Spirits.spirit(ch.lastSpirit)?.id
            if (beyond) {
                r.beyond = true
                r.floor = Spire.top + 1
                r.add("🗼 The Spire Beyond. Past the summit, the stairs keep going. ${ch.name} climbs into the dark.", 0xffcc66)
            } else {
                r.add("The descent begins. ${ch.name} steps into the dark.", 0x8888ff)
            }
            Spirits.spirit(r.spirit)?.let { sp ->
                r.add(if (r.level >= sp.minLevel) spiritLine(sp) else "${sp.icon} ${sp.name} sleeps until level ${sp.minLevel}.", 0xaaddff)
            }
            return r
        }
    }

    internal fun add(text: String, color: Int = 0x888888) {
        log.add(0, Line(text, color))
        while (log.size > 50) log.removeAt(log.size - 1)
    }

    /** A copy, for working fights out ahead (the Swift struct's value copy). */
    fun copy(): AFKRun = GameJson.decodeFromString(serializer(), GameJson.encodeToString(serializer(), this))

    // MARK: One fight

    /**
     * afkDoFight: a boss every 25 floors, otherwise a crypt enemy (or an
     * Endless-only one from floor 20), fought to the end in up to 20 rounds.
     */
    fun fight(dice: Dice, save: AFKSave, now: Double = System.currentTimeMillis() / 1000.0): Step {
        val s = Step()
        if (!running) return s
        lastFightAt = now
        if (floor > 0 && floor % 25 == 0) return bossFight(dice, save)

        val tier = if (depth <= 5) "t1" else if (depth <= 15) "t2" else if (depth <= 30) "t3" else "t4"
        val crypt = Bestiary.crypt
        // The crypt has no fourth tier; the web version fell back to tier 2.
        val table = if (tier == "t1") crypt.t1 else if (tier == "t3") crypt.t3 else crypt.t2
        var pool = table.map { Foe(it.name, it.icon, it.hp, it.atk, null) }
        val ex = exclusive[tier]
        if (depth >= 20 && ex != null && dice.chance(if (tier == "t4") 0.50 else 0.30)) pool = ex
        if (beyond == true) pool = beyondFoes
        var base = pool[dice.roll(0..pool.size - 1)]
        if (base.special == "void-titan") {
            base = Foe("The Void Titan", "🌀", 80 + depth * 2, (10 + depth * 3 / 10)..(16 + depth * 4 / 10), "void-titan")
        }

        if (classPassive == "assassin" && dice.chance(0.20)) {
            val pts = scaledPoints(5 + depth / 2)
            points += pts
            xp += scaledXP(20 + depth * 3)
            levelUp(s)
            floor += 1
            milestoneChest(s)
            add("🗡️ Assassin instinct — one-shot kill! +$pts pts. → Floor $floor", 0xff88ff)
            s.spoken.add("Assassin one-shot. Floor $floor.")
            return s
        }

        val mult = (1 + (depth - 1) * 0.03) * (if (beyond == true) beyondMult else 1.0)
        val eHp0 = jsRound(base.hp * mult)
        val aLo = jsRound(base.atk.first * mult)
        // 12.4.1: the foe as the damage types see it, a class skill to open
        // every third fight, the weapon's stagger or frost, Second Wind.
        val b = Bout(eHp0, eHp0, aLo..maxOf(aLo, jsRound(base.atk.last * mult)))
        var dealt = 0; var taken = 0; var rounds = 0
        val foe = foe(base.name, base.icon, b.hp, b.atk)
        sunder = 0
        var stunned = false
        val wind = BooleanArray(1)
        val sf = spiritStart(b)
        skillOpener(foe, b.max, dice)?.let { o -> b.hp -= o.first; dealt += o.first; totalDmgDealt += o.first }

        fun exchange(maxRounds: Int) {
            while (b.hp > 0 && hp > 0 && rounds < maxRounds) {
                rounds += 1
                var pDmg = maxOf(1, dice.roll((atk - 2)..(atk + 6)))
                if (base.special == "watcher") {
                    val f = 1 + rounds * 0.5
                    val lo = jsRound(b.atk.first * f); val hi = jsRound(b.atk.last * f)
                    b.atk = lo..maxOf(lo, hi)
                }
                if (battleScrollActive && rounds == 1) { pDmg *= 2; battleScrollActive = false }
                val h = hit(pDmg, foe, b.hp, b.max, dice)
                if (h.dmg < 0) {
                    b.hp = minOf(b.max, b.hp - h.dmg)
                } else {
                    pDmg = h.dmg
                    b.hp -= pDmg
                    dealt += pDmg
                    totalDmgDealt += pDmg
                }
                if (h.stun) stunned = true
                if (b.hp > 0) {
                    val sh = spiritAfterHit(pDmg, b, sf, dice)
                    dealt += sh.dmg
                    if (sh.stun) stunned = true
                }
                if (b.hp <= 0) break
                var eDmg = maxOf(1, dice.roll(b.atk) - def)
                if (stunned) { stunned = false; eDmg = 0 }
                eDmg = spiritGuard(eDmg, sf, dice)
                if (classPassive == "paladin") eDmg = jsRound(eDmg * 0.85)
                if (classPassive == "deathknight") eDmg = jsRound(eDmg * 0.80)
                if (classPassive == "monk" && dice.chance(0.10)) eDmg = 0
                if (classPassive == "bard" && dice.chance(0.15)) {
                    eDmg = 0
                    add("🎵 Bard charm — enemy attack skipped!", 0x88ffaa)
                }
                // The web version doubled the hit after it had landed, so these
                // surges never did anything; here the extra hit lands.
                if (classPassive == "warlock" && dice.chance(0.25)) {
                    b.hp -= pDmg; dealt += pDmg; totalDmgDealt += pDmg
                    add("🧿 Warlock surge — double damage!", 0xcc88ff)
                }
                if (classPassive == "wizard" && dice.chance(0.20)) {
                    b.hp -= pDmg; dealt += pDmg; totalDmgDealt += pDmg
                    add("🧙 Arcane surge — spell doubles in power!", 0xaaaaff)
                }
                val hr = hurt(eDmg)
                eDmg = hr.first
                b.hp -= hr.second
                hp = maxOf(0, hp - eDmg)
                totalDmgTaken += eDmg
                taken += eDmg
                secondWind(wind)
            }
        }

        exchange(20)
        // The Endless Knight rises once with half its HP. The web version then
        // ended the run as if you had died; here the fight goes on.
        if (b.hp <= 0 && base.special == "endless-knight") {
            b.hp = jsRound(base.hp * 0.50)
            add("💀 The Endless Knight falls... and rises again with ${b.hp} HP!", 0xff8888)
            s.spoken.add("The Endless Knight respawns with ${b.hp} HP!")
            exchange(rounds + 20)
        }

        if (b.hp <= 0) {
            val pts = stancePoints(5 + depth / 2) + spiritKill(dice)
            points += pts
            enemiesDefeated += 1
            rollLoot(s, dice)
            rubyDrop(false, dice, s)
            var xpGain = 20 + depth * 3
            if (xpBoostFights > 0) {
                xpGain = jsRound(xpGain * xpBoostMult)
                xpBoostFights -= 1
                if (xpBoostFights == 0) add("🔮 Void Shard expired.", 0x555555)
            }
            xp += scaledXP(xpGain)
            levelUp(s)
            if (classPassive == "druid") hp = minOf(maxHp, hp + jsRound(maxHp * 0.03))
            if (classPassive == "cleric" && floor % 5 == 0) {
                val h = jsRound(maxHp * 0.05)
                hp = minOf(maxHp, hp + h)
                add("✝️ Cleric blessing — +$h HP.", 0xffffaa)
            }
            floor += 1
            milestoneChest(s)
            val color = if (hp > maxHp * 0.5) 0xa0e0ff else if (hp > maxHp * 0.25) 0xffaa44 else 0xff6666
            if (classPassive == "necromancer") hp = minOf(maxHp, hp + 5)
            if (bandages > 0) hp = minOf(maxHp, hp + bandages * 8)
            add("${base.icon} ${base.name} defeated in $rounds rounds. Dealt $dealt, took $taken. +$pts pts +$xpGain xp. HP: $hp/$maxHp" +
                (if (classPassive == "necromancer") " (+5 lifesteal)" else ""), color)
            s.spoken.add("${base.name} defeated. Floor $floor. Plus $pts descent points. HP: $hp.")
            if (hp <= jsRound(maxHp * currentStance.potionAt) && potions > 0) {
                val heal = jsRound(maxHp * (if (classPassive == "alchemist") 0.60 else 0.45))
                hp = minOf(maxHp, hp + heal)
                potions -= 1
                add("🧪 Auto-potion used after combat. HP: $hp/$maxHp. $potions left." +
                    (if (classPassive == "alchemist") " (Alchemist boost)" else ""), 0x44ff88)
                s.spoken.add("Auto potion. HP: $hp. Potions left: $potions.")
            }
            if (floor > 1 && floor % 10 == 0) {
                hp = maxHp
                // 12.8: up to 10, never down (a player with 25 lost 15 here).
                potions = maxOf(potions, minOf(potions + 3, 10))
                add("✨ Floor $floor cleared. Full heal granted. Potions restocked. The descent deepens.", 0x44ff88)
                s.spoken.add("Floor $floor milestone. Full heal! HP restored. Potions refilled to $potions.")
            } else if (floor % 10 == 1 && floor > 1) {
                add("⬇ Floor $floor reached. The darkness deepens.", 0x8888ff)
                s.spoken.add("Milestone! Floor $floor. Total points this run: $points.")
            }
            return s
        }

        if (hp <= 0 && deathWard && !deathWardUsed) {
            deathWardUsed = true
            hp = 1
            add("✨ Death Ward activates — you survive with 1 HP!", 0xffdd44)
            s.spoken.add("Death Ward activated. You survive with 1 HP.")
            s.alert = "Death Ward — survived with 1 HP"
            return s
        }
        // Twenty rounds without a winner: the web version counted that as a death too.
        add("${base.icon} ${base.name} — you fell after $rounds rounds. Dealt $dealt, took $taken.", 0xff4444)
        s.spoken.add("You fell to ${base.name} on floor $floor.")
        s.alert = "Fell to ${base.name} on floor $floor"
        running = false
        s.ended = true
        return s
    }

    /** afkDoBossFight */
    @Suppress("UNUSED_PARAMETER")
    internal fun bossFight(dice: Dice, save: AFKSave): Step {
        val s = Step()
        val boss = if (beyond == true) beyondBoss(depth) else bosses[minOf(depth / 100, bosses.size - 1)]
        val bHp0 = jsRound((80 + depth / 25 * 8) * boss.hpMult)
        val atkBase = 12 + kotlin.math.floor(sqrt(depth.toDouble()) * 1.8).toInt()
        val lo = jsRound(atkBase * boss.atkMult * 0.85); val hi = jsRound(atkBase * boss.atkMult)
        val b = Bout(bHp0, bHp0, lo..maxOf(lo, hi))
        add("⚡ BOSS FLOOR $floor — ${boss.icon} ${boss.name}", boss.color)
        add(boss.msg, 0x555555)
        s.spoken.add("Boss floor $floor. ${boss.name}. ${boss.msg}")
        var dealt = 0; var taken = 0; var rounds = 0
        val foe = foe(boss.name, boss.icon, b.hp, b.atk)
        sunder = 0
        var stunned = false
        val wind = BooleanArray(1)
        val sf = spiritStart(b)
        skillOpener(foe, b.max, dice)?.let { o -> b.hp -= o.first; dealt += o.first }
        while (b.hp > 0 && hp > 0 && rounds < 40) {
            rounds += 1
            var p = maxOf(1, dice.roll((atk - 2)..(atk + 8)))
            if (classPassive == "warrior") p = jsRound(p * 1.10)
            val h = hit(p, foe, b.hp, b.max, dice)
            if (h.dmg < 0) b.hp = minOf(b.max, b.hp - h.dmg) else { p = h.dmg; b.hp -= p; dealt += p }
            if (h.stun) stunned = true
            if (b.hp > 0) {
                val sh = spiritAfterHit(p, b, sf, dice)
                dealt += sh.dmg
                if (sh.stun) stunned = true
            }
            if (b.hp <= 0) break
            var e = maxOf(1, dice.roll(b.atk) - def)
            if (stunned) { stunned = false; e = 0 }
            e = spiritGuard(e, sf, dice)
            if (luckyCharm && dice.chance(0.15)) {
                e = 0
                add("🍀 Lucky Charm — boss attack dodged!", 0x44ff88)
            }
            val hr = hurt(e)
            e = hr.first
            b.hp -= hr.second
            hp = maxOf(0, hp - e)
            taken += e
            secondWind(wind)
        }
        if (b.hp <= 0) {
            val bonus = stancePoints(boss.pts + depth / 5)
            points += bonus
            val xpGain = 150 + depth * 5
            xp += scaledXP(xpGain)
            levelUp(s)
            rubyDrop(true, dice, s)
            floor += 1
            milestoneChest(s)
            hp = maxHp
            if (classPassive == "bloodknight") {
                val h = jsRound(maxHp * 0.08)
                hp = minOf(maxHp, hp + h)
                add("🩸 BloodKnight — +$h HP from boss kill.", 0xff6666)
            }
            bossesDefeated += 1
            add("⚡ ${boss.name} DEFEATED! +$bonus pts +$xpGain xp. Full heal!", boss.color)
            s.spoken.add("Boss defeated. ${boss.name} falls. Plus $bonus descent points. Full heal!")
            s.alert = "${boss.name} defeated on floor ${floor - 1}"
        } else {
            add("💀 Fell to ${boss.name} on floor $floor. Dealt $dealt, took $taken.", 0xff4444)
            s.spoken.add("You fell to ${boss.name} on floor $floor.")
            s.alert = "Fell to ${boss.name} on floor $floor"
            hp = 0
            running = false
            s.ended = true
        }
        return s
    }

    val xpNeeded: Int? get() = xpToLevelUp(level)

    /** afkCheckLevelUp: up to level 50, +10 max HP and +1 attack each. */
    internal fun levelUp(s: Step) {
        if (level >= maxLevel) return
        while (true) {
            val need = xpNeeded ?: break
            if (xp < need || level >= maxLevel) break
            xp -= need
            level += 1
            levelsGainedThisRun += 1
            maxHp += 10
            hp = minOf(maxHp, hp + 10)
            atk += 1
            add("━━━━━━━━━━━━━━━━━━━━━━━━━━━━", 0x333333)
            add("⬆ LEVEL UP! Now Level $level. +10 max HP. +1 attack. HP fully restored to $maxHp.", 0xffdd44)
            s.spoken.add("Level up! You are now Level $level. Max HP increased to $maxHp. Attack increased. HP restored.")
            s.leveledUp = true
            if (s.alert == null) s.alert = "Level up! Now Level $level"
        }
    }

    // MARK: Loot

    /** afkRollLoot: 15% a kill, +5% every 25 floors. */
    internal fun rollLoot(s: Step, dice: Dice) {
        if (!dice.chance(0.15 + (depth / 25) * 0.05)) return
        val available = loot.filter { depth >= it.floor }
        val total = available.sumOf { it.weight }
        if (total <= 0) return
        val roll = dice.roll(1..total)
        var cum = 0
        var picked = available[0]
        for (item in available) {
            cum += item.weight
            if (roll <= cum) { picked = item; break }
        }
        fun say(log: String, color: Int, spoken: String) { add(log, color); s.spoken.add(spoken) }
        noteFind(picked.name, lootRank[picked.id] ?: 1)
        when (picked.id) {
            "potion" -> { potions += 1; say("🧪 Health Potion found. Potions: $potions.", 0x44ff88, "Found a Health Potion. Potions now: $potions.") }
            "big-potion" -> {
                val h = jsRound(maxHp * 0.60)
                hp = minOf(maxHp, hp + h)
                say("🧪 Mega Potion! Healed $h HP. HP: $hp/$maxHp.", 0x44ff88, "Found a Mega Potion. Healed $h HP.")
            }
            "rusty-blade" -> { atk += 5; say("🗡️ Rusty Blade found. Attack +5. Now $atk.", 0xa0e0ff, "Found a Rusty Blade. Attack increased by 5. Now $atk.") }
            "sharp-edge" -> { atk += 8; say("⚔️ Sharp Edge found. Attack +8. Now $atk.", 0xa0e0ff, "Found a Sharp Edge. Attack increased by 8. Now $atk.") }
            "void-blade" -> { atk += 15; say("🌑 Void Blade found! Attack +15. Now $atk.", 0x8888ff, "Found a Void Blade. Attack increased by 15. Now $atk.") }
            "iron-fragment" -> { def += 3; say("🛡️ Iron Fragment found. Defense +3. Now $def.", 0xa0e0ff, "Found an Iron Fragment. Defense increased by 3.") }
            "heavy-stone" -> {
                def += 5
                atk = maxOf(1, atk - 2)
                say("🪨 Heavy Stone. Defense +5, Attack -2.", 0xa0e0ff, "Found a Heavy Stone. Defense plus 5, Attack minus 2.")
            }
            "void-armor" -> { def += 10; say("⚫ Void Plate found! Defense +10. Now $def.", 0x8888ff, "Found Void Plate. Defense increased by 10.") }
            "blood-vial" -> { hp = minOf(maxHp, hp + 30); say("🩸 Blood Vial. Healed 30 HP. HP: $hp/$maxHp.", 0xff8888, "Found a Blood Vial. Healed 30 HP.") }
            "herb-bundle" -> {
                hp = minOf(maxHp, hp + 20)
                def += 2
                say("🌿 Herb Bundle. +20 HP, +2 defense.", 0x44ff88, "Found an Herb Bundle. Healed 20 HP and defense plus 2.")
            }
            "descent-gem" -> { points += 20; say("💎 Descent Gem! +20 descent points.", 0xffdd44, "Found a Descent Gem. Plus 20 descent points.") }
            "battle-scroll" -> { battleScrollActive = true; say("📜 Battle Scroll! Next fight deals double damage.", 0xffaa44, "Found a Battle Scroll. Your next fight deals double damage.") }
            "void-shard" -> {
                xpBoostFights = 5
                xpBoostMult = 1.5
                say("🔮 Void Shard! +50% XP for next 5 fights.", 0x8888ff, "Found a Void Shard. Plus 50 percent XP for your next 5 fights.")
            }
            else -> {
                atk += 10
                def += 5
                say("✨ ELIXIR OF POWER! Attack +10, Defense +5.", 0xffdd44, "Found an Elixir of Power. Attack plus 10, Defense plus 5.")
            }
        }
    }

    // MARK: Player actions

    /** afkUsePotion: 40% of max HP. */
    fun usePotion(): String {
        if (!running) return ""
        if (potions <= 0) return "No potions remaining."
        val heal = jsRound(maxHp * 0.40)
        hp = minOf(maxHp, hp + heal)
        potions -= 1
        add("🧪 Potion used. Restored $heal HP. $potions remaining.", 0x44ff88)
        return "Potion used. HP: $hp. Potions remaining: $potions."
    }

    /** The fights owed after time away from the app. */
    fun fightsDue(now: Double): Int {
        if (!running) return 0
        return maxOf(0, ((now - lastFightAt) / fightSeconds).toInt())
    }

    // MARK: 12.4.1 (AFKPlus)

    val currentStance: Stance get() = Stance.entries.firstOrNull { it.name == stance } ?: Stance.balanced

    internal fun stancePoints(n: Int) = maxOf(1, jsRound(n * currentStance.pointsMult * (pointsMult ?: 1.0)))
    /** A line in the run's log from the app (12.4.2's Daily Deals). */
    fun addLine(text: String) = add(text, 0xffdd44)
    internal fun scaledPoints(n: Int) = maxOf(1, jsRound(n * (pointsMult ?: 1.0)))
    internal fun scaledXP(n: Int) = maxOf(1, jsRound(n * (xpMult ?: 1.0)))

    fun setStance(s: Stance): String {
        stance = s.name
        add("🎯 Stance: ${s.title}. ${s.summary}", 0xaaaaff)
        return "Stance set to ${s.title}. ${s.summary}"
    }

    internal fun enchanted(id: String) = (weaponEnchants ?: emptyList()).contains(id) || (armorEnchants ?: emptyList()).contains(id)

    /** Your attacks' damage type: the weapon's elemental enchantment, else Physical. */
    val attackType: DamageType
        get() = (weaponEnchants ?: emptyList()).firstNotNullOfOrNull { Enchantments.kind(it)?.type } ?: DamageType.physical

    /**
     * One of your hits: stance, damage type against this foe, and the weapon's
     * enchantments. Returns the damage (below zero: the foe drank it in and
     * heals) and whether the foe loses its next attack.
     */
    internal fun hit(base: Int, foe: Enemy, eHp: Int, eMax: Int, dice: Dice): Hit {
        var d = base * currentStance.dealt
        var stun = false
        val m = DamageTypes.multiplier(attackType, foe, dungeon)
        if (m < 0) return Hit(-jsRound(d * -m), false)
        d *= m
        if (enchanted("executioner") && eHp <= eMax * 0.20) d *= 2.5
        if (enchanted("sundering")) { d *= 1 + 0.06 * minOf(5, sunder ?: 0); sunder = minOf(5, (sunder ?: 0) + 1) }
        if (enchanted("staggering-blow") && dice.chance(0.20)) { d *= 1.25; stun = true }
        if (enchanted("rimebite") && dice.chance(0.20)) stun = true
        if (enchanted("stormcall") && dice.chance(0.15)) d *= 1.5
        if (enchanted("twinstrike") && dice.chance(0.15)) d *= 2
        if (enchanted("emberbrand") && dice.chance(0.25)) d += eMax * 0.04
        // Venomkiss: its poison adds about what its stacks would over a fight.
        if (enchanted("venomkiss")) d += 6
        val out = maxOf(1, jsRound(d))
        if (enchanted("bloodthirst") && hp < maxHp) hp = minOf(maxHp, hp + maxOf(1, jsRound(out * 0.12)))
        return Hit(out, stun)
    }

    /** A hit on you: stance, then Briarguard's thorns. Returns (taken, thorns). */
    internal fun hurt(raw: Int): Pair<Int, Int> {
        val taken = maxOf(if (raw > 0) 1 else 0, jsRound(raw * currentStance.taken))
        val thorns = if (enchanted("briarguard") && taken > 0) maxOf(1, jsRound(taken * 0.20)) else 0
        return taken to thorns
    }

    /** Second Wind: once a fight, back to 30% more HP when you drop under 25%. */
    internal fun secondWind(usedThisFight: BooleanArray) {
        if (!enchanted("second-wind") || usedThisFight[0] || hp <= 0 || hp >= maxHp * 0.25) return
        usedThisFight[0] = true
        hp = minOf(maxHp, hp + jsRound(maxHp * 0.30))
        add("🌬️ Second Wind! You heal to $hp HP.", 0x88ffaa)
    }

    /**
     * Every third fight opens with a class skill: its damage (by the game's
     * skill table, typed by its name) and the line. Null on other fights.
     */
    internal fun skillOpener(foe: Enemy, eMax: Int, dice: Dice): Pair<Int, String>? {
        fights = (fights ?: 0) + 1
        if ((fights ?: 0) % 3 != 0) return null
        val pool = if (skills.isEmpty()) Skills.all(cls).take(3).map { it.effect } else skills
        if (pool.isEmpty()) return null
        val effect = pool[((fights ?: 0) / 3 - 1) % pool.size]
        val sk = Skills.skill(effect, cls) ?: return null
        val spec = SkillTable.spec(Skills.owner(effect, cls), effect)
        var heal = spec.heal + jsRound(maxHp * spec.healMaxShare)
        val plain = spec.dmg == 0.0 && spec.pctEnemyMax == 0.0 && spec.flat == 0 && heal == 0
        var d = atk * maxOf(spec.dmg, if (plain) 1.5 else 0.0) * maxOf(1, spec.hits)
        d += eMax * spec.pctEnemyMax + spec.flat
        var dmg = 0
        if (d > 0) {
            val type = DamageTypes.of(sk.name, sk.desc)
            val m = DamageTypes.multiplier(type, foe, dungeon)
            dmg = if (m < 0) 0 else maxOf(1, jsRound(d * currentStance.dealt * m))
        }
        if (spec.healShare > 0) heal += jsRound(dmg * spec.healShare)
        if (heal > 0) hp = minOf(maxHp, hp + heal)
        val what = listOfNotNull(if (dmg > 0) "$dmg damage" else null, if (heal > 0) "+$heal HP" else null).joinToString(", ")
        val line = "${sk.icon} ${sk.name}! ${what.ifEmpty { "Your champion is ready." }}"
        add(line, 0xffcc66)
        return dmg to line
    }

    /** Rubies: 3% an enemy, and every boss gives one, more the deeper it is. */
    internal fun rubyDrop(boss: Boolean, dice: Dice, s: Step) {
        val n = if (boss) 1 + depth / 100 else (if (dice.chance(0.03)) 1 else 0)
        if (n <= 0) return
        rubiesFound = (rubiesFound ?: 0) + n
        s.rubies += n
        add("♦️ ${if (n == 1) "A Ruby" else "$n Rubies"}!", 0xff5577)
        s.spoken.add("Found ${if (n == 1) "a Ruby" else "$n Rubies"}.")
        noteFind(if (n == 1) "a Ruby" else "$n Rubies", if (boss) 3 else 2)
    }

    /** The milestone chest, on reaching each 50th floor. */
    internal fun milestoneChest(s: Step) {
        if (floor <= 1 || floor % 50 != 0 || (chestFloor ?: 0) >= floor) return
        chestFloor = floor
        val diamonds = 2 + depth / 50
        val rubies = 1 + depth / 100
        val pts = 100 + depth
        points += pts
        diamondsFound = (diamondsFound ?: 0) + diamonds
        rubiesFound = (rubiesFound ?: 0) + rubies
        chests = (chests ?: 0) + 1
        s.diamonds += diamonds
        s.rubies += rubies
        add("🎁 MILESTONE CHEST — floor $floor! +$diamonds diamonds, +$rubies Rub${if (rubies == 1) "y" else "ies"}, +$pts points.", 0xffdd44)
        s.spoken.add("Milestone chest on floor $floor! $diamonds diamonds, $rubies ${if (rubies == 1) "Ruby" else "Rubies"} and $pts descent points.")
        s.alert = s.alert ?: "Milestone chest on floor $floor"
        noteFind("the floor $floor chest", 5)
    }

    /** The best thing found this run, for the away report. */
    internal fun noteFind(name: String, rank: Int) {
        if (rank < (bestFindRank ?: 0)) return
        bestFind = name
        bestFindRank = rank
    }

    val tally: Tally
        get() = Tally(floor, level, points, enemiesDefeated, bossesDefeated, rubiesFound ?: 0, diamondsFound ?: 0, chests ?: 0, bestFind)

    /** "While you were away" in plain words. */
    fun report(since: Tally, fights: Int): String {
        val t = since
        val parts = mutableListOf("While you were away: $fights fights, floor ${t.floor} to $floor.")
        val kills = enemiesDefeated - t.kills; val bosses = bossesDefeated - t.bosses
        parts.add("$kills ${if (kills == 1) "enemy" else "enemies"} defeated" +
            (if (bosses > 0) " and $bosses ${if (bosses == 1) "boss" else "bosses"}." else "."))
        if (level > t.level) parts.add("Level ${t.level} to $level.")
        parts.add("Plus ${points - t.points} descent points.")
        val r = (rubiesFound ?: 0) - t.rubies; val dm = (diamondsFound ?: 0) - t.diamonds; val c = (chests ?: 0) - t.chests
        if (c > 0) parts.add("$c milestone ${if (c == 1) "chest" else "chests"} opened.")
        if (r > 0 || dm > 0) {
            parts.add(listOfNotNull(if (dm > 0) "$dm diamonds" else null, if (r > 0) "$r ${if (r == 1) "Ruby" else "Rubies"}" else null)
                .joinToString(" and ") + " found.")
        }
        val b = bestFind
        if (b != null && b != t.best) parts.add("Best find: $b.")
        parts.add("HP $hp of $maxHp.")
        return parts.joinToString(" ")
    }

    /**
     * How deep the run is, for its difficulty and rewards: the floor in
     * Endless Descent; in the Spire Beyond, floors past the summit plus 40.
     */
    val depth: Int get() = if (beyond == true) floor - Spire.top + 40 else floor

    // MARK: 12.5: the spirit comes along (AFKSpirit)

    /** The spirit, once it's awake at this level (rare ones at level 5). */
    val spiritNow: Spirit?
        get() = Spirits.spirit(spirit)?.takeIf { level >= it.minLevel }

    /** At the start of a fight: shells, armor, burns and weakening. */
    internal fun spiritStart(b: Bout): SpiritFight {
        val f = SpiritFight()
        val sp = spiritNow ?: return f
        fun weaken(m: Double) {
            val lo = jsRound(b.atk.first * m); val hi = jsRound(b.atk.last * m)
            b.atk = lo..maxOf(lo, hi)
        }
        when (sp.id) {
            "frost-sprite" -> weaken(0.90)
            "stone-turtle" -> f.shield = 15
            "inferno-hawk" -> { f.burn = 8; f.burnTurns = 2 }
            "crystal-serpent" -> { f.burn = 8; f.burnTurns = 4 }
            "ash-titan-spirit" -> { f.burn = 8; f.burnTurns = 3 }
            "glacial-wolf" -> f.defBonus = 4
            "frost-sovereign-spirit" -> f.defBonus = 5
            "shadow-stalker" -> weaken(0.80)
            "grave-hound" -> weaken(0.85)
            "medusa-spirit" -> f.guardUp = true
            "birthday-spirit" -> b.hp = maxOf(1, b.hp - maxOf(1, jsRound(b.max * 0.10)))
        }
        return f
    }

    /** After your hit, while the enemy stands: the spirit strikes, burns, stuns or drains. */
    internal fun spiritAfterHit(pDmg: Int, b: Bout, f: SpiritFight, dice: Dice): Hit {
        val sp = spiritNow ?: return Hit(0, false)
        var dmg = 0
        var stun = false
        if (sp.strike > 0) dmg += maxOf(1, jsRound(pDmg * sp.strike))
        if (f.burnTurns > 0) { dmg += f.burn; f.burnTurns -= 1 }
        if (sp.id == "thunder-moth" && dice.chance(0.20)) stun = true
        if (sp.id == "glacial-wolf" && dice.chance(0.10)) stun = true
        if (sp.id == "void-wraith" && sp.strike > 0) hp = minOf(maxHp, hp + 8)
        b.hp -= dmg
        totalDmgDealt += dmg
        return Hit(dmg, stun)
    }

    /** When the enemy hits you: shells, Serpent Guard, armor and the Void Moth's wings. */
    internal fun spiritGuard(eDmg: Int, f: SpiritFight, dice: Dice): Int {
        val sp = spiritNow
        if (eDmg <= 0 || sp == null) return eDmg
        if (f.guardUp) { f.guardUp = false; return 0 }
        if (sp.id == "void-moth" && dice.chance(0.15)) return 0
        var d = maxOf(0, eDmg - f.defBonus)
        if (f.shield > 0) {
            val soak = minOf(f.shield, d)
            f.shield -= soak
            d -= soak
        }
        return d
    }

    /** A kill: healing spirits heal, gold and shop spirits bring points. Returns the extra points. */
    internal fun spiritKill(dice: Dice): Int {
        val sp = spiritNow ?: return 0
        when (sp.id) {
            "ash-phoenix" -> hp = minOf(maxHp, hp + 12)
            "death-knight-spirit" -> hp = minOf(maxHp, hp + 5)
            "easter-bunny" -> if (dice.chance(0.20)) hp = minOf(maxHp, hp + 10)
            "shadow-crow", "market-sprite" -> return 1
            "the-lantern" -> return 2
        }
        return 0
    }
}

/** "dd_afk": total Descent Points, best floor, shop upgrades and the daily challenge record. */
class AFKSave(val raw: MutableMap<String, JsonElement> = mutableMapOf()) {
    data class Challenge(val id: String, val desc: String, val type: String, val target: Int, val bonus: Int)

    companion object {
        fun load(store: GameStore, now: Double = System.currentTimeMillis() / 1000.0, zone: ZoneId = ZoneId.systemDefault()): AFKSave {
            val s = store.getItem("dd_afk") ?: return AFKSave()
            val o = runCatching { GameJson.parseToJsonElement(s) as? JsonObject }.getOrNull() ?: return AFKSave()
            val save = AFKSave(o.toMutableMap())
            save.refreshDaily(now, zone)
            return save
        }

        /** The day, in the player's own time zone ("2026-12-06"). */
        fun dayKey(now: Double, zone: ZoneId = ZoneId.systemDefault()): String {
            val d = Instant.ofEpochMilli((now * 1000).toLong()).atZone(zone)
            return "%04d-%02d-%02d".format(d.year, d.monthValue, d.dayOfMonth)
        }

        /** AFK_DAILY_CHALLENGES */
        val challenges = listOf(
            Challenge("reach-floor-20", "Reach floor 20.", "floor", 20, 50),
            Challenge("reach-floor-50", "Reach floor 50.", "floor", 50, 100),
            Challenge("reach-floor-100", "Reach floor 100.", "floor", 100, 200),
            Challenge("reach-level-3", "Reach level 3 in one run.", "level", 3, 75),
            Challenge("reach-level-5", "Reach level 5 in one run.", "level", 5, 150),
            Challenge("defeat-boss", "Defeat a boss floor.", "boss", 1, 80),
            Challenge("defeat-3-bosses", "Defeat 3 boss floors.", "boss", 3, 200),
            Challenge("earn-100-pts", "Earn 100 descent points.", "points", 100, 60),
            Challenge("earn-500-pts", "Earn 500 descent points.", "points", 500, 150),
        )

        /** getTodayAFKChallenge: date + month × 7 (months counted from 0). */
        fun todaysChallenge(date: LocalDate = LocalDate.now()): Challenge =
            challenges[(date.dayOfMonth + (date.monthValue - 1) * 7) % challenges.size]

        private fun key(date: LocalDate) = "challenge_${date.year}-${date.monthValue}-${date.dayOfMonth}_${todaysChallenge(date).id}"
    }

    /** The day the Daily Supplies were last bought or cleared. */
    var dailyDay: String?
        get() = raw["dailyDay"].asString()
        set(v) { if (v == null) raw.remove("dailyDay") else raw["dailyDay"] = JsonPrimitive(v) }

    /** On a new day, the Daily Supplies can be bought again. */
    fun refreshDaily(now: Double = System.currentTimeMillis() / 1000.0, zone: ZoneId = ZoneId.systemDefault()) {
        val today = dayKey(now, zone)
        if (dailyDay == today) return
        upgrades = upgrades.filterKeys { !AFKRun.isDaily(it) }
        dailyDay = today
    }

    fun save(store: GameStore) = store.setItem("dd_afk", JsonObject(raw).toString())

    private fun int(k: String) = raw[k].asNumber()?.toInt() ?: 0

    var totalPoints: Int
        get() = int("totalPoints")
        set(v) { raw["totalPoints"] = numJson(v.toDouble()) }

    var bestFloor: Int
        get() = int("bestFloor")
        set(v) { raw["bestFloor"] = numJson(v.toDouble()) }

    var upgrades: Map<String, Int>
        get() = (raw["upgrades"] as? JsonObject)?.mapNotNull { (k, v) -> v.asNumber()?.let { k to it.toInt() } }?.toMap() ?: emptyMap()
        set(v) { raw["upgrades"] = JsonObject(v.mapValues { numJson(it.value.toDouble()) }) }

    fun challengeDone(date: LocalDate = LocalDate.now()): Boolean = raw[key(date)] == JsonPrimitive(true)

    /** afkCheckDailyChallenge: returns the line when it completes now. */
    fun checkChallenge(run: AFKRun, date: LocalDate = LocalDate.now()): String? {
        // Endless Descent's daily challenge, not the Spire Beyond's.
        if (challengeDone(date) || run.beyond == true) return null
        val c = todaysChallenge(date)
        val value = when (c.type) {
            "floor" -> run.floor
            "level" -> run.level
            "points" -> run.points
            else -> run.bossesDefeated
        }
        if (value < c.target) return null
        raw[key(date)] = JsonPrimitive(true)
        totalPoints += c.bonus
        run.add("🎯 DAILY CHALLENGE COMPLETE! ${c.desc} +${c.bonus} bonus pts!", 0xffdd44)
        return "Daily challenge complete! ${c.desc} Plus ${c.bonus} bonus descent points!"
    }

    /** addDescentPoints at the end of a run. */
    fun finish(run: AFKRun) {
        totalPoints += run.points
        // The Spire Beyond keeps its own record (AFKRun.saveBeyondBest).
        if (run.beyond != true) bestFloor = maxOf(bestFloor, run.floor)
    }

    /** 12.5: how many of an item can be bought now, with the points there are. */
    fun affordable(item: AFKRun.ShopItem): Int {
        if (item.cost <= 0) return 0
        val room = if (item.id == "afk-mystery-coins") item.max else item.max - (upgrades[item.id] ?: 0)
        return maxOf(0, minOf(room, totalPoints / item.cost))
    }

    /** Buys up to [count] of an item at once. Returns the spoken result and how many were bought. */
    fun buy(item: AFKRun.ShopItem, count: Int, store: GameStore): Pair<String, Int> {
        val n = minOf(count, affordable(item))
        if (n <= 1) {
            val (msg, ok) = buy(item, store)
            return msg to (if (ok) 1 else 0)
        }
        repeat(n) { buy(item, store) }
        if (item.id == "afk-mystery-coins") {
            return "Purchased $n Coin Caches. ${n * 2} Mystery Coins added. $totalPoints descent points remaining." to n
        }
        val owned = upgrades[item.id] ?: 0
        return "Purchased $n ${item.name}. Now $owned of ${item.max}. $totalPoints descent points remaining." to n
    }

    /** buyAFKUpgrade. Returns the spoken result and whether it went through. */
    fun buy(
        item: AFKRun.ShopItem, store: GameStore, now: Double = System.currentTimeMillis() / 1000.0,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Pair<String, Boolean> {
        val daily = AFKRun.isDaily(item.id)
        if (daily) refreshDaily(now, zone)
        if (totalPoints < item.cost) return "Not enough descent points." to false
        val owned = upgrades[item.id] ?: 0
        if (owned >= item.max) return (if (daily) "Already bought today. It's back tomorrow." else "Already maxed.") to false
        totalPoints -= item.cost
        if (item.id == "afk-mystery-coins") {
            return "Purchased. 2 Mystery Coins added. $totalPoints descent points remaining." to true
        }
        upgrades = upgrades + (item.id to owned + 1)
        if (item.id == "afk-title-void" || item.id == "afk-title-fallen") {
            val title = if (item.id == "afk-title-void") "TheEndless" else "TheFallen"
            val strings = ListSerializer(String.serializer())
            val titles = store.getItem("dd_unlocked_titles")
                ?.let { runCatching { GameJson.decodeFromString(strings, it) }.getOrNull() }?.toMutableList() ?: mutableListOf()
            if (title !in titles) titles.add(title)
            store.setItem("dd_unlocked_titles", GameJson.encodeToString(strings, titles))
            return "Title unlocked: $title. Set it in Account settings." to true
        }
        return "Purchased ${item.name}. $totalPoints descent points remaining." to true
    }
}

/**
 * 12.0.1: Endless Descent stat points (AFKStats.swift). Every level gained in a
 * run gives one point, spent on +20 max HP, +2 attack or +1 defense, kept on the
 * character ("afkStats": {hp, atk, def, points}) and added to every later run.
 */
object AFKStats {
    enum class Stat {
        hp, atk, def;

        val amount get() = if (this == hp) 20 else if (this == atk) 2 else 1
        val label get() = when (this) { hp -> "❤️ +20 Max HP"; atk -> "⚔️ +2 Attack"; def -> "🛡 +1 Defense" }
        val spoken get() = when (this) { hp -> "20 more max HP"; atk -> "2 more attack"; def -> "1 more defense" }
    }

    data class Trained(val hp: Int = 0, val atk: Int = 0, val def: Int = 0, val points: Int = 0) {
        fun count(s: Stat) = when (s) { Stat.hp -> hp; Stat.atk -> atk; Stat.def -> def }
    }

    fun trained(ch: PlayerCharacter): Trained {
        val o = ch.extra["afkStats"] as? JsonObject ?: return Trained()
        fun n(k: String) = maxOf(0, o[k].asNumber()?.toInt() ?: 0)
        return Trained(n("hp"), n("atk"), n("def"), n("points"))
    }

    internal fun write(t: Trained, ch: PlayerCharacter) {
        ch.extra["afkStats"] = JsonObject(mapOf(
            "hp" to numJson(t.hp.toDouble()), "atk" to numJson(t.atk.toDouble()),
            "def" to numJson(t.def.toDouble()), "points" to numJson(t.points.toDouble()),
        ))
    }

    /** The run's levels become points to spend. */
    fun earn(levels: Int, ch: PlayerCharacter) {
        if (levels <= 0) return
        val t = trained(ch)
        write(t.copy(points = t.points + levels), ch)
    }

    /** Spends one point. False when there's none. */
    fun spend(s: Stat, ch: PlayerCharacter): Boolean {
        val t = trained(ch)
        if (t.points <= 0) return false
        val p = t.copy(points = t.points - 1)
        write(when (s) { Stat.hp -> p.copy(hp = p.hp + 1); Stat.atk -> p.copy(atk = p.atk + 1); Stat.def -> p.copy(def = p.def + 1) }, ch)
        return true
    }
}

/** ENDLESS DESCENT RIVALS: other players' best floors (the online "afk-rivals" ladder). */
object AFKRivals {
    const val season = "afk-rivals"
    private const val key = "dd_afk_rivals"

    @kotlinx.serialization.Serializable
    data class Rival(val name: String, val floor: Int)

    /** The last list the app loaded, kept for the run's notification (the background worker reads it too). */
    private val list = kotlinx.serialization.builtins.ListSerializer(Rival.serializer())
    fun save(rivals: List<Rival>, store: GameStore) = store.setItem(key, GameJson.encodeToString(list, rivals))
    fun load(store: GameStore): List<Rival> =
        store.getItem(key)?.let { runCatching { GameJson.decodeFromString(list, it) }.getOrNull() } ?: emptyList()

    /** "Next rival: Mira, floor 57, 5 to go." Having just passed someone, that comes first. Null without rivals. */
    fun line(floor: Int, rivals: List<Rival>): String? {
        if (rivals.isEmpty()) return null
        val above = rivals.filter { it.floor >= floor }.minByOrNull { it.floor }
        val passed = rivals.firstOrNull { it.floor == floor - 1 }
        val parts = mutableListOf<String>()
        if (passed != null) parts.add("Passed ${passed.name} (floor ${passed.floor})!")
        if (above != null) {
            val gap = above.floor - floor
            parts.add("Next rival: ${above.name}, floor ${above.floor}" + (if (gap == 0) ", level with you." else ", $gap to go."))
        } else {
            parts.add("You're deeper than every rival on the board!")
        }
        return parts.joinToString(" ")
    }
}
