package com.dungeon.descent.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The familiar (Familiar.swift): a small companion that bonds with you across
 * every run, saved account-wide in "dd_familiar". Bond grows from fights won
 * (+2), rooms searched (+1) and dungeons cleared (+15); every 30 is a level.
 * 12.5: after each fight you win it helps a little ([afterWin]).
 */
object Familiar {
    /** 12.8: what each one does after every fight you win. */
    fun helps(id: String): String = when (id) {
        "raven" -> "After each win, brings you a little SP."
        "wisp" -> "After each win, heals a little HP."
        "imp" -> "After each win, finds you a little gold."
        "cat" -> "After each win, a little HP and SP."
        else -> ""
    }
    data class Species(
        val id: String, val label: String, val name: String, val icon: String, val unlock: String,
        internal val lines: List<String>, internal val deepLines: List<String>,
    )

    val species = listOf(
        Species("raven", "Raven", "your Raven", "🐦‍⬛", "Defeat the Void Reaper", listOf(
            "The raven circles once, then settles on your shoulder.",
            "A low caw. The raven has seen this corridor before.",
            "The raven ruffles its feathers, watching the dark ahead.",
            "It tilts its head at you, waiting.",
        ), listOf(
            "The raven no longer waits for a command. It just knows.",
            "It leans into you when you stop moving. Just for a moment.",
        )),
        Species("wisp", "Will-o’-Wisp", "your Will-o’-Wisp", "✨", "Clear every dungeon at least once", listOf(
            "The wisp drifts closer, casting a faint blue light.",
            "A soft glow pulses beside you — the wisp is calm here.",
            "The wisp flickers, as if remembering something.",
            "It bobs gently at your side, lighting nothing in particular.",
        ), listOf(
            "The wisp glows brighter now, without you asking it to.",
            "It stopped flickering nervously a while ago. It trusts this now.",
        )),
        Species("imp", "Imp", "your Imp", "👺", "Earn 100 trophies", listOf(
            "The imp cackles quietly, poking at a crack in the wall.",
            "It tugs at your sleeve, pointing at nothing you can see.",
            "The imp mutters something in a language you don’t know.",
            "It grins up at you, clearly pleased with itself.",
        ), listOf(
            "The imp’s grin has softened into something almost fond.",
            "It still causes trouble. Just less of it, lately.",
        )),
        Species("cat", "Spectral Cat", "your Spectral Cat", "🐈‍⬛", "Reach Bond Level 10 with your current familiar", listOf(
            "The cat pads silently ahead, then stops to look back at you.",
            "It sits, tail flicking, ears turned toward the dark.",
            "The cat rubs against your leg without making a sound.",
            "It watches something you can’t see. Then loses interest.",
        ), listOf(
            "The cat sleeps closer to you now than it ever used to.",
            "It doesn’t flinch at the dark anymore. Not with you here.",
        )),
    )

    data class State(val speciesId: String, val startingSpeciesId: String, val bond: Int, val name: String) {
        val level get() = bond / 30 + 1
        /** Bond toward the next level, out of 30. */
        val intoLevel get() = bond % 30
        val kind: Species get() = species.firstOrNull { it.id == speciesId } ?: species[0]
        /** Its name, or "your Raven". */
        val displayName: String get() = name.trim { it == ' ' || it == '\t' }.ifEmpty { kind.name }
        /** familiarTitle: the Bonded at 5, the Loyal at 10, the Inseparable at 20. */
        val title get() = if (level >= 20) "the Inseparable" else if (level >= 10) "the Loyal" else if (level >= 5) "the Bonded" else ""
        /** familiarEvolutionBadge */
        val badge get() = if (level >= 20) "★" else if (level >= 10) "✧" else if (level >= 5) "✦" else ""
        /** The menu badge, "🐦‍⬛ ✦ Lv.5". */
        val menuBadge get() = kind.icon + (if (badge.isEmpty()) "" else " $badge") + " Lv.$level"
    }

    /** getFamiliar: a player without one gets a random species. */
    fun load(store: GameStore, dice: Dice = SystemDice()): State {
        val o = CoinShop.readObject(store, "dd_familiar")
        fun str(k: String) = o[k].asString()?.takeIf { it.isNotEmpty() }
        val id = str("speciesId")
        if (id == null) {
            val pick = species[dice.roll(0..species.size - 1)].id
            val f = State(pick, pick, 0, "")
            save(f, store)
            return f
        }
        return State(id, str("startingSpeciesId") ?: id, o["bond"].asNumber()?.toInt() ?: 0, o["name"].asString() ?: "")
    }

    /**
     * 12.5: a small help after each fight you win, growing by one every 5 bond
     * levels. Raven: SP back. Will-o'-Wisp: health. Imp: gold. Spectral Cat: a
     * bit of both. Returns the line and the gold found (for the wallet).
     */
    fun afterWin(run: Run, f: State): Pair<String, Int>? {
        if (run.hp <= 0) return null
        val step = minOf(5, f.level / 5)
        val name = f.displayName
        return when (f.speciesId) {
            "raven" -> {
                val n = minOf(run.maxSp - run.sp, 3 + step)
                if (n <= 0) return null
                run.sp += n
                "${f.kind.icon} $name brings you a glint of focus. +$n SP." to 0
            }
            "wisp" -> {
                val n = minOf(run.maxHp - run.hp, maxOf(2, jsRound(run.maxHp * (0.02 + 0.01 * step))))
                if (n <= 0) return null
                run.hp += n
                "${f.kind.icon} $name glows warm against your wounds. +$n HP." to 0
            }
            "imp" -> {
                val g = 3 + 2 * step + run.floor
                run.gold += g
                "${f.kind.icon} $name picks the body's pockets. +$g gold." to g
            }
            "cat" -> {
                val sp = minOf(run.maxSp - run.sp, 2 + step / 2)
                val hp = minOf(run.maxHp - run.hp, maxOf(1, jsRound(run.maxHp * 0.01 * (1 + step / 2))))
                if (sp <= 0 && hp <= 0) return null
                run.sp += sp; run.hp += hp
                "${f.kind.icon} $name curls against you for a moment. +$hp HP, +$sp SP." to 0
            }
            else -> null
        }
    }

    internal fun save(f: State, store: GameStore) = store.setItem("dd_familiar", JsonObject(mapOf(
        "speciesId" to JsonPrimitive(f.speciesId), "startingSpeciesId" to JsonPrimitive(f.startingSpeciesId),
        "bond" to numJson(f.bond.toDouble()), "name" to JsonPrimitive(f.name),
    )).toString())

    /** The species you can choose: the one you started with, and each whose milestone you've reached. */
    fun isUnlocked(sp: Species, f: State, achievements: AchievementBook): Boolean {
        if (sp.id == f.startingSpeciesId) return true
        return when (sp.id) {
            "raven" -> achievements.stat("voidReaperDefeated") >= 1
            "wisp" -> achievements.stat("abyssalComplete") >= 1
            "imp" -> achievements.trophies >= 100
            "cat" -> achievements.stat("familiarBondLevel") >= 10
            else -> false
        }
    }

    fun choose(id: String, store: GameStore, achievements: AchievementBook): Boolean {
        val f = load(store)
        val sp = species.firstOrNull { it.id == id } ?: return false
        if (!isUnlocked(sp, f, achievements)) return false
        save(f.copy(speciesId = id), store)
        return true
    }

    fun rename(name: String, store: GameStore) = save(load(store).copy(name = name.trim { it == ' ' || it == '\t' }.take(20)), store)

    /** gainFamiliarBond. Returns the line to say when it reaches a new level. */
    fun gainBond(amount: Int, store: GameStore, achievements: AchievementBook): String? {
        val old = load(store)
        val f = old.copy(bond = old.bond + amount)
        save(f, store)
        if (f.level <= old.level) return null
        achievements.setMax("familiarBondLevel", f.level.toDouble())
        return "${f.displayName} grows closer to you. Bond level ${f.level}." + (if (f.title.isEmpty()) "" else " ${f.displayName}, ${f.title}.")
    }

    /** familiarSpeak: 12% of rooms, a line of its own; deeper ones from level 5. */
    fun speak(store: GameStore, dice: Dice): String? {
        val f = load(store, dice)
        if (!dice.chance(0.12)) return null
        val pool = f.kind.lines + (if (f.level >= 5) f.kind.deepLines else emptyList())
        return pool[dice.roll(0..pool.size - 1)]
    }

    /** familiarSanityComfort: once each time Insane Mode's sanity drops to 10%. */
    fun sanityComfort(store: GameStore, dice: Dice): String {
        val n = load(store).displayName
        val lines = listOf("$n presses close against you. Steady. Still here.",
            "$n does not leave, even now. Not for this.",
            "Whatever the dungeon is doing to your mind, $n has not stopped watching over you.")
        return lines[dice.roll(0..lines.size - 1)]
    }

    fun recognizesJulio(store: GameStore) = "${load(store).displayName} seems unbothered by Julio. As if this has happened before."
    fun recognizesVoidReaper(store: GameStore) = "${load(store).displayName} goes very still. It knows exactly what this is."
}
