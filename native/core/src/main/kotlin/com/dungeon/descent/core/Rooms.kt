package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * What a room holds (Rooms.swift), rolled the way enterRoom() does: a fight
 * first, then loot (28%), otherwise a special event or an empty room.
 */
object Rooms {
    @Serializable
    enum class Outcome { fight, loot, event }

    /** The chance a room is a fight, by difficulty. */
    fun combatChance(d: Difficulty) = when (d) {
        Difficulty.NIGHTMARE -> 0.60
        Difficulty.FORSAKEN -> 0.55
        Difficulty.CONDEMNED -> 0.48
        else -> 0.40
    }

    /** The next room: one a Scroll of Reveal already showed, or a fresh roll. */
    fun next(run: Run, dice: Dice): Outcome {
        if (run.upcomingRooms.isNotEmpty()) {
            val o = run.upcomingRooms.first()
            run.upcomingRooms = run.upcomingRooms.drop(1)
            return o
        }
        return roll(run.difficulty, (run.weather?.combatBonus ?: 0.0) + DailyChallenge.combatBonus(run), dice)
    }

    /** How many rooms a new floor has (advanceFloor): floor 10 is just the boss. */
    fun roomsNeeded(floor: Int, difficulty: Difficulty, bossFloor: Int = 10, dice: Dice): Int {
        if (floor == bossFloor && difficulty != Difficulty.ENDLESS) return 1
        if (floor <= 3) return 5 + dice.roll(0..3)
        if (floor <= 6) return 7 + dice.roll(0..4)
        return 9 + dice.roll(0..6)
    }

    /** A room description fitting the depth: the first third of the list on floors 1–3, the middle third on 4–6, the rest deeper. */
    fun description(run: Run, dice: Dice): String {
        val descs = GameContent.shared.dungeon(run.dungeon).rooms
        if (descs.isEmpty()) return ""
        val bucket = if (run.floor <= 3) 0 else if (run.floor <= 6) 1 else 2
        val size = maxOf(1, descs.size / 3)
        val start = minOf(bucket * size, descs.size - 1)
        val end = if (bucket == 2) descs.size else minOf(start + size, descs.size)
        val pool = descs.subList(start, maxOf(start + 1, end))
        return pool[dice.roll(0..pool.size - 1)]
    }

    /** The floor's name, cycling through the dungeon's list like the web version. */
    fun floorName(floor: Int, dungeon: String): String {
        val names = GameContent.shared.dungeon(dungeon).floors
        if (names.size <= 1) return "Floor $floor"
        val n = names[((maxOf(floor, 1) - 1) % (names.size - 1)) + 1]
        return n.ifEmpty { "Chamber" }
    }

    /** Same odds as the web version's single roll against combatChance and combatChance + 0.28. */
    fun roll(d: Difficulty, bonus: Double = 0.0, dice: Dice): Outcome {
        val fight = minOf(0.95, maxOf(0.05, combatChance(d) + bonus))
        if (dice.chance(fight)) return Outcome.fight
        return if (dice.chance(0.28 / (1 - fight))) Outcome.loot else Outcome.event
    }
}

/**
 * 12.4.1 (Impossible.swift): what makes Impossible impossible beyond its numbers:
 * one life and no revives, no healing potions in a fight, no merchant on floors 4 to 6.
 */
object Impossible {
    const val potionMessage = "Impossible: no potions in a fight. Drink between fights."
    val noMerchantFloors = 4..6

    internal fun isHealing(i: Item) =
        (i.type == "potion" && ((i.heal ?: 0) > 0 || (i.healPct ?: 0.0) > 0)) || i.type == "elixir" || i.type == "heal"

    fun blocksPotion(run: Run, item: Item) = run.difficulty == Difficulty.IMPOSSIBLE && run.inCombat && isHealing(item)

    /** No merchant on the stairs of this floor. */
    fun noMerchant(run: Run, floor: Int) = run.difficulty == Difficulty.IMPOSSIBLE && floor in noMerchantFloors
}

/**
 * The seasonal shops' combat items (SeasonalItems.swift; Liberty Shop, Shamrock
 * Shop, Chocolate Shop). Bought from the menu, they wait in your next run's bag
 * and do what they say when used.
 */
object SeasonalItems {
    private fun make(id: String, name: String, icon: String, type: String, desc: String) =
        Item(name = name, icon = icon, type = type, desc = desc, extra = mapOf("seasonal" to JsonPrimitive(id)))

    val all: Map<String, Item> = mapOf(
        "liberty-firework" to make("liberty-firework", "Mega Firework", "🎆", "consumable", "Use in combat: deals 80 damage plus 5 per level."),
        "liberty-cannon" to make("liberty-cannon", "Patriot Cannon", "💣", "consumable", "Use in combat: instantly defeats any non-boss enemy."),
        "liberty-potion" to make("liberty-potion", "Freedom Potion", "🔵", "potion", "Heals 100 HP and grants immunity to debuffs for 3 turns."),
        "stpat-stout" to make("stpat-stout", "Irish Stout", "🍺", "potion", "Heals 50 HP but reduces your ATK by 3 for 2 turns."),
        "stpat-charm" to make("stpat-charm", "Leprechaun's Charm", "🧝", "consumable", "Your next attack is guaranteed to critically hit."),
        "stpat-rainbow" to make("stpat-rainbow", "Rainbow Shield", "🌈", "consumable", "Use in combat: absorbs the next 40 damage taken."),
        "val-love-potion" to make("val-love-potion", "Love Potion", "💘", "consumable", "Use in combat: charms a non-boss enemy to fight for you for 2 turns, then it turns on you."),
        "val-rose" to make("val-rose", "Enchanted Rose", "🌹", "consumable", "+8 ATK for 4 turns. Beautiful and dangerous."),
        "val-cupid-arrow" to make("val-cupid-arrow", "Cupid's Arrow", "🏹", "consumable", "Guaranteed critical hit on your next attack."),
        "val-heart-shield" to make("val-heart-shield", "Heart Shield", "💗", "consumable", "Use in combat: absorbs the next 45 damage taken."),
    )

    fun id(item: Item): String? = item.extra["seasonal"].asString()

    /** Uses one. Null when the item isn't a seasonal one. */
    internal fun use(run: Run, index: Int): Inventory.Outcome? {
        val item = run.inventory[index]
        val id = id(item) ?: return null
        val combatOnly = Inventory.Outcome("${item.name} can only be used in combat — face an enemy first.", used = false)
        var out = Inventory.Outcome("")
        val e = run.enemy
        when (id) {
            "liberty-firework" -> {
                if (!run.inCombat || e == null) return combatOnly
                val d = 80 + run.level * 5
                e.hp = maxOf(0, e.hp - d)
                out = Inventory.Outcome("🎆 BOOM! The firework deals $d damage to ${e.name}!", enemyDied = e.isDead)
            }
            "liberty-cannon" -> {
                if (!run.inCombat || e == null) return combatOnly
                if (e.isBoss) return Inventory.Outcome("The Patriot Cannon can't bring down a boss.", used = false)
                e.hp = 0
                out = Inventory.Outcome("💣 The Patriot Cannon fires! One shot, one kill — ${e.name} is gone.", enemyDied = true)
            }
            "liberty-potion", "stpat-stout" -> {
                val base = if (id == "liberty-potion") 100 else 50
                val heal = jsRound(base * run.potionMult)
                run.hp = minOf(run.maxHp, run.hp + heal)
                out = if (id == "liberty-potion") {
                    run.poisonTurns = 0
                    run.frozen = false
                    if (!run.debuffImmune) { run.debuffImmune = true; run.freedomTurns = 3 }
                    Inventory.Outcome("🔵 Freedom Potion! $heal HP restored. Immune to debuffs for 3 turns. HP: ${run.hp} of ${run.maxHp}.")
                } else {
                    run.tempAtk = -3
                    run.tempAtkTurns = 2
                    Inventory.Outcome("🍺 Irish Stout! $heal HP restored. Attack down 3 for 2 turns. HP: ${run.hp} of ${run.maxHp}.")
                }
                run.usedPotion = true
            }
            "stpat-charm", "val-cupid-arrow" -> {
                run.markedKill = true
                out = Inventory.Outcome(if (id == "stpat-charm") "🧝 Leprechaun's Charm! Your next attack is a guaranteed crit."
                    else "🏹 Cupid's Arrow! Your next attack is a guaranteed crit.")
            }
            "stpat-rainbow", "val-heart-shield" -> {
                if (!run.inCombat) return combatOnly
                val n = if (id == "stpat-rainbow") 40 else 45
                run.fight.shield += n
                out = Inventory.Outcome((if (id == "stpat-rainbow") "🌈 Rainbow Shield!" else "💗 Heart Shield!") + " Absorbs the next $n damage.")
            }
            "val-love-potion" -> {
                if (!run.inCombat || e == null) return combatOnly
                if (e.isBoss) return Inventory.Outcome("Bosses cannot be charmed. Their will is too strong.", used = false)
                run.fight.controlled = maxOf(run.fight.controlled, 2)
                out = Inventory.Outcome("💘 Love Potion! ${e.name} falls for you and turns its blows on itself for 2 turns. Then it remembers who you are.")
            }
            "val-rose" -> {
                run.tempAtk = 8
                run.tempAtkTurns = 4
                out = Inventory.Outcome("🌹 Enchanted Rose! Plus 8 attack for 4 turns.")
            }
            else -> return null
        }
        run.inventory.removeAt(index)
        return out
    }
}
