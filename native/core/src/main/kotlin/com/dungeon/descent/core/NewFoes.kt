package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * 12.1: four enemies built around listening (NewFoes.swift): The Liar, The
 * Bell Choir, The Counting Thing and The Silent One. Each a rare spawn (5% of
 * fights from floor 3) in its own dungeon.
 */
object NewFoes {
    data class Def(val flag: String, val dungeon: String, val template: EnemyTemplate)

    const val liar = "The Liar"
    const val bellChoir = "The Bell Choir"
    const val counter = "The Counting Thing"
    const val silent = "The Silent One"

    val defs = listOf(
        Def("liar", "The Hollow", EnemyTemplate(liar, "🎭", 40, 8..14, 12..22,
            "It smiles while it talks. Half of what it says about the fight is a lie. Your HP never lies.")),
        Def("bells", "The Sunken Archives", EnemyTemplate(bellChoir, "🔔", 50, 7..12, 15..25,
            "Three drowned bells ring before it moves. Low, middle and high: one means a crushing strike, one means it heals, one means it runs. Learn which, every fight.")),
        Def("counting", "Crypt of Malachar", EnemyTemplate(counter, "🔢", 45, 7..12, 12..22,
            "It counts down out loud. At zero it strikes with everything it has. Defending makes it lose count.")),
        Def("silent", "The Shadow World", EnemyTemplate(silent, "🤫", 38, 6..11, 15..25,
            "It makes no sound at all. The music stops. You only learn it hit you by checking your HP, unless you strike it, and it cries out.")),
    )

    fun isSilent(e: Enemy?) = e?.flag("silent") == true

    fun isNew(e: Enemy?): Boolean = e != null && listOf("liar", "bells", "counting", "silent").any { e.flag(it) }

    /** 5% of normal fights from floor 3 in the enemy's own dungeon. */
    fun encounter(run: Run, dice: Dice): Enemy? {
        if (run.floor < 3 || run.communityDungeon != null) return null
        val d = defs.firstOrNull { it.dungeon == run.dungeon } ?: return null
        if (!dice.chance(0.05)) return null
        val e = Enemy.spawn(d.template, run.floor, run.level, Combat.ngCount(run), run.difficulty == Difficulty.ENDLESS)
        e.desc = d.template.desc
        e.setMechanic(d.flag, JsonPrimitive(true))
        if (d.flag == "counting") e.setMechanic("count", JsonPrimitive(6.0))
        if (d.flag == "bells") {
            val moves = mutableListOf("strike", "heal", "flee")
            for (i in moves.size - 1 downTo 1) { val j = dice.roll(0..i); val t = moves[i]; moves[i] = moves[j]; moves[j] = t }
            e.setMechanic("bellMap", JsonPrimitive(moves.joinToString(",")))
        }
        return e
    }

    val pitches = listOf("low", "middle", "high")

    fun bellMap(e: Enemy): List<String> = e.mechanics["bellMap"].asString()?.split(",") ?: listOf("strike", "heal", "flee")

    fun nextMove(e: Enemy): String? = e.mechanics["bellNext"].asString()

    private fun pitchOf(e: Enemy, move: String) = pitches[bellMap(e).indexOf(move).let { if (it < 0) 0 else it }]

    /** Picks the Bell Choir's next move and rings its bell. */
    fun ring(e: Enemy, dice: Dice, log: MutableList<String>) {
        val roll = dice.roll(1..100)
        val move = if (roll <= 55) "strike" else if (roll <= 85 || e.turnsTaken < 2) "heal" else "flee"
        e.setMechanic("bellNext", JsonPrimitive(move))
        log.add("🔔 A ${pitchOf(e, move)} bell rings.")
    }

    fun begin(run: Run, log: MutableList<String>) {
        val e = run.enemy ?: return
        when {
            e.flag("liar") -> log.add("🎭 It smiles. Nothing it says about this fight can be trusted. Your HP never lies.")
            e.flag("bells") -> {
                log.add("🔔 Three drowned bells hang in the dark. Low, middle and high. Each one means something different, and the meaning changes every fight.")
                ring(e, SystemDice(), log)
            }
            e.flag("counting") -> log.add("🔢 It starts counting, slowly, out loud. When it reaches zero it strikes with everything. Defending makes it lose count.")
            e.flag("silent") -> log.add("🤫 The music stops. Something is here, and it makes no sound. Its hits will not be announced. Strike it and it cries out.")
        }
    }

    /** Before its attack: the count, or the bell's move. */
    fun beforeAttack(run: Run, m: EnemyAbilities.Move, dice: Dice, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (e.flag("counting")) {
            if (run.defending) {
                e.setMechanic("count", JsonPrimitive(5.0))
                log.add("🔢 You brace yourself. It loses count, and starts again: five.")
                return
            }
            val n = (e.number("count") ?: 5.0).toInt() - 1
            if (n <= 0) {
                e.setMechanic("count", JsonPrimitive(5.0))
                m.multiplier *= 3
                log.add("🔢 ZERO. It strikes with everything it has!")
            } else {
                e.setMechanic("count", JsonPrimitive(n.toDouble()))
                val words = listOf("", "One", "Two", "Three", "Four", "Five")
                log.add("🔢 ${if (n < words.size) words[n] else n.toString()}…")
            }
        }
        val move = nextMove(e)
        if (e.flag("bells") && move != null) {
            val pitch = pitchOf(e, move)
            when (move) {
                "strike" -> { m.multiplier *= 2; log.add("🔔 The $pitch bell meant a strike. It hits with double force!") }
                "heal" -> {
                    val heal = maxOf(1, e.maxHp / 5)
                    e.hp = minOf(e.maxHp, e.hp + heal)
                    m.skipAttack = true
                    log.add("🔔 The $pitch bell meant healing. It mends $heal HP.")
                }
            }
            ring(e, dice, log)
        }
    }

    /** The Bell Choir runs when its bell said so (checked before it acts). */
    fun flees(run: Run, log: MutableList<String>): Boolean {
        val e = run.enemy ?: return false
        if (!e.flag("bells") || nextMove(e) != "flee") return false
        log.add("🔔 The ${pitchOf(e, "flee")} bell meant escape. The Bell Choir sinks back into the water, and its gold goes with it.")
        return true
    }

    /** What TalkBack hears after the enemy's turn. The Liar lies half the time; your HP is always true. */
    fun announcement(e: Enemy, run: Run, taken: Int, playerDamage: Int, log: List<String>, dice: Dice): String? {
        if (!isNew(e)) return null
        val hp = "Your HP: ${run.hp} of ${run.maxHp}."
        val cues = log.filter { it.startsWith("🔢") || it.startsWith("🔔") }
        val cue = if (cues.isEmpty()) "" else cues.joinToString(" ") + " "
        if (e.flag("liar") && dice.chance(0.5)) {
            val lie = if (taken > 0) (if (dice.chance(0.5)) "The Liar misses you completely!" else "The Liar hits you for ${taken * 3} damage!")
            else "The Liar hits you for ${dice.roll(15..30)} damage!"
            return "$lie $hp"
        }
        if (e.flag("silent") && playerDamage <= 0) return "Silence. $hp"
        if (e.flag("silent")) return "It cries out when you strike it. For a moment you can hear it. " + (if (taken > 0) "It dealt $taken damage. " else "") + hp
        return cue + (if (taken > 0) "${e.name} dealt $taken damage. " else "") + hp
    }
}
