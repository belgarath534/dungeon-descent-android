package com.dungeon.descent.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * 12.3: the Advent Calendar (Advent.swift). December 1 to 25, one door a day;
 * missed doors can be opened until December 31. Saved per year in
 * "dd_advent_<year>" (a list of opened days).
 */
object Advent {
    data class Prize(
        val day: Int, val icon: String, val gold: Int = 0, val coins: Int = 0, val fragments: Int = 0,
        val trophies: Int = 0, val item: String? = null, val count: Int = 1,
    )

    val days = listOf(
        Prize(1, "🎁", gold = 500),
        Prize(2, "🧪", item = "greater", count = 3),
        Prize(3, "🪙", coins = 5),
        Prize(4, "💠", fragments = 2),
        Prize(5, "🍪", gold = 1000),
        Prize(6, "🧴", item = "antidote", count = 3),
        Prize(7, "🪙", coins = 10),
        Prize(8, "🏆", trophies = 3),
        Prize(9, "💠", fragments = 3),
        Prize(10, "🎁", gold = 1500),
        Prize(11, "🧪", item = "greater", count = 5),
        Prize(12, "🪙", coins = 10),
        Prize(13, "🔥", item = "torch", count = 2),
        Prize(14, "💠", fragments = 5),
        Prize(15, "🎁", gold = 2500),
        Prize(16, "🏆", trophies = 5),
        Prize(17, "🪙", coins = 15),
        Prize(18, "💠", fragments = 5),
        Prize(19, "🧪", item = "greater", count = 5),
        Prize(20, "🎁", gold = 4000),
        Prize(21, "🪙", coins = 20),
        Prize(22, "💠", fragments = 8),
        Prize(23, "🏆", trophies = 10),
        Prize(24, "🌟", gold = 7500, coins = 25),
        Prize(25, "🎄", coins = 50, trophies = 10, item = "starfall"),
    )

    fun item(id: String): Item = when (id) {
        "greater" -> Item(name = "Greater Potion", icon = "💊", type = "potion", desc = "Restores 80 HP. Stronger brew.", heal = 80)
        "antidote" -> SkyRuins.antidote
        "torch" -> SkyRuins.rootTorch
        else -> Item(name = "Starfall Blade", icon = "🌟", type = "weapon",
            desc = "A blade forged from a star that fell on Christmas night. A gift from the Advent Calendar.", atk = 24)
    }

    private fun parts(now: Long, zone: ZoneId) = Instant.ofEpochMilli(now).atZone(zone)

    private fun devMode(store: GameStore) = store.getItem("dd_dev_mode") == "1"

    /** The calendar shows in December (or always in dev mode). */
    fun isOn(store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) =
        parts(now, zone).monthValue == 12 || devMode(store)

    /** A door opens on its day and stays open until December 31. */
    fun canOpen(day: Int, store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (devMode(store)) return true
        val p = parts(now, zone)
        return p.monthValue == 12 && p.dayOfMonth >= day
    }

    private fun key(now: Long, zone: ZoneId) = "dd_advent_${parts(now, zone).year}"

    private val ints = ListSerializer(Int.serializer())

    fun opened(store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<Int> =
        store.getItem(key(now, zone))?.let { runCatching { GameJson.decodeFromString(ints, it) }.getOrNull() } ?: emptyList()

    fun ready(store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Int {
        val o = opened(store, now, zone)
        return days.count { canOpen(it.day, store, now, zone) && it.day !in o }
    }

    fun text(p: Prize): String {
        val parts = mutableListOf<String>()
        if (p.gold > 0) parts.add("%,d gold".format(Locale.US, p.gold))
        p.item?.let { i ->
            val name = item(i).name
            parts.add(if (p.count > 1) "${p.count} " + (if (i == "torch") "Root Torches" else name + "s") else "the $name")
        }
        if (p.coins > 0) parts.add("${p.coins} Mystery Coins")
        if (p.fragments > 0) parts.add("${p.fragments} Soul Fragments")
        if (p.trophies > 0) parts.add("${p.trophies} trophies")
        return parts.joinToString(", ")
    }

    sealed class Result {
        data class Opened(val text: String) : Result()
        data class Already(val text: String) : Result()
        data class Locked(val text: String) : Result()
    }

    /** Opens a door and pays its prize: gold to the wallet, the rest to the save. */
    fun open(day: Int, store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Result {
        val p = days.firstOrNull { it.day == day } ?: return Result.Locked("There is no door $day.")
        val o = opened(store, now, zone).toMutableList()
        if (day in o) return Result.Already("Door $day is already open. You got ${text(p)}.")
        if (!canOpen(day, store, now, zone)) return Result.Locked("Door $day opens on December $day.")
        if (p.gold > 0) wallet.addGold(p.gold)
        fun add(key: String, n: Int) {
            if (n <= 0) return
            store.setItem(key, ((jsParseInt(store.getItem(key)) ?: 0) + n).toString())
        }
        if (p.coins > 0) {
            add("dd_mystery_coins", p.coins)
            RaidSave.syncCoins(store, jsParseInt(store.getItem("dd_mystery_coins")) ?: 0)
        }
        add("dd_soul_fragments", p.fragments)
        add("dd_trophies", p.trophies)
        p.item?.let { i -> repeat(p.count) { GlobalInventory(store).add(item(i)) } }
        o.add(day)
        store.setItem(key(now, zone), GameJson.encodeToString(ints, o))
        return Result.Opened((if (day == 25) "🎄 Merry Christmas! " else p.icon + " ") + "Door $day: ${text(p)}!" +
            (if (day == 25) " The Starfall Blade is in your items." else ""))
    }
}
