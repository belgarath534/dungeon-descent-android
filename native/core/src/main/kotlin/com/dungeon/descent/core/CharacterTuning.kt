package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * 12.4: the Character menu (CharacterTuning.swift): put level points back,
 * change the difficulty, add a second class. Nothing here touches a run in
 * progress: a character with a saved run has to finish or leave it first.
 */
object CharacterTuning {
    data class Outcome(val ok: Boolean, val message: String)

    /** A character with a run saved in the middle can't be changed. */
    fun hasSavedRun(ch: PlayerCharacter): Boolean { val v = ch.extra["midRunSave"] ?: return false; return v !is JsonNull }

    const val busy = "Finish or leave your current run first. Stats, difficulty and class can only change between runs."

    /** Points the character has spent on stats and still has on them. */
    fun spentPoints(ch: PlayerCharacter) = Progression.savedSpend(ch).values.sum()

    /** Takes every spent level point back off the stats. */
    fun resetStats(ch: PlayerCharacter): Outcome {
        if (hasSavedRun(ch)) return Outcome(false, busy)
        val n = spentPoints(ch)
        if (n <= 0) return Outcome(false, "${ch.name} has no level points spent. Nothing to reset.")
        ch.extra.remove("lpSpent")
        return Outcome(true, "$n level point${if (n == 1) "" else "s"} taken off ${ch.name}'s stats. You can spend ${if (n == 1) "it" else "them"} again at the start of your next run.")
    }

    /** The skills a Legacy hero brings into each run. */
    fun savedSkills(ch: PlayerCharacter): List<String> = (ch.extra["persistSkills"] as? JsonArray)?.mapNotNull { it.asString() } ?: emptyList()

    const val notLegacy = "Only Legacy heroes keep their level and skills between runs. Every other run starts at level 1 with fresh skills anyway."

    /** Back to level 1, like a prestige but with no star and no reward. */
    fun resetLevel(ch: PlayerCharacter): Outcome {
        if (hasSavedRun(ch)) return Outcome(false, busy)
        if (!Legacy.isLegacy(ch)) return Outcome(false, notLegacy)
        val level = ch.persistLevel ?: 1
        if (level <= 1) return Outcome(false, "${ch.name} is already level 1.")
        ch.persistLevel = 1
        ch.extra["persistXp"] = JsonPrimitive(0.0)
        ch.extra["persistSkills"] = JsonArray(emptyList())
        for (k in listOf("skillRepicks", "classLevels", "lpSpent", "carryLevel", "carryXp")) ch.extra.remove(k)
        ch.floor = 0
        if (ch.dungeonTier != null) ch.dungeonTier = 1
        return Outcome(true, "${ch.name} goes from level $level back to level 1, with new skills to learn along the way. Stars, gold and items stay. The Dungeon Tier is back to 1.")
    }

    /** Forgets every learned skill but the class's first one; they're chosen again next run. */
    fun resetSkills(ch: PlayerCharacter): Outcome {
        if (hasSavedRun(ch)) return Outcome(false, busy)
        if (!Legacy.isLegacy(ch)) return Outcome(false, notLegacy)
        val skills = savedSkills(ch)
        val owed = ch.extra["skillRepicks"].asNumber()?.toInt() ?: 0
        val n = maxOf(0, skills.size - 1) + owed
        if (n <= 0) return Outcome(false, "${ch.name} has no learned skills to reset.")
        ch.extra["persistSkills"] = JsonArray(emptyList())
        ch.extra["skillRepicks"] = JsonPrimitive(n.toDouble())
        val classes = listOfNotNull(ch.cls, secondClass(ch))
        return Outcome(true, "${ch.name} forgets $n skill${if (n == 1) "" else "s"}. At the start of your next run you'll choose ${if (n == 1) "it" else "them"} again, one at a time, from the ${classes.joinToString(" and ") { Multiclass.name(it) }} skills.")
    }

    /** The difficulties a character can be moved between (Endless is a mode). */
    val difficulties = listOf(Difficulty.WANDERER, Difficulty.IRONBLOOD, Difficulty.CONDEMNED, Difficulty.FORSAKEN,
        Difficulty.NIGHTMARE, Difficulty.INSANE, Difficulty.IMPOSSIBLE)

    /** 12.8 (The Big Guy): what each difficulty means. */
    fun describe(d: Difficulty): String = when (d) {
        Difficulty.WANDERER -> "3 lives, normal enemy damage. Recommended for new players."
        Difficulty.IRONBLOOD -> "1 life, 10 percent more enemy damage."
        Difficulty.CONDEMNED -> "1 life, 25 percent more enemy damage."
        Difficulty.FORSAKEN -> "1 life, 50 percent more enemy damage. Most never return."
        Difficulty.NIGHTMARE -> "1 life, 75 percent more damage, and enemies found nowhere else in the game."
        Difficulty.INSANE -> "A sanity bar drains as you descend; at zero the dungeon ends. New enemies and a corrupted screen. Not recommended."
        Difficulty.IMPOSSIBLE -> "One life, no revives. Enemies have 120 percent more health and hit 2.2 times as hard. No potions in a fight, and potions heal half. No merchant on floors 4 to 6. Double gold and experience."
        else -> ""
    }

    fun setDifficulty(ch: PlayerCharacter, d: Difficulty): Outcome {
        if (hasSavedRun(ch)) return Outcome(false, busy)
        if (d !in difficulties) return Outcome(false, "${d.id} is a mode, not a difficulty.")
        if (ch.difficulty == d.id) return Outcome(false, "${ch.name} is already on ${d.id}.")
        if (ch.difficultyLevel == Difficulty.ENDLESS) return Outcome(false, "${ch.name} is an Endless character. Make a new character for another difficulty.")
        ch.difficulty = d.id
        val lives = d.lives
        return Outcome(true, "${ch.name} now plays on ${d.id}: $lives ${if (lives == 1) "life" else "lives"}.")
    }

    /** 12.4: the second class whose skills are mixed in. */
    fun secondClass(ch: PlayerCharacter): String? = ch.extra["secondClass"].asString()?.takeIf { it.isNotEmpty() && it != ch.cls }

    /** The classes a character can add (any other class with skills). */
    fun classChoices(ch: PlayerCharacter): List<String> =
        GameContent.shared.classSkills.filter { it.key != ch.cls && it.value.isNotEmpty() }.keys.sorted()

    /** null takes the second class away. */
    fun setSecondClass(ch: PlayerCharacter, cls: String?): Outcome {
        if (hasSavedRun(ch)) return Outcome(false, busy)
        if (cls == null) {
            if (secondClass(ch) == null) return Outcome(false, "${ch.name} has no second class.")
            ch.extra.remove("secondClass")
            ch.extra.remove("classLevels")
            return Outcome(true, "${ch.name} goes back to the ${ch.cls} skills alone.")
        }
        if (cls !in classChoices(ch)) return Outcome(false, "$cls can't be added to ${ch.name}.")
        ch.extra["secondClass"] = JsonPrimitive(cls)
        // A new second class starts at level 0.
        ch.extra.remove("classLevels")
        val main = Multiclass.name(ch.cls); val other = Multiclass.name(cls)
        return Outcome(true, "${ch.name} is now a $main and $other. From the next run, each level-up after level ${Multiclass.mainOnly(ch.levelCap)} asks which class takes it. $other rare skills come at $other level ${Multiclass.rareAt}, legendary at ${Multiclass.legendaryAt}, its trait at level ${Multiclass.traitAt} and its path at level ${Multiclass.pathAt}.")
    }
}
