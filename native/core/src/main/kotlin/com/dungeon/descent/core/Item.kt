package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

/**
 * An item, in the same JSON shape the web and iPhone versions save (Item.swift).
 * Unknown fields are kept in [extra].
 */
@kotlinx.serialization.Serializable(with = ItemSerializer::class)
data class Item(
    var id: String? = null,
    var name: String,
    var icon: String,
    /** "potion", "elixir", "weapon", "rune", "fire-potion" … */
    var type: String,
    var desc: String,
    var heal: Int? = null,
    var healPct: Double? = null,
    var gold: Int? = null,
    var cost: Int? = null,
    var atkBonus: Int? = null,
    var defBonus: Int? = null,
    var atkBase: List<Int>? = null,
    var defBase: Int? = null,
    var level: Int? = null,
    var weaponType: String? = null,
    var armorType: String? = null,
    var effect: String? = null,
    var isEquippable: Boolean? = null,
    var atk: Int? = null,
    var def: Int? = null,
    var sp: Int? = null,
    var extra: Map<String, JsonElement> = emptyMap(),
) {
    val isWeapon get() = type == "weapon"
    val isArmor get() = type == "armor"

    /** A weapon's attack range (getWeaponAtk): +2.5 per level above 1. */
    val weaponAttack: IntRange
        get() {
            // Forged weapons from the web version kept their range in atkRange.
            val range = (extra["atkRange"] as? JsonArray)?.mapNotNull { it.asNumber()?.toInt() }
            val base = atkBase ?: range ?: listOf(5, 8)
            val bonus = jsRound(((level ?: 1) - 1) * 2.5)
            val lo = (base.firstOrNull() ?: 5) + bonus
            val hi = (if (base.size > 1) base[1] else lo) + bonus
            return lo..maxOf(lo, hi)
        }

    /** An armor's defense (getArmorDef): +1.5 per level above 1. */
    val armorDefense: Int get() = (defBase ?: 4) + jsRound(((level ?: 1) - 1) * 1.5)

    /** "ATK 12-18" or "DEF +9" for lists; null for other items. */
    val statText: String?
        get() = when {
            isWeapon -> "ATK ${weaponAttack.first}-${weaponAttack.last}"
            isArmor -> "DEF +$armorDefense"
            else -> null
        }

    /** The same, read aloud ("attack 12 to 18", "defense plus 9"). */
    val statSpoken: String?
        get() = when {
            isWeapon -> "attack ${weaponAttack.first} to ${weaponAttack.last}"
            isArmor -> "defense plus $armorDefense"
            else -> null
        }

    /** Against what's equipped: "better than", "worse than" or "same as". */
    fun compared(other: Item?): String? {
        other ?: return null
        val (mine, theirs) = when {
            isWeapon && other.isWeapon ->
                (weaponAttack.first + weaponAttack.last).toDouble() to (other.weaponAttack.first + other.weaponAttack.last).toDouble()
            isArmor && other.isArmor -> armorDefense.toDouble() to other.armorDefense.toDouble()
            else -> return null
        }
        return if (mine > theirs) "better than" else if (mine < theirs) "worse than" else "same as"
    }

    fun toJson(): JsonObject = buildJsonObject {
        for ((k, v) in extra) put(k, v)
        id?.let { put("id", JsonPrimitive(it)) }
        put("name", JsonPrimitive(name))
        put("icon", JsonPrimitive(icon))
        put("type", JsonPrimitive(type))
        put("desc", JsonPrimitive(desc))
        heal?.let { put("heal", JsonPrimitive(it)) }
        healPct?.let { put("healPct", JsonPrimitive(it)) }
        gold?.let { put("gold", JsonPrimitive(it)) }
        cost?.let { put("cost", JsonPrimitive(it)) }
        atkBonus?.let { put("atkBonus", JsonPrimitive(it)) }
        defBonus?.let { put("defBonus", JsonPrimitive(it)) }
        atkBase?.let { put("atkBase", JsonArray(it.map(::JsonPrimitive))) }
        defBase?.let { put("defBase", JsonPrimitive(it)) }
        level?.let { put("level", JsonPrimitive(it)) }
        weaponType?.let { put("weaponType", JsonPrimitive(it)) }
        armorType?.let { put("armorType", JsonPrimitive(it)) }
        effect?.let { put("effect", JsonPrimitive(it)) }
        isEquippable?.let { put("isEquippable", JsonPrimitive(it)) }
        atk?.let { put("atk", JsonPrimitive(it)) }
        def?.let { put("def", JsonPrimitive(it)) }
        sp?.let { put("sp", JsonPrimitive(it)) }
    }

    companion object {
        private val knownKeys = setOf(
            "id", "name", "icon", "type", "desc", "heal", "healPct", "gold", "cost", "atkBonus", "defBonus",
            "atkBase", "defBase", "level", "weaponType", "armorType", "effect", "isEquippable", "atk", "def", "sp",
        )

        fun fromJson(e: JsonElement): Item {
            val o = e.jsonObject
            val rest = o.filterKeys { it !in knownKeys }.toMutableMap()
            val gold = o.int("gold")
            // Some web items store gold as [min, max]; keep those in extra.
            if (gold == null) o["gold"]?.let { rest["gold"] = it }
            return Item(
                id = o.str("id"), name = o.str("name") ?: "Unknown item", icon = o.str("icon") ?: "❔",
                type = o.str("type") ?: "misc", desc = o.str("desc") ?: "",
                heal = o.int("heal"), healPct = o.num("healPct"), gold = gold, cost = o.int("cost"),
                atkBonus = o.int("atkBonus"), defBonus = o.int("defBonus"), atkBase = o.ints("atkBase"),
                defBase = o.int("defBase"), level = o.int("level"), weaponType = o.str("weaponType"),
                armorType = o.str("armorType"), effect = o.str("effect"), isEquippable = o.bool("isEquippable"),
                atk = o.int("atk"), def = o.int("def"), sp = o.int("sp"), extra = rest,
            )
        }
    }
}

data class Trap(val name: String, val damage: Int, val effect: String, val turns: Int, val msg: String) {
    companion object {
        fun fromJson(e: JsonElement): Trap {
            val o = e.jsonObject
            return Trap(o.str("name") ?: "", o.int("damage") ?: 0, o.str("effect") ?: "", o.int("turns") ?: 0, o.str("msg") ?: "")
        }
    }
}

/** Item tables from gamedata.json (the web's LOOT, SHOP_STOCK, TRAP_TYPES): ItemTables in Item.swift. */
object ItemTables {
    /** Item types the game handles. The shop stocks only these. */
    val supportedTypes = setOf(
        "potion", "elixir", "heal", "atk-potion", "def-potion", "luck-potion", "fire-potion",
        "curse-potion", "swift-potion", "phoenix-feather", "weapon", "armor", "rune", "scroll", "ring", "gem", "sp-potion",
        "mirror-flask", "phantom-potion", "gravity-tonic", "leech-brew", "rage-tonic", "fog-flask", "time-potion", "corruption-flask",
        "soul-trap", "warding-bell", "cursed", "relic",
    )
    val supportedIds = mapOf(
        "rune" to setOf("rune-strength", "rune-protection", "rune-speed", "rune-fortune", "rune-vitality"),
        "scroll" to setOf("scroll-smite", "scroll-mending", "scroll-reveal"),
    )

    fun supported(i: Item): Boolean {
        if (i.type !in supportedTypes) return false
        val ids = supportedIds[i.type] ?: return true
        return i.id?.let { it in ids } ?: false
    }

    fun loot(dungeon: String): List<Item> = GameContent.shared.dungeon(dungeon).loot.filter(::supported)

    fun shop(dungeon: String): List<Item> =
        GameContent.shared.dungeon(dungeon).shop.filter { supported(it) && it.type != "gem" && (it.cost ?: 0) > 0 }

    fun traps(dungeon: String, difficulty: Difficulty = Difficulty.WANDERER): List<Trap> {
        val t = GameContent.shared.traps
        if (difficulty == Difficulty.NIGHTMARE) t["nightmare"]?.let { return it }
        return when (dungeon) {
            "The Ashbound Wastes" -> t["ashbound"] ?: t["crypt"] ?: emptyList()
            "Frosthold Abyss" -> t["frosthold"] ?: t["crypt"] ?: emptyList()
            else -> t["crypt"] ?: emptyList()
        }
    }

    val cryptLoot get() = loot(GameData.dungeons[0])
    val cryptShop get() = shop(GameData.dungeons[0])
}
