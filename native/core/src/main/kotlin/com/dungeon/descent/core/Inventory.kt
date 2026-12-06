package com.dungeon.descent.core

/** Using items from the bag (Inventory.swift). The rest of it comes with Combat. */
object Inventory {
    data class Outcome(
        val message: String,
        /** False when nothing happened and the item was kept. */
        val used: Boolean = true,
        val enemyDied: Boolean = false,
        val playerDied: Boolean = false,
        /** Gold for the caller to add to the shared wallet. */
        val gold: Int = 0,
    )

    /** getSellPrice: what the merchant or Blacksmith pays. */
    fun sellPrice(item: Item): Int {
        val level = item.level ?: 1
        return when (item.type) {
            "potion" -> item.heal?.let { it * 15 / 100 } ?: 5
            "gem" -> item.gold ?: 10
            "ring" -> 15
            "weapon" -> (item.cost?.let { it * 35 / 100 } ?: 20) + (level - 1) * 15
            "armor" -> (item.cost?.let { it * 35 / 100 } ?: 15) + (level - 1) * 10
            else -> 5
        }
    }
}
