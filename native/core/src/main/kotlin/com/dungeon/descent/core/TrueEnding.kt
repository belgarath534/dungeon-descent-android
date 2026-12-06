package com.dungeon.descent.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/**
 * The True Ending (TrueEnding.swift): clear all eight main dungeons
 * ("dd_cleared_dungeons") and, once ("dd_true_ending_seen"), the dungeon names you its master.
 */
object TrueEnding {
    val dungeons = listOf("Crypt of Malachar", "The Ashbound Wastes", "Frosthold Abyss", "The Sunken Archives",
        "The Hollow", "The Whispering Forest", "The Infernal Descent", "The Abyssal Deep")

    /** Each line and when it appears, in seconds. */
    val lines: List<Pair<String, Double>> = listOf(
        "They said the depths could not be conquered." to 0.5,
        "That the darkness was eternal." to 2.0,
        "That no soul could survive what lay beneath." to 3.5,
        "They were wrong." to 5.5,
        "You descended into eight cursed dungeons." to 7.5,
        "You faced the undead, the scorched, the frozen, the drowned," to 9.0,
        "the hollow, the whispered, the infernal, and the abyssal." to 10.5,
        "You faced every nightmare the dungeon could throw at you." to 12.0,
        "And you are still standing." to 14.0,
    )
    const val TITLE_AT = 16.0
    const val TITLE = "DUNGEON MASTER"
    const val SUBTITLE = "The dungeon has a master now. And it is you."

    private val strings = ListSerializer(String.serializer())

    fun cleared(store: GameStore): List<String> =
        store.getItem("dd_cleared_dungeons")?.let { runCatching { GameJson.decodeFromString(strings, it) }.getOrNull() } ?: emptyList()

    /** A dungeon was cleared. True when the ending should play now. */
    fun record(dungeon: String, store: GameStore): Boolean {
        var c = cleared(store)
        if (dungeon !in c) {
            c = c + dungeon
            store.setItem("dd_cleared_dungeons", GameJson.encodeToString(strings, c))
        }
        return dungeons.all { it in c } && store.getItem("dd_true_ending_seen") == null
    }

    fun markSeen(store: GameStore) = store.setItem("dd_true_ending_seen", "1")

    /** Developer Tools: let it play again on the next clear. */
    fun reset(store: GameStore) = store.removeItem("dd_true_ending_seen")
}
