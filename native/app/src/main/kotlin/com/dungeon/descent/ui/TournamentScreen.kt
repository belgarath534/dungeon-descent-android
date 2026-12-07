package com.dungeon.descent.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.Account
import com.dungeon.descent.Cloud
import com.dungeon.descent.GameModel
import com.dungeon.descent.R
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.SystemDice
import com.dungeon.descent.core.Tournament

/** The seasonal Tournament (TournamentView.swift): one boss, scored by damage, speed and survival. */
@Composable
fun TournamentScreen(game: GameModel, back: () -> Unit) {
    val dice = remember { SystemDice() }
    val season = remember { Tournament.season() }
    var pick by remember { mutableIntStateOf(0) }
    var fight by remember { mutableStateOf<Tournament?>(null) }
    var finished by remember { mutableStateOf(false) }
    var log by remember { mutableStateOf(listOf<String>()) }
    var board by remember { mutableStateOf(listOf<Cloud.Entry>()) }
    var opens by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick

    LaunchedEffect(opens) {
        if (season.active) {
            Speech.announce("Tournament active. ${season.name}. ${season.hoursLeft} hours remaining.", 0.6)
            Cloud.scores(game, season.key) { list ->
                board = list ?: emptyList()
                board.firstOrNull()?.let { Speech.announce("Leaderboard loaded. Top score: ${it.score} points by ${it.username}") }
            }
        } else Speech.announce("Tournament not active. Next tournament in ${season.daysUntil} days.", 0.6)
    }

    fun end(f: Tournament) {
        finished = true
        if (Tournament.record(f.score, season, game.store)) Account.uploadTournament(game, f.score, season.key)
        if (f.won) {
            Sfx.play(R.raw.sfx_victory)
            game.addMysteryCoins(5)
            game.achievements.increment("tournamentWins")
            game.achievements.check()
            Speech.announce("Victory! Total score: ${f.score} points. Damage: ${f.damageDealt}. Speed bonus: ${f.speedBonus}. Survival bonus: ${f.survivalBonus}." +
                if (Account.signedIn) " Score uploaded to leaderboard." else "")
        } else Speech.announce("Defeated. Your damage score of ${f.score} points has been recorded. Try again to improve your score.")
    }

    fun act(a: Tournament.Action) {
        val f = fight ?: return
        if (f.done) return
        val t = f.act(a, dice)
        log = (t.log.map { it.first }.reversed() + log).take(40)
        Sfx.play(when (a) { Tournament.Action.heavy -> R.raw.sfx_heavy_hit; Tournament.Action.defend -> R.raw.sfx_hover; else -> R.raw.sfx_attack })
        tick++
        Speech.announce(t.spoken.joinToString(" "))
        if (f.done) end(f)
    }

    Place("🏆 Tournament", back) {
        val f = fight
        when {
            f == null -> {
                InfoText(if (season.active) "🏆 ${season.name} Tournament — ACTIVE. ${season.hoursLeft} hours remaining." else "Next tournament in ${season.daysUntil} days.", color = Gold)
                InfoText("${season.boss.icon} ${season.boss.name}\n${season.boss.desc}\nHP: ${season.boss.hp}", spoken = "${season.boss.name}. ${season.boss.desc} HP ${season.boss.hp}.")
                Heading("Choose Your Champion")
                if (game.characters.isEmpty()) InfoText("No characters. Create one first.", color = Dim)
                else ChoiceGroup(game.characters.mapIndexed { i, c -> Choice("$i", "${c.name} — ${c.cls}", "Level ${c.persistLevel ?: 1}") }, "$pick") {
                    pick = it.toInt(); Speech.announce("${game.characters[pick].name} selected.")
                }
                ActionButton("🏆 Enter Tournament", {
                    if (!season.active) { Speech.announce("The tournament is not currently active."); return@ActionButton }
                    val ch = game.characters.getOrNull(pick) ?: run { Speech.announce("Please select a character first."); return@ActionButton }
                    val nf = Tournament(ch, season.boss)
                    fight = nf; finished = false; log = emptyList()
                    Speech.announce("Tournament fight begins! Face ${nf.boss.name}. HP: ${nf.boss.hp}. Deal as much damage as possible. Your damage score is what counts.")
                }, spoken = "Enter the tournament", enabled = season.active && game.characters.isNotEmpty(), primary = true)
                if (board.isNotEmpty()) {
                    Heading("Top Scores This Season")
                    board.forEachIndexed { i, s -> InfoText("${listOf("🥇", "🥈", "🥉").getOrElse(i) { "#${i + 1}" }} ${s.username} — ${s.score} pts",
                        spoken = "${i + 1}. ${s.username}, ${s.score} points") }
                } else Tournament.best(season, game.store).takeIf { it > 0 }?.let { InfoText("Your best this season: $it pts", color = Dim) }
            }
            !finished -> {
                Heading("${f.boss.icon} ${f.boss.name}")
                InfoText((if (f.phase == 1) "Phase 1" else if (f.phase == 2) "Phase 2" else "Final phase") +
                    ". Boss ${f.bossHp} of ${f.boss.hp} HP. Your damage: ${f.damageDealt}. Your HP ${f.hp} of ${f.maxHp}.")
                ActionButton("⚔ Attack", { act(Tournament.Action.attack) }, spoken = "Attack", primary = true)
                ActionButton("💥 Heavy", { act(Tournament.Action.heavy) }, spoken = "Heavy strike")
                ActionButton("🛡 Defend", { act(Tournament.Action.defend) }, spoken = "Defend")
                if (log.isNotEmpty()) {
                    Heading("Tournament log, newest first")
                    for (l in log.take(10)) InfoText(l, color = Dim)
                }
            }
            else -> {
                Heading(if (f.won) "👑 Boss Defeated!" else "💀 Defeated")
                InfoText("${f.score} pts\n" + if (f.won) "Damage: ${f.damageDealt} pts\nSpeed bonus: ${f.speedBonus} pts\nSurvival bonus: ${f.survivalBonus} pts"
                    else "Damage dealt: ${f.damageDealt} pts\nNo speed or survival bonus.")
                InfoText("Your best this season: ${Tournament.best(season, game.store)} pts", color = Dim)
                ActionButton("Try Again", { fight = null; finished = false; opens++ }, spoken = "Try again", primary = true)
            }
        }
    }
}
