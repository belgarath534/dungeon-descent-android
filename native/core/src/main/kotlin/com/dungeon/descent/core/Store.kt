package com.dungeon.descent.core

/** Key-value storage with the web version's keys (GameStore.swift). */
interface GameStore {
    fun getItem(key: String): String?
    fun setItem(key: String, value: String)
    fun removeItem(key: String)
    /** Writes many keys at once (one save to disk instead of one per key). */
    fun setItems(items: Map<String, String>) { for ((k, v) in items) setItem(k, v) }
}

/** Storage keys used by the web version, collected in one place. */
object StoreKey {
    const val chars = "dd_chars"
    const val globalGold = "dd_global_gold"
    const val totalGoldEver = "dd_total_gold_ever"
    const val totalGoldSpent = "dd_total_gold_spent"
    const val diamonds = "dd_diamonds"
    const val unlocks = "dd_unlocks"
    const val equippedWeapon = "dd_equipped_weapon"
    const val equippedArmor = "dd_equipped_armor"
}

/** Keeps everything in memory. Used by tests. */
class MemoryStore(values: Map<String, String> = emptyMap()) : GameStore {
    private val values = values.toMutableMap()
    override fun getItem(key: String) = values[key]
    override fun setItem(key: String, value: String) { values[key] = value }
    override fun removeItem(key: String) { values.remove(key) }
}
