package com.dungeon.descent.core

import kotlinx.serialization.Serializable

// The state types a run carries. Each one's game logic is ported with its own
// Swift file; until then the type sits here with its fields.

/** The Daily Descent (DailyDescent.swift). Only its date key so far. */
object DailyDescent {
    /** "2026-12-6": the web's date key, in local time. [now] is milliseconds since 1970. */
    fun key(now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val d = java.time.Instant.ofEpochMilli(now).atZone(zone)
        return "${d.year}-${d.monthValue}-${d.dayOfMonth}"
    }
}


