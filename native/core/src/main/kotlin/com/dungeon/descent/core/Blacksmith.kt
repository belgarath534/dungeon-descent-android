package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.pow

/**
 * The Blacksmith (#ov-blacksmith): upgrade, buy, sell, equip, reforge and
 * repair gear. It works on a [Forge] (your gear, bag and gold), which the
 * app fills from the run in a dungeon or from the saved gear on the menu.
 */
class Forge(
    var weapon: Item?,
    var armor: Item?,
    var bag: MutableList<Item>,
    var gold: Int,
    /** The character's profession in a run (Blacksmiths get 10% off); null on the menu. */
    var prof: String?,
) {
    /** Items bought here that also go in the saved stash (addToGlobalInventory). */
    var stashed: MutableList<Item> = mutableListOf()
}

object Blacksmith {
    /**
     * Armor stops at level 10. 12.2: weapons don't stop; past level 10 every
     * level costs 40% more than the last, and enemies grow with your weapon
     * (WeaponGrowth).
     */
    const val maxLevel = 10
    /** 12.4.1: armor upgrades without end too, at the same rising prices. */
    @Suppress("UNUSED_PARAMETER")
    fun isMaxed(slot: Slot, level: Int): Boolean = false
    const val maxDurability = 100
    /** UPGRADE_COSTS, by the gear's current level. */
    internal val upgradeCosts = listOf(0, 40, 80, 140, 220, 320, 440, 580, 740, 920, 1150)

    data class Discount(val pct: Double, val source: String)
    data class Result(val ok: Boolean, val message: String)

    // Discounts

    /** dd_blacksmith_discount: a seasonal shop, birthday code or reward. */
    fun discount(store: GameStore, now: Long = System.currentTimeMillis()): Discount {
        val stored = storedDiscount(store, now)
        sorryDiscount(store, now)?.let { if (it.pct > stored.pct) return it }
        return stored
    }

    /**
     * 12.4.2: an upgraded weapon could come back at an old copy's level. To make
     * up for it: 50% off upgrades and weapons for 4 days, kept apart from
     * dd_blacksmith_discount so it never replaces a lasting discount.
     */
    const val sorryPct = 0.5
    const val sorryDays = 4.0
    internal const val sorryKey = "dd_sorry_discount"

    private fun readObject(raw: String?): JsonObject? =
        raw?.let { runCatching { GameJson.parseToJsonElement(it) as? JsonObject }.getOrNull() }

    /** Starts the apology sale once. True the one time it starts. */
    fun grantSorry(store: GameStore, now: Long = System.currentTimeMillis()): Boolean {
        if (store.getItem(sorryKey) != null) return false
        val exp = (now + (sorryDays * 86_400_000).toLong())
        store.setItem(sorryKey, "{\"pct\":$sorryPct,\"expires\":$exp,\"source\":\"Apology\"}")
        return true
    }

    internal fun sorryDiscount(store: GameStore, now: Long): Discount? {
        val v = readObject(store.getItem(sorryKey)) ?: return null
        val exp = v["expires"].asNumber() ?: return null
        if (exp <= now.toDouble()) return null
        val p = v["pct"].asNumber() ?: return null
        return Discount(p, "Apology")
    }

    internal fun storedDiscount(store: GameStore, now: Long): Discount {
        val raw = store.getItem("dd_blacksmith_discount") ?: return Discount(0.0, "")
        raw.toDoubleOrNull()?.let { return Discount(it, store.getItem("dd_blacksmith_discount_source") ?: "Promo") }
        val v = readObject(raw) ?: return Discount(0.0, "")
        val exp = v["expires"].asNumber()
        if (exp != null && exp <= now.toDouble()) {
            store.removeItem("dd_blacksmith_discount")
            return Discount(0.0, "")
        }
        return Discount(v["pct"].asNumber() ?: 0.0, v["source"].asString() ?: "Event")
    }

    /** getUpgradeCost */
    fun upgradeCost(level: Int, prof: String?, store: GameStore, now: Long = System.currentTimeMillis()): Int {
        var cost = if (level in upgradeCosts.indices && level > 0) upgradeCosts[level]
            else jsRound(3000 * 1.4.pow((level - 10).toDouble()))
        if (prof == "Blacksmith") cost = jsRound(cost * 0.9)
        val d = discount(store, now).pct
        if (d > 0) cost = jsRound(cost * (1 - d))
        return maxOf(1, cost)
    }

    /** The weapon shop's price multiplier: 10% off for Blacksmiths, times any discount. */
    fun shopMultiplier(prof: String?, store: GameStore, now: Long = System.currentTimeMillis()): Double =
        (if (prof == "Blacksmith") 0.9 else 1.0) * (1 - discount(store, now).pct)

    // Catalogs

    /** BLACKSMITH_WEAPONS */
    val weapons: List<Item> = listOf(
        w("starter-blade", "Worn Blade", "🗡️", "sword", 1, 0, listOf(4, 8), "A battered but reliable blade. Free for any new adventurer."),
        w("iron-sword", "Iron Sword", "⚔️", "sword", 1, 40, listOf(5, 10), "Standard iron. Reliable in any dungeon."),
        w("hunters-bow", "Hunter's Bow", "🏹", "bow", 1, 50, listOf(4, 9), "Quick to draw. Good attack range."),
        w("oak-staff", "Oak Staff", "🪄", "staff", 1, 55, listOf(4, 8), "Channels arcane energy. Restores 10 SP on equip."),
        w("battle-axe", "Battle Axe", "🪓", "axe", 1, 70, listOf(7, 13), "Heavy and slow but devastating damage."),
        w("shadow-dagger", "Shadow Dagger", "🔪", "dagger", 1, 65, listOf(5, 9), "Fast strikes. Higher crit chance."),
        w("war-hammer", "War Hammer", "🔨", "hammer", 1, 80, listOf(7, 14), "Crushes through armor. Ignores 2 enemy defense."),
        w("silver-rapier", "Silver Rapier", "🤺", "sword", 2, 120, listOf(6, 11), "Elegant and precise. Level 2 right out of the forge."),
        w("soul-drinker", "Soul Drinker", "🩸", "sword", 1, 130, listOf(5, 10), "Heals 5 HP on every kill. Thirsty blade.", mapOf("soulDrinker" to JsonPrimitive(true))),
        w("thunderfist", "Thunderfist", "⚡", "hammer", 1, 140, listOf(6, 12), "30% chance to stun enemy — they skip their next attack.", mapOf("stunChance" to JsonPrimitive(0.30))),
        w("last-blade", "The Last Blade", "💔", "sword", 10, 200, listOf(9, 16), "Starts at level 10 but degrades one level per floor. Use it while it lasts.", mapOf("degrading" to JsonPrimitive(true))),
    )

    /** BLACKSMITH_ARMORS */
    val armors: List<Item> = listOf(
        a("leather-vest", "Leather Vest", "🦺", "light", 50, 3, "Light leather. +3 defense. Doesn't slow you down."),
        a("chain-mail", "Chain Mail", "⛓️", "medium", 80, 5, "Linked iron rings. +5 defense. Balanced protection."),
        a("iron-plate", "Iron Plate", "🛡️", "heavy", 110, 8, "Heavy iron plate. +8 defense. -1 attack. Worth it."),
        a("ember-shield", "Ember Shield", "🔥", "medium", 140, 6, "Forged in ashbound fire. +6 defense. Resists heat."),
        a("void-cloak", "Void Cloak", "🌑", "light", 160, 4, "Woven from void silk. +4 defense. +5% dodge chance."),
        a("thornmail", "Thornmail", "🌵", "medium", 180, 5, "+5 defense. Reflects 20% of incoming damage back at attacker.", mapOf("thornReflect" to JsonPrimitive(0.20))),
        a("ghost-shroud", "Ghost Shroud", "👻", "light", 200, 3, "+3 defense. 10% chance to become untargetable for one turn.", mapOf("ghostDodge" to JsonPrimitive(0.10))),
    )

    private fun w(id: String, name: String, icon: String, type: String, level: Int, cost: Int, atk: List<Int>,
                  desc: String, extra: Map<String, JsonElement> = emptyMap()) =
        Item(id = id, name = name, icon = icon, type = "weapon", desc = desc, cost = cost, atkBase = atk, level = level,
            weaponType = type, isEquippable = true, extra = extra)

    private fun a(id: String, name: String, icon: String, type: String, cost: Int, def: Int,
                  desc: String, extra: Map<String, JsonElement> = emptyMap()) =
        Item(id = id, name = name, icon = icon, type = "armor", desc = desc, cost = cost, defBase = def, level = 1,
            armorType = type, isEquippable = true, extra = extra)

    // Upgrading

    enum class Slot { weapon, armor }

    internal fun enchanterIndex(bag: List<Item>): Int? =
        bag.indexOfFirst { it.type == "enchanter" && charges(it) > 0 }.takeIf { it >= 0 }

    internal fun charges(i: Item): Int = i.extra["charges"].asNumber()?.toInt() ?: 0

    fun hasEnchanter(forge: Forge) = enchanterIndex(forge.bag) != null

    /** upgradeEquipped: an Enchanter charge pays first, otherwise gold. */
    fun upgrade(slot: Slot, forge: Forge, wallet: Wallet, store: GameStore, now: Long = System.currentTimeMillis()): Result {
        val item = (if (slot == Slot.weapon) forge.weapon else forge.armor)
            ?: return Result(false, "Nothing equipped to upgrade. Go to the Inventory tab to equip something first.")
        val lvl = item.level ?: 1
        if (isMaxed(slot, lvl)) return Result(false, "${item.name} is already at maximum level $maxLevel.")
        val cost = upgradeCost(lvl, forge.prof, store, now)
        var note = ""
        val e = enchanterIndex(forge.bag)
        if (e != null) {
            val left = charges(forge.bag[e]) - 1
            if (left <= 0) forge.bag.removeAt(e)
            else forge.bag[e] = forge.bag[e].let { it.copy(extra = it.extra + ("charges" to JsonPrimitive(left.toDouble()))) }
            note = "Enchanter used! Free upgrade applied." + (if (left > 0) " $left charges remaining. " else " Enchanter used up. ")
        } else {
            if (forge.gold < cost || !wallet.spendGold(cost))
                return Result(false, "Not enough gold. Need ${cost}g but you have ${forge.gold}g. Find an Enchanter to upgrade for free.")
            forge.gold -= cost
        }
        val up = item.copy(level = lvl + 1)
        if (slot == Slot.weapon) {
            forge.weapon = up
            val r = up.weaponAttack
            val warn = if (lvl + 1 > WeaponGrowth.freeLevels) " Enemies grow stronger with it: ${WeaponGrowth.percent(lvl + 1)}% tougher." else ""
            return Result(true, note + "${up.name} upgraded to Level ${lvl + 1}! Attack is now ${r.first} to ${r.last}." + warn)
        }
        forge.armor = up
        return Result(true, note + "${up.name} upgraded to Level ${lvl + 1}! Defense is now +${up.armorDefense}.")
    }

    // Buying

    fun starterClaimed(store: GameStore) = store.getItem("dd_starter_weapon_given") == "1"

    fun price(item: Item, forge: Forge, store: GameStore, now: Long = System.currentTimeMillis()): Int {
        val c = item.cost ?: 0
        return if (c == 0) 0 else jsRound(c * shopMultiplier(forge.prof, store, now))
    }

    internal fun freshId(id: String?, now: Long = System.currentTimeMillis()) = "${id ?: "item"}-$now"

    private fun bought(item: Item) =
        item.copy(id = freshId(item.id), extra = item.extra + ("shopId" to JsonPrimitive(item.id ?: "")))

    /** buyBlacksmithWeapon: the Worn Blade is free, once. */
    fun buyWeapon(item: Item, forge: Forge, wallet: Wallet, store: GameStore, now: Long = System.currentTimeMillis()): Result {
        val free = (item.cost ?: 0) == 0
        if (free && starterClaimed(store)) return Result(false, "Already claimed your starter weapon.")
        val cost = price(item, forge, store, now)
        if (!free) {
            if (forge.gold < cost || !wallet.spendGold(cost)) return Result(false, "Not enough gold.")
            forge.gold -= cost
        } else {
            store.setItem("dd_starter_weapon_given", "1")
        }
        val b = bought(item)
        forge.bag.add(b)
        forge.stashed.add(b)
        return Result(true, "Purchased ${item.name}. Added to your inventory. Open inventory to equip it. Gold remaining: ${forge.gold}.")
    }

    /** Whether this armor is already yours (in the bag or worn). */
    fun owns(armor: Item, forge: Forge): Boolean {
        val key = armor.id
        fun match(i: Item) = i.id == key || i.extra["shopId"] == JsonPrimitive(key ?: "")
        return forge.bag.any(::match) || forge.armor?.let(::match) == true
    }

    /** buyBlacksmithArmor (no discount, one of each). */
    fun buyArmor(item: Item, forge: Forge, wallet: Wallet): Result {
        if (owns(item, forge)) return Result(false, "Already owned.")
        val cost = item.cost ?: 0
        if (forge.gold < cost || !wallet.spendGold(cost)) return Result(false, "Not enough gold. Need ${cost}g.")
        forge.gold -= cost
        val b = bought(item)
        forge.bag.add(b)
        forge.stashed.add(b)
        return Result(true, "Purchased ${item.name}. Open inventory to equip it.")
    }

    // Equipping

    /**
     * equipWeapon / equipArmor from the bag; what was worn goes back in.
     * Returns the message and the new SP (a staff restores 10).
     */
    fun equip(index: Int, forge: Forge, sp: Int, maxSp: Int): Pair<String, Int> {
        if (index !in forge.bag.indices) return "That item is gone." to sp
        val item = forge.bag.removeAt(index)
        var newSp = sp
        when {
            item.isWeapon -> {
                forge.weapon?.let { forge.bag.add(it) }
                forge.weapon = item
                if (item.weaponType == "staff") newSp = minOf(maxSp, sp + 10)
            }
            item.isArmor -> {
                forge.armor?.let { forge.bag.add(it) }
                forge.armor = item
            }
            else -> {
                forge.bag.add(index, item)
                return "${item.name} can't be equipped." to sp
            }
        }
        return "Equipped ${item.icon} ${item.name} Level ${item.level ?: 1}." to newSp
    }

    fun unequip(slot: Slot, forge: Forge): String {
        val item = (if (slot == Slot.weapon) forge.weapon else forge.armor) ?: return "Nothing equipped."
        forge.bag.add(item)
        if (slot == Slot.weapon) forge.weapon = null else forge.armor = null
        return "${item.name} unequipped."
    }

    // Reforging

    /** Reroll and next-tier prices by the weapon's current rarity. */
    internal val reforgeCosts = listOf(80, 80, 150, 300, 600, 1200)
    internal val rarityUpCosts = listOf(100, 200, 400, 800, 1600)

    fun rarityIndex(item: Item): Int {
        val id = item.extra["rarity"].asString() ?: return 0
        return Rarity.tiers.indexOfFirst { it.id == id }.let { if (it < 0) 0 else it }
    }

    fun reforgeCost(item: Item) = reforgeCosts[rarityIndex(item)]
    fun rarityUpCost(item: Item): Int? {
        val i = rarityIndex(item)
        return if (i < Rarity.tiers.size - 1) rarityUpCosts[i] else null
    }

    /**
     * The weapon as it was before any rarity: the web version stacked a new
     * rarity on top of the old one, and a reforge that rolled Common changed nothing.
     */
    internal fun base(item: Item): Item {
        val i = rarityIndex(item)
        if (i <= 0) return item
        val tier = Rarity.tiers[i]
        var b = item
        val baseAtk = item.extra["baseAtk"]
        if (baseAtk is JsonArray) b = b.copy(atkBase = baseAtk.mapNotNull { it.asNumber()?.toInt() })
        else item.atkBase?.let { atk -> b = b.copy(atkBase = atk.map { jsRound(it / tier.multiplier) }) }
        // 12.8: armor's defense, the same way.
        val baseDef = item.extra["baseDef"].asNumber()
        if (baseDef != null) b = b.copy(defBase = baseDef.toInt())
        else item.defBase?.let { d -> b = b.copy(defBase = jsRound(d / tier.multiplier)) }
        if (b.name.startsWith(tier.label + " ")) b = b.copy(name = b.name.drop(tier.label.length + 1))
        val en = item.extra["rarityEffectName"].asString()
        val ed = item.extra["rarityEffectDesc"].asString()
        val r = b.desc.indexOf("] ")
        if (r >= 0 && b.desc.startsWith("[") && en != null && ed != null) {
            val prefix = "[${tier.label}] $en — $ed "
            b = b.copy(desc = if (b.desc.startsWith(prefix)) b.desc.drop(prefix.length) else b.desc.substring(r + 2))
        }
        val drop = setOf("rarity", "rarityLabel", "raritySymbol", "rarityEffect", "rarityEffectName", "rarityEffectDesc", "baseAtk", "baseDef")
        return b.copy(extra = b.extra.filterKeys { it !in drop })
    }

    internal fun withRarity(tier: Rarity.Tier, item: Item, dice: Dice): Item {
        val b = base(item)
        if (tier.id == "common") return b
        var out = Rarity.apply(tier, b, dice)
        b.atkBase?.let { atk -> out = out.copy(extra = out.extra + ("baseAtk" to JsonArray(atk.map { JsonPrimitive(it.toDouble()) }))) }
        if (b.isArmor) b.defBase?.let { d -> out = out.copy(extra = out.extra + ("baseDef" to JsonPrimitive(d.toDouble()))) }
        return out
    }

    /** 12.8 (Pinkalicious): armor goes up a rarity too, like weapons, with the same prices. */
    fun raiseArmorRarity(forge: Forge, wallet: Wallet, dice: Dice): Result {
        val arm = forge.armor ?: return Result(false, "No armor equipped.")
        val cost = rarityUpCost(arm) ?: return Result(false, "Your armor is already Mythic.")
        if (forge.gold < cost || !wallet.spendGold(cost)) return Result(false, "Not enough gold. Need $cost gold.")
        forge.gold -= cost
        val tier = Rarity.tiers[rarityIndex(arm) + 1]
        forge.armor = withRarity(tier, arm, dice)
        return Result(true, "Armor upgraded to ${tier.label}! ${tier.symbol} Defense plus ${forge.armor?.armorDefense ?: 0}.")
    }

    /** reforgeWeapon: a random new rarity for the equipped weapon. */
    fun reforge(forge: Forge, wallet: Wallet, dice: Dice): Result {
        val wpn = forge.weapon ?: return Result(false, "No weapon equipped.")
        val cost = reforgeCost(wpn)
        if (forge.gold < cost || !wallet.spendGold(cost)) return Result(false, "Not enough gold. Need $cost gold.")
        forge.gold -= cost
        val tier = Rarity.roll(dice)
        forge.weapon = withRarity(tier, wpn, dice)
        return Result(true, "Reforged! New rarity: ${tier.symbol} ${tier.label}.")
    }

    /** upgradeWeaponRarity: the next tier up. */
    fun raiseRarity(forge: Forge, wallet: Wallet, dice: Dice): Result {
        val wpn = forge.weapon
        val cost = wpn?.let { rarityUpCost(it) } ?: return Result(false, "Your weapon is already Mythic.")
        if (forge.gold < cost || !wallet.spendGold(cost)) return Result(false, "Not enough gold. Need $cost gold.")
        forge.gold -= cost
        val tier = Rarity.tiers[rarityIndex(wpn) + 1]
        forge.weapon = withRarity(tier, wpn, dice)
        return Result(true, "Weapon upgraded to ${tier.label}! ${tier.symbol} ${tier.label}.")
    }

    // Durability

    fun durability(w: Item?): Int = w?.extra?.get("durability").asNumber()?.toInt() ?: maxDurability

    fun durabilityLabel(d: Int) = when {
        d >= 80 -> "Perfect"; d >= 60 -> "Good"; d >= 40 -> "Worn"; d >= 20 -> "Damaged"; d > 0 -> "Critical"; else -> "Broken"
    }

    /** getWeaponRepairCost: 60% of the weapon's price for the missing share. */
    fun repairCost(w: Item?): Int {
        if (w == null) return 0
        val missing = (maxDurability - durability(w)).toDouble() / maxDurability
        return jsRound(missing * (w.cost ?: 50) * 0.6)
    }

    fun repair(forge: Forge, wallet: Wallet): Result {
        val w = forge.weapon ?: return Result(false, "No weapon equipped.")
        val cost = repairCost(w)
        if (cost == 0) return Result(false, "Weapon is already in perfect condition.")
        if (forge.gold < cost || !wallet.spendGold(cost)) return Result(false, "Not enough gold. Need $cost gold to repair.")
        forge.gold -= cost
        forge.weapon = w.copy(extra = w.extra + ("durability" to JsonPrimitive(maxDurability.toDouble())))
        return Result(true, "Weapon repaired to perfect condition for $cost gold!")
    }

    /** getWeaponDamageMult: broken weapons hit for half, critical ones 75%. */
    internal fun damageMultiplier(run: Run): Double {
        if (run.equippedWeapon == null) return 1.0
        val d = durability(run.equippedWeapon)
        return if (d == 0) 0.5 else if (d < 20) 0.75 else 1.0
    }

    /** degradeWeapon: 1 per attack, 2 per heavy strike, with warnings. */
    internal fun degrade(run: Run, amount: Int, log: MutableList<String>) {
        val w = run.equippedWeapon ?: return
        val before = durability(w)
        val d = maxOf(0, before - amount)
        run.equippedWeapon = w.copy(extra = w.extra + ("durability" to JsonPrimitive(d.toDouble())))
        fun crossed(t: Int) = before > t && d <= t
        when {
            crossed(0) -> log.add("💔 ${w.name} has BROKEN! Your attacks deal half damage until repaired.")
            crossed(20) -> log.add("🔴 ${w.name} is Damaged! Repair it soon or it will break!")
            crossed(40) -> log.add("⚠ ${w.name} is Worn. Visit the Blacksmith to repair it.")
        }
    }

    /** The Last Blade loses a level every new floor and crumbles at level 1. */
    fun onFloor(run: Run): String? {
        val w = run.equippedWeapon ?: return null
        if (w.extra["degrading"] != JsonPrimitive(true)) return null
        val lvl = maxOf(1, (w.level ?: 10) - 1)
        if (lvl <= 1) {
            run.equippedWeapon = null
            return "💔 The Last Blade has crumbled. It is gone."
        }
        run.equippedWeapon = w.copy(level = lvl)
        return "💔 The Last Blade degrades to level $lvl."
    }

    /** sellItem: same prices as the Wandering Merchant (getSellPrice). */
    fun sell(index: Int, forge: Forge, wallet: Wallet, store: GameStore): Result {
        if (index !in forge.bag.indices) return Result(false, "That item is gone.")
        // 12.8: legendary weapons (the Mountainbreaker) can't be sold: there is only one.
        if (GlobalInventory.isLegendary(forge.bag[index])) return Result(false, "The ${forge.bag[index].name} is legendary. There is only one, so it can't be sold.")
        val item = forge.bag.removeAt(index)
        val price = Inventory.sellPrice(item)
        forge.gold += price
        wallet.addGold(price)
        store.setItem("dd_total_sells", ((jsParseInt(store.getItem("dd_total_sells")) ?: 0) + 1).toString())
        return Result(true, "Sold ${item.name} for $price gold.")
    }
}
