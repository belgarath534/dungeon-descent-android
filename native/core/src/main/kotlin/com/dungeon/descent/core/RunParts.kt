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

/** HOME (Home.swift). Only the minion list so far. */
object Home {
    const val maxMinions = 8

    /** The key a Home skill upgrade is saved under. */
    fun skillKey(cls: String, name: String) = "${cls}_$name".replace(" ", "_")

    private val minionList = kotlinx.serialization.builtins.ListSerializer(Minion.serializer())

    fun minions(store: GameStore): List<Minion> =
        store.getItem("dd_minions")?.let { runCatching { GameJson.decodeFromString(minionList, it) }.getOrNull() } ?: emptyList()

    fun saveMinions(m: List<Minion>, store: GameStore) = store.setItem("dd_minions", GameJson.encodeToString(minionList, m))

    fun activeMinion(store: GameStore): Minion? { val id = store.getItem("dd_active_minion") ?: return null; return minions(store).firstOrNull { it.id == id } }
}

/** The Daily Descent (DailyDescent.swift). Only its date key so far. */
object DailyDescent {
    /** "2026-12-6": the web's date key, in local time. [now] is milliseconds since 1970. */
    fun key(now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val d = java.time.Instant.ofEpochMilli(now).atZone(zone)
        return "${d.year}-${d.monthValue}-${d.dayOfMonth}"
    }
}


