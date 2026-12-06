package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

/**
 * The Independence Tournament (IndependenceTournament.swift, dd_july4_tourney):
 * during the Fourth of July event your first run sets a target; every kill
 * scores 25; reaching it is first place: 500 gold and 5 trophies, once a year.
 */
object IndependenceTournament {
    internal const val key = "dd_july4_tourney"

    @Serializable
    data class State(
        var active: Boolean = false,
        var score: Int = 0,
        var target: Int = 0,
        var completed: Boolean = false,
        var year: Int? = null,
    )

    fun state(store: GameStore): State =
        store.getItem(key)?.let { runCatching { GameJson.decodeFromString(State.serializer(), it) }.getOrNull() } ?: State()

    internal fun save(s: State, store: GameStore) = store.setItem(key, GameJson.encodeToString(State.serializer(), s))

    private fun year(now: Long, zone: ZoneId) = Instant.ofEpochMilli(now).atZone(zone).year

    /** At the start of a run. Returns the announcement when it starts. */
    fun start(level: Int, store: GameStore, dice: Dice, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String? {
        if (Events.active(now, zone) != "july4") return null
        val old = state(store)
        val y = year(now, zone)
        if (old.year == y && (old.active || old.completed)) return null
        val raw = 500 + maxOf(1, level) * 100 + dice.roll(0..499)
        val s = State(active = true, score = 0, target = jsRound(raw / 50.0) * 50, completed = false, year = y)
        save(s, store)
        return "🎆 Independence Tournament started. Your target score is ${s.target} points. Earn points by defeating enemies."
    }

    /** A kill: 25 points, and first place at the target. */
    fun kill(store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String? {
        val s = state(store)
        if (!s.active || s.year != year(now, zone) || Events.active(now, zone) != "july4") return null
        s.score += 25
        if (s.score < s.target) { save(s, store); return null }
        s.active = false
        s.completed = true
        save(s, store)
        wallet.addGold(500)
        store.setItem("dd_trophies", ((jsParseInt(store.getItem("dd_trophies")) ?: 0) + 5).toString())
        return "🏆 First place! You reached your target score of ${s.target}. 500 gold and 5 trophies awarded."
    }
}
