package com.dungeon.descent.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonPrimitive

/**
 * The items kept between runs ("dd_global_inv") and the gear you have on
 * ("dd_equipped_weapon", "dd_equipped_armor"), stored like the web version
 * (GlobalInventory in Inventory.swift).
 */
class GlobalInventory(private val store: GameStore) {
    companion object {
        /** Item types that carry over to the next run after a victory (saveProgress). */
        val keepTypes = setOf("enchanter", "soul-trap", "music-player", "skill-orb", "rune", "scroll", "sp-potion", "enchanted-tome")
        private val single = setOf("music-player", "enchanter", "soul-trap", "skill-orb")
        private val itemList = ListSerializer(Item.serializer())

        internal fun isHealPotion(i: Item) = i.type == "potion" && ((i.heal ?: 0) > 0 || (i.healPct ?: 0.0) > 0)

        /** Whether [new] should take the place of a saved item with the same name: yes unless it's a lower level. */
        internal fun replaces(new: Item, old: Item) = (new.level ?: 1) >= (old.level ?: 1)

        private fun gearKey(i: Item) = i.type + "::" + i.name
        private fun isGear(i: Item) = i.isWeapon || i.isArmor || BossRelics.isRelic(i)

        /** One weapon or armor per name (and one of each relic with [relics]), keeping the best copy where it first stood. */
        internal fun dedupedGear(list: List<Item>, relics: Boolean = false): MutableList<Item> {
            val out = mutableListOf<Item>()
            val at = mutableMapOf<String, Int>()
            for (i in list) {
                if (!(i.isWeapon || i.isArmor || (relics && BossRelics.isRelic(i)))) { out.add(i); continue }
                val k = gearKey(i)
                val j = at[k]
                if (j != null) { if (replaces(i, out[j])) out[j] = i } else { at[k] = out.size; out.add(i) }
            }
            return out
        }

        internal fun isLegendary(i: Item) = Mountainbreaker.isIt(i) || i.extra["legendary"] == JsonPrimitive(true)
    }

    val items: List<Item>
        get() = store.getItem("dd_global_inv")?.let { runCatching { GameJson.decodeFromString(itemList, it) }.getOrNull() } ?: emptyList()

    fun save(items: List<Item>) = store.setItem("dd_global_inv", GameJson.encodeToString(itemList, items))

    val equippedWeapon: Item? get() = load("dd_equipped_weapon")
    val equippedArmor: Item? get() = load("dd_equipped_armor")

    fun saveEquipped(weapon: Item?, armor: Item?) {
        put("dd_equipped_weapon", weapon)
        put("dd_equipped_armor", armor)
    }

    /** Loads saved items and gear into a new run, dropping duplicate gear. */
    fun loadInto(run: Run) {
        run.inventory = dedupedGear(items)
        run.equippedWeapon = equippedWeapon
        run.equippedArmor = equippedArmor
        // 12.8: gear from a friend works near this hero's level.
        FriendGifts.release(run)
    }

    /** Healing potions in the stash. */
    val potionCount: Int get() = items.count(::isHealPotion)

    /** Takes [n] healing potions out (the weakest first), or puts -n Health Potions in when n is negative. */
    fun changePotions(n: Int) {
        if (n == 0) return
        val inv = items.toMutableList()
        if (n > 0) {
            repeat(n) {
                val idx = inv.indices.filter { isHealPotion(inv[it]) }.minByOrNull { inv[it].heal ?: 0 } ?: return@repeat
                inv.removeAt(idx)
            }
        } else {
            repeat(-n) { inv.add(Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "Restores 40 HP.", heal = 40)) }
        }
        save(inv)
    }

    /** addToGlobalInventory(): one of each music player, enchanter, soul trap and skill orb, and gear unique by name. */
    fun add(item: Item) {
        val inv = items.toMutableList()
        if (item.type in single && inv.any { it.type == item.type }) return
        if (isGear(item)) {
            val at = inv.indexOfFirst { it.type == item.type && it.name == item.name }
            if (at >= 0) {
                // 12.4.1: the newer copy wins unless it's a lower level.
                if (!replaces(item, inv[at])) return
                inv[at] = item
                save(inv)
                return
            }
        }
        inv.add(item)
        save(inv)
    }

    /** What a run keeps when the hero dies (showDefeat). */
    fun keepOnDeath(run: Run) {
        for (item in run.inventory) if (isGear(item) || item.type in single) add(item)
    }

    /** Saves what a run keeps: gear and the keep-types, without duplicates; legendaries the run never carried stay. */
    fun keep(run: Run) {
        val best = bestCopies()
        val kept = dedupedGear(run.inventory.filter { isGear(it) || it.type in keepTypes }, relics = true)
        val seen = kept.filter(::isGear).map(::gearKey).toMutableSet()
        val carried = (kept + listOfNotNull(run.equippedWeapon, run.equippedArmor)).map(::gearKey).toSet()
        for (i in items + listOfNotNull(equippedWeapon, equippedArmor)) {
            if (isLegendary(i) && gearKey(i) !in carried && seen.add(gearKey(i))) kept.add(i)
        }
        save(kept.map(best))
        saveEquipped(run.equippedWeapon?.let(best), run.equippedArmor?.let(best))
    }

    /** 12.5: swaps a weapon, armor or relic for the saved copy with the same name when that one is a higher level. */
    internal fun bestCopies(): (Item) -> Item {
        val top = mutableMapOf<String, Item>()
        for (i in items + listOfNotNull(equippedWeapon, equippedArmor)) {
            if (!isGear(i)) continue
            val k = gearKey(i)
            val t = top[k]
            if (t != null && replaces(t, i)) continue
            top[k] = i
        }
        return { i -> top[gearKey(i)]?.takeIf { !replaces(i, it) } ?: i }
    }

    /** 12.5: a run picked up again gets the saved copies that grew while it waited. Returns what changed. */
    fun refresh(run: Run): List<String> {
        val best = bestCopies()
        val changed = mutableListOf<String>()
        fun up(i: Item): Item {
            val b = best(i)
            if ((b.level ?: 1) != (i.level ?: 1)) changed.add("${b.name}, now level ${b.level ?: 1}")
            return b
        }
        run.inventory = run.inventory.map(::up).toMutableList()
        run.equippedWeapon = run.equippedWeapon?.let(::up)
        run.equippedArmor = run.equippedArmor?.let(::up)
        return changed
    }

    /** Whether an item with this name is in the saved items or saved gear. */
    fun has(name: String) = items.any { it.name == name } || equippedWeapon?.name == name || equippedArmor?.name == name

    private fun load(key: String): Item? = store.getItem(key)?.let { runCatching { GameJson.decodeFromString(Item.serializer(), it) }.getOrNull() }

    private fun put(key: String, item: Item?) {
        if (item == null) store.removeItem(key) else store.setItem(key, GameJson.encodeToString(Item.serializer(), item))
    }
}

/**
 * Small drops from searches and kills: the Enchanter (2.5%), a Spirit Orb
 * (5% of searches) and July 4th Fireworks (15% of kills during the event).
 */
object Drops {
    fun enchanter() = Item(name = "Enchanter", icon = "✨", type = "enchanter",
        desc = "Rare crystal. Use at the Blacksmith for 3 free weapon upgrades.", extra = mapOf("charges" to JsonPrimitive(3)))

    /** Adds an Enchanter to the bag 2.5% of the time. Returns it for the caller to keep in the saved items too. */
    fun rollEnchanter(run: Run, dice: Dice): Item? {
        if (!dice.chance(0.025)) return null
        val e = enchanter()
        run.inventory.add(e)
        return e
    }

    /** A spirit this character hasn't earned, 5% of searches. */
    fun spiritOrb(earned: Set<String>, dice: Dice): Spirit? {
        if (!dice.chance(0.05)) return null
        val left = Spirits.all.filter { it.id !in Spirits.starterIds && it.id !in earned }
        if (left.isEmpty()) return null
        return left[dice.roll(0..left.size - 1)]
    }

    fun firework(run: Run, dice: Dice): Boolean {
        if (run.event != "july4" || !dice.chance(0.15)) return false
        val f = SeasonalItems.all["liberty-firework"] ?: return false
        run.inventory.add(f.copy(name = "Firework"))
        return true
    }
}
