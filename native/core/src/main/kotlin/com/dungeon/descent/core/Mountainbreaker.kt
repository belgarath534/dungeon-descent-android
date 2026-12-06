package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * 12.2 (Mountainbreaker.swift): the Mine's legendary warhammer. Quake every
 * 3rd hit; Stone Memory +1 damage a 25 kills, up to +10. Forged from five
 * Heartstone Shards at the Blacksmith.
 */
object Mountainbreaker {
    const val id = "mountainbreaker"
    const val shardsNeeded = 5
    const val storeKey = "swift_heartstones"
    const val forgedKey = "swift_mountainbreaker_forged"
    const val maxMemory = 10
    const val killsPerPoint = 25
    const val recoveredLevel = 21

    /** A Heartstone Shard, as the Mine digs one up. */
    val shard get() = Mine.shard

    val weapon: Item
        get() = Item(id = id, name = "Mountainbreaker", icon = "🔨", type = "weapon",
            desc = "A warhammer forged from the heart of the mountain. Every third hit is a Quake: double damage, and the enemy loses its next turn. It remembers every kill: +1 damage for every 25, up to +10.",
            atkBase = listOf(17, 25), weaponType = "hammer", extra = mapOf("legendary" to JsonPrimitive(true)))

    fun isIt(i: Item?) = i?.id == id

    fun shards(store: GameStore) = store.getItem(storeKey)?.toIntOrNull() ?: 0

    fun addShards(n: Int, store: GameStore) { if (n > 0) store.setItem(storeKey, (shards(store) + n).toString()) }

    fun forged(store: GameStore) = store.getItem(forgedKey) == "1"

    /**
     * Forges it, once: into your saved items from the menu, or into the bag
     * you're carrying in a run ([bag]), which the run saves. Returns whether it worked, and the line to read.
     */
    fun forge(store: GameStore, bag: MutableList<Item>? = null): Pair<Boolean, String> {
        if (forged(store)) return false to "You already forged the Mountainbreaker. There is only one."
        val have = shards(store)
        if (have < shardsNeeded) {
            return false to "The Blacksmith needs $shardsNeeded Heartstone Shards. You have $have. Mine bosses from depth 100 drop them, and below depth 50 you can dig them up."
        }
        store.setItem(storeKey, (have - shardsNeeded).toString())
        store.setItem(forgedKey, "1")
        if (bag != null) bag.add(weapon) else GlobalInventory(store).add(weapon)
        return true to "🔨 The Blacksmith works through the night. The shards glow, melt and ring like a bell. The Mountainbreaker is yours. Equip it from your items."
    }

    /** 12.2.1: forged, but in neither the saved items nor the saved gear. [alsoCarried]: a run in progress has it. */
    fun isLost(store: GameStore, alsoCarried: Boolean = false) = forged(store) && !alsoCarried && !GlobalInventory(store).has(weapon.name)

    /** Gives a lost Mountainbreaker back, into the saved items. */
    fun recover(store: GameStore): Pair<Boolean, String> {
        if (!isLost(store)) {
            return false to (if (forged(store)) "Your Mountainbreaker is safe in your items." else "You haven't forged the Mountainbreaker yet.")
        }
        GlobalInventory(store).add(recovered)
        return true to "🔨 The Blacksmith finds your Mountainbreaker behind the anvil, sorry for the trouble. It's back in your items at level $recoveredLevel, and it remembers everything: Stone Memory is full, +$maxMemory damage. Equip it from your items."
    }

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
