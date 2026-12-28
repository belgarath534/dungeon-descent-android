package com.dungeon.descent.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dungeon.descent.CommunityEnemyStore
import com.dungeon.descent.GameModel
import com.dungeon.descent.GlobalChat
import com.dungeon.descent.LairStore
import com.dungeon.descent.Music
import com.dungeon.descent.RunModel
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.CommunityEnemies
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.Home
import com.dungeon.descent.core.Lair
import com.dungeon.descent.core.Prestige
import kotlin.math.max

/**
 * 12.6 Heist Mode (LairView.swift): My Lair (the vault, raids on it), Build
 * (monsters by dungeon, traps, events, a puzzle, and their order) and Raid
 * (find a Lair and break into it). Every list is plain buttons, so it's quick
 * with TalkBack.
 */
@Composable
fun LairScreen(game: GameModel, back: () -> Unit, play: (index: Int) -> Unit) {
    val chat = remember { GlobalChat(game.store, game.chatBackend) }
    fun clock() = System.currentTimeMillis() / 1000.0
    var tab by remember { mutableStateOf("lair") }
    var save by remember { mutableStateOf(Lair.load(game.store)) }
    var plan by remember { mutableStateOf(save.plan ?: Lair.Plan(name = "")) }
    var owner by remember { mutableStateOf(chat.username ?: "") }
    var section by remember { mutableStateOf("monsters") }
    var source by remember { mutableStateOf(game.unlockedDungeons().firstOrNull() ?: GameData.dungeons[0]) }
    var message by remember { mutableStateOf("") }
    var askingTerms by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var now by remember { mutableDoubleStateOf(clock()) }
    // 12.7: the raid whose story is playing.
    var story by remember { mutableStateOf<Lair.Report?>(null) }
    story?.let { r ->
        androidx.activity.compose.BackHandler { story = null }
        RaidStoryScreen(r, game) { story = null; Speech.announce("Your Lair.", 0.3) }
        return
    }
    var charIndex by remember { mutableIntStateOf(game.characters.indices.firstOrNull { game.savedRun(it) == null } ?: -1) }
    // Save is mutable inside; a new copy makes Compose redraw.
    fun saved(s: Lair.Save) { Lair.save(s, game.store); save = s.copy() }

    fun hours(seconds: Double): String {
        val m = max(1, (seconds / 60).toInt())
        return if (m >= 60) "${m / 60} hour${if (m / 60 == 1) "" else "s"} ${m % 60} minutes" else "$m minutes"
    }
    fun vaultLine(): String {
        val p = save.plan ?: return "You don't have a Lair yet. Build one in the Build tab."
        val shield = if (Lair.shielded(save, now)) " Your shield is up for ${hours(save.shieldUntil - now)}." else ""
        return "Your vault holds ${Lair.vault(save, now)} gold, filling at ${Lair.rate(p)} an hour, up to ${Lair.cap(p)}.$shield"
    }
    fun ago(t: Double): String {
        val m = ((clock() - t) / 60).toInt()
        return when {
            m < 1 -> "Just now."
            m < 60 -> "$m minute${if (m == 1) "" else "s"} ago."
            m < 1440 -> "${m / 60} hour${if (m / 60 == 1) "" else "s"} ago."
            else -> "${m / 1440} day${if (m / 1440 == 1) "" else "s"} ago."
        }
    }
    val ownerLevel = game.characters.maxOfOrNull { it.persistLevel ?: 1 } ?: 1

    LaunchedEffect(Unit) {
        Lair.save(save, game.store)
        LairStore.load(game)
        CommunityEnemyStore.loadMine(game)
        LairStore.sync(game) { fresh ->
            save = Lair.load(game.store)
            now = clock()
            if (fresh.isNotEmpty()) Speech.announce("While you were away: " + fresh.joinToString(" ") { it.line } + " Open a raid under Raids on Your Lair to hear its story.", 1.5)
        }
        Music.track(Lair.sneakTrack)
        Speech.announce("Heists. Build your Lair to guard your gold, and raid other players' Lairs. " + vaultLine())
    }

    fun select(id: String) {
        tab = id
        message = ""
        now = clock()
        when (id) {
            "build" -> Speech.announce("Build your Lair. ${plan.summary}")
            "raid" -> { LairStore.load(game); Speech.announce("Raid. Pick a hero, then a Lair to break into.") }
            else -> Speech.announce("My Lair. " + vaultLine())
        }
    }

    fun add(step: Lair.Step) {
        val (p, no) = Lair.add(step, plan)
        if (no != null) { Speech.announce(no); return }
        plan = p
        Sfx.named("sfx-select")
        Speech.announce("Added ${step.label}. Room ${plan.steps.size}.")
    }

    fun move(i: Int, up: Boolean) {
        val p = Lair.move(plan, i, up) ?: return Speech.announce(if (up) "Already first." else "Already last.")
        plan = p
        val j = if (up) i - 1 else i + 1
        Sfx.named("sfx-select")
        Speech.announce("${plan.steps[j].label}, now room ${j + 1}.")
    }

    fun publish() {
        now = clock()
        plan = plan.copy(name = plan.name.trim())
        val s = save.copy()
        Lair.setPlan(plan, s, now)
        saved(s)
        message = "Saving…"
        LairStore.publish(game, s, owner.trim(), ownerLevel) { error ->
            message = error ?: ""
            if (error != null) Speech.announce(error)
            else {
                Sfx.named("sfx-unlock")
                Speech.announce("${plan.name} is online. Its vault fills at ${Lair.rate(plan)} gold an hour. Raiders can find it now.")
                tab = "lair"
            }
        }
    }

    fun startRaid(l: Lair.Listing) {
        val ch = game.characters.getOrNull(charIndex)
        if (ch == null || game.savedRun(charIndex) != null) { Speech.announce("Pick a hero who isn't on a run first."); return }
        if (!game.wallet.spendGold(Lair.entryFee)) { Speech.announce("You need ${Lair.entryFee} gold to enter."); return }
        RunModel.pendingLair = Lair.raid(l, clock())
        Sfx.named("sfx-select")
        play(charIndex)
        Speech.announce("${ch.name} slips into ${l.plan.name}, ${l.owner}'s Lair. ${l.plan.steps.size} rooms stand between you and the vault.", 1.5)
    }

    if (askingTerms) AlertDialog(
        onDismissRequest = { askingTerms = false },
        title = { Text("Before you post") },
        text = { Text("Your Lair's name and your name are seen by all players. By continuing you agree to the Dungeon Descent Terms of Service at dungen-descent.org/terms. There is no tolerance for objectionable content. Do you agree?") },
        confirmButton = { TextButton({ askingTerms = false; chat.agree(); publish() }) { Text("I agree") } },
        dismissButton = { TextButton({ askingTerms = false; Speech.announce("You need to agree to the Terms of Service to put your Lair online.") }) { Text("Cancel") } },
    )
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("Take your Lair offline?") },
        text = { Text("Its gold goes to your wallet. You can build a new one any time.") },
        confirmButton = {
            TextButton({
                confirmRemove = false
                val s = save.copy()
                val g = Lair.collect(s, clock(), game.wallet)
                LairStore.remove(game, s)
                s.plan = null
                saved(s)
                plan = Lair.Plan(name = "")
                Speech.announce("Your Lair is offline. $g gold from the vault went to your wallet.")
            }) { Text("Take it offline") }
        },
        dismissButton = { TextButton({ confirmRemove = false }) { Text("Cancel") } },
    )

    /** Buttons that work like tabs: the selected one is marked. */
    @Composable
    fun picker(items: List<Pair<String, String>>, selected: String, pick: (String) -> Unit) {
        items.forEachIndexed { i, (id, title) ->
            val on = id == selected
            ActionButton((if (on) "✓ " else "") + title, { pick(id) },
                spoken = title + (if (on) ", selected" else "") + ", ${i + 1} of ${items.size}", primary = on)
        }
    }

    Place("🗡 Heists", back) {
        ChoiceGroup(listOf(Choice("lair", "My Lair"), Choice("build", "Build"), Choice("raid", "Raid")), tab) { select(it) }
        when (tab) {
            "build" -> {
                Heading("🔨 Build Your Lair")
                InfoText("Up to ${Lair.maxMonsters} monsters (one can be a boss), ${Lair.maxTraps} traps, ${Lair.maxEvents} events and ${Lair.maxPuzzles} puzzle. Raiders meet them in the order you set, then reach your vault. Monsters fight at the raider's level.", color = Dim)
                InfoText("Your Lair: ${plan.summary}")
                Heading("Name")
                OutlinedTextField(plan.name, { plan = plan.copy(name = it) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Lair name, up to ${Lair.nameLimit} letters") })
                OutlinedTextField(owner, { owner = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Your name as the owner, seen by raiders") })
                Heading("Add to Your Lair")
                picker(listOf(
                    "monsters" to "👹 Monsters ${plan.count(Lair.Kind.MONSTER)}/${Lair.maxMonsters}",
                    "traps" to "⚠️ Traps ${plan.count(Lair.Kind.TRAP)}/${Lair.maxTraps}",
                    "events" to "✨ Events ${plan.count(Lair.Kind.EVENT)}/${Lair.maxEvents}",
                    "puzzle" to "🗝️ Puzzle ${plan.count(Lair.Kind.PUZZLE)}/${Lair.maxPuzzles}",
                    "order" to "↕️ Order ${plan.steps.size}",
                    "look" to "🎨 Look",
                ), section) { id ->
                    section = id
                    Speech.announce(when (id) {
                        "traps" -> "Traps. ${plan.count(Lair.Kind.TRAP)} of ${Lair.maxTraps}. You can add the same trap more than once."
                        "events" -> "Events from the game's dungeons. ${plan.count(Lair.Kind.EVENT)} of ${Lair.maxEvents}."
                        "puzzle" -> "Puzzle. Pick one. A raider who gets it wrong only takes half the gold."
                        "order" -> "Order. ${plan.steps.size} rooms, entrance first. Move each one up or down."
                        "look" -> "Look. Which dungeon your Lair's rooms look and sound like."
                        else -> "Monsters. ${plan.count(Lair.Kind.MONSTER)} of ${Lair.maxMonsters}. Pick a dungeon, then add monsters."
                    })
                }
                when (section) {
                    "traps" -> {
                        Heading("Traps")
                        for (t in Lair.traps) ActionButton("${t.icon} ${t.name}", { add(Lair.Step.trap(t.id)) },
                            spoken = "Add trap: ${t.name}. ${t.desc}")
                    }
                    "events" -> {
                        Heading("Events")
                        for (e in Lair.events) {
                            val added = plan.steps.any { it.kind == Lair.Kind.EVENT && it.ref == e.id }
                            ActionButton(e.name + if (added) " ✓" else "", { add(Lair.Step.event(e.id)) },
                                spoken = "Add event: ${e.name}, from ${e.from}" + if (added) ", already in your Lair" else "")
                        }
                    }
                    "puzzle" -> {
                        Heading("Puzzle")
                        for (p in Lair.puzzles) {
                            val chosen = plan.steps.any { it.kind == Lair.Kind.PUZZLE && it.ref == p.id }
                            ActionButton((if (chosen) "✓ " else "") + "${p.icon} ${p.name}", {
                                if (!chosen) {
                                    plan = plan.copy(steps = plan.steps.filter { it.kind != Lair.Kind.PUZZLE })
                                    add(Lair.Step.puzzle(p.id))
                                }
                            }, spoken = p.name + (if (chosen) ", selected. " else ". ") + p.desc, primary = chosen)
                        }
                    }
                    "look" -> {
                        Heading("Look")
                        for (d in game.unlockedDungeons()) {
                            val on = plan.theme == d
                            ActionButton((if (on) "✓ " else "") + d, { plan = plan.copy(theme = d); Speech.announce("$d selected.") },
                                spoken = d + if (on) ", selected" else "", primary = on)
                        }
                    }
                    "order" -> {
                        Heading("Order")
                        if (plan.steps.isEmpty()) InfoText("Nothing yet. Add monsters, traps, events and a puzzle first.", color = Dim)
                        else {
                            InfoText("Raiders start at room 1. Your vault is after the last room.", color = Dim)
                            plan.steps.forEachIndexed { i, s ->
                                Heading("Room ${i + 1}. ${s.label}")
                                Row(Modifier.fillMaxWidth()) {
                                    val m = Modifier.weight(1f).padding(horizontal = 2.dp)
                                    OutlinedButton({ move(i, true) }, m.semantics { contentDescription = "Move up, room ${i + 1}" }, enabled = i > 0) { Text("⬆ Up") }
                                    OutlinedButton({ move(i, false) }, m.semantics { contentDescription = "Move down, room ${i + 1}" }, enabled = i < plan.steps.size - 1) { Text("⬇ Down") }
                                    OutlinedButton({
                                        val label = plan.steps[i].label
                                        plan = plan.copy(steps = plan.steps.filterIndexed { j, _ -> j != i })
                                        Speech.announce("Removed $label.")
                                    }, m.semantics { contentDescription = "Remove room ${i + 1}" }) { Text("✕ Remove", color = Danger) }
                                }
                            }
                            Heading("💰 The Vault")
                            InfoText("After room ${plan.steps.size}.", color = Dim)
                        }
                    }
                    else -> {
                        Heading("Monsters")
                        val mine = "__mine"
                        picker(game.unlockedDungeons().map { it to it } + (mine to "⭐ My Enemies"), source) { id ->
                            source = id
                            Speech.announce(if (id == mine) "My Enemies: your community enemies and minions." else "$id monsters.")
                        }
                        InfoText("Only dungeons you've reached are here. Clear more dungeons to unlock their monsters.", color = Dim)
                        @Composable
                        fun monsterButton(m: Lair.Monster) = ActionButton("${m.icon} ${m.name}", { add(Lair.Step.monster(m)) },
                            spoken = "Add ${m.name}, ${m.tierLabel}. ${m.hp} HP, attack ${m.atkLo} to ${m.atkHi}. ${m.desc ?: ""}")
                        if (source == mine) {
                            val list = CommunityEnemyStore.mine.map { Lair.monster(it) } + Home.minions(game.store).map { Lair.monster(it) }
                            if (list.isEmpty()) InfoText("You have no community enemies or minions yet. Make an enemy in the Enemy Creator, or capture minions in the dungeon.", color = Dim)
                            for (m in list) monsterButton(m)
                        } else {
                            for ((tier, list) in Lair.monsters(source)) if (list.isNotEmpty()) {
                                Heading(Lair.tierLabel(tier))
                                for (m in list) monsterButton(m)
                            }
                        }
                    }
                }
                Heading("Save")
                if (message.isNotEmpty()) InfoText(message, color = Danger)
                ActionButton("✅ Save and put your Lair online", {
                    val o = owner.trim()
                    val problem = Lair.problem(plan) ?: when {
                        o.isEmpty() -> "Add your name as the owner."
                        CommunityEnemies.hasBadWord(o) || o.length < 2 -> "Please choose another owner name."
                        else -> null
                    }
                    if (problem != null) { message = problem; Speech.announce(problem) }
                    else if (chat.agreed) publish() else askingTerms = true
                }, spoken = "Save and put your Lair online", primary = true)
            }
            "raid" -> {
                Heading("🗡 Raid a Lair")
                InfoText("Entry costs ${Lair.entryFee} gold. Reach the vault and you take ${(Lair.stealShare * 100).toInt()} percent of its gold, and your fee back. Fall, and your fee stays in their vault. A heist never costs your hero a life, a level or their gold.", color = Dim)
                Heading("Who Goes In")
                if (game.characters.isEmpty()) InfoText("Create a character first.", color = Dim)
                game.characters.forEachIndexed { i, ch ->
                    val busy = game.savedRun(i) != null
                    val on = i == charIndex
                    ActionButton("${if (on) "✓ " else ""}${Prestige.label(ch)} — ${ch.cls} (Lv ${ch.persistLevel ?: 1})${if (busy) ", on a run" else ""}", {
                        if (busy) Speech.announce("${ch.name} is in the middle of a run. Finish it or leave it first.")
                        else { charIndex = i; Speech.announce("${ch.name} selected.") }
                    }, spoken = "${Prestige.label(ch)}, ${ch.cls}, level ${ch.persistLevel ?: 1}" + (if (busy) ", on a run" else "") + if (on) ", selected" else "", primary = on)
                }
                Heading("Lairs to Raid")
                val level = game.characters.getOrNull(charIndex)?.persistLevel ?: ownerLevel
                val list = LairStore.targets(game, level)
                when {
                    LairStore.loading && list.isEmpty() -> InfoText("Looking for Lairs…", color = Dim)
                    LairStore.failed && list.isEmpty() -> InfoText("Couldn't load the Lairs. Check your connection.", color = Dim)
                    list.isEmpty() -> InfoText("No Lairs to raid right now. Lairs with a shield up are hidden. Check back soon, and build your own in the meantime.", color = Dim)
                    else -> {
                        InfoText("Closest to your level and richest first.", color = Dim)
                        for (l in list.take(25)) ActionButton("${l.plan.name}, ${l.owner}'s Lair, about ${l.vault(now)} gold", { startRaid(l) },
                            spoken = "${l.plan.name}, ${l.owner}'s Lair, about ${l.vault(now)} gold. Level ${l.level}. ${l.plan.summary} Double tap to raid it.")
                    }
                }
                ActionButton("🔄 Refresh", { LairStore.load(game); now = clock(); Speech.announce("Refreshed.") })
            }
            else -> {
                Heading("🏰 My Lair")
                val p = save.plan
                if (p != null) {
                    InfoText("${p.name}. ${p.summary}")
                    Heading("The Vault")
                    InfoText(vaultLine())
                    ActionButton("💰 Collect ${Lair.vault(save, now)} gold", {
                        now = clock()
                        val s = save.copy()
                        val g = Lair.collect(s, now, game.wallet)
                        saved(s)
                        LairStore.vaultChanged(game, s)
                        Sfx.named(if (g > 0) "sfx-loot" else "sfx-select")
                        Speech.announce(if (g > 0) "Collected $g gold. Your vault starts filling again." else "The vault is empty.")
                    }, spoken = "Collect ${Lair.vault(save, now)} gold. Moves the gold into your wallet, where raiders can't reach it.", primary = true)
                    InfoText("Raiders can steal ${(Lair.stealShare * 100).toInt()} percent of what's in the vault. Collect often to keep it safe; a fuller vault tempts raiders, but also pays more.", color = Dim)
                    Heading("Raids on Your Lair")
                    if (save.reports.isEmpty()) InfoText("No one has raided your Lair yet.", color = Dim)
                    if (save.reports.isNotEmpty()) InfoText("Tap a raid to hear its story, room by room.", color = Dim)
                    for (r in save.reports) ActionButton("📻 " + (if (r.won) "💸 " else "🛡 ") + r.line + " " + ago(r.at), { story = r },
                        spoken = (if (r.won) "Robbed. " else "Defended. ") + r.line + " " + ago(r.at) + ". Press to hear the raid's story.")
                    Heading("Record")
                    InfoText("Raiders stopped: ${save.defended}. Times robbed: ${save.robbed}. Your raids: ${save.raidsWon} won, ${save.raidsLost} lost, ${save.goldStolen} gold stolen.")
                    ActionButton("🔨 Change your Lair", { select("build") }, spoken = "Change your Lair")
                    ActionButton("🗑 Take your Lair offline", { confirmRemove = true }, spoken = "Take your Lair offline")
                } else {
                    InfoText("Build a Lair in the Build tab: pick monsters from the dungeons you've reached, traps, events and a puzzle, and put them in order. Once it's online, its vault fills with gold, and other players try to break in.", color = Dim)
                    ActionButton("🔨 Build your Lair", { select("build") }, spoken = "Build your Lair", primary = true)
                }
            }
        }
    }
}
