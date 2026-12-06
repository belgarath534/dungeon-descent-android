package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.floor

/** Something dug up or dropped in the Mine (MINE_LOOT_TABLES). */
@Serializable
data class MineItem(
    val name: String,
    val icon: String,
    /** mine-gold, mine-coin, mine-diamond, mine-ruby, mine-potion, mine-ingredient, gun-part, mine-heartstone */
    val type: String,
    val value: Int = 0,
    val heal: Int = 0,
    val partId: String? = null,
    internal val weight: Int = 1,
)

/** A Mine enemy (MINE_ENEMIES) with its special moves. */
@Serializable
data class MineFoe(
    var name: String,
    var icon: String,
    var hp: Int,
    var maxHp: Int,
    @Serializable(with = IntRangeSerializer::class) var atk: IntRange,
    var gold: Int,
    var isBoss: Boolean = false,
    var isElite: Boolean = false,
    var milestone: Int? = null,
    var lore: String? = null,
    internal var dodgeEvery: Int = 0,
    internal var poisonChance: Double = 0.0,
    internal var immuneFirstHit: Boolean = false,
    internal var drainsSkills: Boolean = false,
    internal var grows: Boolean = false,
    internal var lifesteal: Boolean = false,
    internal var burn: Int = 0,
    internal var burnTurns: Int = 0,
    internal var physResist: Double = 0.0,
    @Serializable(with = IntRangeSerializer::class) internal var depth: IntRange = 1..99,
    var turns: Int = 0,
    var hitsTaken: Int = 0,
    var weakened: Boolean = false,
) {
    internal fun with(f: MineFoe.() -> Unit): MineFoe = copy().apply(f)

    /** Every special move it has, for the screen. */
    val special: String?
        get() {
            val s = mutableListOf<String>()
            if (dodgeEvery > 0) s.add("Slips aside every ${dodgeEvery}rd strike.")
            if (poisonChance > 0) s.add("Its bite can poison.")
            if (immuneFirstHit) s.add("Shrugs off your first hit.")
            if (physResist > 0) s.add("Resists ${Math.round(physResist * 100)}% of every blow.")
            if (drainsSkills) s.add("Drains your focus — no skills the turn after it hits.")
            if (grows) s.add("Grows stronger every turn.")
            if (lifesteal) s.add("Heals from the blood it draws.")
            if (burn > 0) s.add("Its strikes set you burning.")
            return if (s.isEmpty()) null else s.joinToString(" ")
        }
}

/** One trip into the Mine (_mineState). */
@Serializable
data class MineRun(
    var name: String,
    var cls: String,
    var level: Int,
    var skills: List<String>,
    var depth: Int = 1,
    var hand: List<MineItem> = emptyList(),
    var chest: List<MineItem> = emptyList(),
    var hasChest: Boolean = false,
    var hp: Int,
    var maxHp: Int,
    var enemy: MineFoe? = null,
    var digs: Int = 0,
    var atmosphere: String = Mine.atmospheres[0],
    internal var defending: Boolean = false,
    internal var heavyPenalty: Boolean = false,
    internal var buffed: Boolean = false,
    internal var shielded: Boolean = false,
    internal var poisonTurns: Int = 0,
    internal var burn: Int = 0,
    internal var burnTurns: Int = 0,
    internal var skillsDrained: Int = 0,
    /** 12.1: attack from your gear added to every hit, and armor that softens each blow. */
    var gearAtk: Int? = null,
    var def: Int? = null,
) {
    val inCombat get() = enemy != null
    val handsFull get() = hand.size >= Mine.maxCarry
}

/**
 * THE MINE (Mine.swift): dig for gold, diamonds, Mystery Coins, potions and gun
 * parts, go deeper for better loot and harder enemies, and surface to keep it
 * all. Whatever is in your hands is lost if you fall; the chest (from depth 3)
 * keeps things safe.
 */
object Mine {
    const val maxCarry = 15

    private fun i(n: String, icon: String, t: String, v: Int = 0, heal: Int = 0, part: String? = null, w: Int) =
        MineItem(n, icon, t, v, heal, part, w)

    val tables: List<Pair<IntRange, List<MineItem>>> = listOf(
        1..2 to listOf(
            i("Gold Nugget", "🪨", "mine-gold", v = 15, w = 30), i("Gun Barrel", "🔩", "gun-part", part = "barrel", w = 20),
            i("Gun Stock", "🪵", "gun-part", part = "stock", w = 20), i("Mystery Coin", "🪙", "mine-coin", v = 1, w = 25),
            i("Iron Chunk", "🪨", "mine-gold", v = 8, w = 30), i("Trigger Assembly", "🔧", "gun-part", part = "trigger", w = 15),
            i("Health Potion", "🧪", "mine-potion", heal = 40, w = 15),
        ),
        3..4 to listOf(
            i("Gold Vein", "✨", "mine-gold", v = 35, w = 25), i("Firing Mechanism", "⚙️", "gun-part", part = "mechanism", w = 20),
            i("Mystery Coins ×2", "🪙", "mine-coin", v = 2, w = 20), i("Diamond Shard", "💎", "mine-diamond", v = 1, w = 15),
            i("Gun Barrel", "🔩", "gun-part", part = "barrel", w = 20), i("Potion Ingredient", "🌿", "mine-ingredient", w = 15),
            i("Health Potion", "🧪", "mine-potion", heal = 40, w = 18), i("Strong Potion", "🧪", "mine-potion", heal = 70, w = 8),
            i("Ruby Shard", "♦️", "mine-ruby", v = 1, w = 6),
        ),
        5..99 to listOf(
            i("Diamond", "💎", "mine-diamond", v = 2, w = 20), i("Large Gold Vein", "🏆", "mine-gold", v = 80, w = 20),
            i("Diamonds ×3", "💎", "mine-diamond", v = 3, w = 10), i("Mystery Coins ×5", "🪙", "mine-coin", v = 5, w = 15),
            i("Rare Gun Part", "⚙️", "gun-part", part = "mechanism", w = 15), i("Firing Mechanism", "⚙️", "gun-part", part = "mechanism", w = 15),
            i("Alchemy Herb", "🌿", "mine-ingredient", w = 10), i("Treasure Cache", "📦", "mine-gold", v = 120, w = 5),
            i("Health Potion", "🧪", "mine-potion", heal = 40, w = 12), i("Strong Potion", "🧪", "mine-potion", heal = 70, w = 10),
            i("Mega Potion", "🧪", "mine-potion", heal = 120, w = 4),
            i("Ruby", "♦️", "mine-ruby", v = 1, w = 10), i("Rubies ×3", "♦️", "mine-ruby", v = 3, w = 3),
        ),
    )

    val healthPotion = i("Health Potion", "🧪", "mine-potion", heal = 40, w = 1)

    /** 12.2: a Heartstone Shard for the Mountainbreaker. */
    val shard = MineItem("Heartstone Shard", "🔶", "mine-heartstone", weight = 1)

    private fun f(n: String, icon: String, hp: Int, atk: IntRange, gold: Int, d: IntRange) =
        MineFoe(n, icon, hp, hp, atk, gold, depth = d)

    /** The enemies. Copy one before changing it. */
    val enemies: List<MineFoe> = listOf(
        f("Cave Rat", "🐀", 18, 2..5, 8, 1..2),
        f("Rock Beetle", "🪲", 22, 3..6, 10, 1..2),
        f("Mine Bat", "🦇", 15, 4..7, 7, 1..3),
        f("Dust Shade", "🌫️", 14, 3..6, 6, 1..3).with { dodgeEvery = 3 },
        f("Tunnel Snake", "🐍", 20, 3..7, 9, 1..3).with { poisonChance = 0.20 },
        f("Pickaxe Ghost", "⛏️", 16, 3..6, 7, 1..3),
        f("Cave Troll", "👹", 45, 6..12, 20, 2..4),
        f("Stone Golem", "🗿", 60, 8..14, 25, 3..5).with { immuneFirstHit = true },
        f("Mine Wraith", "👻", 35, 10..16, 18, 3..5),
        f("Iron Sprite", "✨", 28, 5..10, 12, 2..4).with { drainsSkills = true },
        f("The Collapsed", "🪨", 40, 7..12, 15, 2..4),
        f("Crystal Wolf", "🐺", 38, 8..13, 16, 3..5).with { grows = true },
        f("Shaft Lurker", "🌑", 32, 7..13, 14, 3..5).with { dodgeEvery = 3 },
        f("Vein Horror", "🩸", 42, 8..14, 18, 4..6).with { lifesteal = true },
        f("Deep Crawler", "🕷️", 80, 12..20, 35, 5..99),
        f("Ore Demon", "😈", 100, 15..25, 50, 5..99).with { burn = 3; burnTurns = 2 },
        f("Diamond Golem", "💎", 90, 13..22, 45, 5..99).with { immuneFirstHit = true; physResist = 0.20 },
        f("Mine Boss", "💀", 150, 18..30, 100, 5..99).with { isBoss = true },
        f("Forgotten Foreman", "👷", 120, 16..26, 80, 4..99).with { isElite = true; grows = true },
    )

    val milestones: List<MineFoe> = listOf(
        f("The Foreman's Ghost", "👻", 180, 14..22, 150, 10..10).with { isBoss = true; milestone = 10; lore = "He ran this mine for forty years. He never left." },
        f("The Cave King", "👑", 280, 20..32, 250, 20..20).with { isBoss = true; milestone = 20; lore = "Something claimed the deepest tunnels as its kingdom long before you arrived." },
        f("The Deep Hunger", "🕳️", 420, 28..44, 400, 30..30).with { isBoss = true; milestone = 30; lore = "It has been waiting in the dark since before the mine existed. It is very hungry." },
        f("The Vein Titan", "⛰️", 600, 36..55, 600, 50..50).with { isBoss = true; milestone = 50; lore = "The mountain itself has decided you have gone far enough." },
        f("The Mine's Heart", "❤️", 900, 48..72, 1000, 100..100).with { isBoss = true; milestone = 100; lore = "You found it. The thing at the center of everything. It does not want to be found." },
        f("The Lantern Widow", "🕯️", 750, 42..62, 800, 75..75).with {
            isBoss = true; milestone = 75; drainsSkills = true; lifesteal = true
            lore = "She carries the lantern her husband dropped in the collapse. She is still looking for him. She thinks you might be him."
        },
        f("The Hollow Drill", "⚙️", 1200, 60..85, 1400, 150..150).with {
            isBoss = true; milestone = 150; grows = true; burn = 6; burnTurns = 2
            lore = "The company's great drill was never switched off. It kept digging for a hundred years, and somewhere along the way it started wanting to."
        },
        f("The Bone Seam", "🦴", 1600, 70..100, 1800, 200..200).with {
            isBoss = true; milestone = 200; immuneFirstHit = true; physResist = 0.30
            lore = "A vein of something that is not ore. The miners who found it stayed down here. They are part of it now."
        },
        f("The Pale Queen", "💠", 2200, 85..120, 2500, 300..300).with {
            isBoss = true; milestone = 300; dodgeEvery = 3; poisonChance = 0.30
            lore = "Crystal grows in her shape all through the deepest caves. Nobody carved them. She has been building herself a kingdom, one reflection at a time."
        },
        f("The First Stone", "🌑", 3500, 110..150, 5000, 500..500).with {
            isBoss = true; milestone = 500; immuneFirstHit = true; physResist = 0.20; grows = true; lifesteal = true
            lore = "Before the mountain, there was this. The mountain grew around it to keep it in."
        },
    )

    /** 12.2: from depth 600, every hundred depths, The Unending Dark, stronger each time. */
    fun unendingDark(depth: Int): MineFoe? {
        if (depth < 600 || depth % 100 != 0) return null
        val n = (depth - 500) / 100
        return f("The Unending Dark", "🌌", 3500 + n * 900, (110 + n * 12)..(150 + n * 16), 5000 + n * 1500, depth..depth).with {
            isBoss = true; milestone = depth; grows = true; dodgeEvery = 4; drainsSkills = true
            lore = "Past the First Stone there is no mine, only dark that goes on. It has noticed you. Each time you go deeper, it brings more of itself."
        }
    }

    val atmospheres = listOf(
        "The tunnels stretch before you. Pickaxe rings echo off stone.",
        "A cold draft carries the smell of earth and iron.",
        "Faint glimmers in the rock face catch your eye.",
        "Water drips somewhere deep below.",
        "The walls narrow. Something skitters in the dark.",
        "Veins of ore shimmer faintly in your torchlight.",
        "The deeper tunnels breathe with an ancient stillness.",
        "Your boots crunch on broken stone. Wealth awaits the patient.",
    )

    private val empties = listOf("Nothing but rock.", "Solid stone. Keep digging.", "Your pick sparks against hard ore.", "Empty. Try again.")

    // MARK: Starting

    /** mineStart: class HP, 4% more per level. */
    fun start(ch: PlayerCharacter): MineRun {
        val lvl = maxOf(1, ch.persistLevel ?: 1)
        val hp = floor(GameData.classInfo(ch.cls).maxHp * (1 + (lvl - 1) * 0.04)).toInt()
        var skills = emptyList<String>()
        for (key in listOf("persistSkills", "unlockedSkills")) {
            if (skills.isNotEmpty()) break
            (ch.extra[key] as? kotlinx.serialization.json.JsonArray)?.let { a -> skills = a.mapNotNull { it.asString() } }
        }
        return MineRun(name = ch.name, cls = ch.cls, level = lvl, skills = skills, hp = hp, maxHp = hp)
    }

    /** 12.1: the same, with the character's gear, level points, prestige and Legacy from a dungeon run. */
    fun start(ch: PlayerCharacter, run: Run): MineRun {
        val m = start(ch)
        m.maxHp += maxOf(0, run.maxHp - GameData.classInfo(ch.cls).maxHp)
        m.hp = m.maxHp
        m.gearAtk = maxOf(0, run.totalAtkBonus)
        m.def = maxOf(0, run.totalDef)
        return m
    }

    /** getMineSkills: up to six of the character's learned skills. */
    fun skills(m: MineRun): List<Skill> = Skills.all(m.cls).filter { it.effect in m.skills }.take(6)

    internal fun table(depth: Int): List<MineItem> = (tables.lastOrNull { depth in it.first } ?: tables.last()).second

    internal fun pick(items: List<MineItem>, dice: Dice): MineItem {
        val total = items.sumOf { it.weight }
        var r = dice.roll(1..maxOf(1, total))
        for (it in items) {
            r -= it.weight
            if (r <= 0) return it
        }
        return items.last()
    }

    // MARK: Digging

    sealed class Dig {
        data object HandsFull : Dig()
        data class Enemy(val foe: MineFoe) : Dig()
        data class Empty(val line: String) : Dig()
        data class Found(val items: List<MineItem>) : Dig()
    }

    /** mineDig: an enemy (8% plus 3% a depth), an empty swing (15%), or one or two finds. */
    fun dig(m: MineRun, dice: Dice): Dig {
        if (m.inCombat) return Dig.Empty("Finish the fight first!")
        if (m.handsFull) return Dig.HandsFull
        m.digs += 1
        if (m.digs % 5 == 0) m.atmosphere = atmospheres[dice.roll(0..atmospheres.size - 1)]
        if (dice.chance(0.08 + m.depth * 0.03)) {
            val pool = enemies.filter { m.depth in it.depth }
            if (pool.isNotEmpty()) {
                val e = pool[dice.roll(0..pool.size - 1)].copy()
                m.enemy = e
                return Dig.Enemy(e.copy())
            }
        }
        if (dice.chance(0.15)) return Dig.Empty(empties[dice.roll(0..empties.size - 1)])
        val found = mutableListOf<MineItem>()
        repeat(if (dice.chance(0.3)) 2 else 1) {
            if (m.handsFull) return@repeat
            // 12.2: below depth 50, a Heartstone Shard now and then (2%).
            val it = if (m.depth > 50 && dice.chance(0.02)) shard else pick(table(m.depth), dice)
            collect(m, it)
            found.add(it)
        }
        return Dig.Found(found)
    }

    internal fun collect(m: MineRun, it: MineItem): Boolean {
        if (m.handsFull) return false
        m.hand = m.hand + it
        if (m.depth >= 3) m.hasChest = true
        return true
    }

    /** mineDescend: 10 HP back, and a milestone boss at the milestone depths. */
    fun descend(m: MineRun): MineFoe? {
        if (m.inCombat) return null
        m.depth += 1
        m.digs = 0
        m.hp = minOf(m.maxHp, m.hp + 10)
        m.atmosphere = "Depth ${m.depth}. The air is colder. The darkness is thicker."
        val boss = (milestones.firstOrNull { it.milestone == m.depth } ?: unendingDark(m.depth))?.copy() ?: return null
        m.enemy = boss
        return boss.copy()
    }

    /** mineOpenChest: everything in your hands goes into the chest. */
    fun stash(m: MineRun): Int {
        if (!m.hasChest) return 0
        val n = m.hand.size
        m.chest = m.chest + m.hand
        m.hand = emptyList()
        return n
    }

    // MARK: Fighting

    enum class Action { attack, heavy, defend, potion, flee }

    class Turn {
        val log: MutableList<String> = mutableListOf()
        var enemyDied = false
        var gold = 0
        var loot: MutableList<MineItem> = mutableListOf()
        var playerDied = false
        var fled = false
        var acted = true
        var defeated: MineFoe? = null
    }

    /** Your attack: the class's range, 5% more per level (mineCombatAction). */
    internal fun roll(m: MineRun, dice: Dice): Int {
        val a = GameData.classInfo(m.cls).atk
        return floor(dice.roll(a) * (1 + (m.level - 1) * 0.05)).toInt() + (m.gearAtk ?: 0)
    }

    /** Damage landing on the enemy, through its defenses. */
    internal fun hit(m: MineRun, dmg: Int, log: MutableList<String>): Int {
        val e = m.enemy?.copy() ?: return 0
        e.hitsTaken += 1
        if (e.immuneFirstHit && e.hitsTaken == 1) {
            m.enemy = e
            log.add("🗿 ${e.name} shrugs off your first blow!")
            return 0
        }
        if (e.dodgeEvery > 0 && e.hitsTaken % e.dodgeEvery == 0) {
            m.enemy = e
            log.add("🌫️ ${e.name} slips aside — you hit nothing!")
            return 0
        }
        var d = dmg
        if (e.physResist > 0) d = floor(d * (1 - e.physResist)).toInt()
        e.hp = maxOf(0, e.hp - d)
        m.enemy = e
        return d
    }

    fun act(m: MineRun, action: Action, dice: Dice): Turn {
        val t = Turn()
        val e = m.enemy ?: return t.also { it.acted = false }
        val base = roll(m, dice)
        when (action) {
            Action.attack -> {
                var dmg = base
                if (m.buffed) { dmg *= 2; m.buffed = false }
                val d = hit(m, dmg, t.log)
                if (d > 0) t.log.add("⚔ You hit ${e.name} for $d damage!")
            }
            Action.heavy -> {
                val d = hit(m, floor(base * 1.8).toInt(), t.log)
                if (d > 0) t.log.add("💥 HEAVY STRIKE! You slam ${e.name} for $d damage!")
                m.heavyPenalty = true
            }
            Action.defend -> {
                m.defending = true
                t.log.add("🛡 You brace for impact! Defense up this turn.")
            }
            Action.potion -> {
                val i = m.hand.indexOfFirst { it.type == "mine-potion" }
                if (i < 0) {
                    t.acted = false
                    t.log.add("🧪 No potions in hand!")
                    return t
                }
                val pot = m.hand[i]
                m.hand = m.hand.toMutableList().also { it.removeAt(i) }
                val heal = if (pot.heal > 0) pot.heal else 40
                m.hp = minOf(m.maxHp, m.hp + heal)
                t.log.add("🧪 You drink a potion and recover $heal HP! HP: ${m.hp} of ${m.maxHp}.")
            }
            Action.flee -> {
                if (dice.chance(0.6)) {
                    m.enemy = null
                    m.defending = false; m.heavyPenalty = false
                    t.fled = true
                    t.log.add("🏃 You fled from ${e.name}!")
                    return t
                }
                t.log.add("❌ Flee failed! ${e.name} blocks you.")
            }
        }
        return afterAction(m, t, dice)
    }

    /** mineCombatAction('gun'): a shot from your equipped gun, then the enemy answers. */
    fun shoot(m: MineRun, g: Gun, dice: Dice): Turn {
        val t = Turn()
        if (m.enemy == null) return t.also { it.acted = false }
        val d = hit(m, Guns.damage(g, 0, dice), t.log)
        if (d > 0) t.log.add("🔫 ${g.name} — $d damage to ${m.enemy?.name ?: "the enemy"}!")
        return afterAction(m, t, dice)
    }

    /** mineUseSkill: heals, shields, weakens, boosts or strikes by tier. */
    fun useSkill(m: MineRun, effect: String, dice: Dice): Turn {
        val t = Turn()
        val e = m.enemy?.copy()
        val sk = skills(m).firstOrNull { it.effect == effect }
        if (e == null || sk == null) return t.also { it.acted = false }
        if (m.skillsDrained > 0) {
            t.acted = false
            t.log.add("✨ The Iron Sprite drained your focus. No skills this turn.")
            return t
        }
        when (effect) {
            "heal", "second-wind", "divine-shield", "iron-will", "fortify", "inner-focus" -> {
                val h = floor(m.maxHp * 0.35).toInt()
                m.hp = minOf(m.maxHp, m.hp + h)
                t.log.add("${sk.icon} ${sk.name}! Restored $h HP.")
            }
            "shield", "bone-shield" -> {
                m.shielded = true
                t.log.add("${sk.icon} ${sk.name}! Next hit reduced by 80%.")
            }
            "smoke-bomb", "venom", "curse" -> {
                e.weakened = true
                m.enemy = e
                t.log.add("${sk.icon} ${sk.name}! ${e.name} is weakened — its attacks are reduced.")
            }
            "buff", "battlecry", "war-cry", "battle-hymn", "focus", "unlimited-power" -> {
                m.buffed = true
                t.log.add("${sk.icon} ${sk.name}! Your next attack hits twice as hard!")
                // A boost costs no turn.
                return t
            }
            else -> {
                val a = GameData.classInfo(m.cls).atk
                val base = (a.first + a.last) / 2.0 * (1 + (m.level - 1) * 0.05)
                val mult = if (sk.tier == "legendary") 3.0 else if (sk.tier == "rare") 2.2 else 1.6
                val d = hit(m, floor(base * mult).toInt(), t.log)
                if (d > 0) t.log.add("${sk.icon} ${sk.name}! $d damage!")
            }
        }
        return afterAction(m, t, dice)
    }

    /** A kill pays its gold and maybe loot; otherwise the enemy strikes back. */
    internal fun afterAction(m: MineRun, t: Turn, dice: Dice): Turn {
        val e = m.enemy?.copy() ?: return t
        if (e.hp <= 0) {
            t.enemyDied = true
            t.defeated = e
            t.gold = e.gold
            t.log.add("💀 ${e.name} defeated! +${e.gold} gold.")
            m.enemy = null
            m.defending = false; m.heavyPenalty = false; m.buffed = false; m.shielded = false
            val ms = e.milestone
            if (ms != null) {
                // 12.2: deeper bosses drop more diamonds.
                val gems = maxOf(3, ms / 25)
                t.loot = mutableListOf(i("Mega Potion", "🧪", "mine-potion", heal = 120, w = 1), i("Diamonds ×$gems", "💎", "mine-diamond", v = gems, w = 1))
                // 12.2: the deep bosses guard the mountain's heart.
                if (ms >= 100) t.loot.add(shard)
                t.log.add("👑 Milestone boss defeated! Special loot dropped.")
            } else if (dice.chance(0.5)) {
                t.loot = mutableListOf(if (dice.chance(0.25)) healthPotion else pick(table(m.depth), dice))
            }
            for (it in t.loot) if (collect(m, it)) t.log.add("${it.icon} Found: ${it.name}!")
            return t
        }
        // The enemy's turn.
        e.turns += 1
        if (m.skillsDrained > 0) m.skillsDrained -= 1
        if (m.poisonTurns > 0) {
            m.poisonTurns -= 1
            m.hp = maxOf(0, m.hp - 3)
            t.log.add("🐍 Poison burns in your veins — 3 damage.")
        }
        if (m.burnTurns > 0) {
            m.burnTurns -= 1
            m.hp = maxOf(0, m.hp - m.burn)
            t.log.add("🔥 You burn for ${m.burn} damage.")
        }
        if (e.grows && e.turns > 1) {
            e.atk = (e.atk.first + 1)..(e.atk.last + 2)
            t.log.add("📈 ${e.name} grows stronger.")
        }
        var dmg = dice.roll(e.atk)
        if (m.heavyPenalty) { dmg = floor(dmg * 1.3).toInt(); m.heavyPenalty = false }
        if (m.defending) { dmg = floor(dmg * 0.4).toInt(); m.defending = false }
        if (e.weakened) { dmg = floor(dmg * 0.6).toInt(); e.weakened = false }
        if (m.shielded) { dmg = floor(dmg * 0.2).toInt(); m.shielded = false }
        // Your armor takes the edge off (half its defense, never below 1).
        val armor = m.def
        if (armor != null && armor > 0 && dmg > 0) dmg = maxOf(1, dmg - armor / 2)
        if (m.hp > 0) {
            m.hp = maxOf(0, m.hp - dmg)
            t.log.add("💥 ${e.name} hits you for $dmg! HP: ${m.hp} of ${m.maxHp}.")
            if (dmg > 0) {
                if (e.poisonChance > 0 && dice.chance(e.poisonChance)) {
                    m.poisonTurns = 3
                    t.log.add("🐍 You've been poisoned! 3 damage a turn for 3 turns.")
                }
                if (e.burn > 0) {
                    m.burn = e.burn
                    m.burnTurns = e.burnTurns
                    t.log.add("🔥 You catch fire!")
                }
                if (e.lifesteal) {
                    val h = dmg / 2
                    e.hp = minOf(e.maxHp, e.hp + h)
                    t.log.add("🩸 ${e.name} drinks $h HP from you.")
                }
                if (e.drainsSkills) {
                    m.skillsDrained = 1
                    t.log.add("✨ ${e.name} drains your focus — no skills next turn.")
                }
            }
        }
        m.enemy = e
        if (m.hp <= 0) {
            t.playerDied = true
            m.hand = emptyList()
            m.enemy = null
            t.log.add("💀 You were defeated. Surfacing... Everything in your hands is lost.")
        }
        return t
    }

    // MARK: Surfacing

    data class Haul(
        var gold: Int = 0,
        var diamonds: Int = 0,
        var rubies: Int = 0,
        var coins: Int = 0,
        val potions: MutableList<Item> = mutableListOf(),
        val parts: MutableMap<String, Int> = mutableMapOf(),
        var herbs: Int = 0,
        /** 12.2: Heartstone Shards for the Mountainbreaker. */
        var heartstones: Int = 0,
        var depth: Int = 1,
        var defeated: Boolean = false,
    ) {
        val isEmpty get() = gold == 0 && diamonds == 0 && rubies == 0 && coins == 0 && potions.isEmpty() && parts.isEmpty() && herbs == 0 && heartstones == 0
    }

    val partNames = mapOf("barrel" to "Gun Barrel", "mechanism" to "Firing Mechanism", "stock" to "Gun Stock", "trigger" to "Trigger Assembly")

    /** mineSurface: everything in hand and chest. (On a defeat the hand is already gone.) */
    fun surface(m: MineRun, defeated: Boolean): Haul {
        val h = Haul(depth = m.depth, defeated = defeated)
        for (it in m.hand + m.chest) {
            when (it.type) {
                "mine-gold" -> h.gold += it.value
                "mine-diamond" -> h.diamonds += it.value
                "mine-ruby" -> h.rubies += it.value
                "mine-coin" -> h.coins += it.value
                "mine-potion" -> h.potions.add(Item(name = it.name, icon = it.icon, type = "potion",
                    desc = "Restores ${it.heal} HP. Found in the Mine.", heal = it.heal, extra = mapOf("fromMine" to JsonPrimitive(true))))
                "gun-part" -> { val k = it.partId ?: "barrel"; h.parts[k] = (h.parts[k] ?: 0) + 1 }
                "mine-ingredient" -> h.herbs += 1
                "mine-heartstone" -> h.heartstones += 1
            }
        }
        return h
    }

    /**
     * The haul into your saves: gun parts (dd_gun_parts) and herbs
     * (dd_alchemy_ingredients) here, in the web version's keys.
     */
    fun storeParts(h: Haul, store: GameStore) {
        fun obj(key: String): MutableMap<String, Int> =
            CoinShop.readObject(store, key).mapNotNull { (k, v) -> v.asNumber()?.let { k to it.toInt() } }.toMap().toMutableMap()
        fun save(key: String, v: Map<String, Int>) = store.setItem(key, JsonObject(v.mapValues { numJson(it.value.toDouble()) }).toString())
        if (h.parts.isNotEmpty()) {
            val parts = obj("dd_gun_parts")
            for ((k, n) in h.parts) parts[k] = (parts[k] ?: 0) + n
            save("dd_gun_parts", parts)
        }
        if (h.herbs > 0) {
            val ing = obj("dd_alchemy_ingredients")
            ing["herb"] = (ing["herb"] ?: 0) + h.herbs
            save("dd_alchemy_ingredients", ing)
        }
    }
}
