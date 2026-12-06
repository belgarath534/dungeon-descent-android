package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/** Weapon and armor rarities (Rarity.swift): stronger stats and one special effect per tier. */
object Rarity {
    data class Tier(val id: String, val label: String, val symbol: String, val multiplier: Double, val dropChance: Double, val effectTier: String?)
    data class Effect(val id: String, val name: String, val desc: String)

    val tiers = listOf(
        Tier("common", "Common", "⚪", 1.0, 0.60, null),
        Tier("uncommon", "Uncommon", "🟢", 1.15, 0.25, "minor"),
        Tier("rare", "Rare", "🔵", 1.30, 0.10, "moderate"),
        Tier("epic", "Epic", "🟣", 1.50, 0.04, "strong"),
        Tier("legendary", "Legendary", "🟡", 1.75, 0.009, "legendary"),
        Tier("mythic", "Mythic", "🔴", 2.20, 0.001, "mythic"),
    )

    val weaponEffects = mapOf(
        "minor" to listOf(Effect("keen", "Keen", "+5% critical hit chance."),
            Effect("swift", "Swift", "First attack each combat deals +20% damage.")),
        "moderate" to listOf(Effect("vampiric", "Vampiric", "Heals 3 HP on every hit."),
            Effect("serrated", "Serrated", "15% chance to hit twice per attack."),
            Effect("weighted", "Weighted", "Heavy strikes never miss."),
            Effect("fortune", "Fortune", "+25% gold from every kill.")),
        "strong" to listOf(Effect("soulbound", "Soulbound", "Restores 5 SP on every kill."),
            Effect("thundering", "Thundering", "25% chance to stun enemy on hit."),
            Effect("cursed", "Cursed", "+40% damage but you take 3 HP per turn in combat."),
            Effect("executioner", "Executioner", "+50% damage against enemies below 25% HP.")),
        "legendary" to listOf(Effect("godslayer", "Godslayer", "Deals double damage to bosses."),
            Effect("phantom", "Phantom", "Attacks ignore all enemy defense."),
            Effect("lifesteal", "Lifesteal", "Heals 15% of all damage dealt.")),
        "mythic" to listOf(Effect("apocalypse", "Apocalypse", "Skills cost 0 SP. All attacks deal +60% damage."),
            Effect("undying", "Undying", "Once per floor survive a killing blow at 1 HP.")),
    )

    val armorEffects = mapOf(
        "minor" to listOf(Effect("sturdy", "Sturdy", "5% chance to fully block an attack."),
            Effect("light-step", "Light Step", "+10% flee chance.")),
        "moderate" to listOf(Effect("regenerating", "Regenerating", "Heals 3 HP at the start of every enemy turn."),
            Effect("thorned", "Thorned", "Reflects 15% of damage taken back at the attacker.")),
        "strong" to listOf(Effect("fortified", "Fortified", "-15% all incoming damage."),
            Effect("vengeful", "Vengeful", "20% chance to counter for your own attack damage when hit.")),
        "legendary" to listOf(Effect("juggernaut", "Juggernaut", "Immune to being frozen."),
            Effect("unbreakable", "Unbreakable", "No single hit can deal more than 25% of your max HP.")),
        "mythic" to listOf(Effect("sanctuary", "Sanctuary", "Once per floor, survive a killing blow at 1 HP."),
            Effect("aegis", "Aegis", "-40% damage taken, but -20% damage dealt.")),
    )

    fun effects(tier: Tier, weapon: Boolean) = tier.effectTier?.let { (if (weapon) weaponEffects else armorEffects)[it] } ?: emptyList()

    /** Rolls a drop's rarity, rarest first like rollWeaponRarity(). */
    fun roll(dice: Dice): Tier {
        var remaining = 1.0
        for (t in tiers.reversed()) {
            if (t.id == "common") continue
            if (dice.chance(t.dropChance / maxOf(0.0001, remaining))) return t
            remaining -= t.dropChance
        }
        return tiers[0]
    }

    /** Gives a weapon or armor its rarity: stronger stats, a name prefix and an effect. Returns a new item. */
    fun apply(tier: Tier, item: Item, dice: Dice): Item {
        if (tier.id == "common" || !(item.isWeapon || item.isArmor)) return item
        val i = item.copy(extra = item.extra.toMutableMap())
        i.atkBase?.let { b -> i.atkBase = b.map { jsRound(it * tier.multiplier) } }
        i.defBase?.let { i.defBase = jsRound(it * tier.multiplier) }
        val x = i.extra.toMutableMap()
        x["rarity"] = JsonPrimitive(tier.id); x["rarityLabel"] = JsonPrimitive(tier.label); x["raritySymbol"] = JsonPrimitive(tier.symbol)
        val list = tier.effectTier?.let { (if (i.isWeapon) weaponEffects else armorEffects)[it] }
        if (!list.isNullOrEmpty()) {
            val e = list[dice.roll(0..list.size - 1)]
            x["rarityEffect"] = JsonPrimitive(e.id); x["rarityEffectName"] = JsonPrimitive(e.name); x["rarityEffectDesc"] = JsonPrimitive(e.desc)
            i.desc = "[${tier.label}] ${e.name} — ${e.desc} ${i.desc}"
            i.name = "${tier.label} ${i.name}"
        }
        i.extra = x
        return i
    }
}

/** The rarity effect id ("keen", "aegis" …), if this item has one. */
val Item.rarityEffect: String? get() = extra["rarityEffect"].asString()
val Run.weaponEffect: String? get() = equippedWeapon?.rarityEffect
val Run.armorEffect: String? get() = equippedArmor?.rarityEffect

/** The Blacksmith (Blacksmith.swift). Only what fights need so far; the shop comes with the menus. */
object Blacksmith {
    fun rarityIndex(item: Item): Int {
        val id = item.extra["rarity"].asString() ?: return 0
        return Rarity.tiers.indexOfFirst { it.id == id }.let { if (it < 0) 0 else it }
    }
}
