package com.dungeon.descent.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 12.5: MULTICLASS, the D&D way (Multiclass.swift). Each class has its own
 * level; after the first levels, each level-up asks which class takes it.
 */
object Multiclass {
    /** Levels that always go to the main class (Legacy heroes, up to level 50). */
    const val mainOnlyLevels = 10
    /** The same for heroes whose level stops at 10. */
    const val shortMainOnlyLevels = 3
    const val rareAt = 4
    const val legendaryAt = 9
    const val traitAt = 3
    const val pathAt = 5

    fun mainOnly(cap: Int) = if (cap > 10) mainOnlyLevels else shortMainOnlyLevels

    /** "BloodKnight" → "Blood Knight", for reading aloud. */
    fun name(cls: String): String = buildString {
        cls.forEachIndexed { i, ch -> if (i > 0 && ch.isUpperCase()) append(' '); append(ch) }
    }

    fun isMulticlass(run: Run) = run.secondClass != null && run.classLevels != null

    /** A class's own level. A single-class hero's class is the hero's level. */
    fun level(run: Run, cls: String): Int {
        val levels = run.classLevels ?: return if (cls == run.cls) run.level else 0
        return levels[cls] ?: 0
    }

    /** Levels gained that no class has taken yet. */
    fun owed(run: Run): Int {
        val levels = run.classLevels ?: return 0
        return maxOf(0, run.level - levels.values.sum())
    }

    fun choosing(run: Run) = isMulticlass(run) && owed(run) > 0

    /** The two classes, main first. */
    fun classes(run: Run): List<String> = listOfNotNull(run.cls, run.secondClass)

    /** "Warrior 12, Rogue 5". */
    fun summary(run: Run) = classes(run).joinToString(", ") { "${name(it)} ${level(run, it)}" }

    /** Sets up the class levels at the start of a run. */
    fun start(run: Run, ch: PlayerCharacter) {
        val second = run.secondClass ?: run { run.classLevels = null; return }
        (ch.extra["classLevels"] as? JsonObject)?.let { saved ->
            val levels = mutableMapOf<String, Int>()
            for (c in listOf(run.cls, second)) saved[c].asNumber()?.let { levels[c] = maxOf(0, it.toInt()) }
            if (levels.values.sum() == run.level && (levels[run.cls] ?: 0) >= minOf(run.level, mainOnly(run.levelCap))) {
                run.classLevels = mapOf(run.cls to (levels[run.cls] ?: 0), second to (levels[second] ?: 0))
                return
            }
        }
        run.classLevels = mapOf(run.cls to run.level, second to 0)
    }

    /** Saves the class levels on the character. */
    fun keep(ch: PlayerCharacter, run: Run) {
        val levels = run.classLevels ?: run { ch.extra.remove("classLevels"); return }
        ch.extra["classLevels"] = JsonObject(levels.mapValues { JsonPrimitive(it.value.toDouble()) })
    }

    /** The first levels go to the main class by themselves. Returns true when the player must choose. */
    fun autoAssign(run: Run): Boolean {
        if (!isMulticlass(run)) return false
        val levels = run.classLevels?.toMutableMap() ?: return false
        while (owed(run) > 0) {
            val next = levels.values.sum() + 1
            if (next > mainOnly(run.levelCap)) break
            levels[run.cls] = (levels[run.cls] ?: 0) + 1
            run.classLevels = levels.toMap()
            run.levelClass = run.cls
        }
        return owed(run) > 0
    }

    /** The player chose a class for the next level. */
    fun take(run: Run, cls: String, dice: Dice): String? {
        if (!choosing(run) || cls !in classes(run)) return null
        val levels = run.classLevels?.toMutableMap() ?: return null
        levels[cls] = (levels[cls] ?: 0) + 1
        run.classLevels = levels.toMap()
        run.levelClass = cls
        val lv = levels[cls] ?: 0
        var line = "${name(cls)} is now level $lv."
        if (cls == run.secondClass && lv == traitAt) ClassTraits.trait(cls)?.let { line += " Its trait wakes: ${it.name}. ${it.desc}" }
        if (lv == pathAt && Subclasses.pendingClass(run) == cls) line += " Choose a ${name(cls)} path."
        if (lv == rareAt) line += " Its rare skills can now be learned."
        if (lv == legendaryAt) line += " Its legendary skills can now be learned."
        if (owed(run) == 0 && run.skillChoices.isEmpty()) Skills.offer(run, dice)
        return line
    }

    /** For Skills.offer: may this skill be offered now? (Single-class heroes: always.) */
    fun offerable(run: Run, effect: String, tier: String?): Boolean {
        if (!isMulticlass(run)) return true
        fun open(lv: Int) = when (tier) { "rare" -> lv >= rareAt; "legendary" -> lv >= legendaryAt; else -> true }
        if ((run.skillRepicks ?: 0) > 0) {
            return classes(run).any { c -> Skills.all(c).any { it.effect == effect } && open(level(run, c)) }
        }
        val cls = run.levelClass ?: run.cls
        if (Skills.all(cls).none { it.effect == effect }) return false
        return open(level(run, cls))
    }
}
