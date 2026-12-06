package com.dungeon.descent.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.text.BreakIterator

/**
 * 12.5: PLAYER GRAVES. Real deaths from the worldwide Obituary turn up as
 * graves in other players' runs. You can leave the fallen hero a gift (gold,
 * a Mystery Coin or an item from your bag), pay your respects, or walk on.
 * The gift waits online, and the hero's player gets it the next time they
 * open the game: no account needed, because their device remembers the ids
 * of its own deaths.
 *
 * The app fills the pool from the Obituary ([savePool]), remembers this
 * device's deaths ([rememberMine]), sends the gift an Outcome carries
 * (`Encounters.Outcome.graveGift`) and hands received gifts to [receive].
 */
object Graves {
    /** The gold one gift leaves. */
    const val goldGift = 50
    /** Graves a run carries at most (one is found per run). */
    const val perRun = 3
    /** How many of this device's deaths are remembered to check for gifts. */
    const val mineLimit = 30

    internal const val poolKey = "swift_grave_pool"
    internal const val mineKey = "swift_my_graves"
    internal const val visitedKey = "swift_graves_visited"
    internal const val claimedKey = "swift_grave_gifts_claimed"

    internal const val prefix = "grave-"
    internal const val itemsPrefix = "grave-items-"

    /** One fallen hero from the Obituary. [id] is the death's Obituary id. */
    @Serializable
    data class Grave(val id: String, val name: String, val cls: String, val dungeon: String, val killedBy: String, val floor: Int)

    /** A gift left at a grave. Exactly one of gold, coins or item is set. */
    @Serializable
    data class Gift(
        val graveId: String,
        /** The giver's character name. */
        val from: String,
        var gold: Int = 0,
        var coins: Int = 0,
        var item: Item? = null,
    )

    // Saved lists

    private val strings = ListSerializer(String.serializer())
    private val graveList = ListSerializer(Grave.serializer())

    private fun <T> load(store: GameStore, key: String, s: KSerializer<T>): T? =
        store.getItem(key)?.let { runCatching { GameJson.decodeFromString(s, it) }.getOrNull() }

    private fun <T> save(store: GameStore, key: String, s: KSerializer<T>, value: T) =
        store.setItem(key, GameJson.encodeToString(s, value))

    /** Recent Obituary deaths, saved by the app when it loads them. */
    fun savePool(graves: List<Grave>, store: GameStore) = save(store, poolKey, graveList, graves)
    fun pool(store: GameStore): List<Grave> = load(store, poolKey, graveList) ?: emptyList()

    /** This device's own deaths (their Obituary ids), newest last. */
    fun mine(store: GameStore): List<String> = load(store, mineKey, strings) ?: emptyList()
    fun rememberMine(id: String, store: GameStore) {
        val m = mine(store).filter { it != id } + id
        save(store, mineKey, strings, m.takeLast(mineLimit))
    }

    fun visited(store: GameStore): List<String> = load(store, visitedKey, strings) ?: emptyList()
    internal fun markVisited(id: String, store: GameStore) {
        val v = visited(store)
        if (id in v) return
        save(store, visitedKey, strings, (v + id).takeLast(300))
    }

    // A run's graves

    /**
     * Graves for a new run: not this device's own, not visited before, the
     * run's own dungeon first, at most [perRun].
     */
    fun forRun(dungeon: String, store: GameStore): List<Grave> {
        val skip = (mine(store) + visited(store)).toSet()
        val open = pool(store).filter { it.id !in skip && it.name.isNotEmpty() }
        val here = open.filter { it.dungeon == dungeon }
        val elsewhere = open.filter { it.dungeon != dungeon }
        return (here + elsewhere).take(perRun)
    }

    internal fun grave(id: String, run: Run): Grave? = run.graves?.firstOrNull { it.id == id }

    /** Weighted entries for Encounters.rollEvent: the run's next grave, if any. */
    internal fun rollable(run: Run): List<Encounters.Event> {
        val g = run.graves?.firstOrNull() ?: return emptyList()
        return List(3) { event(g) }
    }

    internal fun event(g: Grave): Encounters.Event {
        val where = if (g.dungeon.isEmpty()) "" else " of ${g.dungeon}"
        return Encounters.Event(
            id = prefix + g.id, title = "🪦 A Fallen Hero's Grave",
            text = "A fresh grave, marked with a cracked shield and a name scratched in by hand. Here lies ${g.name}, a ${g.cls}, who fell on floor ${g.floor}$where to ${g.killedBy}. Another player, in another dungeon just like this one. The dirt is still loose.",
            choices = listOf("Leave $goldGift gold", "Leave a Mystery Coin", "Leave an item from your bag", "Pay your respects", "Walk on"),
            weight = 0, dungeons = null)
    }

    /**
     * The items in the bag that can be given: not legendaries (the saved
     * stash would bring those back) and not one-of-a-kind keepers.
     */
    fun giftable(run: Run): List<Item> = run.inventory.filter(::canGive)

    internal fun canGive(i: Item) = !GlobalInventory.isLegendary(i) && !BossRelics.isRelic(i) &&
        i.type !in setOf("music-player", "enchanter", "soul-trap", "skill-orb", "quest")

    /** The second step: pick the item. */
    internal fun itemsEvent(g: Grave, run: Run): Encounters.Event {
        val items = giftable(run).take(8)
        val names = items.map { i -> i.statSpoken?.let { "${i.name}, $it" } ?: i.name }
        return Encounters.Event(
            id = itemsPrefix + g.id, title = "🪦 A Gift for ${g.name}",
            text = "What will you leave for ${g.name}? It will be waiting for them the next time they return.",
            choices = names + "Never mind", weight = 0, dungeons = null)
    }

    /** The grave events by id, which need the run (it carries the graves). */
    fun event(id: String, run: Run): Encounters.Event? {
        if (id.startsWith(itemsPrefix)) return grave(id.removePrefix(itemsPrefix), run)?.let { itemsEvent(it, run) }
        if (id.startsWith(prefix)) return grave(id.removePrefix(prefix), run)?.let { event(it) }
        return null
    }

    // Choosing

    /** Any gift: the Mourner's Blessing, a quarter of your HP and +2 attack for the run. */
    internal fun bless(run: Run): String {
        val heal = maxOf(1, run.maxHp / 4)
        run.hp = minOf(run.maxHp, run.hp + heal)
        run.atkBonus += 2
        return " A warm hand rests on your shoulder, then is gone. The Mourner's Blessing: you heal $heal HP and gain plus 2 attack for the rest of this run."
    }

    /** Done with a grave: it leaves the run and is never found again. */
    internal fun close(g: Grave, run: Run, store: GameStore?) {
        run.graves = run.graves?.filter { it.id != g.id }
        if (store != null) markVisited(g.id, store)
    }

    internal fun choose(id: String, choice: Int, run: Run, wallet: Wallet, store: GameStore?): Encounters.Outcome? {
        if (id.startsWith(itemsPrefix)) {
            val g = grave(id.removePrefix(itemsPrefix), run) ?: return Encounters.Outcome("")
            val items = giftable(run).take(8)
            if (choice !in items.indices) {
                // Never mind: back to the grave.
                run.pendingEvent = prefix + g.id
                return Encounters.Outcome("You put it back in your bag.")
            }
            val gift = items[choice]
            val at = run.inventory.indexOf(gift)
            if (at < 0) return Encounters.Outcome("")
            run.inventory.removeAt(at)
            close(g, run, store)
            return Encounters.Outcome("You lay the ${gift.name} on ${g.name}'s grave. It will be waiting for them." + bless(run),
                graveGift = Gift(g.id, run.name, item = gift))
        }
        if (!id.startsWith(prefix)) return null
        val g = grave(id.removePrefix(prefix), run) ?: return null
        return when (choice) {
            0 -> {
                if (run.gold < goldGift || !wallet.spendGold(goldGift))
                    return Encounters.Outcome("You don't have $goldGift gold to leave. The grave waits.", retry = true)
                run.gold -= goldGift
                close(g, run, store)
                Encounters.Outcome("You press $goldGift gold into the loose dirt for ${g.name}." + bless(run),
                    graveGift = Gift(g.id, run.name, gold = goldGift))
            }
            1 -> {
                if (store == null || CoinShop.coins(store) < 1)
                    return Encounters.Outcome("You don't have a Mystery Coin to leave. The grave waits.", retry = true)
                val left = CoinShop.coins(store) - 1
                store.setItem("dd_mystery_coins", left.toString())
                RaidSave.syncCoins(store, left)
                close(g, run, store)
                Encounters.Outcome("You set a Mystery Coin on top of ${g.name}'s grave. It glints once in the dark." + bless(run),
                    graveGift = Gift(g.id, run.name, coins = 1))
            }
            2 -> {
                if (giftable(run).isEmpty())
                    return Encounters.Outcome("You have nothing in your bag you can leave. The grave waits.", retry = true)
                run.pendingEvent = itemsPrefix + g.id
                Encounters.Outcome("You open your bag.")
            }
            3 -> {
                close(g, run, store)
                run.sp = minOf(run.maxSp, run.sp + 10)
                Encounters.Outcome("You kneel and say ${g.name}'s name out loud, so the dungeon hears it once more. You feel steadier. Plus 10 SP.")
            }
            else -> {
                close(g, run, store)
                Encounters.Outcome("You walk on. ${g.name} stays where they fell.")
            }
        }
    }

    // Receiving gifts

    /** The first [n] user-perceived characters, as Swift's String.prefix counts them. */
    private fun prefixChars(s: String, n: Int): String {
        val bi = BreakIterator.getCharacterInstance()
        bi.setText(s)
        var end = 0
        repeat(n) { val next = bi.next(); if (next == BreakIterator.DONE) return s; end = next }
        return s.substring(0, end)
    }

    /**
     * Makes a received gift safe: gifts come from other players' devices, so
     * nothing in one is trusted. Gold and coins are capped at one gift's
     * worth, and an item can't be stronger than anything the game makes.
     * Null when there's nothing usable.
     */
    fun sanitized(gift: Gift): Gift? {
        val name = prefixChars(gift.from, 40).trim()
        val g = Gift(gift.graveId, if (name.isEmpty()) "A stranger" else name,
            gold = gift.gold.coerceIn(0, goldGift), coins = gift.coins.coerceIn(0, 1), item = gift.item?.let(::sanitized))
        return if (g.gold > 0 || g.coins > 0 || g.item != null) g else null
    }

    internal fun sanitized(item: Item): Item? {
        if (!(item.isWeapon || item.isArmor || ItemTables.supported(item)) || !canGive(item)) return null
        fun cap(v: Int?, hi: Int) = v?.coerceIn(0, hi)
        return item.copy(
            name = prefixChars(item.name, 60),
            desc = prefixChars(item.desc, 240),
            icon = prefixChars(item.icon, 4),
            level = cap(item.level, 50)?.let { maxOf(1, it) },
            atkBase = item.atkBase?.take(2)?.map { it.coerceIn(0, 40) },
            defBase = cap(item.defBase, 20),
            atkBonus = cap(item.atkBonus, 25),
            defBonus = cap(item.defBonus, 15),
            atk = cap(item.atk, 50),
            def = cap(item.def, 20),
            heal = cap(item.heal, 100),
            healPct = item.healPct?.coerceIn(0.0, 1.0),
            sp = cap(item.sp, 50),
            gold = cap(item.gold, 100),
            cost = cap(item.cost, 5000),
            extra = item.extra.filterKeys { it != "atkRange" && it != "legendary" },
        )
    }

    /**
     * Hands out gifts that reached this device's graves: each one once, and
     * only for graves this device remembers as its own. Returns one line per
     * gift, to read out. Each gift comes with its online id.
     */
    fun receive(gifts: List<Pair<String, Gift>>, store: GameStore, wallet: Wallet): List<String> {
        val mine = mine(store).toSet()
        val claimed = (load(store, claimedKey, strings) ?: emptyList()).toMutableList()
        val lines = mutableListOf<String>()
        val stash = GlobalInventory(store)
        for ((id, raw) in gifts) {
            if (raw.graveId !in mine || id in claimed) continue
            claimed.add(id)
            val g = sanitized(raw) ?: continue
            val item = g.item
            val what = when {
                g.gold > 0 -> { wallet.addGold(g.gold); "${g.gold} gold" }
                g.coins > 0 -> {
                    val total = CoinShop.coins(store) + g.coins
                    store.setItem("dd_mystery_coins", total.toString())
                    RaidSave.syncCoins(store, total)
                    if (g.coins == 1) "a Mystery Coin" else "${g.coins} Mystery Coins"
                }
                item != null -> { stash.add(item); "${item.name}. It's in your saved items" }
                else -> continue
            }
            lines.add("🪦 ${g.from} found your grave and left you $what.")
        }
        save(store, claimedKey, strings, claimed.takeLast(500))
        return lines
    }
}
