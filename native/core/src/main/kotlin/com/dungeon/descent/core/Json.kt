package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

// JSON helpers: the Kotlin side of JSONValue.swift. Saves and game data stay
// in the web version's JSON shape, and fields not ported yet are carried along
// untouched, so loading and re-saving never drops anything.

fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
fun JsonObject.num(k: String): Double? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
fun JsonObject.int(k: String): Int? = num(k)?.toInt()
fun JsonObject.bool(k: String): Boolean? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
fun JsonObject.ints(k: String): List<Int>? = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull?.toInt() }

fun JsonElement?.asNumber(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
fun JsonElement?.asString(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** A flag the web data writes as true or as a non-zero number (Enemy.flag). */
fun JsonElement?.isTruthy(): Boolean {
    val p = this as? JsonPrimitive ?: return false
    if (p.isString) return false
    p.booleanOrNull?.let { return it }
    return (p.doubleOrNull ?: 0.0) != 0.0
}

fun json(v: Int) = JsonPrimitive(v)
fun json(v: Double) = JsonPrimitive(v)
fun json(v: Boolean) = JsonPrimitive(v)
fun json(v: String) = JsonPrimitive(v)
val jsonNull: JsonElement = JsonNull

/** A JSON range like [5, 8] as 5..8 (one number n as n..n). */
fun rangeOf(e: JsonElement?, default: IntRange = 0..0): IntRange {
    val a = (e as? JsonArray)?.mapNotNull { it.asNumber()?.toInt() }
    if (a != null && a.isNotEmpty()) return a.first()..maxOf(a.first(), a.last())
    val n = e.asNumber()?.toInt() ?: return default
    return n..n
}
