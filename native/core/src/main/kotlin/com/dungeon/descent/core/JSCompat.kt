package com.dungeon.descent.core

import kotlin.math.floor

// Small helpers that reproduce JavaScript's exact behavior, so numbers on
// Android come out identical to the iPhone and web versions (JSCompat.swift).

/** JavaScript `Math.round`: halves round toward +infinity (-2.5 → -2, 2.5 → 3). */
fun jsRound(x: Double): Int {
    // 12.7: NaN comes out as 0 (Kotlin's toInt already clamps the rest).
    val v = floor(x + 0.5)
    return if (v.isNaN()) 0 else v.toInt()
}

/** JavaScript `parseInt(s)`: an optional sign and leading digits ("12abc" → 12), or null for NaN. */
fun jsParseInt(s: String?): Int? {
    if (s == null) return null
    var rest = s.trimStart()
    var sign = 1
    if (rest.startsWith("-") || rest.startsWith("+")) {
        if (rest[0] == '-') sign = -1
        rest = rest.substring(1)
    }
    val digits = rest.takeWhile { it in '0'..'9' }
    return digits.toIntOrNull()?.let { sign * it }
}
