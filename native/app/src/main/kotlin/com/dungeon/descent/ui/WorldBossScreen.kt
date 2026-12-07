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
import com.dungeon.descent.core.BattlePass
import com.dungeon.descent.core.SystemDice
import com.dungeon.descent.core.WorldBoss

/**
 * The Daily World Boss (WorldBossView.swift): today's boss, its shared HP
 * (every player's damage today, from the online ladder), your 10 strikes,
 * and the reward when it falls.
 */
@Composable
fun WorldBossScreen(game: GameModel, back: () -> Unit) {
    val dice = remember { SystemDice() }
    var day by remember { mutableStateOf(WorldBoss.day()) }
    var pick by remember { mutableIntStateOf(0) }
    /** Everyone's damage today; null while loading or offline. */
    var shared by remember { mutableStateOf<Int?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var top by remember { mutableStateOf(listOf<Cloud.Entry>()) }
    var log by remember { mutableStateOf(listOf<String>()) }
    var loads by remember { mutableIntStateOf(0) }
    var announce by remember { mutableStateOf(true) }
    val signedIn = Account.signedIn
    val mine = WorldBoss.myDamage(day, game.store)
    val left = WorldBoss.strikesLeft(day, game.store)
    /** Signed out, your damage isn't online yet, so it's added here. */
    val total = shared?.let { it + if (signedIn) 0 else mine }

    fun collect(d: WorldBoss.Day, t: Int?) {
        val r = WorldBoss.claim(d, t ?: return, game.store, game.wallet) ?: return
        game.refresh()
        Sfx.play(R.raw.sfx_victory)
        Speech.announce("${d.boss.name} has fallen! You earn ${r.first} gold and ${r.second} Soul Fragments.", 1.0)
    }

    LaunchedEffect(loads) {
        day = WorldBoss.day()
        val d = day
        Cloud.seasonTotal(game, d.season) { t ->
            shared = t
            Cloud.scores(game, d.season) { top = it ?: emptyList() }
            loaded = true
            val all = t?.let { it + if (Account.signedIn) 0 else WorldBoss.myDamage(d, game.store) }
            if (announce) Speech.announce(d.boss.intro + " " + WorldBoss.status(d, all) + " You have ${WorldBoss.strikesLeft(d, game.store)} strikes left today.", 0.6)
            announce = false
            collect(d, all)
            val y = WorldBoss.yesterday()
            if (WorldBoss.myDamage(y, game.store) > 0) Cloud.seasonTotal(game, y.season) { yt -> collect(y, yt) }
        }
    }

    Place("🐉 Daily World Boss", back) {
        Heading(day.boss.name)
        InfoText(day.boss.intro, color = Dim)
        val hp = WorldBoss.remaining(total ?: 0)
        InfoText("World boss, all players. " + (if (!loaded) "Loading..." else if (total == null) "HP can't be reached right now." else "${"%,d".format(hp)} / ${"%,d".format(WorldBoss.hp)} HP.") +
            "\nYour damage today: ${"%,d".format(mine)} · $left of ${WorldBoss.strikesPerDay} strikes left · ${WorldBoss.hoursLeft()}h until the next boss" +
            "\nKill reward: ${WorldBoss.goldReward} gold + ${WorldBoss.fragmentReward} Soul Fragments for everyone who struck",
            spoken = WorldBoss.status(day, if (loaded) total else 0) + " Your damage today: $mine. $left strikes left.")
        when {
            total != null && WorldBoss.remaining(total) == 0 ->
                InfoText("It has fallen. Everyone who struck it collects ${WorldBoss.goldReward} gold and ${WorldBoss.fragmentReward} Soul Fragments. A new boss comes at ${utcHour(0)}, your time.", color = Gold)
            left > 0 -> {
                Heading("Choose your champion")
                if (game.characters.isEmpty()) InfoText("No characters. Create one first.", color = Dim)
                else ChoiceGroup(game.characters.mapIndexed { i, c -> Choice("$i", "${c.name} — ${c.cls}", "Level ${c.persistLevel ?: 1}") }, "$pick") {
                    pick = it.toInt(); Speech.announce("${game.characters[pick].name} selected.")
                }
                ActionButton("⚔ Strike ($left left today)", {
                    val ch = game.characters.getOrNull(pick) ?: run { Speech.announce("Please select a character."); return@ActionButton }
                    val s = WorldBoss.strike(day, ch.persistLevel ?: 1, game.store, dice) ?: run { Speech.announce("No strikes left today."); return@ActionButton }
                    Sfx.play(if (s.crit) R.raw.sfx_heavy_hit else R.raw.sfx_attack)
                    game.pass(BattlePass.Event.WorldBossStrike)
                    val line = (if (s.crit) "💥 Critical! " else "⚔ ") + "${ch.name} deals ${s.damage} damage. ${s.taunt}"
                    log = listOf(line) + log
                    if (signedIn) shared = (shared ?: 0) + s.damage
                    val now = shared?.let { it + if (signedIn) 0 else WorldBoss.myDamage(day, game.store) }
                    Speech.announce(line + (now?.let { " ${"%,d".format(WorldBoss.remaining(it))} HP left." } ?: "") +
                        " ${WorldBoss.strikesLeft(day, game.store)} strikes left.", latest = true)
                    if (signedIn) Account.uploadLadder(game, s.myTotal, day.season, ch.name) { loads++ } else loads++
                }, spoken = "Strike ${day.boss.name}. $left strikes left today.", enabled = game.characters.isNotEmpty(), primary = true)
            }
            else -> InfoText("You've used all ${WorldBoss.strikesPerDay} strikes today. Come back tomorrow for a new boss.")
        }
        if (!signedIn) InfoText("Sign in (Settings, Account) so your damage counts for everyone. Signed out, it only counts on this device.", color = Dim)
        if (log.isNotEmpty()) {
            Heading("Strike log")
            for (l in log.take(10)) InfoText(l, color = Dim)
        }
        if (top.isNotEmpty()) {
            Heading("🏆 Today's Top Damage")
            top.forEachIndexed { i, e -> InfoText("${i + 1}. ${e.username} — ${"%,d".format(e.score)}", color = if (i == 0) Gold else Dim) }
        }
    }
}
