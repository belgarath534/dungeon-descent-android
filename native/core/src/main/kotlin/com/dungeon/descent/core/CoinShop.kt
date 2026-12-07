package com.dungeon.descent.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * The Mystery Coin Shop (CoinShop.swift): permanent upgrades bought with
 * Mystery Coins, saved in "dd_coin_upgrades" as {id: true}.
 */
object CoinShop {
    data class Upgrade(val id: String, val name: String, val icon: String, val desc: String, val cost: Int)

    val upgrades: List<Upgrade> = listOf(
        Upgrade("cu-starting-gold", "Veteran Cache", "💰", "All new characters start with 15 extra gold.", 10),
        Upgrade("cu-hp-boost", "Hardened Soul", "❤️", "All characters gain +10 max HP permanently.", 15),
        Upgrade("cu-xp-boost", "Ancient Knowledge", "📖", "XP gain increased by 15% on all runs.", 20),
        Upgrade("cu-starting-blade", "Soulbound Blade", "⚔️", "All characters start with a +2 attack blade equipped.", 20),
        Upgrade("cu-second-wind", "Second Wind", "💨", "Once per run, survive a killing blow with 1 HP.", 40),
        Upgrade("cu-loot-boost", "Fortune Eye", "👁️", "Loot discovery chance increased by 8%.", 15),
        Upgrade("cu-sp-boost", "Arcane Reservoir", "🔮", "Start every run with 5 extra SP.", 15),
        Upgrade("cu-raid-boost", "Raid Veteran", "⚔️", "Start raids with 1 extra potion.", 15),
        Upgrade("cu-void-touched", "Void Touched", "🗡️", "Start every run with a random rare weapon in inventory.", 50),
        Upgrade("cu-alchemist-gift", "Alchemist's Gift", "🧪", "Start every run with 2 extra potions.", 25),
        Upgrade("cu-soul-surge", "Soul Surge", "⚡", "All skills cost 1 less SP permanently.", 35),
        Upgrade("cu-blood-pact", "Blood Pact", "🩸", "Steal 2 HP from every enemy you kill.", 30),
        Upgrade("cu-berserker-mark", "Berserker's Mark", "💢", "Deal +3 damage when below 50% HP.", 25),
        Upgrade("cu-treasure-sense", "Treasure Sense", "💎", "Start every run with a random gem in your inventory.", 20),
        Upgrade("cu-iron-skin", "Iron Skin", "🛡️", "All characters gain +2 DEF permanently.", 20),
        Upgrade("cu-lucky-descent", "Lucky Descent", "🌟", "First loot found every run is always rare quality.", 35),
        Upgrade("cu-ember-ward", "Ember Ward", "🔥", "Reduce all incoming enemy damage by 2 permanently.", 30),
        Upgrade("cu-void-pact", "Void Pact", "🌑", "+5% chance to find Mystery Coins while exploring dungeons.", 30),
        Upgrade("cu-third-eye", "Third Eye", "👁", "See enemy HP and special ability before every combat begins.", 40),
        Upgrade("cu-gamblers-spirit", "Gambler's Spirit", "🎲", "Once per run — bet the gold you earned this floor on a coin flip: double it or lose half.", 20),
        Upgrade("cu-deaths-bargain", "Death's Bargain", "⚰️", "On death, unleash one final powerful counterattack.", 45),
        Upgrade("cu-hunters-mark", "Hunter's Mark", "🏹", "Your first attack in every combat is always a critical hit.", 40),
        Upgrade("cu-night-blessing", "Night Blessing", "🌙", "During Night Mode gain +5 ATK and +10% gold on all runs.", 25),
        Upgrade("cu-bloodhound", "Bloodhound's Nose", "🐺", "+5% chance for enemies to drop equipment on kill.", 25),
        Upgrade("cu-trapper", "Trapper's Kit", "🪤", "Start every run with a Soul Trap in your inventory.", 30),
        Upgrade("cu-warm-blood", "Warm Blood", "💗", "Heal 1 HP every time you reach a new floor.", 20),
        Upgrade("cu-whetstone", "Whetstone", "🪨", "+1 attack on every run.", 15),
        Upgrade("cu-thick-hide", "Thick Hide", "🐻", "+15 max HP on every run.", 25),
        Upgrade("cu-guardian", "Guardian's Oath", "🛡", "+1 defense on every run.", 20),
        Upgrade("cu-steady-mind", "Steady Mind", "🧠", "+10 max SP on every run.", 25),
        Upgrade("cu-spirit-satchel", "Spirit Satchel", "🔵", "Start every run with 2 Spirit Tonics.", 20),
        Upgrade("cu-healers-cache", "Healer's Cache", "💊", "Start every run with a Greater Potion.", 30),
        Upgrade("cu-keen-eye", "Keen Eye", "🎯", "+3% critical hit chance on every run.", 35),
        Upgrade("cu-fortune-purse", "Fortune's Purse", "👛", "Start every run with 50 extra gold.", 30),
        Upgrade("cu-deep-pockets", "Deep Pockets", "🪙", "+10% gold from enemies on every run.", 40),
        Upgrade("cu-war-banner", "War Banner", "🚩", "+2 attack on every run.", 30),
        Upgrade("cu-stoneheart", "Stoneheart", "🪨", "+25 max HP on every run.", 35),
        Upgrade("cu-mana-well", "Mana Well", "💧", "+15 max SP on every run.", 30),
        Upgrade("cu-field-medic", "Field Medic", "🩹", "Potions heal 15% more on every run.", 35),
        Upgrade("cu-swift-feet", "Swift Feet", "👟", "+10% chance to flee on every run.", 20),
        Upgrade("cu-ruby-hunter", "Ruby Hunter", "♦️", "Ordinary enemies drop a Ruby 5% of the time (instead of 3%).", 45),
        Upgrade("cu-tome-finder", "Tome Finder", "📕", "Elites and bosses drop Enchanted Tomes twice as often.", 45),
        Upgrade("cu-endless-vigor", "Endless Vigor", "❤️‍🔥", "+150 max HP in Endless Descent runs.", 25),
        Upgrade("cu-endless-edge", "Endless Edge", "🗡️", "+10 attack in Endless Descent runs.", 25),
        Upgrade("cu-endless-scholar", "Descent Scholar", "💠", "+15% Descent Points in Endless Descent runs.", 35),
    )

    /** 12.4.2: the shop's sections. */
    fun isEndless(u: Upgrade) = u.id.startsWith("cu-endless-")

    /** The Mystery Coin Shop's Endless upgrades on an Endless Descent run. */
    fun applyEndless(store: GameStore, run: AFKRun) {
        val o = owned(store)
        if ("cu-endless-vigor" in o) { run.maxHp += 150; run.hp = run.maxHp }
        if ("cu-endless-edge" in o) run.atk += 10
        if ("cu-endless-scholar" in o) run.pointsMult = (run.pointsMult ?: 1.0) * 1.15
    }

    internal fun readObject(store: GameStore, key: String): Map<String, JsonElement> =
        store.getItem(key)?.let { runCatching { GameJson.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: emptyMap()

    /** The upgrades bought so far. */
    fun owned(store: GameStore): Set<String> = readObject(store, "dd_coin_upgrades").filter { (_, v) ->
        when {
            v is JsonNull -> false
            v is JsonPrimitive && v.isString -> v.content.isNotEmpty()
            v is JsonPrimitive && v.booleanOrNull != null -> v.booleanOrNull!!
            v is JsonPrimitive -> (v.doubleOrNull ?: 0.0) != 0.0
            else -> true
        }
    }.keys

    /** renderCoinShop: the larger of "dd_mystery_coins" and the raid save's count, written back so both agree. */
    fun coins(store: GameStore): Int {
        val raid = RaidSave.coins(store)
        val dd = jsParseInt(store.getItem("dd_mystery_coins")) ?: 0
        if (raid > dd) {
            store.setItem("dd_mystery_coins", raid.toString())
            return raid
        }
        return dd
    }

    internal fun spend(store: GameStore, left: Int) {
        store.setItem("dd_mystery_coins", left.toString())
        RaidSave.syncCoins(store, left)
    }

    /** buyCoinUpgrade. False when it's already owned or there aren't enough coins. */
    fun buy(upgrade: Upgrade, store: GameStore): Boolean {
        val have = coins(store)
        if (have < upgrade.cost || upgrade.id in owned(store)) return false
        spend(store, have - upgrade.cost)
        val all = readObject(store, "dd_coin_upgrades") + (upgrade.id to JsonPrimitive(true))
        store.setItem("dd_coin_upgrades", JsonObject(all).toString())
        return true
    }

    /** Void Touched's weapons. */
    val rareWeapons = listOf(
        Item(name = "Void Shard", icon = "🌑", type = "weapon", desc = "A fragment of the void. Cold to the touch.", atkBase = listOf(8, 16)),
        Item(name = "Soul Cleaver", icon = "⚔️", type = "weapon", desc = "Cleaves both flesh and spirit.", atkBase = listOf(9, 17)),
        Item(name = "Eclipse Blade", icon = "🌘", type = "weapon", desc = "Darkens the air around it.", atkBase = listOf(7, 18)),
    )

    /** Treasure Sense's gems. */
    val gems = listOf(
        Item(name = "Void Crystal", icon = "💎", type = "gem", desc = "Worth 30 gold.", gold = 30),
        Item(name = "Shadow Shard", icon = "🔮", type = "gem", desc = "Worth 25 gold.", gold = 25),
        Item(name = "Ember Stone", icon = "🔥", type = "gem", desc = "Worth 20 gold.", gold = 20),
    )

    /** applyCoinUpgrades and the starting gold from initDungeon. Returns log lines. */
    fun apply(owned: Set<String>, run: Run, dice: Dice, wallet: Wallet): List<String> {
        val log = mutableListOf<String>()
        run.coinUpgrades = owned
        if ("cu-hp-boost" in owned) { run.maxHp += 10; run.hp = minOf(run.maxHp, run.hp + 10) }
        if ("cu-starting-blade" in owned) run.atkBonus += 2
        if ("cu-sp-boost" in owned) run.sp = minOf(run.maxSp, run.sp + 5)
        if ("cu-iron-skin" in owned) run.defBonus += 2
        run.secondWind = "cu-second-wind" in owned
        run.deathsBargain = "cu-deaths-bargain" in owned
        if ("cu-trapper" in owned) {
            run.inventory.add(Item(name = "Soul Trap", icon = "🪤", type = "soul-trap",
                desc = "Captures the current enemy as a permanent minion. Use during combat."))
        }
        if ("cu-gamblers-spirit" in owned && !run.gamblerUsed && run.inventory.none { it.type == "gamblers-spirit" }) {
            run.inventory.add(Item(name = "Gambler's Spirit", icon = "🎲", type = "gamblers-spirit",
                desc = "Once per run, outside a fight: bet the gold you earned this floor (up to ${Gambler.MAX_STAKE}) on a coin flip. Win, it doubles. Lose, half of it is gone."))
        }
        if ("cu-void-touched" in owned) {
            val w = rareWeapons[dice.roll(0..rareWeapons.size - 1)]
            run.inventory.add(w.copy(extra = w.extra + ("rarity" to JsonPrimitive("rare"))))
        }
        if ("cu-alchemist-gift" in owned) repeat(2) {
            run.inventory.add(Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "Restores 40 HP.", heal = 40))
        }
        // The web version put the gem in the bag; here gems are always gold.
        if ("cu-treasure-sense" in owned) {
            val gem = gems[dice.roll(0..gems.size - 1)]
            val g = gem.gold ?: 0
            run.gold += g
            wallet.addGold(g)
            log.add("💎 Treasure Sense — ${gem.icon} ${gem.name}, worth $g gold.")
        }
        if ("cu-starting-gold" in owned) { run.gold += 15; wallet.addGold(15) }
        // 12.2's upgrades.
        if ("cu-whetstone" in owned) run.atkBonus += 1
        if ("cu-thick-hide" in owned) { run.maxHp += 15; run.hp = minOf(run.maxHp, run.hp + 15) }
        if ("cu-guardian" in owned) run.defBonus += 1
        if ("cu-steady-mind" in owned) { run.maxSp += 10; run.sp = minOf(run.maxSp, run.sp + 10) }
        if ("cu-spirit-satchel" in owned) repeat(2) {
            run.inventory.add(Item(name = "Spirit Tonic", icon = "🔵", type = "sp-potion", desc = "Restores 15 SP.", sp = 15))
        }
        if ("cu-healers-cache" in owned) {
            run.inventory.add(Item(name = "Greater Potion", icon = "💊", type = "potion", desc = "Restores 80 HP.", heal = 80))
        }
        if ("cu-keen-eye" in owned) run.critBonus += 0.03
        if ("cu-fortune-purse" in owned) { run.gold += 50; wallet.addGold(50) }
        // 12.4.2's upgrades.
        if ("cu-deep-pockets" in owned) run.luckBonus += 0.10
        if ("cu-war-banner" in owned) run.atkBonus += 2
        if ("cu-stoneheart" in owned) { run.maxHp += 25; run.hp = minOf(run.maxHp, run.hp + 25) }
        if ("cu-mana-well" in owned) { run.maxSp += 15; run.sp = minOf(run.maxSp, run.sp + 15) }
        if ("cu-field-medic" in owned) run.potionMult *= 1.15
        if ("cu-swift-feet" in owned) run.fleeBonus += 0.10
        return log
    }

    // Mastery (12.2): ranks that never run out.

    data class Mastery(val id: String, val name: String, val icon: String, val perRank: String)

    val masteries = listOf(
        Mastery("vigor", "Mastery of Vigor", "❤️", "+5 max HP"),
        Mastery("might", "Mastery of Might", "⚔️", "+1 attack"),
        Mastery("ward", "Mastery of the Ward", "🛡", "+1 defense"),
        Mastery("focus", "Mastery of Focus", "🔮", "+3 max SP"),
    )

    private val rankMap = MapSerializer(String.serializer(), Int.serializer())

    fun ranks(store: GameStore): Map<String, Int> =
        store.getItem("dd_coin_mastery")?.let { runCatching { GameJson.decodeFromString(rankMap, it) }.getOrNull() } ?: emptyMap()

    fun rank(id: String, store: GameStore) = ranks(store)[id] ?: 0

    /** The price of the next rank: 50, 83, 122, 167 … */
    fun rankCost(current: Int): Int {
        val n = maxOf(0, current)
        return 50 + 30 * n + 3 * n * n
    }

    fun buyRank(m: Mastery, store: GameStore): Boolean {
        val have = coins(store); val r = rank(m.id, store); val cost = rankCost(r)
        if (have < cost) return false
        spend(store, have - cost)
        store.setItem("dd_coin_mastery", GameJson.encodeToString(rankMap, ranks(store) + (m.id to r + 1)))
        return true
    }

    /** The ranks' bonuses at the start of a run. */
    fun applyMastery(store: GameStore, run: Run) {
        val r = ranks(store)
        val vigor = r["vigor"] ?: 0; val might = r["might"] ?: 0; val ward = r["ward"] ?: 0; val focus = r["focus"] ?: 0
        if (vigor > 0) { run.maxHp += 5 * vigor; run.hp = minOf(run.maxHp, run.hp + 5 * vigor) }
        if (might > 0) run.atkBonus += might
        if (ward > 0) run.defBonus += ward
        if (focus > 0) { run.maxSp += 3 * focus; run.sp = minOf(run.maxSp, run.sp + 3 * focus) }
    }

    /** isNightTime: 8 PM to 8 AM. */
    fun isNight(hour: Int) = hour >= 20 || hour < 8
    fun isNightNow() = Festival.isNight() || isNight(java.time.LocalTime.now().hour)
}

/** The raid save's own Mystery Coin count ("dd_raid"). */
/** The raid save ("dd_raid"): today's win, raids won, coins and gold. */
object RaidSave {
    fun coins(store: GameStore): Int = CoinShop.readObject(store, "dd_raid")["mysteryCoins"].asNumber()?.toInt() ?: 0

    /** "2026-1-5": the web version's unpadded local date. */
    fun todayKey(now: Long = System.currentTimeMillis(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val d = java.time.Instant.ofEpochMilli(now).atZone(zone)
        return "${d.year}-${d.monthValue}-${d.dayOfMonth}"
    }

    fun doneToday(store: GameStore, now: Long = System.currentTimeMillis(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Boolean =
        CoinShop.readObject(store, "dd_raid")["completedDate"].asString() == todayKey(now, zone)

    fun totalWon(store: GameStore): Int = CoinShop.readObject(store, "dd_raid")["totalRaidsWon"].asNumber()?.toInt() ?: 0

    /**
     * raidVictory: records the win and returns the raid tier, which is also
     * the Mystery Coins earned.
     */
    fun recordWin(store: GameStore, gold: Int, now: Long = System.currentTimeMillis(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Int {
        val d = CoinShop.readObject(store, "dd_raid").toMutableMap()
        d["completedDate"] = kotlinx.serialization.json.JsonPrimitive(todayKey(now, zone))
        val won = totalWon(store) + 1
        d["totalRaidsWon"] = numJson(won.toDouble())
        val tier = if (won >= 5) 3 else if (won >= 3) 2 else 1
        d["totalGold"] = numJson((d["totalGold"].asNumber() ?: 0.0) + gold)
        store.setItem("dd_raid", JsonObject(d).toString())
        return tier
    }

    fun syncCoins(store: GameStore, total: Int) {
        val d = CoinShop.readObject(store, "dd_raid") + ("mysteryCoins" to numJson(total.toDouble()))
        store.setItem("dd_raid", JsonObject(d).toString())
    }
}

/**
 * Titles (TITLE_TAGS, TITLE_COSTS): "Leo the Undying" on the leaderboard.
 * Saved in "dd_title" and "dd_owned_titles" like the web version.
 */
object Titles {
    val costs: List<Pair<String, Int>> = listOf(
        "TheVoid" to 0, "Slayer" to 0, "Undying" to 0, "Cursed" to 0, "Shadow" to 0,
        "Ironclad" to 0, "Ashen" to 0, "Hollow" to 0, "Forsaken" to 0, "Eternal" to 0,
        "Crimson" to 5, "Frost" to 5, "Storm" to 5, "Silent" to 5, "Lost" to 5,
        "Ancient" to 10, "Broken" to 10, "Risen" to 10, "Scarred" to 10, "Phantom" to 10,
        "Ember" to 15, "Dusk" to 15, "Dawn" to 15, "Warden" to 15, "Exile" to 15,
        "Relic" to 20, "Marked" to 20, "Wanderer" to 20, "Remnant" to 20, "Sovereign" to 25,
    )
    /** The seasonal shops' titles, owned once bought. */
    val seasonal = mapOf("liberty-title" to "Patriot", "stpat-title" to "Lucky One", "val-title" to "Beloved", "muertos-title" to "Remembered")

    /** Titles earned by an achievement: the Gauntlet's reward. */
    val earnedBy = mapOf("gauntlet_champion" to "Gauntlet Champion")

    private val strings = ListSerializer(String.serializer())
    private fun list(store: GameStore, key: String): List<String>? =
        store.getItem(key)?.let { runCatching { GameJson.decodeFromString(strings, it) }.getOrNull() }

    fun current(store: GameStore): String = store.getItem("dd_title").takeUnless { it.isNullOrEmpty() } ?: "Wanderer"

    fun owned(store: GameStore): List<String> = list(store, "dd_owned_titles") ?: listOf("Wanderer")

    fun isOwned(tag: String, store: GameStore) =
        tag in owned(store) || costs.firstOrNull { it.first == tag }?.second == 0 || tag in extras(store)

    internal fun addOwned(tag: String, store: GameStore) {
        val o = owned(store)
        if (tag in o) return
        store.setItem("dd_owned_titles", GameJson.encodeToString(strings, o + tag))
    }

    /** Titles owned outside the coin list: seasonal ones, the Descent Shop's two and the earned ones. */
    fun extras(store: GameStore): List<String> {
        val out = mutableListOf<String>()
        fun add(t: String) { if (costs.none { it.first == t } && t !in out) out.add(t) }
        owned(store).filter { it != "Wanderer" }.forEach(::add)
        list(store, "dd_unlocked_titles")?.forEach(::add)
        list(store, "dd_achievements")?.let { v ->
            for ((id, t) in earnedBy.toSortedMap()) if (id in v) add(t)
        }
        return out
    }

    /** Every title in the picker: the thirty, then the others you own. */
    fun listed(store: GameStore): List<Pair<String, Int>> = costs + extras(store).map { it to 0 }

    fun select(tag: String, store: GameStore): Boolean {
        if (!isOwned(tag, store)) return false
        store.setItem("dd_title", tag)
        return true
    }

    /** buyTitle: spends the coins, then wears it. False when you can't afford it. */
    fun buy(tag: String, store: GameStore): Boolean {
        val cost = costs.firstOrNull { it.first == tag }?.second ?: return false
        if (!isOwned(tag, store)) {
            val have = CoinShop.coins(store)
            if (have < cost) return false
            CoinShop.spend(store, have - cost)
            addOwned(tag, store)
        }
        return select(tag, store)
    }

    fun grantSeasonal(shopItem: String, store: GameStore): String? {
        val tag = seasonal[shopItem] ?: return null
        addOwned(tag, store)
        return tag
    }
}

/** 12.2: the Gambler's Spirit bets only the gold earned on this floor (up to 5,000). */
object Gambler {
    const val MAX_STAKE = 5_000

    fun stake(run: Run) = minOf(MAX_STAKE, maxOf(0, run.gold - run.floorStats.goldStart))

    /** Won, the stake doubles; lost, half of it is gone. Returns the change to your gold. */
    fun change(stake: Int, won: Boolean) = if (won) stake else -(stake / 2)
}
