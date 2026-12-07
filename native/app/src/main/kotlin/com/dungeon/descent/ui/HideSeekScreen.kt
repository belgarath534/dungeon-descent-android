package com.dungeon.descent.ui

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
fun HideSeekScreen(back: () -> Unit) {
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

    Place("🕯️ Hide and Seek", back) {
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
                InfoText("Multiplayer, for up to five players, is coming with online play.", color = Dim)
            }
        }
    }
}
