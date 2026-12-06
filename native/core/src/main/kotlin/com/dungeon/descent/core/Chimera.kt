package com.dungeon.descent.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * THE CHIMERA (Chimera.swift): one beast of three parts, each attacking and
 * targeted on its own. 17% of fights from floor 5, and always on your first
 * visit to the Whispering Forest's floor 9.
 */
object Chimera {
    private fun part(name: String, icon: String, hp: Int, atk: IntRange, desc: String, extra: Map<String, JsonElement> = emptyMap()): Enemy {
        val e = Enemy(name, icon, hp, hp, atk, 0..0)
        e.desc = desc
        e.mechanics = extra + ("chimeraPart" to JsonPrimitive(true))
        return e
    }

    fun spawn(run: Run, store: GameStore, dice: Dice): List<Enemy>? {
        val forest = run.dungeon == WhisperingForest.name
        val first = forest && run.floor == 9 && store.getItem("dd_whisper_chimera_seen") == null
        if (!(first || (run.floor >= 5 && dice.chance(0.17)))) return null
        if (first) store.setItem("dd_whisper_chimera_seen", "1")
        val t = JsonPrimitive(true)
        if (forest) return listOf(
            part("The Corrupted Maw", "🌑", 80, 14..22, "Corrupts on every hit.", mapOf("chimeraCorrupt" to JsonPrimitive(15.0), "corrupted" to t)),
            part("The Thornbound", "🌿", 65, 10..18, "Reflects 25% damage back.", mapOf("reflectPct" to JsonPrimitive(0.25), "corrupted" to t)),
            part("The Hollow Shell", "💀", 50, 8..14, "A shell that should be empty.", mapOf("corrupted" to t)),
        )
        return listOf(
            part("Lion Head", "🦁", 45, 10..18, "Strikes with crushing force."),
            part("Goat Body", "🐐", 35, 6..12, "Regenerates 8 HP per turn.", mapOf("regenPerTurn" to JsonPrimitive(8.0))),
            part("Serpent Tail", "🐍", 25, 5..10, "Poisons you every turn.", mapOf("poisonsPlayer" to JsonPrimitive(8.0))),
        )
    }

    fun name(parts: List<Enemy>) = if (parts.firstOrNull()?.flag("corrupted") == true) "The Corrupted Chimera" else "The Chimera"

    fun isPart(e: Enemy) = e.flag("chimeraPart")

    /** chimeraEnemyTurn, per part before it strikes. */
    fun beforeAttack(run: Run, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (!isPart(e)) return
        e.number("regenPerTurn")?.let { r ->
            if (e.hp < e.maxHp) { e.hp = minOf(e.maxHp, e.hp + r.toInt()); log.add("${e.name} regenerates ${r.toInt()} HP.") }
        }
        e.number("poisonsPlayer")?.let { p -> run.hp = maxOf(0, run.hp - p.toInt()); log.add("${e.name} poisons for ${p.toInt()}.") }
        e.number("chimeraCorrupt")?.let { c ->
            val lines = WhisperingForest.corrupt(run, c.toInt())
            if (WhisperingForest.here(run)) log.add("+${c.toInt()}% corruption.")
            log.addAll(lines)
        }
    }

    /** The Thornbound reflects a quarter of what you deal it. */
    fun reflect(run: Run, dmg: Int, log: MutableList<String>) {
        val e = run.enemy ?: return
        val p = e.number("reflectPct") ?: return
        if (dmg <= 0) return
        val back = jsRound(dmg * p)
        run.hp = maxOf(0, run.hp - back)
        log.add("${e.name} reflects $back damage!")
    }

    /** chimeraVictory: the whole beast pays when its last part falls. Returns gold and XP. */
    fun victory(run: Run, corrupted: Boolean, dice: Dice): Pair<Int, Int> {
        val gold = if (corrupted) dice.roll(30..49) else dice.roll(15..24)
        run.gold += gold
        return gold to 120
    }
}
