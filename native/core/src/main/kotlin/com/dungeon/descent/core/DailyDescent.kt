package com.dungeon.descent.core

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Daily Descent, the daily login reward: a 30-day cycle of gold and a bonus;
 * every finished cycle adds 50 gold to each day after. Saved in
 * "dd_daily_descent" in the web version's shape, so a streak carries over.
 */
object DailyDescent {
    sealed class Bonus {
        data class Potion(val name: String, val icon: String, val heal: Int) : Bonus()
        data class Elixir(val name: String, val icon: String, val healPct: Double) : Bonus()
        data class Fragments(val n: Int) : Bonus()
        data class Coins(val n: Int) : Bonus()
        data class Monthly(val coins: Int, val fragments: Int) : Bonus()
    }

    data class Reward(val day: Int, val gold: Int, val icon: String, val name: String, val desc: String, val bonus: Bonus? = null) {
        /** The chips under the reward ("💰 25g", "✨ 5 Soul Fragments" …). */
        val parts: List<String>
            get() {
                val p = mutableListOf("💰 ${gold}g")
                when (val b = bonus) {
                    is Bonus.Potion -> p += "${b.icon} ${b.name}"
                    is Bonus.Elixir -> p += "${b.icon} ${b.name}"
                    is Bonus.Fragments -> p += "✨ ${b.n} Soul Fragments"
                    is Bonus.Coins -> p += "🪙 ${b.n} Mystery Coin${if (b.n == 1) "" else "s"}"
                    is Bonus.Monthly -> p += listOf("🪙 ${b.coins} Mystery Coins", "✨ ${b.fragments} Soul Fragments")
                    null -> {}
                }
                return p
            }
    }

    private fun r(gold: Int, icon: String, name: String, desc: String, bonus: Bonus? = null) = Reward(0, gold, icon, name, desc, bonus)
    private val health = Bonus.Potion("Health Potion", "🧪", 40)
    private val greater = Bonus.Potion("Greater Potion", "💊", 80)

    val cycle: List<Reward> = listOf(
        r(25, "💰", "25 Gold", "A small offering from the dungeon. Every descent begins here."),
        r(40, "🧪", "40 Gold + Health Potion", "The dungeon remembers you returned. It rewards consistency.", health),
        r(55, "✨", "55 Gold + 5 Soul Fragments", "Three days. The dungeon is starting to respect you.", Bonus.Fragments(5)),
        r(70, "✨", "70 Gold + 8 Soul Fragments", "A soul fragment stirs. Something down here is rooting for you.", Bonus.Fragments(8)),
        r(90, "🪙", "90 Gold + Mystery Coin", "Five days. The merchant left something for you at the entrance.", Bonus.Coins(1)),
        r(110, "💊", "110 Gold + Greater Potion", "Six days without stopping. The dungeon yields more than usual.", greater),
        r(130, "🌋", "130 Gold + Volcanic Elixir", "A full week. The vendor sends a Volcanic Elixir down with the delivery.", Bonus.Elixir("Volcanic Elixir", "🌋", 0.65)),
        r(150, "✨", "150 Gold + 10 Soul Fragments", "Eight days. The fragments are starting to add up.", Bonus.Fragments(10)),
        r(170, "🧪", "170 Gold + Health Potion", "Nine days. The dungeon keeps a tab, and you are owed.", health),
        r(190, "🪙", "190 Gold + Mystery Coin", "Ten days. A milestone most never reach.", Bonus.Coins(1)),
        r(210, "🌑", "210 Gold + Void Elixir", "The vendor has heard of your streak and sends a Void Elixir.", Bonus.Elixir("Void Elixir", "🌑", 0.65)),
        r(230, "✨", "230 Gold + 12 Soul Fragments", "Twelve days. Your resolve is starting to show.", Bonus.Fragments(12)),
        r(250, "💊", "250 Gold + Greater Potion", "Thirteen days. Unlucky for the dungeon, not for you.", greater),
        r(270, "🪙", "270 Gold + 2 Mystery Coins", "Two full weeks. The merchant is impressed.", Bonus.Coins(2)),
        r(300, "🌿", "300 Gold + Sylvan Elixir", "Halfway through the month. The vendor sends a Sylvan Elixir.", Bonus.Elixir("Sylvan Elixir", "🌿", 0.60)),
        r(320, "✨", "320 Gold + 15 Soul Fragments", "Sixteen days. The fragments hum with stored power.", Bonus.Fragments(15)),
        r(340, "🧪", "340 Gold + Health Potion", "Seventeen days. Still here. Still descending.", health),
        r(360, "🪙", "360 Gold + Mystery Coin", "Eighteen days. The dungeon has stopped being surprised.", Bonus.Coins(1)),
        r(380, "🩶", "380 Gold + Hollow Elixir", "The vendor sends a Hollow Elixir. Left behind by someone who no longer needs it.", Bonus.Elixir("Hollow Elixir", "🩶", 0.55)),
        r(400, "✨", "400 Gold + 18 Soul Fragments", "Twenty days. A number that means something.", Bonus.Fragments(18)),
        r(420, "💊", "420 Gold + Greater Potion", "Three weeks. The dungeon has run out of ways to test you.", greater),
        r(440, "🪙", "440 Gold + 2 Mystery Coins", "Twenty-two days. Close now.", Bonus.Coins(2)),
        r(460, "🔱", "460 Gold + Hellfire Elixir", "The vendor sends a Hellfire Elixir, distilled from infernal flame.", Bonus.Elixir("Hellfire Elixir", "🔱", 0.65)),
        r(480, "✨", "480 Gold + 20 Soul Fragments", "Twenty-four days. Almost a month.", Bonus.Fragments(20)),
        r(500, "⭐", "500 Gold + Superior Potion", "Twenty-five days. The dungeon brews something stronger for you.", Bonus.Potion("Superior Potion", "⭐", 120)),
        r(520, "🪙", "520 Gold + 2 Mystery Coins", "Twenty-six days. The merchant no longer asks your name.", Bonus.Coins(2)),
        r(540, "🌑", "540 Gold + Shadow Elixir", "The vendor sends a Shadow Elixir, brewed from the dark between worlds.", Bonus.Elixir("Shadow Elixir", "🌑", 0.65)),
        r(560, "✨", "560 Gold + 25 Soul Fragments", "Four full weeks. The fragments could almost speak.", Bonus.Fragments(25)),
        r(580, "🪙", "580 Gold + 3 Mystery Coins", "Twenty-nine days. One more.", Bonus.Coins(3)),
        r(700, "👑", "700 Gold + 5 Mystery Coins + 50 Soul Fragments", "A full month. The dungeon bows. This reward will not come again until you have earned it again.", Bonus.Monthly(5, 50)),
    )

    /** getDailyRewardForDay: the reward for a streak day, +50 gold per finished cycle. */
    fun reward(day: Int): Reward {
        val d = maxOf(1, day)
        val c = cycle[(d - 1) % 30]
        return c.copy(day = d, gold = c.gold + ((d - 1) / 30) * 50)
    }

    /** The saved streak ({ streak, lastClaim: "Y-M-D", totalDays }). */
    data class State(var streak: Int = 0, var lastClaim: String? = null, var totalDays: Int = 0)

    fun state(store: GameStore): State {
        val o = CoinShop.readObject(store, "dd_daily_descent")
        return State(o["streak"].asNumber()?.toInt() ?: 0, o["lastClaim"].asString(), o["totalDays"].asNumber()?.toInt() ?: 0)
    }

    internal fun save(st: State, store: GameStore) = store.setItem("dd_daily_descent", JsonObject(mapOf(
        "streak" to numJson(st.streak.toDouble()),
        "lastClaim" to (st.lastClaim?.let { JsonPrimitive(it) } ?: JsonNull),
        "totalDays" to numJson(st.totalDays.toDouble()),
    )).toString())

    /** "2026-12-6": the web's date key, in local time. [now] is milliseconds since 1970. */
    fun key(now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val d = Instant.ofEpochMilli(now).atZone(zone)
        return "${d.year}-${d.monthValue}-${d.dayOfMonth}"
    }

    internal fun date(key: String): LocalDate? {
        val p = key.split("-").mapNotNull { it.toIntOrNull() }
        if (p.size != 3) return null
        return runCatching { LocalDate.of(p[0], p[1], p[2]) }.getOrNull()
    }

    data class Status(
        /** Today's reward is already taken. */
        val claimed: Boolean,
        /** The streak as it stands (after a missed day, 0). */
        val streak: Int,
        /** The day the next claim counts as, and its reward. */
        val next: Reward,
    )

    /** Where the streak stands right now. Missing a whole day starts it over. */
    fun status(store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Status {
        val st = state(store)
        val today = key(now, zone)
        if (st.lastClaim == today) return Status(true, st.streak, reward(st.streak + 1))
        val last = st.lastClaim?.let(::date)
        if (last != null && ChronoUnit.DAYS.between(last, Instant.ofEpochMilli(now).atZone(zone).toLocalDate()) > 1) st.streak = 0
        return Status(false, st.streak, reward(st.streak + 1))
    }

    /**
     * Claims today's reward: gold to the wallet, potions and elixirs to your
     * saved items, Mystery Coins and Soul Fragments to their counters. Null if
     * today's is already claimed.
     */
    fun claim(store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Reward? {
        val s = status(store, now, zone)
        if (s.claimed) return null
        val reward = s.next
        wallet.addGold(reward.gold)
        val inv = GlobalInventory(store)
        fun fragments(n: Int) = store.setItem("dd_soul_fragments", ((jsParseInt(store.getItem("dd_soul_fragments")) ?: 0) + n).toString())
        when (val b = reward.bonus) {
            is Bonus.Potion -> inv.add(Item(name = b.name, icon = b.icon, type = "potion", desc = "Daily Descent reward.", heal = b.heal))
            is Bonus.Elixir -> inv.add(Item(name = b.name, icon = b.icon, type = "elixir", desc = "Daily Descent reward.", healPct = b.healPct))
            is Bonus.Fragments -> fragments(b.n)
            is Bonus.Coins -> Spire.addCoins(b.n, store)
            is Bonus.Monthly -> { Spire.addCoins(b.coins, store); fragments(b.fragments) }
            null -> {}
        }
        val st = state(store)
        st.streak = reward.day
        st.lastClaim = key(now, zone)
        st.totalDays += 1
        save(st, store)
        return reward
    }
}
