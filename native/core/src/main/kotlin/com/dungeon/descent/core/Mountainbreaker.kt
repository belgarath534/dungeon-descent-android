package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * 12.2 (Mountainbreaker.swift): the Mine's legendary warhammer. Quake every
 * 3rd hit; Stone Memory +1 damage a 25 kills, up to +10. Forging comes with
 * the Mine and the saved items.
 */
object Mountainbreaker {
    const val id = "mountainbreaker"
    const val shardsNeeded = 5
    const val storeKey = "swift_heartstones"
    const val forgedKey = "swift_mountainbreaker_forged"
    const val maxMemory = 10
    const val killsPerPoint = 25
    const val recoveredLevel = 21

    val weapon: Item
        get() = Item(id = id, name = "Mountainbreaker", icon = "🔨", type = "weapon",
            desc = "A warhammer forged from the heart of the mountain. Every third hit is a Quake: double damage, and the enemy loses its next turn. It remembers every kill: +1 damage for every 25, up to +10.",
            atkBase = listOf(17, 25), weaponType = "hammer", extra = mapOf("legendary" to JsonPrimitive(true)))

    fun isIt(i: Item?) = i?.id == id

    fun shards(store: GameStore) = store.getItem(storeKey)?.toIntOrNull() ?: 0

    fun addShards(n: Int, store: GameStore) { if (n > 0) store.setItem(storeKey, (shards(store) + n).toString()) }

    fun forged(store: GameStore) = store.getItem(forgedKey) == "1"

    /** A lost Mountainbreaker, as it comes back: level 21 and full Stone Memory. */
    val recovered: Item
        get() = weapon.copy(level = recoveredLevel).let { it.copy(extra = it.extra + ("stoneKills" to JsonPrimitive((maxMemory * killsPerPoint).toDouble()))) }

    fun memory(w: Item?): Int {
        if (w == null || !isIt(w)) return 0
        val k = w.extra["stoneKills"].asNumber() ?: return 0
        return minOf(maxMemory, k.toInt() / killsPerPoint)
    }

    /** Every hit: Stone Memory, and the Quake on every 3rd. */
    fun onHit(run: Run, dmg: Int, log: MutableList<String>): Int {
        if (!isIt(run.equippedWeapon) || dmg <= 0) return dmg
        var d = dmg + memory(run.equippedWeapon)
        val n = (run.fight.quakeHits ?: 0) + 1
        run.fight.quakeHits = n
        if (n % 3 == 0) {
            d *= 2
            run.enemy?.let { it.stunTurns = maxOf(it.stunTurns, 1) }
            for (f in run.foes) f.stunTurns = maxOf(f.stunTurns, 1)
            log += "🔨 QUAKE! The ground splits. Double damage, and " + if (run.foes.isEmpty()) "the enemy loses its next turn." else "every enemy loses its next turn."
        }
        return d
    }

    /** A kill with it: Stone Memory grows. */
    fun onKill(run: Run, log: MutableList<String>) {
        val w = run.equippedWeapon ?: return
        if (!isIt(w)) return
        val before = memory(w)
        val k = w.extra["stoneKills"].asNumber() ?: 0.0
        val grown = w.copy(extra = w.extra + ("stoneKills" to JsonPrimitive(k + 1)))
        run.equippedWeapon = grown
        val after = memory(grown)
        if (after > before) log += "🔨 The Mountainbreaker remembers. Stone Memory +$after damage."
    }
}
