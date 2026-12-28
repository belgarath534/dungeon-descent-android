package com.dungeon.descent.ui

import androidx.compose.ui.semantics.clearAndSetSemantics

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.GameModel
import com.dungeon.descent.Speech
import com.dungeon.descent.core.CharacterTuning
import com.dungeon.descent.core.Difficulty
import com.dungeon.descent.core.Legacy
import com.dungeon.descent.core.Multiclass
import com.dungeon.descent.core.PlayerCharacter
import com.dungeon.descent.core.Progression
import com.dungeon.descent.core.asNumber
import kotlinx.serialization.json.JsonObject

/**
 * 12.4's Character menu (CharacterView.swift): put a character's level points
 * back, change its difficulty, add a second class; 12.5's level and skill
 * resets ask to be pressed twice. Nothing works on a character mid-run.
 */
@Composable
fun CharacterScreen(game: GameModel, back: () -> Unit) {
    var index by remember { mutableStateOf(if (game.characters.size == 1) 0 else null) }
    var message by remember { mutableStateOf("") }
    var armed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { Speech.announce("Character. Put your level points back, change your difficulty, or add a second class.", 0.6) }

    fun apply(change: (PlayerCharacter) -> CharacterTuning.Outcome) {
        val i = index ?: return
        var out = CharacterTuning.Outcome(false, "")
        game.updateCharacter(i) { out = change(it) }
        message = out.message
        Speech.announce(out.message)
    }
    fun confirm(what: String, ask: String, change: (PlayerCharacter) -> CharacterTuning.Outcome) {
        if (armed != what) { armed = what; message = ask; Speech.announce(ask); return }
        armed = null
        apply(change)
    }

    val ch = index?.let { game.characters.getOrNull(it) }
    if (ch != null && game.characters.size > 1) BackHandler { index = null; message = ""; armed = null }

    Place("🧙 Character", back) {
        InfoText("Not happy with how a character turned out? Put its level points back, change its difficulty, or give it a second class.", color = Dim)
        if (ch == null) {
            Heading("Choose a character")
            if (game.characters.isEmpty()) InfoText("You have no characters yet. Make one from Play, then come back.")
            game.characters.forEachIndexed { i, c ->
                val busy = CharacterTuning.hasSavedRun(c)
                ActionButton("${c.name} — ${c.race} ${c.cls}\nLevel ${c.persistLevel ?: 1} · ${c.difficulty}${if (busy) " · run in progress" else ""}", {
                    index = i; message = ""; armed = null
                    Speech.announce("${c.name}, ${c.race} ${c.cls}, ${c.difficulty}.")
                }, spoken = "${c.name}, ${c.race} ${c.cls}, level ${c.persistLevel ?: 1}, ${c.difficulty}." + if (busy) " Run in progress." else "")
            }
        } else {
            val busy = CharacterTuning.hasSavedRun(ch)
            val spent = Progression.savedSpend(ch)
            val n = CharacterTuning.spentPoints(ch)
            val second = CharacterTuning.secondClass(ch)
            if (game.characters.size > 1)
                ActionButton("← All characters", { index = null; message = ""; armed = null }, spoken = "Back to all your characters")
            Heading("${ch.name} — ${ch.race} ${ch.cls}${second?.let { " + $it" } ?: ""}")
            InfoText("Level ${ch.persistLevel ?: 1} · ${ch.difficulty}", color = Gold)
            if (busy) InfoText("${ch.name} has a run in progress. Finish it, or leave it from the dungeon menu, before changing anything here.", color = Danger)
            if (message.isNotEmpty()) InfoText(message, color = Gold)

            Heading("Level points")
            val summary = Progression.Stat.entries.mapNotNull { s -> spent[s]?.let { "${s.label} $it" } }.joinToString(", ")
            InfoText(if (n == 0) "No level points spent." else "$n spent: $summary.")
            ActionButton("↺ Reset my stats", { apply(CharacterTuning::resetStats) },
                spoken = if (n == 0) "Reset stats. Nothing to reset." else "Reset stats. Take back the $n level points you spent so you can spend them again.",
                enabled = !busy && n > 0)

            if (Legacy.isLegacy(ch)) {
                val level = ch.persistLevel ?: 1
                val known = CharacterTuning.savedSkills(ch).size
                Heading("Level and skills")
                InfoText("Start over without a prestige: go back to level 1 (no star, no reward; stars, gold and items stay), or forget your skills and choose them again at the start of your next run, from every class you have.")
                ActionButton(if (armed == "level") "↺ Reset my level (press again to confirm)" else "↺ Reset my level", {
                    confirm("level", "Back to level 1, with no prestige star? Press Reset my level again to confirm.", CharacterTuning::resetLevel)
                }, spoken = when {
                    level <= 1 -> "Reset level. Already level 1."
                    armed == "level" -> "Reset my level. Press again to confirm going back to level 1."
                    else -> "Reset my level. Go from level $level back to level 1, without a prestige star."
                }, enabled = !busy && level > 1)
                ActionButton(if (armed == "skills") "↺ Reset my skills (press again to confirm)" else "↺ Reset my skills", {
                    confirm("skills", "Forget your learned skills and choose them again next run? Press Reset my skills again to confirm.", CharacterTuning::resetSkills)
                }, spoken = when {
                    known <= 1 -> "Reset skills. No learned skills to reset."
                    armed == "skills" -> "Reset my skills. Press again to confirm."
                    else -> "Reset my skills. Forget ${known - 1} learned skills and choose them again next run."
                }, enabled = !busy && known > 1)
            }

            Heading("Difficulty")
            for (d in CharacterTuning.difficulties) {
                val here = ch.difficulty == d.id
                val lives = "${d.lives} ${if (d.lives == 1) "life" else "lives"}"
                ActionButton("${d.id} · ${if (here) "current" else lives}", { apply { CharacterTuning.setDifficulty(it, d) } },
                    spoken = "${d.id}. " + (if (here) "Current difficulty. " else "") + CharacterTuning.describe(d) + if (here) "" else " Press to switch to it.",
                    enabled = !busy && !here && ch.difficultyLevel != Difficulty.ENDLESS)
                // 12.8 (The Big Guy): what each difficulty means.
                androidx.compose.material3.Text(CharacterTuning.describe(d), color = Dim, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    modifier = androidx.compose.ui.Modifier.clearAndSetSemantics {})
            }

            Heading("Second class")
            val main = Multiclass.mainOnly(ch.levelCap)
            InfoText(second?.let { s ->
                "Multiclass: ${Multiclass.name(ch.cls)} and ${Multiclass.name(s)}.${classLevelLine(ch, s)} After level $main, each level-up asks which class takes it. " +
                    "A class's rare skills come at its level ${Multiclass.rareAt}, legendary at ${Multiclass.legendaryAt}; the second class's trait at its level ${Multiclass.traitAt}, and each class's path at its own level ${Multiclass.pathAt}."
            } ?: "Multiclass, like in D&D: pick a second class. After level $main, each level-up asks which class takes it, and that class's skills are offered.")
            if (second != null)
                ActionButton("✕ Remove the second class", { apply { CharacterTuning.setSecondClass(it, null) } },
                    spoken = "Remove the second class and go back to ${ch.cls} skills only", enabled = !busy)
            for (c in CharacterTuning.classChoices(ch)) {
                val cur = second == c
                ActionButton(if (cur) "$c · current" else c, { apply { CharacterTuning.setSecondClass(it, c) } },
                    spoken = "${Multiclass.name(c)}." + if (cur) " Current second class." else " Press to make it ${ch.name}'s second class. Its levels start at 0.",
                    enabled = !busy && !cur)
            }
        }
    }
}

/** " Now Warrior 12, Assassin 3." from the saved class levels. */
private fun classLevelLine(ch: PlayerCharacter, second: String): String {
    val o = ch.extra["classLevels"] as? JsonObject ?: return ""
    fun lv(c: String) = o[c].asNumber()?.toInt() ?: 0
    return " Now ${Multiclass.name(ch.cls)} ${lv(ch.cls)}, ${Multiclass.name(second)} ${lv(second)}."
}
