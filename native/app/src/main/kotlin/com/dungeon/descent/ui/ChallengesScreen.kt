package com.dungeon.descent.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.GameModel
import com.dungeon.descent.RunModel
import com.dungeon.descent.Speech
import com.dungeon.descent.core.Challenges

/**
 * Challenges (ChallengesView): The Gauntlet, the Daily Dungeon and the
 * Weekly Ladder. The online top 10 comes with the online work.
 */
@Composable
fun ChallengesScreen(game: GameModel, back: () -> Unit, play: (index: Int) -> Unit) {
    var tab by remember { mutableStateOf("gauntlet") }
    var chosen by remember { mutableIntStateOf(0) }
    val daily = remember { Challenges.daily() }
    val week = remember { Challenges.weekly() }
    LaunchedEffect(Unit) { Speech.announce("Challenges. Only the strongest survive. The Gauntlet tab is selected.", 0.6) }

    fun start(c: RunModel.Challenge) {
        val ch = game.characters.getOrNull(chosen) ?: run { Speech.announce("Please select a character."); return }
        // A run in progress would be resumed instead; the Challenge replaces it.
        game.clearRun(chosen)
        RunModel.pendingChallenge = c
        play(chosen)
        Speech.announce(when (c) {
            RunModel.Challenge.gauntlet -> "The Gauntlet begins. ${ch.name} enters ${Challenges.gauntlet[0]}. Survive all ${Challenges.gauntlet.size} dungeons. One life."
            RunModel.Challenge.weekly -> "Weekly Ladder begins. ${ch.name} enters ${week.dungeon}. One life. Active modifiers: ${week.mods.joinToString(", ") { it.name }}."
            RunModel.Challenge.community, RunModel.Challenge.lair -> ""
            RunModel.Challenge.daily -> "Daily Dungeon begins. ${ch.name} enters ${daily.dungeon}. Active modifiers: ${daily.mods.joinToString(", ") { it.name }}."
        }, 1.5)
    }

    Place("🔥 Challenges", back) {
        InfoText("Only the strongest survive.", color = Dim)
        ChoiceGroup(listOf(Choice("gauntlet", "The Gauntlet"), Choice("daily", "Daily Dungeon"), Choice("weekly", "Weekly Ladder")), tab) { id ->
            tab = id
            val best = Challenges.todaysBest(game.store)
            Speech.announce(when {
                id == "daily" && best != null -> "Daily Dungeon. Already completed today. Best time: $best."
                id == "gauntlet" -> "The Gauntlet. All ${Challenges.gauntlet.size} dungeons, one life."
                id == "daily" -> "Daily Dungeon. One special dungeon per day."
                else -> "Weekly Ladder. ${week.name}. ${week.dungeon}, one life. Your best this week: ${Challenges.weeklyBest(game.store)}."
            })
        }
        when (tab) {
            "gauntlet" -> Block {
                Heading("All ${Challenges.gauntlet.size} Dungeons. One Life.")
                InfoText("Enter the Gauntlet and face all six dungeons back to back without rest. No healing between dungeons. No second chances. Clear all 60 floors or fall trying.")
                InfoText("Reward: The Gauntlet Champion title and exclusive achievement.", color = Dim)
            }
            "daily" -> {
                Block {
                    Heading("Today's Dungeon: ${daily.dungeon}")
                    for (m in daily.mods) InfoText("⚡ ${m.name} — ${m.desc}")
                    InfoText("Resets at midnight.", color = Dim)
                }
                InfoText(Challenges.todaysBest(game.store)?.let { "Today completed! Best time: $it. Come back tomorrow." } ?: "Not yet completed today.")
            }
            else -> {
                Block {
                    Heading("This Week's Dungeon — ${week.name}: ${week.dungeon}")
                    for (m in week.mods) InfoText("⚡ ${m.name} — ${m.desc}")
                    InfoText("One life. Score: 100 a floor, 5 a kill, 2000 for the boss. Starts over every Monday.", color = Dim)
                }
                InfoText("Your best this week: ${Challenges.weeklyBest(game.store)}")
            }
        }
        Heading("Your character")
        if (game.characters.isEmpty()) InfoText("No characters. Create one first.")
        else ChoiceGroup(game.characters.mapIndexed { i, c -> Choice("$i", "${c.name} — ${c.cls}", "Level ${c.persistLevel ?: 1}") }, "$chosen") {
            chosen = it.toInt()
            Speech.announce("${game.characters[chosen].name} selected.")
        }
        val has = game.characters.isNotEmpty()
        when (tab) {
            "gauntlet" -> ActionButton("⚔ Enter the Gauntlet", { start(RunModel.Challenge.gauntlet) },
                spoken = "Begin the Gauntlet — all ${Challenges.gauntlet.size} dungeons, one life", enabled = has, primary = true)
            "daily" -> ActionButton("📅 Enter the Daily Dungeon", { start(RunModel.Challenge.daily) },
                spoken = "Begin today's Daily Dungeon, ${daily.dungeon}", enabled = has, primary = true)
            else -> ActionButton("📆 Enter the Weekly Ladder", { start(RunModel.Challenge.weekly) },
                spoken = "Begin this week's ladder run, ${week.dungeon}, one life", enabled = has, primary = true)
        }
    }
}
