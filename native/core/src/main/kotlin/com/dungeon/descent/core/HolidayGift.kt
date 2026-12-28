package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * 12.8: Leo's holiday gift (HolidayGift.swift). Opening the game before the
 * end of 7 January 2027 (UTC) gives it once per save: Mystery Coins, gold,
 * diamonds and a Frostlight Lantern for the saved items.
 */
object HolidayGift {
    internal const val key = "swift_holiday_gift_2026"
    /** The last moment it can be claimed, in milliseconds. */
    const val untilMillis = 1_799_366_400_000L
    const val coins = 10
    const val gold = 2_500
    const val diamonds = 10

    /** A Rune of Vitality in holiday colors (+20 max HP for a run). */
    val lantern: Item get() = Item(id = "rune-vitality", name = "Frostlight Lantern", icon = "🏮", type = "rune",
        desc = "Leo's holiday gift, 2026. A warm light for the dark: plus 20 max HP for the rest of a run.",
        extra = mapOf("holiday" to JsonPrimitive(2026.0)))

    fun waiting(store: GameStore, now: Long = System.currentTimeMillis()) = now < untilMillis && store.getItem(key) == null

    /** Gives the gift once. Returns the lines to show, or null if there's none. */
    fun claim(store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis()): List<String>? {
        if (!waiting(store, now)) return null
        store.setItem(key, "1")
        val total = CoinShop.coins(store) + coins
        store.setItem("dd_mystery_coins", total.toString())
        RaidSave.syncCoins(store, total)
        wallet.addGold(gold)
        wallet.addDiamonds(diamonds)
        GlobalInventory(store).add(lantern)
        return listOf(
            "🎄 Happy holidays from Leo! Thank you for playing Dungeon Descent this year.",
            "🎁 $coins Mystery Coins, $gold gold and $diamonds diamonds are yours.",
            "🏮 And a Frostlight Lantern, in your saved items.",
        )
    }
}
