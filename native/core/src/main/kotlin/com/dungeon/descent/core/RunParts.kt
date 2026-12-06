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

/** The Daily Descent (DailyDescent.swift). Only its date key so far. */
object DailyDescent {
    /** "2026-12-6": the web's date key, in local time. [now] is milliseconds since 1970. */
    fun key(now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val d = java.time.Instant.ofEpochMilli(now).atZone(zone)
        return "${d.year}-${d.monthValue}-${d.dayOfMonth}"
    }
}


