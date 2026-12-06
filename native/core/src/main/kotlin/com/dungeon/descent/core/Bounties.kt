package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * THE BOUNTY BOARD (Bounties.swift): three bounties a day (five refreshes),
 * one active at a time, paid in gold and trophies when done. Saved in
 * "dd_bounty_data" in the web version's shape, so a web save carries over.
 */
object Bounties {
    enum class Kind(val id: String) { killType("kill_type"), killElite("kill_elite"), killBoss("kill_boss"), reachFloor("reach_floor"), killCount("kill_count") }

    data class Bounty(
        val id: String, val title: String, val desc: String, val dungeon: String, val kind: Kind,
        val target: String?, val count: Int, val gold: Int, val trophies: Int, val icon: String,
    ) {
        /** getBountyProgressLabel */
        val progressLabel: String get() = when (kind) {
            Kind.killType -> "${target ?: ""}s killed"
            Kind.killElite -> "elite enemies defeated"
            Kind.killBoss -> "bosses defeated"
            Kind.reachFloor -> "floors reached"
            Kind.killCount -> "enemies killed"
        }
        internal val anyDungeon get() = dungeon == "Any dungeon"
    }

    private fun b(id: String, title: String, desc: String, dungeon: String, kind: Kind, target: String?, count: Int, gold: Int, trophies: Int, icon: String) =
        Bounty(id, title, desc, dungeon, kind, target, count, gold, trophies, icon)

    /** BOUNTY_TEMPLATES */
    val all: List<Bounty> = listOf(
        b("kill-crypt-shades", "Shade Purge", "Slay 5 Hollow Shades in The Crypt.", "Crypt of Malachar", Kind.killType, "Hollow Shade", 5, 150, 1, "💀"),
        b("kill-crypt-wraiths", "Wraith Hunter", "Slay 3 Wailing Wraiths in The Crypt.", "Crypt of Malachar", Kind.killType, "Wailing Wraith", 3, 200, 1, "👻"),
        b("kill-crypt-skeletons", "Bone Collector", "Slay 5 Brittle Skeletons in The Crypt.", "Crypt of Malachar", Kind.killType, "Brittle Skeleton", 5, 150, 1, "🦴"),
        b("kill-ash-wraiths", "Cinder Wraith Hunt", "Slay 4 Cinder Wraiths in the Ashbound Wastes.", "The Ashbound Wastes", Kind.killType, "Cinder Wraith", 4, 200, 1, "🔥"),
        b("kill-ash-husks", "Scorched Remains", "Slay 5 Scorched Husks in the Ashbound Wastes.", "The Ashbound Wastes", Kind.killType, "Scorched Husk", 5, 175, 1, "🔥"),
        b("kill-frost-shades", "Frost Shade Slayer", "Slay 4 Frost Shades in Frosthold.", "Frosthold Abyss", Kind.killType, "Frost Shade", 4, 175, 1, "❄️"),
        b("kill-frost-wraiths", "Blizzard Hunter", "Slay 3 Blizzard Wraiths in Frosthold.", "Frosthold Abyss", Kind.killType, "Blizzard Wraith", 3, 200, 1, "❄️"),
        b("kill-sunken-archivists", "The Drowned", "Slay 4 Drowned Archivists in the Sunken Archives.", "The Sunken Archives", Kind.killType, "Drowned Archivist", 4, 200, 1, "💧"),
        b("kill-sunken-ink", "Ink Purge", "Slay 3 Ink Wraiths in the Sunken Archives.", "The Sunken Archives", Kind.killType, "Ink Wraith", 3, 225, 1, "💧"),
        b("kill-hollow-bride", "The Hollow Bride", "Slay 3 Hollow Brides in The Hollow.", "The Hollow", Kind.killType, "Hollow Bride", 3, 250, 2, "🕯️"),
        b("kill-hollow-portraits", "Burn the Portraits", "Slay 4 Portraits in The Hollow.", "The Hollow", Kind.killType, "The Portrait", 4, 200, 1, "🕯️"),
        b("kill-whisper-wolves", "Cursed Wolf Pack", "Slay 4 Cursed Wolves in the Whispering Forest.", "The Whispering Forest", Kind.killType, "Cursed Wolf", 4, 225, 1, "🌲"),
        b("kill-whisper-roots", "Root Purge", "Slay 5 Root Crawlers in the Whispering Forest.", "The Whispering Forest", Kind.killType, "Root Crawler", 5, 175, 1, "🌲"),
        b("kill-infernal-wisps", "Void Wisp Purge", "Slay 5 Void Wisps in The Infernal Descent.", "The Infernal Descent", Kind.killType, "Void Wisp", 5, 275, 2, "😈"),
        b("kill-infernal-wraiths", "Void Wraith Hunter", "Slay 3 Void Wraiths in The Infernal Descent.", "The Infernal Descent", Kind.killType, "Void Wraith", 3, 300, 2, "😈"),
        b("kill-abyssal-eels", "Eel Hunter", "Slay 3 Abyssal Eels in The Abyssal Deep.", "The Abyssal Deep", Kind.killType, "Abyssal Eel", 3, 250, 2, "🌊"),
        b("kill-abyssal-tide", "Tide Wraith Slayer", "Slay 4 Tide Wraiths in The Abyssal Deep.", "The Abyssal Deep", Kind.killType, "Tide Wraith", 4, 225, 2, "🌊"),

        b("elite-crypt", "Elite Hunter", "Defeat an Elite enemy in The Crypt.", "Crypt of Malachar", Kind.killElite, null, 1, 300, 2, "★"),
        b("elite-ash", "Ashbound Champion", "Defeat an Elite enemy in the Ashbound Wastes.", "The Ashbound Wastes", Kind.killElite, null, 1, 350, 2, "★"),
        b("elite-frost", "Frost Giant", "Defeat an Elite enemy in Frosthold.", "Frosthold Abyss", Kind.killElite, null, 1, 350, 2, "★"),
        b("elite-abyssal", "Deep Terror", "Defeat an Elite enemy in The Abyssal Deep.", "The Abyssal Deep", Kind.killElite, null, 1, 500, 3, "★"),
        b("elite-infernal", "Infernal Champion", "Defeat an Elite enemy in The Infernal Descent.", "The Infernal Descent", Kind.killElite, null, 1, 500, 3, "★"),

        b("boss-crypt", "Crypt Cleansed", "Defeat the boss of The Crypt.", "Crypt of Malachar", Kind.killBoss, null, 1, 400, 3, "👑"),
        b("boss-ash", "Ash Lord Slain", "Defeat the boss of the Ashbound Wastes.", "The Ashbound Wastes", Kind.killBoss, null, 1, 450, 3, "👑"),
        b("boss-frost", "Winter Ended", "Defeat the boss of Frosthold.", "Frosthold Abyss", Kind.killBoss, null, 1, 450, 3, "👑"),
        b("boss-sunken", "Archives Sealed", "Defeat the boss of the Sunken Archives.", "The Sunken Archives", Kind.killBoss, null, 1, 500, 3, "👑"),
        b("boss-hollow", "Darkness Purged", "Defeat the boss of The Hollow.", "The Hollow", Kind.killBoss, null, 1, 500, 3, "👑"),
        b("boss-infernal", "Infernal Sealed", "Defeat the boss of The Infernal Descent.", "The Infernal Descent", Kind.killBoss, null, 1, 700, 5, "👑"),
        b("boss-abyssal", "The Deep Calmed", "Defeat the boss of The Abyssal Deep.", "The Abyssal Deep", Kind.killBoss, null, 1, 700, 5, "👑"),

        b("floor-5-any", "Halfway There", "Reach floor 5 in any dungeon without dying.", "Any dungeon", Kind.reachFloor, null, 5, 200, 1, "🗺️"),
        b("floor-8-any", "The Long Road", "Reach floor 8 in any dungeon without dying.", "Any dungeon", Kind.reachFloor, null, 8, 350, 2, "🗺️"),
        b("floor-10-any", "Full Clear", "Reach floor 10 in any dungeon without dying.", "Any dungeon", Kind.reachFloor, null, 10, 500, 3, "🗺️"),

        b("kills-10-any", "Blood and Gold", "Defeat 10 enemies in a single run.", "Any dungeon", Kind.killCount, null, 10, 150, 1, "⚔️"),
        b("kills-20-any", "Relentless", "Defeat 20 enemies in a single run.", "Any dungeon", Kind.killCount, null, 20, 250, 2, "⚔️"),
        b("kills-30-any", "Slaughter", "Defeat 30 enemies in a single run.", "Any dungeon", Kind.killCount, null, 30, 400, 3, "⚔️"),
    )

    fun bounty(id: String): Bounty? = all.firstOrNull { it.id == id }

    const val refreshesPerDay = 5

    /** new Date().toDateString(), e.g. "Wed Oct 28 2026", the web version's day key. */
    fun dayKey(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String =
        DateTimeFormatter.ofPattern("EEE MMM dd yyyy", Locale.US).format(Instant.ofEpochMilli(now).atZone(zone))

    // MARK: Saved data

    private const val key = "dd_bounty_data"

    private fun load(store: GameStore): MutableMap<String, JsonElement> = CoinShop.readObject(store, key).toMutableMap()
    private fun save(o: Map<String, JsonElement>, store: GameStore) = store.setItem(key, JsonObject(o).toString())
    private fun strings(v: JsonElement?) = (v as? JsonArray)?.mapNotNull { it.asString() } ?: emptyList()
    private fun array(l: List<String>) = JsonArray(l.map { JsonPrimitive(it) })
    private fun int(v: JsonElement?): Int? = v.asNumber()?.toInt()
    private fun activeId(d: Map<String, JsonElement>): String? = (d["activeBounty"] as? JsonObject)?.get("id").asString()

    /** The active bounty: the web version saved the whole template; its id is enough. */
    fun active(store: GameStore): Bounty? = activeId(load(store))?.let { bounty(it) }

    fun progress(store: GameStore): Int = int(load(store)["bountyProgress"]) ?: 0

    /** getBountyRefreshes */
    fun refreshesLeft(store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Int {
        val d = load(store)
        if (d["refreshDate"].asString() != dayKey(now, zone)) return refreshesPerDay
        return int(d["refreshesLeft"]) ?: refreshesPerDay
    }

    /** generateBounties: three not active and not already done (all of them again once fewer than three are left). */
    internal fun generate(d: Map<String, JsonElement>, dice: Dice): List<String> {
        val activeID = activeId(d)
        val done = strings(d["completedBounties"]).toSet()
        var pool = all.filter { it.id != activeID && it.id !in done }.toMutableList()
        if (pool.size < 3) pool = all.toMutableList()
        val picked = mutableListOf<String>()
        while (picked.size < 3 && pool.isNotEmpty()) picked += pool.removeAt(dice.roll(0..pool.size - 1)).id
        return picked
    }

    /** renderBountyBoard: today's three, made fresh each day. */
    fun today(store: GameStore, dice: Dice, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<Bounty> {
        val d = load(store)
        val day = dayKey(now, zone)
        if (d["bountyDate"].asString() != day || d["todayBounties"] == null) {
            d["todayBounties"] = array(generate(d, dice))
            d["bountyDate"] = JsonPrimitive(day)
            save(d, store)
        }
        return strings(d["todayBounties"]).mapNotNull { bounty(it) }
    }

    /** refreshBounties */
    fun refresh(store: GameStore, dice: Dice, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val left = refreshesLeft(store, now, zone)
        if (left <= 0) return false
        val d = load(store)
        d["refreshDate"] = JsonPrimitive(dayKey(now, zone))
        d["refreshesLeft"] = numJson((left - 1).toDouble())
        d["todayBounties"] = array(generate(d, dice))
        d["bountyDate"] = JsonPrimitive(dayKey(now, zone))
        save(d, store)
        return true
    }

    /** registerBounty */
    fun register(id: String, store: GameStore): Bounty? {
        val b = bounty(id) ?: return null
        if (active(store) != null) return null
        val d = load(store)
        d["activeBounty"] = JsonObject(mapOf(
            "id" to JsonPrimitive(b.id), "title" to JsonPrimitive(b.title), "desc" to JsonPrimitive(b.desc),
            "dungeon" to JsonPrimitive(b.dungeon), "type" to JsonPrimitive(b.kind.id),
            "target" to (b.target?.let { JsonPrimitive(it) } ?: JsonNull),
            "count" to numJson(b.count.toDouble()), "gold" to numJson(b.gold.toDouble()),
            "trophies" to numJson(b.trophies.toDouble()), "icon" to JsonPrimitive(b.icon),
        ))
        d["bountyProgress"] = numJson(0.0)
        d["bountyRunKills"] = numJson(0.0)
        save(d, store)
        return b
    }

    /** abandonBounty */
    fun abandon(store: GameStore) {
        val d = load(store)
        d["activeBounty"] = JsonNull
        d["bountyProgress"] = numJson(0.0)
        save(d, store)
    }

    // MARK: Progress

    sealed class Event {
        /** A new run began: "in a single run" counts start again. */
        data object RunStarted : Event()
        data class Kill(val name: String, val elite: Boolean, val boss: Boolean, val dungeon: String) : Event()
        data class Floor(val n: Int, val dungeon: String, val diedThisRun: Boolean) : Event()
    }

    /** updateBountyProgress. Returns the bounty when this finished it; the caller pays it with [complete]. */
    fun record(e: Event, store: GameStore): Bounty? {
        val b = active(store) ?: return null
        val d = load(store)
        var p = int(d["bountyProgress"]) ?: 0
        val before = p
        fun here(dungeon: String) = b.anyDungeon || dungeon == b.dungeon
        when (e) {
            Event.RunStarted -> if (b.kind == Kind.killCount) p = 0
            is Event.Kill -> when (b.kind) {
                Kind.killCount -> p += 1
                Kind.killType -> if (here(e.dungeon) && b.target != null && e.name.lowercase().contains(b.target.lowercase())) p += 1
                Kind.killElite -> if (e.elite && here(e.dungeon)) p += 1
                Kind.killBoss -> if (e.boss && here(e.dungeon)) p += 1
                Kind.reachFloor -> {}
            }
            is Event.Floor -> if (b.kind == Kind.reachFloor && e.n >= b.count && !e.diedThisRun && here(e.dungeon)) p = b.count
        }
        if (p == before) return null
        d["bountyProgress"] = numJson(p.toDouble())
        save(d, store)
        return if (p >= b.count) b else null
    }

    /** completeBounty: gold and trophies, and it won't be offered again until the list runs short. */
    fun complete(b: Bounty, store: GameStore, wallet: Wallet) {
        wallet.addGold(b.gold)
        store.setItem("dd_trophies", ((jsParseInt(store.getItem("dd_trophies")) ?: 0) + b.trophies).toString())
        val d = load(store)
        d["completedBounties"] = array(strings(d["completedBounties"]) + b.id)
        d["activeBounty"] = JsonNull
        d["bountyProgress"] = numJson(0.0)
        d["bountyComplete"] = JsonPrimitive(false)
        save(d, store)
    }

    /** The dungeon banner (updateDungeonBountyBanner). */
    fun banner(store: GameStore): String? {
        val b = active(store) ?: return null
        return "📋 ${b.title}: ${progress(store)}/${b.count} ${b.progressLabel}"
    }
}
