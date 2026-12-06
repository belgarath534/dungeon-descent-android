package com.dungeon.descent.core

/**
 * THE HUNTING GROUNDS (Hunt.swift): send a character into the forest and
 * listen. Every 25–45 seconds something happens (a fight, a find, a rest),
 * narrated by Brian. It pays gold and Bounty Rank XP (dd_bounty_rank), and
 * ranks make the forest richer.
 */
object Hunt {
    data class Rank(val rank: Int, val name: String, val xpNeeded: Int, val desc: String)

    /** BOUNTY_RANKS */
    val ranks: List<Rank> = listOf(
        Rank(1, "Scout", 0, "Basic bounties available."),
        Rank(2, "Tracker", 100, "Rare items found in forest."),
        Rank(3, "Hunter", 250, "Elite bounties unlocked."),
        Rank(4, "Stalker", 500, "Bonus gold from hunts."),
        Rank(5, "Predator", 900, "Legendary items can drop."),
        Rank(6, "Warden", 1400, "Hunt duration increased."),
        Rank(7, "Shadowblade", 2000, "Critical hunt strikes unlocked."),
        Rank(8, "Deathstalker", 2800, "Legendary bounties unlocked."),
        Rank(9, "Forest Reaper", 3800, "Maximum bounty rewards."),
        Rank(10, "The Unseen", 5000, "Master hunter. All rewards unlocked."),
    )

    /** getBountyRankData: {"rank":1,"xp":0} */
    fun xp(store: GameStore): Int = CoinShop.readObject(store, "dd_bounty_rank")?.get("xp").asNumber()?.toInt() ?: 0

    fun rank(xp: Int): Rank = ranks.lastOrNull { xp >= it.xpNeeded } ?: ranks[0]
    fun rank(store: GameStore): Rank = rank(xp(store))
    fun next(after: Rank): Rank = ranks[minOf(after.rank, ranks.size - 1)]

    /** addBountyXP. Returns the new rank when this was a rank up. */
    fun addXP(n: Int, store: GameStore): Rank? {
        val before = rank(store)
        val total = xp(store) + n
        val now = rank(total)
        store.setItem("dd_bounty_rank", "{\"rank\":${now.rank},\"xp\":$total}")
        return if (now.rank > before.rank) now else null
    }

    internal data class Foe(val name: String, val hp: Int, val atk: IntRange, val gold: Int, val xp: Int)

    /** HUNT_ENEMIES: the first 2 + rank of them hunt you. */
    internal val foes = listOf(
        Foe("Shadow Wolf", 60, 8..14, 25, 15),
        Foe("Forest Wraith", 50, 10..16, 30, 18),
        Foe("Cursed Boar", 80, 7..12, 20, 12),
        Foe("Vine Strangler", 70, 9..14, 28, 16),
        Foe("Hollow Scout", 55, 11..17, 35, 20),
        Foe("Night Stalker", 90, 12..18, 40, 25),
        Foe("Bone Archer", 65, 10..15, 32, 18),
        Foe("Swamp Horror", 100, 13..20, 45, 28),
    )

    internal data class Find(val name: String, val icon: String, val type: String, val rarity: String, val gold: Int = 0)

    /** HUNT_ITEMS: rares from rank 5. */
    internal val finds = listOf(
        Find("Iron Scrap", "🪨", "material", "common"),
        Find("Shadow Essence", "🌑", "material", "uncommon"),
        Find("Forest Herb", "🌿", "potion", "common"),
        Find("Bone Fragment", "🦴", "material", "common"),
        Find("Void Crystal", "💎", "material", "rare"),
        Find("Ancient Coin", "🪙", "gold", "uncommon", gold = 50),
        Find("Hunters Rune", "✨", "material", "rare"),
        Find("Dark Pelt", "🐺", "material", "uncommon"),
    )

    /** HUNT_NARRATION */
    val narration: Map<String, List<String>> = mapOf(
        "enter" to listOf("The forest swallows you whole. Something watches from the dark.", "Leaves crunch beneath your feet. The hunt begins.", "The trees close in. You are not alone here."),
        "enemy" to listOf("Something emerges from the shadows.", "A creature blocks your path.", "You are not alone. Something approaches.", "The undergrowth stirs. An enemy reveals itself."),
        "kill" to listOf("The creature falls. The forest grows quiet.", "Another enemy defeated. Your blade runs dark.", "It is done. You press deeper into the forest.", "The hunt continues. Another falls before you."),
        "item" to listOf("Something catches your eye in the dirt.", "A glint in the darkness. You reach down.", "Among the fallen leaves, you find something useful."),
        "hurt" to listOf("You take a wound. Stay focused.", "The enemy draws blood. Keep moving.", "That one hurt. You press on regardless."),
        "lowHp" to listOf("Your wounds are severe. The forest senses weakness.", "You are bleeding. The darkness grows bolder.", "Critical condition. One more hit could end this hunt."),
        "rest" to listOf("A moment of stillness. You catch your breath.", "The forest is quiet for now.", "Nothing stirs. You recover slightly."),
        "return" to listOf("You emerge from the forest. The hunt is over.", "Daylight returns. You carry your spoils home.", "The forest releases you. For now."),
    )

    fun say(kind: String, dice: Dice): String {
        val l = narration[kind] ?: listOf("The hunt continues.")
        return l[dice.roll(0..l.size - 1)]
    }

    /** The hunter: the character's class stats. */
    data class Hunter(
        val name: String, var hp: Int, var maxHp: Int, val atk: IntRange, val def: Int,
        var kills: Int = 0, var items: Int = 0, var gold: Int = 0,
    ) {
        constructor(ch: PlayerCharacter) : this(GameData.classInfo(ch.cls), ch.name)
        private constructor(info: ClassInfo, name: String) : this(name, info.maxHp, info.maxHp, info.atk, info.def)
        val dead get() = hp <= 0
    }

    /** What one moment of the hunt did. */
    class Moment {
        /** Lines for the hunt log. */
        val log = mutableListOf<String>()
        /** What Brian says (empty: he stays quiet this time). */
        val brian = mutableListOf<String>()
        var gold = 0
        var xp = 0
        /** A find for your saved items. */
        var item: Item? = null
        var killed: String? = null
    }

    /** huntTick: 55% a fight, 20% a find, 15% a rest, 10% nothing. */
    fun tick(h: Hunter, rank: Rank, dice: Dice): Moment {
        val m = Moment()
        val roll = dice.roll(0..99)
        when {
            roll < 55 -> fight(h, rank, m, dice)
            roll < 75 -> find(h, rank, m, dice)
            roll < 90 -> {
                val heal = jsRound(h.maxHp * 0.08)
                h.hp = minOf(h.maxHp, h.hp + heal)
                m.log += "💚 Rest. Recovered $heal HP. (${h.hp} HP)"
                if (dice.chance(0.45)) m.brian += say("rest", dice)
            }
            else -> m.log += "The forest is still. Nothing moves."
        }
        if (h.dead) {
            h.hp = 0
            m.log += "💀 ${h.name} has fallen. The hunt ends."
            m.brian += "Your hunter has fallen. The forest claims another. The hunt is over."
        }
        return m
    }

    /**
     * huntEncounterEnemy: you win 55% of fights, 4% more per rank. From rank 4
     * kills pay 30% more; from rank 7 critical strikes (12%) pay double XP.
     */
    internal fun fight(h: Hunter, r: Rank, m: Moment, dice: Dice) {
        val pool = foes.take(minOf(foes.size, 2 + r.rank))
        val foe = pool[dice.roll(0..pool.size - 1)]
        m.log += "⚔️ ${foe.name} appears!"
        val crit = dice.chance(0.12)
        if (dice.chance(0.55 + r.rank * 0.04)) {
            val gold = foe.gold + (if (r.rank >= 4) jsRound(foe.gold * 0.3) else 0)
            val xp = foe.xp * (if (crit && r.rank >= 7) 2 else 1)
            h.kills += 1
            h.gold += gold
            m.gold = gold
            m.xp = xp
            m.killed = foe.name
            m.log += (if (crit) "💥 CRITICAL! " else "") + "Defeated ${foe.name}. +${gold}g +$xp XP"
            if (dice.chance(0.70)) {
                m.brian += say("enemy", dice)
                m.brian += say("kill", dice)
            }
            if (h.kills in listOf(10, 25, 50)) m.brian += "Remarkable. ${h.kills} enemies have fallen before you."
        } else {
            val hit = maxOf(1, dice.roll(foe.atk) - h.def)
            h.hp -= hit
            m.log += "🩸 ${foe.name} wounds you for $hit damage. (${maxOf(0, h.hp)} HP)"
            if (h.hp < h.maxHp * 0.3) m.brian += say("lowHp", dice)
            else if (dice.chance(0.65)) m.brian += say("hurt", dice)
        }
    }

    /** huntFindItem: 8 rank XP for every find. */
    internal fun find(h: Hunter, r: Rank, m: Moment, dice: Dice) {
        val pool = if (r.rank >= 5) finds else finds.filter { it.rarity != "rare" }
        val f = pool[dice.roll(0..pool.size - 1)]
        h.items += 1
        m.xp = 8
        m.log += "✨ Found: ${f.icon} ${f.name} (${f.rarity})"
        if (f.type == "gold") {
            h.gold += f.gold
            m.gold = f.gold
            m.log += "  → +${f.gold} gold"
            if (dice.chance(0.55)) m.brian += "An ancient coin catches the light. Worth ${f.gold} gold."
        } else {
            m.item = Item(name = f.name, icon = f.icon, type = f.type, desc = "Found in the Hunting Grounds.", heal = if (f.type == "potion") 30 else null)
            if (f.rarity == "rare") m.brian += say("item", dice) + " Something rare. ${f.name}."
            else if (dice.chance(0.55)) m.brian += say("item", dice) + " ${f.name}."
        }
    }
}
