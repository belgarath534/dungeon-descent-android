package com.dungeon.descent.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.dungeon.descent.GameModel
import com.dungeon.descent.HuntModel
import com.dungeon.descent.Speech
import com.dungeon.descent.TrackModel
import com.dungeon.descent.core.Compass
import com.dungeon.descent.core.Hunt
import com.dungeon.descent.core.Tracking

/** #screen-hunting (HuntingGroundsView.swift): the relaxing hunt and tracking a beast. */
@Composable
fun HuntingGroundsScreen(game: GameModel, back: () -> Unit) {
    val track = TrackModel.hunt
    if (track != null) {
        BackHandler { TrackModel.leave(); Speech.announce("The Hunting Grounds.") }
        TrackScreen(track)
        return
    }
    val xp = Hunt.xp(game.store)
    val rank = Hunt.rank(xp)
    val next = Hunt.next(rank)
    @Suppress("UNUSED_EXPRESSION") HuntModel.version
    LaunchedEffect(Unit) {
        Speech.announce("The Hunting Grounds. Bounty Rank ${rank.rank}. " +
            if (HuntModel.active) "Your hunter is active in the forest." else "Choose a hunter, then track today's bounties or a legend, or send your hunter on a relaxing hunt.", 0.6)
    }
    val leave = {
        if (HuntModel.active) Speech.announce("You step away. The hunt continues without you.")
        back()
    }
    Place("🌲 Hunting Grounds", leave) {
        InfoText("🏹 Bounty Rank ${rank.rank}: ${rank.name}. ${rank.desc}\n$xp of ${next.xpNeeded} XP",
            spoken = "Bounty Rank ${rank.rank}, ${rank.name}. ${rank.desc} $xp of ${next.xpNeeded} XP.")
        val hunterCh = game.characters.getOrNull(HuntModel.charIndex)
        if (!HuntModel.active) {
            Heading("Select Hunter")
            if (game.characters.isEmpty()) InfoText("No characters. Create one first.", color = Dim)
            else ChoiceGroup(game.characters.mapIndexed { i, c -> Choice("$i", "${c.name} — ${c.cls}", "Level ${c.persistLevel ?: 1}") },
                "${HuntModel.charIndex}") {
                HuntModel.charIndex = it.toInt()
                Speech.announce("${game.characters[HuntModel.charIndex].name} selected.")
            }

            Heading("🎯 Track a Beast")
            InfoText("Hunt by sound: listen for its call, read its tracks, sneak up and strike. Best with headphones.", color = Dim)
            fun go(p: Tracking.Prey, bounty: Boolean) {
                val ch = hunterCh ?: run { Speech.announce("Select a character first."); return }
                TrackModel.begin(p.id, ch, bounty, game)
            }
            val done = Tracking.bountyState(game.store).done
            InfoText("Today's bounties (double gold)", color = Gold)
            for (p in Tracking.bounties(rank.rank)) {
                val isDone = p.id in done
                ActionButton("${if (isDone) "✓" else p.icon} ${p.name} — ${if (isDone) "done" else "${p.gold * 2} gold"}", { go(p, true) },
                    spoken = if (isDone) "${p.name} bounty, done today" else "Bounty: ${p.name}, ${p.gold * 2} gold",
                    enabled = !isDone && hunterCh != null)
            }
            val free = Tracking.common.filter { it.rank <= rank.rank }
            ActionButton("🌲 Free Hunt (a random beast)", { free.randomOrNull()?.let { go(it, false) } },
                spoken = "Free hunt, a random beast", enabled = hunterCh != null)
            InfoText("Legends", color = Gold)
            val slain = Tracking.legendsSlain(game.store)
            for (p in Tracking.legends) {
                val open = rank.rank >= p.rank
                val killed = p.id in slain
                ActionButton("${if (killed) "✓" else if (open) p.icon else "🔒"} ${p.name} — ${if (open) "${p.gold} gold" else "Rank ${p.rank}"}", { go(p, false) },
                    spoken = if (open) "Legend: ${p.name}, ${p.gold} gold${if (killed) ", slain before" else ""}" else "${p.name}, locked until Bounty Rank ${p.rank}",
                    enabled = open && hunterCh != null)
            }
            val trophies = Tracking.trophies(game.store)
            if (trophies.isNotEmpty())
                InfoText("🏆 Trophies: " + Tracking.prey.mapNotNull { p -> trophies[p.id]?.let { "${p.trophy} ×$it" } }.joinToString(", "))
        }

        Heading("🌙 Relaxing Hunt")
        InfoText("Your hunter wanders the forest on their own while Lewis narrates. Keep playing anywhere in the game.", color = Dim)
        val h = HuntModel.hunter
        InfoText("Hunter: ${h?.name ?: hunterCh?.name ?: "None selected"}\n" +
            "Status: ${if (HuntModel.active) "Hunting..." else "Idle"}\n" +
            "HP: ${if (HuntModel.active && h != null) "${h.hp} of ${h.maxHp}" else "—"}\n" +
            "Enemies slain: ${h?.kills ?: 0}. Items found: ${h?.items ?: 0}. Gold earned: ${h?.gold ?: 0}.")
        if (HuntModel.active) ActionButton("📯 Call Back Hunter", { HuntModel.stop() }, spoken = "Call hunter back from the forest")
        else ActionButton("🌲 Enter The Forest", { HuntModel.start(game) }, spoken = "Send hunter into the forest",
            enabled = game.characters.isNotEmpty(), primary = true)
        if (HuntModel.log.isNotEmpty()) {
            Heading("Hunt Log, newest first")
            for (l in HuntModel.log.takeLast(30).asReversed()) InfoText(l, color = Dim)
        }
    }
}

/** The tracking screen (HuntTrackView). */
@Composable
private fun TrackScreen(h: Tracking.Hunt) {
    @Suppress("UNUSED_EXPRESSION") TrackModel.version
    val p = h.prey
    Place("${p.icon} ${p.name}${if (h.bounty) " · Bounty" else ""}${if (p.legendary) " · Legend" else ""}",
        { TrackModel.leave(); Speech.announce("The Hunting Grounds.") }) {
        val fightShown = h.phase == Tracking.Phase.fight || h.preyHp < h.preyMax
        InfoText("❤️ ${h.hp} / ${h.maxHp} HP · 🩹 ${h.bandages}" +
            (if (fightShown) "\n${p.icon} ${h.preyHp} / ${h.preyMax} HP" else "") +
            (if (h.phase == Tracking.Phase.tracking) "\n⏳ ${Tracking.maxTurns - h.turns} turns before the trail goes cold" else ""),
            spoken = "Your HP ${h.hp} of ${h.maxHp}, ${h.bandages} bandages." +
                (if (fightShown) " ${p.name}: ${h.preyHp} of ${h.preyMax} HP." else "") +
                (if (h.phase == Tracking.Phase.tracking) " ${Tracking.maxTurns - h.turns} turns left." else ""))
        when (h.phase) {
            Tracking.Phase.tracking -> {
                val s = TrackModel.sneak
                ActionButton(if (s) "🤫 Sneaking (quiet, slower)" else "🚶 Walking (fast, loud)", {
                    TrackModel.sneak = !s
                    Speech.announce(if (!s) "Sneaking. Quiet, but the beast moves more." else "Walking. Fast, but loud. It may hear you.")
                }, spoken = if (s) "Sneaking. Switch to walking" else "Walking. Switch to sneaking")
                val verb = if (s) "Sneak" else "Walk"
                ActionButton("▲ North", { TrackModel.move(Compass.north) }, spoken = "$verb north")
                ButtonRow("◄ West" to { TrackModel.move(Compass.west) }, "$verb west", true,
                    "East ►" to { TrackModel.move(Compass.east) }, "$verb east", true)
                ActionButton("▼ South", { TrackModel.move(Compass.south) }, spoken = "$verb south")
                ActionButton("👂 Listen", { TrackModel.listen() }, spoken = "Listen. Its call comes from where it is")
                ActionButton("🐾 Search for Tracks", { TrackModel.search() }, spoken = "Search for tracks")
            }
            Tracking.Phase.found -> {
                ActionButton("🗡 Ambush", { TrackModel.ambush() }, spoken = "Ambush: strike from hiding for huge damage, if it hasn't noticed you", primary = true)
                ActionButton("🪤 Set a Trap", { TrackModel.trap() }, spoken = "Set a trap: catch it for two turns. It might slip away")
                ActionButton("⚔ Face It", { TrackModel.face() }, spoken = "Face it")
            }
            Tracking.Phase.fight -> {
                ActionButton("⚔ Attack", { TrackModel.strike(Tracking.Strike.attack) }, spoken = "Attack, ${h.atkLo} to ${h.atkHi} damage", primary = true)
                ActionButton("🔨 Heavy", { TrackModel.strike(Tracking.Strike.heavy) }, spoken = "Heavy strike, much harder but can miss")
                ActionButton("🛡 Defend", { TrackModel.strike(Tracking.Strike.defend) }, spoken = "Defend: strike for half and take a quarter")
                ActionButton("🩹 Bandage (${h.bandages})", { TrackModel.strike(Tracking.Strike.bandage) }, spoken = "Bandage, heals a third of your HP. ${h.bandages} left.")
            }
            else -> {
                TrackModel.result?.let { InfoText(it) }
                ActionButton("🌲 Back to the Hunting Grounds", { TrackModel.leave(); Speech.announce("The Hunting Grounds.") },
                    spoken = "Back to the Hunting Grounds", primary = true)
            }
        }
        if (TrackModel.log.isNotEmpty()) {
            Heading("What the narrator said, newest first")
            for (l in TrackModel.log.take(10)) InfoText(l, color = Dim)
        }
        if (h.phase == Tracking.Phase.tracking || h.phase == Tracking.Phase.found)
            ActionButton("🏳 Give Up the Hunt", { TrackModel.leave(); Speech.announce("You give up the hunt.") }, spoken = "Give up the hunt")
    }
}
