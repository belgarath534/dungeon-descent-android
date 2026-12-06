package com.dungeon.descent.core

import kotlinx.serialization.Serializable

// The state types a run carries. Each one's game logic is ported with its own
// Swift file; until then the type sits here with its fields.

/** A captured enemy fighting beside you (Home.swift). */
@Serializable
data class Minion(val id: String, val name: String, val icon: String, val atk: Int, val tier: String, val capturedOn: Double)

/** HUNTER MODE (Hunter.swift). */
object Hunter {
    @Serializable
    data class State(
        /** Rooms behind you. */
        var dist: Int = 10,
        /** 2 from floor 2: it found your trail and moves faster. */
        var phase: Int = 1,
        /** Turns taken, for phase 2's extra step every third turn. */
        var turns: Int = 0,
    )
}

/** ALCHEMY (Alchemy.swift): potion effects that last beyond one fight. */
object Alchemy {
    @Serializable
    data class Brews(
        var burnNext: Boolean = false, var stunNext: Boolean = false,
        var dodge: Double = 0.0, var dodgeTurns: Int = 0, var mirror: Boolean = false,
        var phantomTurns: Int = 0, var gravityTurns: Int = 0,
        var leech: Double = 0.0, var leechTurns: Int = 0, var rageTurns: Int = 0, var fogTurns: Int = 0,
        var timeStop: Int = 0, var corrDamage: Int = 0, var corrTurns: Int = 0,
    )
}

/** 12.5 PLAYER GRAVES (Graves.swift). */
object Graves {
    /** One fallen hero from the Obituary. */
    @Serializable
    data class Grave(val id: String, val name: String, val cls: String, val dungeon: String, val killedBy: String, val floor: Int)

    /** A gift left at a grave: gold, Mystery Coins or an item. */
    @Serializable
    data class Gift(val graveId: String, val from: String, var gold: Int = 0, var coins: Int = 0, var item: Item? = null)
}

/** HOME (Home.swift). Only the minion list so far. */
object Home {
    const val maxMinions = 8

    private val minionList = kotlinx.serialization.builtins.ListSerializer(Minion.serializer())

    fun minions(store: GameStore): List<Minion> =
        store.getItem("dd_minions")?.let { runCatching { GameJson.decodeFromString(minionList, it) }.getOrNull() } ?: emptyList()

    fun saveMinions(m: List<Minion>, store: GameStore) = store.setItem("dd_minions", GameJson.encodeToString(minionList, m))

    fun activeMinion(store: GameStore): Minion? { val id = store.getItem("dd_active_minion") ?: return null; return minions(store).firstOrNull { it.id == id } }
}

/** The seasonal shops' combat items (SeasonalItems.swift). The list so far; using them comes with items in fights. */
object SeasonalItems {
    private fun make(id: String, name: String, icon: String, type: String, desc: String) =
        Item(name = name, icon = icon, type = type, desc = desc, extra = mapOf("seasonal" to kotlinx.serialization.json.JsonPrimitive(id)))

    val all: Map<String, Item> = mapOf(
        "liberty-firework" to make("liberty-firework", "Mega Firework", "🎆", "consumable", "Use in combat: deals 80 damage plus 5 per level."),
        "liberty-cannon" to make("liberty-cannon", "Patriot Cannon", "💣", "consumable", "Use in combat: instantly defeats any non-boss enemy."),
        "liberty-potion" to make("liberty-potion", "Freedom Potion", "🔵", "potion", "Heals 100 HP and grants immunity to debuffs for 3 turns."),
        "stpat-stout" to make("stpat-stout", "Irish Stout", "🍺", "potion", "Heals 50 HP but reduces your ATK by 3 for 2 turns."),
        "stpat-charm" to make("stpat-charm", "Leprechaun's Charm", "🧝", "consumable", "Your next attack is guaranteed to critically hit."),
        "stpat-rainbow" to make("stpat-rainbow", "Rainbow Shield", "🌈", "consumable", "Use in combat: absorbs the next 40 damage taken."),
        "val-love-potion" to make("val-love-potion", "Love Potion", "💘", "consumable", "Use in combat: charms a non-boss enemy to fight for you for 2 turns, then it turns on you."),
        "val-rose" to make("val-rose", "Enchanted Rose", "🌹", "consumable", "+8 ATK for 4 turns. Beautiful and dangerous."),
        "val-cupid-arrow" to make("val-cupid-arrow", "Cupid's Arrow", "🏹", "consumable", "Guaranteed critical hit on your next attack."),
        "val-heart-shield" to make("val-heart-shield", "Heart Shield", "💗", "consumable", "Use in combat: absorbs the next 45 damage taken."),
    )

    fun id(item: Item): String? = item.extra["seasonal"].asString()
}

/** Room events (Encounters.swift). The types so far; the events come with the rooms. */
object Encounters {
    data class Event(val id: String, val title: String, val text: String, val choices: List<String>, val weight: Int, val dungeons: List<String>?)

    data class Outcome(
        var message: String,
        var enemy: Enemy? = null,
        var openShop: Boolean = false,
        var item: Item? = null,
        var gold: Int = 0,
        var playerDied: Boolean = false,
        /** An achievement stat to count (dd_ach_stats). */
        var stat: String? = null,
        /** A music track to play over the moment. */
        var music: String? = null,
        /** Nothing happened yet: the choice stays open. */
        var retry: Boolean = false,
        var spirit: String? = null,
        var voidFragment: Boolean = false,
        var skyFall: Boolean = false,
        var skyCarried: Boolean = false,
        var graveGift: Graves.Gift? = null,
    )
}

/** 12.5 THE ECHO CHAMBER (EchoChamber.swift). */
object EchoChamber {
    const val id = "echo-chamber"
    const val notes = 4
    const val rounds = 4
    const val maxMisses = 3
    const val listensPerRound = 2
    val noteNames = listOf("Low", "Middle low", "Middle high", "High")

    @Serializable
    data class Game(
        /** The whole song: each round plays the first `length` notes. */
        var pattern: List<Int>,
        var startLength: Int,
        var round: Int = 0,
        var entered: Int = 0,
        var misses: Int = 0,
        var listens: Int = 0,
    ) {
        val length get() = startLength + round
        val notes get() = pattern.take(length)
        val canListen get() = listens < listensPerRound
        val missesLeft get() = maxMisses - misses
    }
}

/** 12.1 COMMUNITY DUNGEONS (CommunityDungeons.swift). */
object CommunityDungeons {
    @Serializable
    data class Dungeon(
        val id: String, var name: String, var desc: String, var creator: String,
        /** The game dungeon it's built on. */
        var base: String,
        var enemies: List<String>,
        var boss: String? = null,
        var rule: String? = null,
        var music: String? = null,
        var likes: Int = 0, var plays: Int = 0, var clears: Int = 0,
        var createdAt: Double = 0.0, var approved: Boolean = true,
    ) {
        fun plural(n: Int, w: String) = "$n $w${if (n == 1) "" else "s"}"
        val summary get() = "$name, by $creator. Built on $base. ${plural(plays, "play")}, ${plural(clears, "clear")}, ${plural(likes, "like")}."
    }
}

/** THE SKY RUINS (SkyRuins.swift). */
object SkyRuins {
    const val name = "The Sky Ruins"
    fun inSky(run: Run) = run.dungeon == name

    @Serializable
    data class State(
        var poison: Int = 0, var poisonTurns: Int = 0, var gardenTurns: Int = 0, var gardenStage: Int = 0,
        /** "strangle", "sleep", "ivy" or "gust": your next action is lost. */
        var loseTurn: String? = null,
        var bleedTurns: Int = 0, var falls: Int = 0, var seedUsed: Boolean = false, var antidoteUsed: Boolean = false,
        var rootsBurnedEarly: Boolean = false, var stoneUsed: Boolean = false,
    )

    /** isSkyRuinsUnlocked: clearing The Shadow World shows the way up. */
    fun unlocked(store: GameStore): Boolean {
        if (store.getItem("dd_dev_mode") == "1" || store.getItem("dd_skyruins_unlocked") == "1") return true
        if (store.getItem("dd_cleared_dungeons")?.contains("The Shadow World") == true) {
            store.setItem("dd_skyruins_unlocked", "1"); return true
        }
        return false
    }
}

/** THE SHADOW WORLD (ShadowWorld.swift). */
object ShadowWorld {
    const val name = "The Shadow World"

    fun unlocked(store: GameStore): Boolean {
        if (store.getItem("dd_dev_mode") == "1" || store.getItem("dd_shadowworld_unlocked") == "1") return true
        if (store.getItem("dd_cleared_dungeons")?.contains("The Abyssal Deep") == true) {
            store.setItem("dd_shadowworld_unlocked", "1"); return true
        }
        return false
    }

    /** Void Cloth: defense equal to your Shadow Corruption. */
    fun armorDefense(run: Run) = if (run.equippedArmor?.name == "Void Cloth") run.shadowCorruption else 0
}

/** Rooms (Rooms.swift). */
object Rooms {
    @Serializable
    enum class Outcome { fight, loot, event }

    /** The chance a room is a fight, by difficulty. */
    fun combatChance(d: Difficulty) = when (d) {
        Difficulty.NIGHTMARE -> 0.60
        Difficulty.FORSAKEN -> 0.55
        Difficulty.CONDEMNED -> 0.48
        else -> 0.40
    }
}

/** The Daily Descent (DailyDescent.swift). Only its date key so far. */
object DailyDescent {
    /** "2026-12-6": the web's date key, in local time. [now] is milliseconds since 1970. */
    fun key(now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val d = java.time.Instant.ofEpochMilli(now).atZone(zone)
        return "${d.year}-${d.monthValue}-${d.dayOfMonth}"
    }
}


/** The Coin Shop (CoinShop.swift). Only the night check so far. */
object CoinShop {
    /** isNightTime: 8 PM to 8 AM. */
    fun isNight(hour: Int) = hour >= 20 || hour < 8
    fun isNightNow() = Festival.isNight() || isNight(java.time.LocalTime.now().hour)
}

/** Festivals (Festival.swift). Only the night check so far; the active event comes with Events. */
object Festival {
    /** The Longest Night: night all day. */
    fun isNight(event: String? = null) = event == "longestnight"
}
