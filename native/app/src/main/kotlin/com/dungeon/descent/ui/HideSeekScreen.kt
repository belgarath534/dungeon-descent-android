package com.dungeon.descent.ui

import androidx.compose.foundation.layout.fillMaxWidth

import androidx.compose.ui.Modifier

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.R
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.HideAndSeek
import com.dungeon.descent.core.SystemDice
import kotlinx.coroutines.delay

/**
 * Hide and Seek (HideSeekView.swift), single player. The Darkness Swallower is
 * heard, not seen: its growl moves left and right with where it is and gets
 * louder as it closes in, so headphones help.
 */
@Composable
fun HideSeekScreen(game: com.dungeon.descent.GameModel, back: () -> Unit) {
    val mp = remember { com.dungeon.descent.HideSeekMultiplayer(game.tree) }
    var mpMode by remember { mutableStateOf(false) }
    val dice = remember { SystemDice() }
    var hs by remember { mutableStateOf<HideAndSeek?>(null) }
    var ended by remember { mutableStateOf<HideAndSeek.Outcome?>(null) }
    var desc by remember { mutableStateOf("You stand still, listening.") }
    var event by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    // While it is far off, a listening beat: its footstep, then you can move again.
    var lockId by remember { mutableIntStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    @Suppress("UNUSED_EXPRESSION") tick

    DisposableEffect(Unit) { onDispose { Sfx.stopLoop() } }
    LaunchedEffect(hs) {
        val h = hs ?: return@LaunchedEffect
        delay(1500)
        if (h.active && hs === h) Sfx.startLoop(R.raw.monster_growl, h.volume.toFloat(), h.pan.toFloat())
    }
    LaunchedEffect(lockId) {
        if (lockId == 0) return@LaunchedEffect
        delay(700)
        hs?.takeIf { it.active }?.let { Sfx.play(R.raw.monster_footstep, it.volume.toFloat(), it.pan.toFloat()) }
        delay(1500)
        locked = false
    }

    fun start() {
        hs = HideAndSeek.start(dice)
        ended = null; desc = "You stand still, listening."; event = ""; locked = false
        Speech.announce("Hide and Seek begins. Something is in here with you — the Darkness Swallower. Find the way out before it finds you. Use North, South, East, or West to move, or Hide to try to lose it. Use headphones — you can hear which direction it is in.")
    }

    fun finish(o: HideAndSeek.Outcome) {
        ended = o
        Sfx.stopLoop()
        if (o == HideAndSeek.Outcome.caught) {
            Sfx.play(R.raw.jump_scare)
            Speech.announce("Caught. It found you. Try again, or return to the menu.")
        } else {
            Sfx.play(R.raw.sfx_unlock)
            Speech.announce("You escaped. You made it out alive.")
        }
    }

    fun move(dir: HideAndSeek.Direction) {
        val h = hs ?: return
        if (!h.active || locked) return
        val s = h.move(dir, dice)
        tick++
        if (s.outcome == HideAndSeek.Outcome.wall) { Speech.announce(s.spoken); return }
        Sfx.play(R.raw.sfx_footstep)
        desc = s.desc; event = s.event
        when (s.outcome) {
            HideAndSeek.Outcome.caught -> { finish(s.outcome); return }
            HideAndSeek.Outcome.escaped -> { finish(s.outcome); return }
            else -> {}
        }
        Sfx.moveLoop(h.volume.toFloat(), h.pan.toFloat())
        Speech.announce(s.spoken)
        if (!h.chasing) { locked = true; lockId++ }
    }

    fun hide() {
        val h = hs ?: return
        if (!h.active) return
        val s = h.hide(dice)
        tick++
        event = s.event
        if (s.outcome == HideAndSeek.Outcome.caught) { finish(s.outcome); return }
        Sfx.moveLoop(h.volume.toFloat(), h.pan.toFloat())
        Speech.announce(s.spoken)
    }

    Place("🕯️ Hide and Seek", { if (mpMode) mp.leave(); back() }) {
        if (mpMode) { HideSeekTogether(game, mp) { mp.leave(); mpMode = false }; return@Place }
        val h = hs
        val o = ended
        when {
            o != null -> {
                Heading(if (o == HideAndSeek.Outcome.caught) "Caught" else "Escaped")
                InfoText(if (o == HideAndSeek.Outcome.caught) "It found you. Try again — the way out is different every time."
                    else "You made it out. It is still in there, waiting for the next one.")
                ActionButton("↻ Try Again", ::start, spoken = "Play Hide and Seek again", primary = true)
            }
            h != null -> {
                InfoText("Move ${h.moves}. It is ${h.distance} ${if (h.distance == 1) "room" else "rooms"} away." +
                    if (h.items > 0) " ${h.items} hiding ${if (h.items == 1) "spot" else "spots"} found." else "",
                    color = if (h.chasing) Danger else Dim)
                InfoText(desc + if (event.isNotEmpty()) "\n$event" else "", spoken = "Current room. $desc $event")
                ActionButton("▲ North", { move(HideAndSeek.Direction.north) }, spoken = "Move north", enabled = !locked)
                ButtonRow("◄ West" to { move(HideAndSeek.Direction.west) }, "Move west", !locked,
                    "East ►" to { move(HideAndSeek.Direction.east) }, "Move east", !locked)
                ActionButton("▼ South", { move(HideAndSeek.Direction.south) }, spoken = "Move south", enabled = !locked)
                ActionButton("🫥 Hide", ::hide, spoken = "Hide and try to lose the thing following you")
            }
            else -> {
                InfoText("Something is in here with you. Find the way out before it finds you first. BETA.", color = Dim)
                ActionButton("▶ Single Player", ::start, spoken = "Begin Hide and Seek alone", primary = true)
                ActionButton("👥 Multiplayer", {
                    mpMode = true
                    game.characters.firstOrNull()?.let { mp.myName = it.name }
                    Speech.announce("Multiplayer. Up to five players find the way out together. Choose your name, then create a room or join one.")
                }, spoken = "Multiplayer, up to five players together")
            }
        }
    }
}

/** Multiplayer (hs-mp-lobby, the shared run, hs-mp-end-results). */
@Composable
private fun HideSeekTogether(game: com.dungeon.descent.GameModel, mp: com.dungeon.descent.HideSeekMultiplayer, back: () -> Unit) {
    var codeDraft by remember { mutableStateOf("") }
    @Suppress("UNUSED_VARIABLE") val n = mp.myName
    if (mp.status.isNotEmpty() && mp.stage != com.dungeon.descent.HideSeekMultiplayer.Stage.playing) InfoText(mp.status, color = Dim)
    when (mp.stage) {
        com.dungeon.descent.HideSeekMultiplayer.Stage.lobby -> {
            Heading("Your Name")
            for (ch in game.characters) {
                val chosen = mp.myName == ch.name
                ActionButton((if (chosen) "✓ " else "") + ch.name, { mp.myName = ch.name; Speech.announce("You'll play as ${ch.name}.") },
                    spoken = "Play as ${ch.name}" + if (chosen) ", selected" else "", primary = chosen)
            }
            ActionButton("🏟️ Create Room", { mp.create() }, spoken = "Create a room and get a code to share", primary = true)
            androidx.compose.material3.OutlinedTextField(codeDraft, { codeDraft = it.take(4).uppercase() }, Modifier.fillMaxWidth(), singleLine = true,
                label = { androidx.compose.material3.Text("Room code") })
            ActionButton("Join", { mp.join(codeDraft) }, spoken = "Join room with code")
            ActionButton("← Back", back, spoken = "Back to Hide and Seek")
        }
        com.dungeon.descent.HideSeekMultiplayer.Stage.room -> {
            mp.code?.let { c -> InfoText("Room code: $c", spoken = "Room code ${c.toList().joinToString(" ")}", color = Gold) }
            Heading("Players")
            for (p in mp.lobby) InfoText("${if (p.ready) "✓" else "…"} ${p.name}${if (p.id == mp.myId) " (you)" else ""}",
                spoken = "${p.name}${if (p.id == mp.myId) ", you" else ""}, ${if (p.ready) "ready" else "not ready"}")
            ActionButton(if (mp.readyPressed) "⏳ Ready" else "✓ Ready", { mp.ready() }, spoken = "Ready", enabled = !mp.readyPressed)
            if (mp.isHost) ActionButton("▶ Start", { mp.start() }, spoken = "Start the run", primary = true)
            ActionButton("← Back", back, spoken = "Leave the room")
        }
        com.dungeon.descent.HideSeekMultiplayer.Stage.playing -> {
            val me = mp.me
            InfoText("🫥 ${mp.items} shared hiding spot${if (mp.items == 1) "" else "s"}. " +
                if (me?.caught == true) "You're caught." else if (me?.escaped == true) "You escaped." else "${mp.distance} ${if (mp.distance == 1) "room" else "rooms"} away",
                color = if (mp.distance <= com.dungeon.descent.core.HideAndSeek.chaseDistance) Danger else Dim)
            Heading("Players")
            for (p in mp.players) InfoText("${p.name}${if (p.id == mp.myId) " (you)" else ""} — ${if (p.escaped) "🚪 escaped" else if (p.caught) "⛓️ caught" else "🚶 exploring"}")
            InfoText(mp.desc, spoken = "Current room. ${mp.desc}")
            val out = me == null || me.caught || me.escaped
            ActionButton("▲ North", { mp.move(com.dungeon.descent.core.HideAndSeek.Direction.north) }, spoken = "Move north", enabled = !out)
            ButtonRow("◄ West" to { mp.move(com.dungeon.descent.core.HideAndSeek.Direction.west) }, "Move west", !out,
                "East ►" to { mp.move(com.dungeon.descent.core.HideAndSeek.Direction.east) }, "Move east", !out)
            ActionButton("▼ South", { mp.move(com.dungeon.descent.core.HideAndSeek.Direction.south) }, spoken = "Move south", enabled = !out)
            ActionButton("🫥 Hide", { mp.hide() }, spoken = "Hide", enabled = !out)
            ActionButton("← Leave", back, spoken = "Leave the run")
        }
        com.dungeon.descent.HideSeekMultiplayer.Stage.ended -> {
            val escaped = mp.players.count { it.escaped }
            Heading(if (escaped == 0) "Caught" else if (escaped == mp.players.size) "Escaped" else "Some Made It Out")
            for (p in mp.players) InfoText("${if (p.escaped) "🚪" else "⛓️"} ${p.name}${if (p.id == mp.myId) " (you)" else ""} — ${if (p.escaped) "escaped" else "caught"}")
            ActionButton("↻ Try Again", back, spoken = "Back to Hide and Seek", primary = true)
        }
    }
}
