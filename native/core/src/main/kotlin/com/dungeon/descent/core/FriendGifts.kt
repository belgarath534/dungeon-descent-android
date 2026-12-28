package com.dungeon.descent.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.math.floor

/**
 * 12.8: GIFTS BETWEEN FRIENDS (FriendGifts.swift). Gold, Mystery Coins, an
 * item from the saved items, a gun or gun parts, five gifts a day. Gifted
 * gear works at most [levelLead] levels above the friend's highest hero and
 * grows back to its full level ([fullLevelKey]) as they level up.
 */
object FriendGifts {
    const val perDay = 5
    const val levelLead = 10
    const val maxGold = 100_000
    const val maxCoins = 10
    const val maxParts = 10
    const val fullLevelKey = "giftFullLevel"
    internal const val claimedKey = "swift_friend_gifts_claimed"
    internal const val sentKey = "swift_friend_gifts_sent"
    private val strings = ListSerializer(String.serializer())

    /** One gift. Exactly one of gold, coins, item, gun or part is set. The iPhone's JSON shape. */
    data class Gift(
        val from: String, val gold: Int = 0, val coins: Int = 0, val item: Item? = null,
        val gun: String? = null, val part: String? = null, val parts: Int = 0, val note: String = "",
    ) {
        val spoken: String get() = when {
            gold > 0 -> "$gold gold"
            coins > 0 -> if (coins == 1) "a Mystery Coin" else "$coins Mystery Coins"
            item != null -> if (item.isWeapon || item.isArmor) "${item.name}, level ${fullLevel(item)}" else item.name
            gun != null && Guns.gun(gun) != null -> "the ${Guns.gun(gun)!!.name}"
            part != null && Guns.part(part) != null -> if (parts == 1) "a ${Guns.part(part)!!.name}" else "$parts ${Guns.part(part)!!.name}s"
            else -> "a gift"
        }

        fun toJson(): JsonObject = buildJsonObject {
            put("from", from); put("gold", gold); put("coins", coins); put("parts", parts); put("note", note)
            item?.let { put("item", it.toJson()) }
            gun?.let { put("gun", it) }
            part?.let { put("part", it) }
        }

        fun encoded(): String = toJson().toString()

        companion object {
            fun fromJson(e: JsonElement?): Gift? {
                val o = e as? JsonObject ?: return null
                fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
                fun n(k: String) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.let { it.intOrNull ?: it.content.toDoubleOrNull()?.toInt() } ?: 0
                return Gift(from = s("from") ?: "", gold = n("gold"), coins = n("coins"),
                    item = (o["item"] as? JsonObject)?.let { runCatching { Item.fromJson(it) }.getOrNull() },
                    gun = s("gun"), part = s("part"), parts = n("parts"), note = s("note") ?: "")
            }

            fun decode(text: String?): Gift? = text?.let { runCatching { fromJson(GameJson.parseToJsonElement(it)) }.getOrNull() }
        }
    }

    // What can be sent

    fun canGive(i: Item) = !BossRelics.isRelic(i) && i.type != "quest" && i.type != "relic"

    fun giftableItems(store: GameStore): List<Item> = GlobalInventory(store).items.filter(::canGive)

    fun giftableGuns(store: GameStore): List<Gun> {
        val on = Guns.equipped(store)?.id
        return Guns.owned(store).filter { it != on }.mapNotNull(Guns::gun)
    }

    fun fullLevel(i: Item): Int {
        val n = i.extra[fullLevelKey].asNumber() ?: return i.level ?: 1
        return maxOf(i.level ?: 1, n.toInt())
    }

    // Sending

    /** The UTC day number (days since 1970), the same one the server uses. */
    fun day(now: Long = System.currentTimeMillis()): Int = floor(now / 86_400_000.0).toInt()

    fun sentToday(store: GameStore, now: Long = System.currentTimeMillis()): Int {
        val p = (store.getItem(sentKey) ?: "").split(":")
        if (p.size != 2 || p[0].toIntOrNull() != day(now)) return 0
        return p[1].toIntOrNull() ?: 0
    }

    fun leftToday(store: GameStore, now: Long = System.currentTimeMillis()) = maxOf(0, perDay - sentToday(store, now))

    fun problem(g: Gift, store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis()): String? {
        if (leftToday(store, now) == 0) return "You've sent $perDay gifts today. You can send more tomorrow."
        val kinds = listOf(g.gold > 0, g.coins > 0, g.item != null, g.gun != null, g.part != null).count { it }
        if (kinds != 1) return "Pick one thing to send."
        if (g.gold > 0) {
            if (g.gold > maxGold) return "One gift can carry up to $maxGold gold."
            if (g.gold > wallet.gold) return "You don't have that much gold."
        }
        if (g.coins > 0) {
            if (g.coins > maxCoins) return "One gift can carry up to $maxCoins Mystery Coins."
            if (g.coins > CoinShop.coins(store)) return "You don't have that many Mystery Coins."
        }
        g.item?.let { i ->
            if (!canGive(i)) return "${i.name} can't be given."
            if (i !in GlobalInventory(store).items) return "${i.name} isn't in your saved items."
        }
        g.gun?.let { id -> if (giftableGuns(store).none { it.id == id }) return "You can't send that gun. Unequip it first." }
        g.part?.let { p ->
            if (Guns.part(p) == null || g.parts < 1 || g.parts > maxParts) return "Pick 1 to $maxParts parts."
            if ((Guns.partCounts(store)[p] ?: 0) < g.parts) return "You don't have that many."
        }
        return null
    }

    /** Takes the gift out of the sender's save and counts it for today. */
    fun take(g: Gift, store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis()): Boolean {
        if (problem(g, store, wallet, now) != null) return false
        when {
            g.gold > 0 -> wallet.setGold(wallet.gold - g.gold)
            g.coins > 0 -> {
                val left = CoinShop.coins(store) - g.coins
                store.setItem("dd_mystery_coins", left.toString())
                RaidSave.syncCoins(store, left)
            }
            g.item != null -> {
                val inv = GlobalInventory(store)
                val items = inv.items.toMutableList()
                val at = items.indexOf(g.item)
                if (at < 0) return false
                items.removeAt(at)
                inv.save(items)
            }
            g.gun != null -> {
                store.setItem("dd_owned_guns", GameJson.encodeToString(strings, Guns.owned(store).filter { it != g.gun }))
                Guns.saveRarities(Guns.rarities(store) - g.gun, store)
            }
            g.part != null -> {
                val c = Guns.partCounts(store).toMutableMap()
                c[g.part] = maxOf(0, (c[g.part] ?: 0) - g.parts)
                Guns.savePartCounts(c, store)
            }
        }
        store.setItem(sentKey, "${day(now)}:${sentToday(store, now) + 1}")
        return true
    }

    /** Puts an undelivered gift back and gives back today's count. */
    fun refund(g: Gift, store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis()) {
        add(g, store, wallet)
        val n = sentToday(store, now)
        if (n > 0) store.setItem(sentKey, "${day(now)}:${n - 1}")
    }

    // Receiving

    fun highestLevel(store: GameStore): Int = CharacterRoster(store).characters.maxOfOrNull { maxOf(1, it.persistLevel ?: 1) } ?: 1

    fun capped(item: Item, level: Int): Item {
        if (!item.isWeapon && !item.isArmor) return item
        val full = fullLevel(item)
        val cap = maxOf(1, level) + levelLead
        return if (full > cap) item.copy(level = cap, extra = item.extra + (fullLevelKey to JsonPrimitive(full.toDouble())))
        else item.copy(level = full, extra = item.extra - fullLevelKey)
    }

    /** Grows gifted gear back toward its full level. Never lowers a level. */
    fun released(item: Item, level: Int): Item {
        val full = item.extra[fullLevelKey].asNumber()?.toInt() ?: return item
        val now = maxOf(item.level ?: 1, minOf(full, maxOf(1, level) + levelLead))
        return item.copy(level = now, extra = if (now >= full) item.extra - fullLevelKey else item.extra)
    }

    fun release(run: Run) {
        val lv = run.level
        run.inventory = run.inventory.map { released(it, lv) }.toMutableList()
        run.equippedWeapon = run.equippedWeapon?.let { released(it, lv) }
        run.equippedArmor = run.equippedArmor?.let { released(it, lv) }
    }

    fun sanitized(raw: Gift): Gift? {
        val from = raw.from.trim().take(40).ifEmpty { "A friend" }
        val note = raw.note.take(140)
        val g = when {
            raw.gold > 0 -> Gift(from, gold = minOf(raw.gold, maxGold), note = note)
            raw.coins > 0 -> Gift(from, coins = minOf(raw.coins, maxCoins), note = note)
            raw.item != null -> Gift(from, item = sanitized(raw.item), note = note)
            raw.gun != null && Guns.gun(raw.gun) != null -> Gift(from, gun = raw.gun, note = note)
            raw.part != null && Guns.part(raw.part) != null && raw.parts > 0 -> Gift(from, part = raw.part, parts = minOf(raw.parts, maxParts), note = note)
            else -> Gift(from, note = note)
        }
        return if (g.gold > 0 || g.coins > 0 || g.item != null || g.gun != null || g.part != null) g else null
    }

    internal fun sanitized(item: Item): Item? {
        if (!canGive(item)) return null
        fun cap(v: Int?, hi: Int) = v?.coerceIn(0, hi)
        var extra = item.extra
        item.extra[fullLevelKey].asNumber()?.let { extra = extra + (fullLevelKey to JsonPrimitive(it.toInt().coerceIn(1, 1000).toDouble())) }
        return item.copy(name = item.name.take(60), desc = item.desc.take(240), icon = item.icon.take(4),
            level = cap(item.level, 1000)?.let { maxOf(1, it) },
            atkBase = item.atkBase?.take(2)?.map { it.coerceIn(0, 200) },
            defBase = cap(item.defBase, 100), atkBonus = cap(item.atkBonus, 100), defBonus = cap(item.defBonus, 60),
            atk = cap(item.atk, 200), def = cap(item.def, 100), heal = cap(item.heal, 1000),
            healPct = item.healPct?.coerceIn(0.0, 1.0), sp = cap(item.sp, 200), gold = cap(item.gold, 10_000),
            cost = cap(item.cost, 1_000_000), extra = extra)
    }

    /** Hands out gifts from friends, each once. Returns one line per gift, to read out. */
    fun receive(gifts: List<Pair<String, Gift>>, store: GameStore, wallet: Wallet): List<String> {
        val claimed = (runCatching { GameJson.decodeFromString(strings, store.getItem(claimedKey) ?: "[]") }.getOrNull() ?: emptyList()).toMutableList()
        val lines = mutableListOf<String>()
        val level = highestLevel(store)
        for ((id, raw) in gifts) {
            if (id in claimed) continue
            claimed.add(id)
            var g = sanitized(raw) ?: continue
            g = g.copy(item = g.item?.let { capped(it, level) })
            val kept = add(g, store, wallet)
            var line = "🎁 ${g.from} sent you ${g.spoken}."
            val i = g.item
            if (i != null && kept) {
                line += " It's in your saved items."
                if (i.extra[fullLevelKey] != null) line += " It works at level ${i.level ?: 1} for now, and grows back to level ${fullLevel(i)} as you level up."
            } else if (!kept) line += " You already had one, so it became ${fallbackGold(g)} gold."
            if (g.note.isNotEmpty()) line += " Their note: ${g.note}"
            lines.add(line)
        }
        store.setItem(claimedKey, GameJson.encodeToString(strings, claimed.takeLast(500)))
        return lines
    }

    internal fun fallbackGold(g: Gift): Int {
        g.item?.let { return (it.cost ?: 100).coerceIn(50, 100_000) }
        g.gun?.let { Guns.gun(it)?.let { gun -> return maxOf(500, gun.diamondCost * 100) } }
        return 100
    }

    /** Adds a gift to a save. False when it became gold instead (a gun you already own). */
    internal fun add(g: Gift, store: GameStore, wallet: Wallet): Boolean {
        if (g.gold > 0) { wallet.addGold(g.gold); return true }
        if (g.coins > 0) {
            val total = CoinShop.coins(store) + g.coins
            store.setItem("dd_mystery_coins", total.toString())
            RaidSave.syncCoins(store, total)
            return true
        }
        g.item?.let { i ->
            val inv = GlobalInventory(store)
            val before = inv.items
            inv.add(i)
            if (inv.items == before) { wallet.addGold(fallbackGold(g)); return false }
            return true
        }
        g.gun?.let { id ->
            if (id in Guns.owned(store)) { wallet.addGold(fallbackGold(g)); return false }
            Guns.addOwned(id, store)
            return true
        }
        g.part?.let { p ->
            val c = Guns.partCounts(store).toMutableMap()
            c[p] = (c[p] ?: 0) + g.parts
            Guns.savePartCounts(c, store)
            return true
        }
        return false
    }
}
