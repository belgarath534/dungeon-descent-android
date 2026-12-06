package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.ZoneId

/**
 * The Daily Challenge (DailyChallenge.swift): one of seven modifiers a day,
 * opted into from the Quests screen. complete() comes with the Spire's coins.
 */
object DailyChallenge {
    data class Day(val id: String, val name: String, val desc: String, val effect: String, val warning: String)

    val all = listOf(
        Day("dc-iron", "Iron Day", "All enemies have 50% more HP.", "ironDay", "WARNING: All enemies have 50% more HP."),
        Day("dc-glass", "Glass Cannon", "Deal double damage but start with half HP.", "glassCannon", "WARNING: You start with half your maximum HP."),
        Day("dc-cursed", "Cursed Day", "Potions cannot be used in combat.", "cursedDay", "WARNING: Potions cannot be used during combat."),
        Day("dc-blessed", "Blessed Day", "Start with 3 potions and 30 extra gold.", "blessedDay", "BONUS: Start with 3 potions and 30 extra gold."),
        Day("dc-nightmare", "Nightmare Day", "Nightmare enemies invade all floors.", "nightmareDay", "WARNING: Nightmare enemies invade all dungeon floors."),
        Day("dc-speed", "Speed Run", "Enemies give double XP but hit 25% harder.", "speedRun", "MIXED: Double XP gain but enemies hit 25% harder."),
        Day("dc-horde", "Horde Day", "Combat chance increased to 70% on all floors.", "hordeDay", "WARNING: Combat encounter chance increased to 70%."),
    )

    /** Today's challenge, by the web version's formula. [now] is milliseconds since 1970. */
    fun today(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Day {
        val d = Instant.ofEpochMilli(now).atZone(zone)
        return all[(d.year * 365 + (d.monthValue - 1) * 31 + d.dayOfMonth) % all.size]
    }

    private fun obj(key: String, store: GameStore): JsonObject =
        store.getItem(key)?.let { runCatching { GameJson.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: JsonObject(emptyMap())

    private fun put(key: String, v: JsonElement, store: GameStore) = store.setItem(key, v.toString())

    fun isRegistered(store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val o = obj("dd_dc_reg", store)
        return o["date"] == JsonPrimitive(DailyDescent.key(now, zone)) && o["registered"] == JsonPrimitive(true)
    }

    fun isCompleted(store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) =
        obj("dd_dc", store)["completedDate"] == JsonPrimitive(DailyDescent.key(now, zone))

    fun register(store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) =
        put("dd_dc_reg", JsonObject(mapOf("date" to JsonPrimitive(DailyDescent.key(now, zone)), "registered" to JsonPrimitive(true),
            "challengeId" to JsonPrimitive(today(now, zone).id))), store)

    fun decline(store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) =
        put("dd_dc_reg", JsonObject(mapOf("date" to JsonPrimitive(DailyDescent.key(now, zone)), "registered" to JsonPrimitive(false),
            "challengeId" to JsonPrimitive(""))), store)

    data class Past(val date: String, val name: String, val completed: Boolean)

    /** The last 30 challenges, oldest first. */
    fun history(store: GameStore): List<Past> {
        val a = store.getItem("dd_dc_history")?.let { runCatching { GameJson.parseToJsonElement(it) as? JsonArray }.getOrNull() } ?: return emptyList()
        return a.mapNotNull { v ->
            val o = v as? JsonObject ?: return@mapNotNull null
            val name = o["name"].asString() ?: return@mapNotNull null
            Past(o["date"].asString() ?: "", name, o["completed"] == JsonPrimitive(true))
        }
    }

    /** Turns today's challenge on for a new run, if you registered for it. Returns a line for the run log. */
    fun start(run: Run, store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String? {
        if (!isRegistered(store, now, zone)) { run.dailyChallenge = null; return null }
        val dc = today(now, zone)
        run.dailyChallenge = dc.effect
        when (dc.effect) {
            "glassCannon" -> { run.hp = maxOf(1, run.maxHp / 2); run.maxHp = run.hp }
            "blessedDay" -> {
                run.gold += 30
                wallet.addGold(30)
                repeat(3) { run.inventory.add(Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "Restores 40 HP.", heal = 40)) }
            }
        }
        return "⚡ Daily Challenge: ${dc.name}. ${dc.desc} Clear the dungeon for 1 Mystery Coin."
    }

    /** A dungeon cleared while registered: 1 Mystery Coin, once a day. Returns the challenge it completed. */
    fun complete(run: Run, store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Day? {
        if (run.dailyChallenge == null || !isRegistered(store, now, zone) || isCompleted(store, now, zone)) return null
        val key = DailyDescent.key(now, zone)
        val dc = today(now, zone)
        put("dd_dc", JsonObject(mapOf("completedDate" to JsonPrimitive(key))), store)
        Spire.addCoins(1, store)
        val list = history(store).map {
            JsonObject(mapOf("date" to JsonPrimitive(it.date), "name" to JsonPrimitive(it.name), "completed" to JsonPrimitive(it.completed)))
        } + JsonObject(mapOf("date" to JsonPrimitive(key), "name" to JsonPrimitive(dc.name), "completed" to JsonPrimitive(true)))
        put("dd_dc_history", JsonArray(list.takeLast(30)), store)
        return dc
    }

    fun on(run: Run, effect: String) = run.dailyChallenge == effect

    /** Iron Day: enemies have 50% more HP. */
    fun shape(e: Enemy, run: Run) {
        if (!on(run, "ironDay")) return
        e.hp = jsRound(e.hp * 1.5)
        e.maxHp = e.hp
    }

    fun attackMult(run: Run) = if (on(run, "glassCannon")) 2.0 else 1.0
    fun xpMult(run: Run) = if (on(run, "speedRun")) 2.0 else 1.0
    fun enemyMult(run: Run) = if (on(run, "speedRun")) 1.25 else 1.0
    fun blocksPotions(run: Run) = on(run, "cursedDay") && run.inCombat
    fun combatBonus(run: Run) = if (on(run, "hordeDay")) 0.70 - Rooms.combatChance(run.difficulty) else 0.0

    /** Nightmare Day: 30% of fights are a Nightmare enemy (tier 1 or 2), its HP grown by floor. */
    fun nightmareEnemy(run: Run, dice: Dice): Enemy? {
        if (!on(run, "nightmareDay")) return null
        val n = GameContent.shared.nightmareEnemies ?: return null
        if (!dice.chance(0.30)) return null
        val pool = n.t1 + n.t2
        if (pool.isEmpty()) return null
        val t = pool[dice.roll(0..pool.size - 1)]
        val hp = jsRound(t.hp * (1 + (run.floor - 1) * 0.09))
        val e = Enemy(name = t.name, icon = t.icon, hp = hp, maxHp = hp, atk = t.atk, gold = t.gold)
        e.mechanics = t.mechanics
        e.desc = t.mechanics["ability"].asString() ?: t.desc
        return e
    }
}
