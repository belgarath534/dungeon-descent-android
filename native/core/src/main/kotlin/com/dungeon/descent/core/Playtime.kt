package com.dungeon.descent.core

/** Total time with the game open, kept in "dd_total_playtime" (milliseconds). */
object Playtime {
    internal const val key = "dd_total_playtime"

    fun stored(store: GameStore): Double = store.getItem(key)?.toDoubleOrNull() ?: 0.0

    /** Adds a stretch of play (seconds). */
    fun add(seconds: Double, store: GameStore) {
        if (seconds <= 0 || seconds >= 24 * 3600) return
        store.setItem(key, (stored(store) + seconds * 1000).toLong().toString())
    }

    /** formatPlaytime: "3h 12m 5s", "12m 5s", "5s". */
    fun format(ms: Double): String {
        val total = (ms / 1000).toInt()
        val h = total / 3600; val m = total % 3600 / 60; val s = total % 60
        return if (h > 0) "${h}h ${m}m ${s}s" else if (m > 0) "${m}m ${s}s" else "${s}s"
    }

    /** Read aloud: "3 hours 12 minutes". */
    fun spoken(ms: Double): String {
        val total = (ms / 1000).toInt()
        val h = total / 3600; val m = total % 3600 / 60
        fun pl(n: Int) = if (n == 1) "" else "s"
        return if (h > 0) "$h hour${pl(h)} $m minute${pl(m)}" else if (m > 0) "$m minute${pl(m)}" else "less than a minute"
    }
}
