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
}
