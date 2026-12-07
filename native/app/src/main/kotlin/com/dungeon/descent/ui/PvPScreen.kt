package com.dungeon.descent.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.dungeon.descent.GameModel
import com.dungeon.descent.PvPArena
import com.dungeon.descent.PvPArena.Stage
import com.dungeon.descent.Speech
import com.dungeon.descent.core.GameData

/** The web version's #screen-multiplayer (PvPView.swift): fight another player by room code. */
@Composable
fun PvPScreen(game: GameModel, back: () -> Unit) {
    val arena = remember { PvPArena(game.tree) }
    var codeDraft by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { arena.status = "Connected. Select a character to begin."; Speech.announce(arena.status, 0.6) }
    DisposableEffect(Unit) { onDispose { if (arena.stage != Stage.lobby) arena.leave() } }

    Place("⚔️ PVP Arena", { arena.leave(); back() }) {
        InfoText("Beta — player versus player, with players on iPhone and the web too.", color = Dim)
        if (arena.stage == Stage.lobby) {
            Heading("Select Your Warrior")
            if (game.characters.isEmpty()) InfoText("No characters found. Create one in solo mode first.", color = Dim)
            for (ch in game.characters) {
                val chosen = arena.character?.created == ch.created
                ActionButton("${if (chosen) "✓ " else ""}${ch.name} — ${ch.race} ${ch.cls} · Lv ${ch.persistLevel ?: 1} · HP ${GameData.classInfo(ch.cls).maxHp}",
                    { arena.select(ch) }, spoken = "Select ${ch.name} for PVP battle" + if (chosen) ", selected" else "", primary = chosen)
            }
            ActionButton("🏟️ Create Room", { arena.create() }, spoken = "Create a new PVP room and get a code to share", enabled = arena.character != null, primary = true)
            InfoText("— or —", color = Dim)
            OutlinedTextField(codeDraft, { codeDraft = it.take(4).uppercase() }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Room code") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false))
            ActionButton("Join", { arena.join(codeDraft) }, spoken = "Join room with code", enabled = arena.character != null)
        }
        if (arena.status.isNotEmpty()) InfoText(arena.status)
        val c = arena.code
        if (c != null && arena.stage == Stage.room)
            InfoText("Your room code: $c", spoken = "Room code ${c.toList().joinToString(" ")}", color = Gold)
        if (arena.fighters.isNotEmpty() && arena.stage != Stage.lobby) {
            Heading("Warriors")
            for (p in arena.fighters) InfoText("${if (p.alive) "⚔️" else "💀"} ${p.name} · ${p.cls}${if (p.isMe) " (you)" else ""}${if (p.defending) " 🛡️" else ""} — ${p.hp}/${p.maxHp} HP",
                spoken = "${p.name} HP ${p.hp} of ${p.maxHp}${if (p.isMe) " (you)" else " (opponent)"}${if (p.defending) " defending" else ""}",
                color = if (!p.alive) Danger else if (p.isMe) Gold else Color(0xFF88AACC))
        }
        if (arena.stage == Stage.room)
            ActionButton(if (arena.readyPressed) "⏳ Waiting for opponent..." else "⚔️ Ready — FIGHT!", { arena.ready() },
                spoken = "Ready to fight", enabled = !arena.readyPressed, primary = true)
        if (arena.stage == Stage.battle) {
            ActionButton("⚔️ Attack", { arena.act(PvPArena.Action.attack) }, spoken = "Attack", enabled = arena.myTurn, primary = true)
            ActionButton("💥 Heavy Attack", { arena.act(PvPArena.Action.heavy) }, spoken = "Heavy attack", enabled = arena.myTurn)
            ActionButton("✨ Skill (5 SP)", { arena.act(PvPArena.Action.skill) }, spoken = "Skill, costs 5 SP. You have ${arena.mySp}", enabled = arena.myTurn)
            ActionButton("🛡️ Defend", { arena.act(PvPArena.Action.defend) }, spoken = "Defend", enabled = arena.myTurn)
            ActionButton("😤 Taunt", { arena.act(PvPArena.Action.taunt) }, spoken = "Taunt", enabled = arena.myTurn)
            InfoText(if (arena.myTurn) "Your turn" else "Opponent's turn", color = if (arena.myTurn) Gold else Dim)
            Heading("Emotes")
            ActionButton("GG!", { arena.emote("GG! Well played.") }, spoken = "Send GG emote")
            ActionButton("Nice!", { arena.emote("Nice one!") }, spoken = "Send nice one emote")
            ActionButton("Let's go!", { arena.emote("Let's go!") }, spoken = "Send lets go emote")
            ActionButton("Defeated! 😂", { arena.emote("You have been defeated! 😂") }, spoken = "Send you have been defeated emote")
        }
        if (arena.stage == Stage.over)
            ActionButton("🔄 Rematch", { arena.rematch() }, spoken = "Request a rematch", primary = true)
        if (arena.stage == Stage.battle || arena.stage == Stage.over) {
            Heading("Battle log, newest first")
            for (l in arena.log.reversed().take(15)) InfoText(l, color = Dim)
        }
    }
}
