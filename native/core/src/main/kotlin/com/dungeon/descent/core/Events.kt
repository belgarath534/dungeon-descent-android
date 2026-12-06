package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.ceil

/**
 * Seasonal and weekly events (Events.swift; getActiveEvent / getEventBonuses):
 * bonuses, exclusive enemies, seasonal currency and the seasonal shops.
 * Times are milliseconds since 1970 ([now]) in a time zone ([zone]).
 */
object Events {
    data class Currency(val key: String, val icon: String, val name: String, val shop: String)

    data class Bonuses(
        val id: String,
        val label: String,
        val xpMult: Double = 1.0,
        val enemyMult: Double = 1.0,
        val goldMult: Double = 1.0,
        /** Blood Moon: you hit 25% harder and take 25% more. */
        val atkBoost: Double = 0.0,
        val takesMore: Double = 0.0,
        val currency: Currency? = null,
    )

    data class ListEntry(val id: String, val title: String, val desc: String, val bonuses: String, val dates: String)
    data class ShopItem(val id: String, val name: String, val icon: String, val desc: String, val cost: Int)

    private class Data(val enemies: Map<String, List<EnemyTemplate>>, val shops: Map<String, List<ShopItem>>, val list: List<ListEntry>)

    private val data: Data? by lazy {
        runCatching {
            val text = Events::class.java.getResourceAsStream("/events.json")!!.bufferedReader().use { it.readText() }
            val o = GameJson.parseToJsonElement(text).jsonObject
            fun s(x: JsonObject, k: String) = x.str(k) ?: ""
            Data(
                enemies = o["enemies"]!!.jsonObject.mapValues { (_, v) ->
                    // Bosses are left out, as in the web version.
                    v.jsonArray.filter { (it as? JsonObject)?.bool("isBoss") != true && it is JsonObject }.map { EnemyTemplate.fromJson(it) }
                },
                shops = o["shops"]!!.jsonObject.mapValues { (_, v) ->
                    v.jsonArray.map { val x = it.jsonObject; ShopItem(s(x, "id"), s(x, "name"), s(x, "icon"), s(x, "desc"), x["cost"]!!.jsonPrimitive.int) }
                },
                list = o["list"]!!.jsonArray.map { val x = it.jsonObject; ListEntry(s(x, "id"), s(x, "title"), s(x, "desc"), s(x, "bonuses"), s(x, "dates")) },
            )
        }.getOrNull()
    }

    /** The Events screen's list, in the web version's order. */
    val list: List<ListEntry> get() = data?.list ?: emptyList()

    // Which event

    internal fun at(now: Long, zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(now).atZone(zone)
    /** getDay(): 0 = Sunday. */
    internal fun dow(d: ZonedDateTime) = d.dayOfWeek.value % 7

    /** Easter Sunday (anonymous Gregorian algorithm). */
    fun easter(year: Int): LocalDate {
        val a = year % 19; val b = year / 100; val c = year % 100; val d = b / 4; val e = b % 4
        val f = (b + 8) / 25; val g = (b - f + 1) / 3; val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4; val k = c % 4; val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31; val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    /** The events before v11.8 (Festival's active() adds the new ones). */
    internal fun baseActive(now: Long, zone: ZoneId): String? {
        val t = at(now, zone)
        val month = t.monthValue; val day = t.dayOfMonth; val dow = dow(t)
        if (month == 10) return "halloween"
        if (month == 11 && day <= 2) return "halloween"
        if (month == 12) return "christmas"
        val e = easter(t.year).atStartOfDay(zone)
        if (!t.isBefore(e) && t.isBefore(e.plusDays(3))) return "easter"
        if (month == 11 && day in 22..28) return "thanksgiving"
        if (month == 3 && day in 14..18) return "stpatricks"
        if (month == 3 && day == 23) return "birthday"
        if (month == 5 && day == 5) return "cincodemayo"
        if (month == 9 && day == 7) return "brazil"
        if (month == 2 && day in 13..15) return "valentines"
        if (day == 13 && dow == 5) return "friday13"
        if (month == 7 && day in 1..7) return "july4"
        if (day == 15 && month in listOf(1, 4, 7, 10)) return "ambushday"
        if (dow == 6 || dow == 0) return "xpweekend"
        if (dow == 1) return "voidweek"
        if (day <= 7 && month != 10 && month != 12) return "bloodmoon"
        if (day in 8..14 && month != 10 && month != 12) return "architect"
        return null
    }

    /**
     * getActiveEvent: the v11.8 dated events first, then the others; the
     * monthly ones only on a day nothing else (but a weekly event) wants.
     */
    fun active(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String? {
        Festival.dated(now, zone)?.let { return it }
        val base = baseActive(now, zone)
        if (base != null && base !in Festival.weekly) return base
        return Festival.recurring(now, zone) ?: base
    }

    /** getEventBonuses */
    fun bonuses(id: String?): Bonuses? {
        fun c(key: String, icon: String, name: String, shop: String) = Currency(key, icon, name, shop)
        return when (id) {
            "halloween" -> Bonuses("halloween", "🎃 Halloween", xpMult = 1.25, enemyMult = 1.30, currency = c("demonCoins", "🪙", "Demon Coins", "💀 Curse Shop"))
            "christmas" -> Bonuses("christmas", "🎄 Christmas", xpMult = 1.15, enemyMult = 1.20, currency = c("christmasCookies", "🍪", "Christmas Cookies", "🎅 Santa Shop"))
            "thanksgiving" -> Bonuses("thanksgiving", "🦃 Thanksgiving", xpMult = 1.20, enemyMult = 1.15, currency = c("harvestTokens", "🌽", "Harvest Tokens", "🌽 Harvest Market"))
            "cincodemayo" -> Bonuses("cincodemayo", "🌮 Cinco de Mayo", xpMult = 1.50, goldMult = 1.25)
            "july4" -> Bonuses("july4", "🎆 Fourth of July", xpMult = 1.76, enemyMult = 1.10, goldMult = 1.76, currency = c("libertyCoins", "🗽", "Liberty Coins", "🗽 Liberty Shop"))
            "ambushday" -> Bonuses("ambushday", "⚔️ Ambush Day", xpMult = 1.50, enemyMult = 1.25, goldMult = 1.5)
            "xpweekend" -> Bonuses("xpweekend", "⚡ XP Weekend", xpMult = 2.00)
            "voidweek" -> Bonuses("voidweek", "🌑 Void Week", xpMult = 1.10, enemyMult = 1.20, goldMult = 2.0)
            "bloodmoon" -> Bonuses("bloodmoon", "🔴 Blood Moon", enemyMult = 1.25, atkBoost = 0.25, takesMore = 0.25)
            "architect" -> Bonuses("architect", "🏛️ Architect Week", xpMult = 1.20, enemyMult = 1.10)
            "brazil" -> Bonuses("brazil", "🟢 Independencia do Brasil", xpMult = 1.50, enemyMult = 1.10, goldMult = 1.822)
            "valentines" -> Bonuses("valentines", "💘 Valentine's Day", xpMult = 1.25, enemyMult = 1.05, goldMult = 1.14, currency = c("chocolate", "🍫", "Chocolate", "🍫 Chocolate Shop"))
            "friday13" -> Bonuses("friday13", "🔪 Friday the 13th", enemyMult = 1.30, goldMult = 0.75)
            "stpatricks" -> Bonuses("stpatricks", "☘️ St. Patrick's Day", xpMult = 1.30, enemyMult = 1.15, goldMult = 1.50, currency = c("shamrocks", "☘️", "Shamrocks", "☘️ Shamrock Shop"))
            "easter" -> Bonuses("easter", "🐰 Easter", xpMult = 1.50, enemyMult = 0.80)
            null -> null
            else -> Festival.bonuses(id)
        }
    }

    fun current(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) = bonuses(active(now, zone))

    private fun hoursTo(end: ZonedDateTime?, t: ZonedDateTime): Int {
        end ?: return 0
        val secs = (end.toInstant().toEpochMilli() - t.toInstant().toEpochMilli()) / 1000.0
        return maxOf(0, ceil(secs / 3600).toInt())
    }

    private fun endOfDay(t: ZonedDateTime) = t.with(LocalTime.of(23, 59, 59)).withNano(0)

    /** getEventHoursRemaining */
    fun hoursRemaining(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Int {
        val ev = active(now, zone) ?: return 0
        val t = at(now, zone)
        val year = t.year; val month = t.monthValue
        fun at(m: Int, d: Int) = ZonedDateTime.of(year, m, d, 23, 59, 59, 0, zone)
        val end: ZonedDateTime? = when (ev) {
            "halloween" -> ZonedDateTime.of(year, 11, 3, 0, 0, 0, 0, zone)
            "christmas" -> at(12, 31)
            "easter" -> easter(year).plusDays(2).atTime(23, 59, 59).atZone(zone)
            "july4" -> at(7, 7)
            "stpatricks" -> at(3, 18)
            "birthday" -> at(3, 23)
            "cincodemayo" -> at(5, 5)
            "thanksgiving" -> at(11, 28)
            "xpweekend" -> endOfDay(t).plusDays(if (t.dayOfWeek == DayOfWeek.SUNDAY) 0 else 1)
            "bloodmoon" -> at(month, 7)
            "architect" -> at(month, 14)
            "muertos" -> at(11, 2)
            "mexico" -> at(9, 16)
            "newyear" -> if (month == 12) ZonedDateTime.of(year + 1, 1, 1, 23, 59, 59, 0, zone) else at(1, 1)
            "eclipse" -> t.withZoneSameInstant(ZoneOffset.UTC).with(LocalTime.of(22, 0))
            else -> endOfDay(t) // Void Week, Ambush Day and the one-day events
        }
        return hoursTo(end, t)
    }

    /**
     * updateMenuEventBanner: the running event with its time left, plus any
     * weekly event that also falls on this day.
     */
    fun bannerLines(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<String> {
        val lines = mutableListOf<String>()
        val ev = active(now, zone)
        fun left(hrs: Int, days: Boolean) = if (days && hrs >= 24) "${hrs / 24}d ${hrs % 24}h remaining" else "${hrs}h remaining"
        bonuses(ev)?.let { b ->
            val hrs = hoursRemaining(now, zone)
            if (hrs > 0) lines.add("${b.label} · ACTIVE · ${left(hrs, true)}")
        }
        val t = at(now, zone)
        val month = t.monthValue; val day = t.dayOfMonth; val dow = dow(t)
        val endOfToday = endOfDay(t)
        if (ev != "xpweekend" && (dow == 6 || dow == 0)) {
            val h = hoursTo(endOfToday.plusDays(if (dow == 0) 0 else 1), t)
            if (h > 0) lines.add("⚡ XP Weekend · ACTIVE · ${h}h remaining")
        }
        if (ev != "voidweek" && dow == 1) {
            val h = hoursTo(endOfToday, t)
            if (h > 0) lines.add("🌑 Void Week · ACTIVE · ${h}h remaining")
        }
        if (ev != "bloodmoon" && day <= 7 && month != 10 && month != 12) {
            val h = hoursTo(ZonedDateTime.of(t.year, month, 7, 23, 59, 59, 0, zone), t)
            if (h > 0) lines.add("🔴 Blood Moon · ACTIVE · ${left(h, true)}")
        }
        if (ev != "architect" && day in 8..14 && month != 10 && month != 12) {
            val h = hoursTo(ZonedDateTime.of(t.year, month, 14, 23, 59, 59, 0, zone), t)
            if (h > 0) lines.add("🏛️ Architect Week · ACTIVE · ${left(h, true)}")
        }
        return lines
    }

    private fun plusDays(now: Long, zone: ZoneId, n: Long) = at(now, zone).plusDays(n).toInstant().toEpochMilli()

    /** Days until the event next starts (0 when it's running). */
    fun daysUntil(id: String, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Int {
        for (d in 0..800) if (active(plusDays(now, zone, d.toLong()), zone) == id) return d
        return 0
    }

    /** Days left after today while the event runs. */
    fun daysLeft(id: String, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Int {
        var n = 0
        while (n < 60 && active(plusDays(now, zone, (n + 1).toLong()), zone) == id) n++
        return n
    }

    // Enemies

    /** The event's exclusive enemies (bosses are left out, as in the web version). */
    fun enemies(id: String?): List<EnemyTemplate> = id?.let { data?.enemies?.get(it) } ?: emptyList()

    /**
     * 20% of normal enemies are replaced by one of the event's own, scaled by
     * the event's enemy strength (and New Game+), not by floor.
     */
    fun seasonalEnemy(run: Run, dice: Dice): Enemy? {
        val b = bonuses(run.event) ?: return null
        val pool = if (b.id == "migration") Festival.migrants(run) else enemies(b.id)
        if (pool.isEmpty() || !dice.chance(0.20)) return null
        val t = pool[dice.roll(0..pool.size - 1)]
        val m = b.enemyMult * (if (run.ngPlus) 1.20 else 1.0)
        val hp = jsRound(t.hp * m)
        val lo = jsRound(t.atk.first * m); val hi = jsRound(t.atk.last * m)
        val e = Enemy(name = t.name, icon = t.icon, hp = hp, maxHp = hp, atk = lo..maxOf(lo, hi), gold = t.gold)
        e.desc = t.desc
        // The v11.8 events' enemies keep their abilities (dodge, lifesteal, burn …).
        if (b.id in Festival.ids) {
            e.mechanics = t.mechanics
            if (t.coward) e.setMechanic("coward", JsonPrimitive(true))
        }
        e.setMechanic("seasonal", JsonPrimitive(b.label))
        return e
    }

    // Seasonal currency

    fun currency(key: String, store: GameStore): Int = store.getItem("dd_sc_$key")?.toIntOrNull() ?: 0

    fun addCurrency(key: String, n: Int, store: GameStore) = store.setItem("dd_sc_$key", (currency(key, store) + n).toString())

    /** awardSeasonalCurrencyOnKill: 30% of kills give one coin. */
    fun awardOnKill(run: Run, store: GameStore, dice: Dice): Currency? {
        val cur = bonuses(run.event)?.currency ?: return null
        if (!dice.chance(0.30)) return null
        addCurrency(cur.key, 1, store)
        return cur
    }

    // Seasonal shop

    fun shop(key: String): List<ShopItem> = data?.shops?.get(key) ?: emptyList()

    /** Items whose effect isn't in yet: none left. */
    fun comingSoon(id: String) = false

    /** Pending boosts for the next run, saved by the seasonal shops. */
    @Serializable
    data class NextRun(
        var bonusLives: Int = 0,
        var xpMult: Double = 1.0,
        var xpFloors: Int = 0,
        var spiritBoost: Boolean = false,
        var sparkler: Boolean = false,
        var luckKills: Int = 0,
        /** Potions bought from a seasonal shop, put in the bag when the run starts. */
        var items: List<Item> = emptyList(),
        /** The Curse Shop's Cursed Modifier: a run modifier on the next run. */
        var cursedModifier: Boolean = false,
    )

    fun nextRun(store: GameStore): NextRun =
        store.getItem("dd_event_next_run")?.let { runCatching { GameJson.decodeFromString(NextRun.serializer(), it) }.getOrNull() } ?: NextRun()

    fun saveNextRun(v: NextRun, store: GameStore) = store.setItem("dd_event_next_run", GameJson.encodeToString(NextRun.serializer(), v))

    /**
     * buySeasonalItem: spends the currency and applies the item. Returns
     * the line to show and read, or null when it couldn't be bought.
     */
    fun buy(item: ShopItem, currencyKey: String, store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis()): String? {
        val key = currencyKey
        if (comingSoon(item.id) || currency(key, store) < item.cost) return null
        store.setItem("dd_sc_$key", (currency(key, store) - item.cost).toString())
        val next = nextRun(store)
        fun potion(name: String, icon: String, heal: Int, desc: String): String {
            next.items = next.items + Item(name = name, icon = icon, type = "potion", desc = desc, heal = heal)
            return "$name will be in your bag when your next run starts."
        }
        fun xp(mult: Double, floors: Int): String {
            next.xpMult = maxOf(next.xpMult, mult)
            next.xpFloors += floors
            return "${if (mult == 3.0) "Triple" else "Double"} XP for your next $floors floors activated."
        }
        val id = item.id
        val msg: String = when {
            id == "bs-discount-code" || id == "santa-bs-discount" -> {
                val pct = if (id == "bs-discount-code") 0.10 else 0.15
                val exp = (now / 1000.0 + 86400) * 1000
                val source = if (id == "bs-discount-code") "Curse Shop" else "Santa Shop"
                store.setItem("dd_blacksmith_discount", "{\"pct\":$pct,\"expires\":${exp.toLong()},\"source\":\"$source\"}")
                "Blacksmith discount applied. ${(pct * 100).toInt()}% off for 24 hours."
            }
            id == "double-xp-potion" -> xp(2.0, 3)
            id == "santa-xp-boost" -> xp(3.0, 2)
            id == "liberty-xp" -> xp(2.0, 7)
            id == "harvest-xp" -> xp(2.0, 5)
            id == "demon-revival" -> { next.bonusLives += 1; "One bonus life granted for your next run." }
            id == "halloween-potion" -> potion("Pumpkin Brew", "🎃", 80, "Halloween brew. Heals 80 HP.")
            id == "santa-potion" -> potion("Eggnog Flask", "🥛", 60, "Heals 60 HP and 10 SP.")
            id == "harvest-potion" -> potion("Harvest Brew", "🍂", 70, "Heals 70 HP.")
            id == "val-chocolate-box" -> potion("Box of Chocolates", "🍫", 55, "Heals 55 HP.")
            id == "muertos-candle" -> potion("Ofrenda Candle", "🕯️", 60, "Heals 60 HP.")
            id == "muertos-skull" -> potion("Sugar Skull", "💀", 45, "Heals 45 HP.")
            id == "muertos-gold" -> { wallet.addGold(250); "250 gold received." }
            id == "muertos-marigold" -> {
                next.items = next.items + SeasonalItems.all.getValue("val-rose").copy(
                    name = "Marigold Path", icon = "🌼", desc = "+8 ATK for 4 turns. The petals light the way home.")
                "Marigold Path will be in your bag when your next run starts."
            }
            id == "santa-bonus-gold" -> { wallet.addGold(150); "150 gold received from Santa." }
            id == "liberty-gold" -> { wallet.addGold(300); "300 gold received from the Liberty Treasury." }
            id == "harvest-gold" -> { wallet.addGold(200); "200 gold received from the harvest." }
            id == "stpat-pot" -> { wallet.addGold(300); "Pot of Gold! 300 gold gained." }
            id == "santa-spirit-boost" -> { next.spiritBoost = true; "Elf blessing applied. Spirit deals double damage next run." }
            id == "liberty-sparkler" -> { next.sparkler = true; "Sparkler buff activated. Plus 30 percent attack for your next run." }
            id == "stpat-clover" -> { next.luckKills += 30; "Lucky Clover active. Double gold drops for your next 30 kills." }
            id == "liberty-eagle" -> {
                val list = Home.minions(store)
                if (list.none { it.id == "liberty_eagle" }) {
                    Home.saveMinions(list + Minion("liberty_eagle", "Liberty Eagle", "🦅", 8, "common", now.toDouble()), store)
                }
                "Liberty Eagle joins your cause. Find it in your Home under Minions."
            }
            // The web version sold it and never applied it.
            id in Titles.seasonal -> {
                val tag = Titles.grantSeasonal(id, store) ?: ""
                "Title unlocked: the $tag. Choose it in Settings → Account → Change Title."
            }
            id in SeasonalItems.all -> {
                next.items = next.items + SeasonalItems.all.getValue(id)
                "${item.name} will be in your bag when your next run starts."
            }
            id == "cursed-run-mod" -> {
                next.cursedModifier = true
                "💀 A curse settles on your next run. A random run modifier will take hold."
            }
            else -> "${item.name} bought."
        }
        saveNextRun(next, store)
        return msg
    }

    /** At run start: the shop boosts bought for this run. Returns log lines. */
    fun applyNextRun(run: Run, store: GameStore): List<String> {
        val n = nextRun(store)
        if (n == NextRun()) return emptyList()
        val log = mutableListOf<String>()
        if (n.bonusLives > 0) { run.lives += n.bonusLives; run.maxLives += n.bonusLives; log.add("😈 Demon Revival: +${n.bonusLives} life this run.") }
        if (n.xpFloors > 0) {
            run.xpBoostMult = n.xpMult; run.xpBoostFloors = n.xpFloors
            log.add("🧪 ${if (n.xpMult == 3.0) "Triple" else "Double"} XP for ${n.xpFloors} floors.")
        }
        if (n.spiritBoost) { run.spiritBoost = true; log.add("🌟 Elf Blessing: your spirit deals double damage this run.") }
        if (n.sparkler) { run.sparkler = true; log.add("✨ Sparkler: +30% attack this run.") }
        if (n.cursedModifier) { run.cursedModifier = true; log.add("💀 Cursed Modifier: a run modifier takes hold of this run.") }
        if (n.luckKills > 0) { run.luckKills += n.luckKills; log.add("🍀 Lucky Clover: double gold for ${n.luckKills} kills.") }
        if (n.items.isNotEmpty()) {
            run.inventory.addAll(n.items)
            log.add("🎁 From the seasonal shop: " + n.items.joinToString(", ") { it.name } + ".")
        }
        store.removeItem("dd_event_next_run")
        return log
    }
}
