package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonPrimitive

/**
 * THE MEDUSA ARC (Medusa.swift, The Hollow): a rare fight with a gaze that
 * turns you to stone. Spared, she guards you until you find her father.
 */
object Medusa {
    @Serializable
    data class Arc(var met: Boolean = false, var joined: Boolean = false, var fatherFound: Boolean = false)

    const val hollow = "The Hollow"

    /** Medusa from floor 4 (10%, once a run), or Lord Phorcys from floor 6 (8%) if she hasn't been met. */
    fun encounter(run: Run, dice: Dice): Enemy? {
        if (run.dungeon != hollow) return null
        if (!run.medusa.met && run.floor >= 4 && (run.devMedusa || dice.chance(0.10))) {
            val hp = 65 + run.floor * 4
            val e = Enemy("Medusa", "🐍", hp, hp, 10..18, 20..35)
            e.desc = "Her gaze can petrify you."
            e.setMechanic("medusa", JsonPrimitive(true))
            return e
        }
        if (!run.medusa.met && !run.medusa.fatherFound && run.floor >= 6 && dice.chance(0.08)) {
            val hp = 90 + run.floor * 5
            val e = Enemy("Lord Phorcys", "👴", hp, hp, 14..24, 25..45)
            e.isElite = true
            e.desc = "He has been searching for his daughter. He blames everyone he meets. He is strong — but broken."
            e.setMechanic("lordPhorcys", JsonPrimitive(true))
            return e
        }
        return null
    }

    fun isMedusa(e: Enemy) = e.flag("medusa")

    /** applyMedusaGaze: 35% of her turns; the third gaze turns you to stone. */
    fun gaze(run: Run, dice: Dice, log: MutableList<String>): Boolean {
        val e = run.enemy ?: return false
        if (!isMedusa(e) || !dice.chance(0.35)) return false
        val stacks = (e.number("gazeStacks") ?: 0.0).toInt() + 1
        e.setMechanic("gazeStacks", JsonPrimitive(stacks.toDouble()))
        when (stacks) {
            1 -> {
                run.fight.def -= 3; run.fight.gazeTurns = 2
                log.add("🐍 Medusa's Gaze! Partially petrified. Defense minus 3 for 2 turns.")
            }
            2 -> { run.frozen = true; log.add("🐍 Medusa's Gaze! Fully petrified — you lose your next turn!") }
            else -> { run.hp = 0; log.add("🐍 Turned to stone. The Hollow has a new statue.") }
        }
        return true
    }

    /** checkMedusaGazeDecay */
    fun tick(run: Run, log: MutableList<String>) {
        if (run.fight.gazeTurns <= 0) return
        run.fight.gazeTurns -= 1
        if (run.fight.gazeTurns == 0) { run.fight.def += 3; log.add("The petrification fades. Defense restored.") }
    }

    /** While she's with you, she blocks one attack a fight (Serpent Guard). */
    fun walksWithYou(run: Run) = run.medusa.joined && !run.medusa.fatherFound

    fun spare(run: Run): String {
        run.medusa.joined = true
        run.enemy = null
        run.inCombat = false
        return "🐍 You lower the shield. You close your eyes. You wait. The gaze never comes. She collapses — she is just a girl. She asks you to find her father, Lord Phorcys. She will fight alongside you until you find him: Serpent Guard blocks one attack every fight."
    }

    /** 60% a room while she's with you, 3% less for every reunion (down to 36%), back to 60% each month. */
    fun fatherChance(store: GameStore, nowMs: Double = System.currentTimeMillis().toDouble()): Double {
        val s = save(store)
        val last = s["lastReset"]
        if (last == null || last <= 0) { s["lastReset"] = nowMs; write(s, store); return 0.60 }
        if (nowMs - last >= 30 * 86_400_000.0) { s["reunions"] = 0.0; s["lastReset"] = nowMs; write(s, store); return 0.60 }
        return maxOf(0.36, 0.60 - (s["reunions"] ?: 0.0) * 0.03)
    }

    fun reunion(run: Run, store: GameStore): String {
        run.medusa.fatherFound = true
        run.gold += 50
        val s = save(store)
        s["reunions"] = (s["reunions"] ?: 0.0) + 1
        if ((s["lastReset"] ?: 0.0) == 0.0) s["lastReset"] = System.currentTimeMillis().toDouble()
        write(s, store)
        return "🐍 A figure appears at the end of the hall. An old man. He sees Medusa. His face changes. Lord Phorcys — her father. He has been searching the Hollow for years. She runs to him. He catches her. The Hollow goes quiet for a moment. \"Thank you,\" he says, and presses 50 gold into your hand. \"Take it. Please.\""
    }

    private val mapSer = MapSerializer(String.serializer(), Double.serializer())
    private fun save(store: GameStore): MutableMap<String, Double> =
        store.getItem("dd_medusa")?.let { runCatching { GameJson.decodeFromString(mapSer, it).toMutableMap() }.getOrNull() } ?: mutableMapOf()
    private fun write(s: Map<String, Double>, store: GameStore) = store.setItem("dd_medusa", GameJson.encodeToString(mapSer, s))
}
