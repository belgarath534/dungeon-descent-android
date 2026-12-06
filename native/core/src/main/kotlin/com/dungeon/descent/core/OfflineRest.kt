package com.dungeon.descent.core

/**
 * OFFLINE AFK CATCH-UP: after an hour or more away, your first character
 * "rested" and comes back with gold (35 plus 4 a level for every hour, up to
 * 8 hours) and a Soul Fragment for every two hours. The time you leave the
 * app is remembered too ("dd_last_seen").
 */
object OfflineRest {
    data class Reward(val name: String, val hoursText: String, val gold: Int, val kills: Int, val fragments: Int)

    internal const val key = "dd_last_seen"

    /** Leaving the app (or using it): this is when you were last here. [now] is in milliseconds. */
    fun seen(store: GameStore, now: Long = System.currentTimeMillis()) = store.setItem(key, now.toString())

    /** Opening or coming back: the reward for an hour or more away. Pays the gold and fragments into the store. */
    fun check(store: GameStore, wallet: Wallet, character: PlayerCharacter?, now: Long = System.currentTimeMillis()): Reward? {
        val last = store.getItem(key)?.toDoubleOrNull() ?: 0.0
        seen(store, now)
        if (last <= 0 || character == null) return null
        val hours = (now - last) / 3_600_000
        if (hours < 1) return null
        val capped = minOf(hours, 8.0)
        val level = maxOf(1, character.persistLevel ?: 1)
        val gold = jsRound((35 + level * 4) * capped)
        val kills = jsRound(capped * 8)
        val fragments = (capped / 2).toInt()
        wallet.addGold(gold)
        if (fragments > 0) store.setItem("dd_soul_fragments", (CustomSpirits.fragments(store) + fragments).toString())
        return Reward(character.name, if (capped >= 2) "${capped.toInt()} hours" else "about an hour", gold, kills, fragments)
    }
}
