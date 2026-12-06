package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.ZoneId

/**
 * 12.4.2: Daily Deals (DailyDeals.swift). Every day each shop also offers a few
 * deals: boosts for your next run, or something now. They change at midnight on
 * the phone's clock, and the day's picks are the same for every player (the
 * same rule as the web version). Each deal can be bought once a day.
 */
object DailyDeals {
    enum class Shop { coins, endless }

    data class Deal(
        val id: String, val name: String, val icon: String, val desc: String, val cost: Int,
        /** Given at once (Rubies, Soul Fragments, a Tome); the rest wait for the next run. */
        val now: Boolean = false,
    )

    /** The Mystery Coin Shop's deals (Mystery Coins), for dungeon runs. */
    val coinPool = listOf(
        Deal("d-cu-potions", "Potion Crate", "🧪", "Your next dungeon run starts with 3 extra Health Potions.", 3),
        Deal("d-cu-gold", "Traveler's Purse", "💰", "Your next dungeon run starts with 200 extra gold.", 4),
        Deal("d-cu-might", "Battle Tonic", "⚔️", "Plus 5 attack for your whole next dungeon run.", 5),
        Deal("d-cu-vigor", "Heartroot Tea", "❤️", "Plus 40 max HP for your whole next dungeon run.", 5),
        Deal("d-cu-focus", "Clear Water", "🔮", "Plus 20 max SP for your whole next dungeon run.", 4),
        Deal("d-cu-rubies", "Ruby Pouch", "♦️", "3 Rubies, right now.", 8, now = true),
        Deal("d-cu-fragments", "Soul Jar", "👻", "5 Soul Fragments, right now.", 4, now = true),
        Deal("d-cu-tome", "Enchanted Tome", "📕", "An Enchanted Tome, right now: a free enchantment at the Sanctum.", 10, now = true),
    )

    /** The Endless shop's deals (Descent Points), for the next Endless Descent run. */
    val endlessPool = listOf(
        Deal("d-afk-feast", "Hearty Feast", "🍖", "Plus 300 max HP in your next Endless Descent run.", 120),
        Deal("d-afk-whetstone", "Fresh Whetstone", "🪨", "Plus 25 attack in your next Endless Descent run.", 120),
        Deal("d-afk-potions", "Potion Crate", "🧪", "4 extra potions in your next Endless Descent run.", 90),
        Deal("d-afk-points", "Lucky Streak", "🍀", "50% more Descent Points in your next Endless Descent run.", 150),
        Deal("d-afk-ward", "Spare Ward", "✨", "Survive one killing blow with 1 HP in your next Endless Descent run.", 160),
        Deal("d-afk-xp", "Scholar's Draught", "📖", "Double XP in your next Endless Descent run.", 150),
    )

    fun pool(shop: Shop) = if (shop == Shop.coins) coinPool else endlessPool
    const val perDay = 3

    /** "2026-12-03" on the phone's clock. */
    fun dayKey(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
        val d = Instant.ofEpochMilli(now).atZone(zone)
        return "%04d-%02d-%02d".format(d.year, d.monthValue, d.dayOfMonth)
    }

    /** djb2, so the web version picks the same deals from the same day. */
    internal fun hash(s: String): UInt {
        var h = 5381u
        for (b in s.toByteArray(Charsets.UTF_8)) h = h * 33u + b.toUByte().toUInt()
        return h
    }

    /** The day's deals: the pool shuffled by a generator seeded from the day. */
    fun today(shop: Shop, day: String = dayKey()): List<Deal> {
        val items = pool(shop).toMutableList()
        var x = hash(day + "|" + shop.name)
        fun next(): UInt { x = x * 1_103_515_245u + 12_345u; return (x shr 16) and 0x7fffu }
        for (i in items.size - 1 downTo 1) {
            val j = (next() % (i + 1).toUInt()).toInt()
            val t = items[i]; items[i] = items[j]; items[j] = t
        }
        return items.take(perDay)
    }

    // MARK: Buying

    private const val boughtKey = "dd_daily_deals"
    private const val pendingKey = "dd_daily_boosts"

    private fun read(store: GameStore, key: String) = CoinShop.readObject(store, key)
    private fun write(store: GameStore, key: String, v: Map<String, JsonElement>) = store.setItem(key, JsonObject(v).toString())
    private fun strings(v: JsonElement?) = (v as? JsonArray)?.mapNotNull { it.asString() } ?: emptyList()
    private fun array(l: List<String>) = JsonArray(l.map { JsonPrimitive(it) })

    /** What's been bought today (yesterday's purchases don't count). */
    fun bought(store: GameStore, day: String = dayKey()): Set<String> {
        val v = read(store, boughtKey)
        if (v["day"].asString() != day) return emptySet()
        return strings(v["ids"]).toSet()
    }

    /** Boosts waiting for the next run. */
    fun pending(shop: Shop, store: GameStore): List<String> = strings(read(store, pendingKey)[shop.name])

    /** Buys a deal: Mystery Coins at the Mystery Coin Shop, Descent Points at the Endless shop. Returns (message, ok). */
    fun buy(deal: Deal, shop: Shop, store: GameStore, wallet: Wallet, day: String = dayKey()): Pair<String, Boolean> {
        if (deal !in today(shop, day)) return "That deal isn't on offer today." to false
        val have = bought(store, day)
        if (deal.id in have) return "You already bought ${deal.name} today. New deals at midnight." to false
        when (shop) {
            Shop.coins -> {
                val coins = CoinShop.coins(store)
                if (coins < deal.cost) return "${deal.name} costs ${deal.cost} Mystery Coins. You have $coins." to false
                store.setItem("dd_mystery_coins", (coins - deal.cost).toString())
                RaidSave.syncCoins(store, coins - deal.cost)
            }
            Shop.endless -> {
                val save = AFKSave.load(store)
                if (save.totalPoints < deal.cost) return "${deal.name} costs ${deal.cost} Descent Points. You have ${save.totalPoints}." to false
                save.totalPoints -= deal.cost
                save.save(store)
            }
        }
        write(store, boughtKey, mapOf("day" to JsonPrimitive(day), "ids" to array(have.toList() + deal.id)))
        if (deal.now) {
            when (deal.id) {
                "d-cu-rubies" -> wallet.addRubies(3)
                "d-cu-fragments" -> store.setItem("dd_soul_fragments", (CustomSpirits.fragments(store) + 5).toString())
                "d-cu-tome" -> GlobalInventory(store).add(Enchantments.tome)
            }
            return "${deal.icon} ${deal.name} bought. ${deal.desc}" to true
        }
        write(store, pendingKey, read(store, pendingKey) + (shop.name to array(pending(shop, store) + deal.id)))
        return "${deal.icon} ${deal.name} bought. It's waiting for your next ${if (shop == Shop.coins) "dungeon" else "Endless Descent"} run." to true
    }

    private fun consume(shop: Shop, store: GameStore): List<String> {
        val ids = pending(shop, store)
        if (ids.isEmpty()) return emptyList()
        write(store, pendingKey, read(store, pendingKey) - shop.name)
        return ids
    }

    /** A new dungeon run: the boosts bought for it, used up. */
    fun applyDungeon(store: GameStore, run: Run, wallet: Wallet): List<String> {
        val log = mutableListOf<String>()
        for (id in consume(Shop.coins, store)) {
            val deal = coinPool.firstOrNull { it.id == id } ?: continue
            when (id) {
                "d-cu-potions" -> repeat(3) { run.inventory.add(Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "Restores 40 HP.", heal = 40)) }
                "d-cu-gold" -> { run.gold += 200; wallet.addGold(200) }
                "d-cu-might" -> run.atkBonus += 5
                "d-cu-vigor" -> { run.maxHp += 40; run.hp = minOf(run.maxHp, run.hp + 40) }
                "d-cu-focus" -> { run.maxSp += 20; run.sp = minOf(run.maxSp, run.sp + 20) }
                else -> continue
            }
            log.add("${deal.icon} Daily Deal: ${deal.name}. ${deal.desc}")
        }
        return log
    }

    /** A new Endless Descent run: its boosts, used up. */
    fun applyEndless(store: GameStore, run: AFKRun): List<String> {
        val log = mutableListOf<String>()
        for (id in consume(Shop.endless, store)) {
            val deal = endlessPool.firstOrNull { it.id == id } ?: continue
            when (id) {
                "d-afk-feast" -> { run.maxHp += 300; run.hp = run.maxHp }
                "d-afk-whetstone" -> run.atk += 25
                "d-afk-potions" -> run.potions += 4
                "d-afk-points" -> run.pointsMult = (run.pointsMult ?: 1.0) * 1.5
                "d-afk-ward" -> run.deathWard = true
                "d-afk-xp" -> run.xpMult = (run.xpMult ?: 1.0) * 2
                else -> continue
            }
            log.add("${deal.icon} Daily Deal: ${deal.name}. ${deal.desc}")
        }
        return log
    }
}
