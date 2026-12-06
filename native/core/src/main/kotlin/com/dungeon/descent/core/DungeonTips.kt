package com.dungeon.descent.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/**
 * In-dungeon first-run tips: each one shows once, the first time you meet
 * what it explains, and is remembered in "dd_dungeon_tips_seen".
 */
object DungeonTips {
    data class Tip(val text: String, val seconds: Double)

    val all: Map<String, Tip> = mapOf(
        "first-room" to Tip("💡 Use North, South, East or West to move. Press Search to look for loot in this room. Each room can hold combat, loot, or a special event.", 25.0),
        "first-combat" to Tip("💡 Combat is turn-based. Attack always hits. Heavy Strike hits harder but can miss 30% of the time. Defend reduces damage. Use Potion to heal.", 25.0),
        "first-skill" to Tip("💡 Skills cost SP to use. You regenerate 2 SP per room entered. Powerful skills cost more — save them for tough fights and bosses.", 22.0),
        "first-levelup" to Tip("💡 You leveled up! Choose one of three skills offered. You also have 3 stat points to spend on Vitality, Strength, Endurance, Spirit or Agility.", 22.0),
        "first-shop" to Tip("💡 Shop! Spend your gold on potions, weapons, armor and special items. Soul Traps let you capture enemies as permanent minions.", 22.0),
        "first-floor2" to Tip("💡 Floor 2 reached. The dungeon has 10 floors total. Enemies get stronger each floor. The boss is on floor 10 and has 3 phases.", 20.0),
        "first-boss" to Tip("💡 Boss fight! Three phases — each phase the boss gets stronger. Use skills and potions. You cannot flee from a boss.", 25.0),
        "first-home" to Tip("💡 Home unlocked! Buy a Bed to restore HP and SP. Use the Safe to store gold. Visit the Forge tab to craft weapons from materials you find.", 22.0),
        "first-elite" to Tip("💡 Elite enemy! Elites have special abilities and much higher HP. Defeat them for bonus gold and a chance at a rare spirit.", 20.0),
        "first-loot" to Tip("💡 Loot found! Check your inventory to use items. Weapons and armor can be equipped from inventory or at the Blacksmith.", 18.0),
    )

    private val list = ListSerializer(String.serializer())

    fun seen(store: GameStore): List<String> =
        store.getItem("dd_dungeon_tips_seen")?.let { runCatching { GameJson.decodeFromString(list, it) }.getOrNull() } ?: emptyList()

    /** The tip, if it hasn't been shown yet; it counts as shown from now on. */
    fun take(id: String, store: GameStore): Tip? {
        val tip = all[id] ?: return null
        val s = seen(store)
        if (id in s) return null
        store.setItem("dd_dungeon_tips_seen", GameJson.encodeToString(list, s + id))
        return tip
    }
}
