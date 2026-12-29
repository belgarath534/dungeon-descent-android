package com.dungeon.descent.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dungeon.descent.GunBelt
import com.dungeon.descent.RunModel
import com.dungeon.descent.RunModel.Phase
import com.dungeon.descent.core.ConductorHall
import com.dungeon.descent.core.EchoChamber
import com.dungeon.descent.core.Item
import com.dungeon.descent.core.Multiclass
import com.dungeon.descent.core.StalkerFloor
import com.dungeon.descent.core.Subclasses
import com.dungeon.descent.core.Gambler
import com.dungeon.descent.core.PlayerAction
import com.dungeon.descent.core.Progression
import com.dungeon.descent.core.Run
import com.dungeon.descent.core.Skills
import com.dungeon.descent.core.Spells
import com.dungeon.descent.Speech

/**
 * The run. Top to bottom: your status, what is happening (the room, the
 * fight, the event, the shop...), the actions for it, your bag, and the log.
 * Each part has a heading, so TalkBack's heading navigation moves between them.
 */
@Composable
fun DungeonScreen(model: RunModel, onLeave: () -> Unit) {
    // Kotlin's Run changes in place: reading the version makes this redraw after every action.
    @Suppress("UNUSED_VARIABLE") val v = model.version
    // The run's music and ambience, changing as it does (playMusic).
    val track = model.musicTrack
    LaunchedEffect(track) { when (track) { null -> {}; "" -> com.dungeon.descent.Music.silence(); else -> com.dungeon.descent.Music.track(track) } }
    val ambience = model.ambientKey
    LaunchedEffect(ambience) { com.dungeon.descent.Music.ambient(ambience) }
    if (model.musicPlayerOpen) {
        BackHandler { model.closeMusicPlayer() }
        Place("🎵 Music Player", model::closeMusicPlayer, "Back to Dungeon") { MusicPlayerPanel(model.game) }
        return
    }
    model.blacksmith?.let { b ->
        BackHandler { model.closeBlacksmith() }
        BlacksmithScreen(b, model::closeBlacksmith)
        return
    }
    if (model.showingHome) {
        BackHandler { model.closeHome() }
        HomeScreen(model)
        return
    }
    var settings by remember { mutableStateOf(false) }
    if (settings) {
        BackHandler { settings = false; Speech.announce("Settings closed.") }
        SettingsScreen(model.game) { settings = false; Speech.announce("Settings closed.") }
        return
    }
    if (model.trueEnding) {
        TrueEndingScreen(model, onLeave)
        return
    }
    val r = model.run
    var bagOpen by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<RunPage?>(null) }
    // Stats, Spirits, the Skill Book and Flee are for exploring.
    if (page != null && model.phase != Phase.exploring) page = null
    if (page != null) BackHandler { page = null; Speech.announce("Closed.") }
    var spells by remember { mutableStateOf<SpellPage?>(null) }
    // Casting is for a fight; the shop and the book wait for exploring.
    if (spells == SpellPage.cast && model.phase != Phase.fighting) spells = null
    if ((spells == SpellPage.shop || spells == SpellPage.book) && model.phase != Phase.exploring) spells = null

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading("Floor ${r.floor}: ${model.roomTitle}", big = true)
        Status(r, model.game.settings.hunterEarsOnly)
        if (model.eventText.isNotEmpty()) InfoText(model.eventText, color = Dim)
        if (model.roomText.isNotEmpty() && model.phase == Phase.exploring) InfoText(model.roomText)

        val retry = model.bossRetry
        val card = model.startCard
        val preview = model.bossPreview
        // The opening cards sit above the room, so you can move on whenever you like.
        if (card != null) StartCardPanel(model, card)
        when {
            preview != null -> BossPreviewPanel(model, preview)
            model.musicBoxTutorial -> {
                LaunchedEffect(Unit) {
                    Speech.announce("New enemy encountered. The Music Box. This enemy fights differently. Your turn: attack or use skills normally. " +
                        "After you attack, the melody plays and you cannot act. Each of its 3 notes deals damage; defending halves it. " +
                        "Then the melody ends and your turn returns. Tip: defend before attacking.", 0.6)
                }
                Heading("✦ New Enemy Encountered ✦")
                Heading("🎵 The Music Box", big = true)
                InfoText("This enemy fights differently.")
                InfoText("⚔ Your turn: Attack or use skills normally.")
                InfoText("🎵 After you attack: The melody plays. You cannot act.")
                InfoText("💀 3 damage ticks: Each note deals damage. Defending reduces this by 50%.")
                InfoText("✦ Then: Melody ends. Your turn returns. Repeat.")
                InfoText("Tip: Defend before attacking to reduce melody damage.", color = Dim)
                ActionButton("I understand — Begin the Fight ⚔", model::closeMusicBoxTutorial, spoken = "I understand. Begin the fight", primary = true)
            }
            page != null && retry == null && model.levelUp == null -> when (page!!) {
                RunPage.stats -> StatsPage(model) { page = null }
                RunPage.spirits -> SpiritsPage(model) { page = null }
                RunPage.skills -> SkillBookPage(model) { page = null }
                RunPage.flee -> {
                    Heading("🚪 Flee the Dungeon?")
                    InfoText("${r.name} is on floor ${r.floor}. Your progress will be saved and you can return later.")
                    ActionButton("Flee", {
                        page = null
                        Speech.announce("You fled the dungeon. Progress saved at floor ${r.floor}.")
                        model.fleeDungeon(); onLeave()
                    }, spoken = "Flee the dungeon and return to the character list", primary = true)
                    ActionButton("Keep Fighting", { page = null; Speech.announce("Back to exploring.") })
                }
            }
            spells != null && retry == null && model.rhythm == null && model.riddle == null && model.levelUp == null ->
                SpellsPanel(model, spells!!, onPage = { spells = it })
            retry != null -> {
                Heading("Boss Retry")
                InfoText("${retry.boss} defeated you. Fight again from full strength for ${retry.penalty} gold?")
                ButtonPair("Retry", { model.acceptBossRetry(true) }, "Give up", { model.acceptBossRetry(false) })
            }
            model.rhythm != null -> {
                Heading("🌊 Answer the Call")
                val st = model.rhythm
                InfoText(when (st) {
                    RunModel.RhythmStage.listen -> "Listen…"
                    RunModel.RhythmStage.beat -> "Beat ${model.rhythmBeat} of 3"
                    RunModel.RhythmStage.tap -> "Now tap. Match the rhythm. ${model.rhythmTaps} of 3."
                    RunModel.RhythmStage.won -> "You answered the call."
                    else -> "You hesitated."
                })
                // One big button, the same stop for every tap.
                ActionButton("Answer the Call", model::rhythmTap,
                    spoken = "Answer the call. Tap three times to the rhythm",
                    enabled = st == RunModel.RhythmStage.tap, primary = true)
            }
            model.gambling -> {
                val stake = Gambler.stake(r)
                Heading("🎲 Gambler's Spirit")
                InfoText("Bet the $stake gold you earned this floor on a coin flip. Win, it doubles (+$stake). Lose, half of it is gone (-${stake / 2}).")
                ActionButton("🎲 Flip the Coin", { model.gamble(true) },
                    spoken = if (stake == 0) "Flip the coin. You haven't earned gold on this floor yet." else "Flip the coin for $stake gold", primary = true)
                ActionButton("Keep It for Later", { model.gamble(false) })
            }
            Subclasses.pending(r) && model.phase != Phase.fighting -> SubclassChoice(model)
            model.medusaChoice -> {
                Heading("🐍 Medusa Falls")
                InfoText("She is down. Her eyes are still closed. Raise the shield and end it, or lower it and wait.")
                ActionButton("🛡 Raise the Shield", model::medusaRaise, spoken = "Raise the shield. Her gaze reflects and she turns to stone.", primary = true)
                ActionButton("🤝 Lower the Shield", model::medusaLower, spoken = "Lower the shield. Close your eyes and wait.")
            }
            model.riddle != null -> {
                val q = model.riddle!!
                Heading("❓ The Boss Speaks")
                InfoText(q.question)
                InfoText("${model.riddleSeconds} seconds", spoken = "${model.riddleSeconds} seconds left", color = Danger)
                q.answers.forEachIndexed { i, a ->
                    ActionButton("${i + 1}. $a", { model.answerRiddle(i) }, spoken = "Answer ${i + 1}: $a")
                }
            }
            model.hunterChoice -> {
                Heading("🏹 The Hunter")
                val where = if (model.game.settings.hunterEarsOnly) "It has found you."
                    else "It is ${r.hunter?.dist ?: 1} room${if ((r.hunter?.dist ?: 1) == 1) "" else "s"} away."
                InfoText("$where Fight it, or sprint into the next room.", color = Danger)
                ActionButton("⚔ Fight the hunter", model::hunterFight, spoken = "Fight the hunter. It is a boss: there is no fleeing.", primary = true)
                ActionButton("🏃 Run", model::hunterRun, spoken = "Run, and sprint into the next room")
            }
            model.levelUp != null -> LevelUp(model)
            Multiclass.choosing(r) -> ClassLevel(model)
            r.skillChoices.isNotEmpty() && model.phase != Phase.fighting -> SkillChoice(model)
            else -> when (model.phase) {
                Phase.exploring -> when {
                    r.conductor != null -> ConductorPanel(model)
                    r.stalker != null -> StalkerPanel(model)
                    else -> Exploring(model, onSpells = { spells = it }, onPage = { page = it }, onSettings = { settings = true })
                }
                Phase.event -> if (r.echo != null) EchoPanel(model) else EventPanel(model)
                Phase.fighting -> Fight(model, onSpells = { spells = SpellPage.cast })
                Phase.floorCleared -> FloorCleared(model)
                Phase.shopping -> Shop(model)
                Phase.victory -> Victory(model, onLeave)
                Phase.defeat -> Defeat(model, onLeave)
            }
        }

        if (model.phase != Phase.victory && model.phase != Phase.defeat) {
            ActionButton(if (bagOpen) "Close inventory" else "Inventory (${r.inventory.size})", { bagOpen = !bagOpen },
                spoken = if (bagOpen) "Close inventory" else "Open inventory, ${r.inventory.size} items")
            if (bagOpen) Bag(model)
        }

        Heading("Log")
        // Newest first: the line you just heard is the first one you reach.
        for (line in model.log.take(40)) Text(line, modifier = Modifier.padding(vertical = 2.dp))
    }
}

@Composable
private fun Status(r: Run, hideHunter: Boolean) {
    val need = Progression.xpNeeded(r.level)
    val weapon = r.equippedWeapon?.name ?: "no weapon"
    val armor = r.equippedArmor?.name ?: "no armor"
    InfoText(
        "❤️ ${r.hp}/${r.maxHp}   ✨ ${r.sp}/${r.maxSp}   💰 ${r.gold}   Lives ${r.lives}\n" +
            "Level ${r.level} · XP ${r.xp}/$need · Room ${r.roomsOnFloor} of ${r.floorRoomsNeeded}",
        spoken = "Health ${r.hp} of ${r.maxHp}. SP ${r.sp} of ${r.maxSp}. ${r.gold} gold. " +
            "${r.lives} ${if (r.lives == 1) "life" else "lives"}. Level ${r.level}, XP ${r.xp} of $need. " +
            "Room ${r.roomsOnFloor} of ${r.floorRoomsNeeded}." + if (r.hardcore) " Hardcore." else "",
    )
    InfoText("⚔ $weapon · 🛡 $armor", spoken = "Weapon: $weapon. Armor: $armor.", color = Dim)
    r.hunter?.let { h ->
        if (hideHunter) InfoText("🏹 Hunter: somewhere in the dark", spoken = "The hunter is somewhere in the dark.", color = Dim)
        else InfoText("🏹 Hunter: ${h.dist} room${if (h.dist == 1) "" else "s"} behind", spoken = "The hunter is ${h.dist} room${if (h.dist == 1) "" else "s"} behind you.",
            color = if (h.dist <= 3) Danger else Dim)
    }
}

@Composable
private fun Exploring(model: RunModel, onSpells: (SpellPage) -> Unit, onPage: (RunPage) -> Unit, onSettings: () -> Unit) {
    val r = model.run
    model.bountyBanner?.let { InfoText("📋 $it", color = Gold) }
    Heading("Directions")
    Row(Modifier.fillMaxWidth()) {
        for (d in listOf("north", "east", "south", "west")) {
            OutlinedButton({ model.move(d) }, Modifier.weight(1f).padding(2.dp)) {
                Text(d.replaceFirstChar { it.uppercase() })
            }
        }
    }
    if (model.threeD) {
        ActionButton("📡 Echo-Location", model::echoLocate,
            spoken = "Echo-location. Sends out a sonar pulse. Each direction answers: a long tone down open doorways, a sharp click off walls")
    }
    ActionButton("🗺 Audio Map", model::audioMap,
        spoken = "Audio map. Plays this floor as sounds around you, best with headphones. " + com.dungeon.descent.core.AudioMap.legend)
    ActionButton("🔍 Search the room", model::search, spoken = "Search this room")
    if (r.levelPoints > 0) {
        ActionButton("📊 Level points (${r.levelPoints})", model::openLevelPoints,
            spoken = "Spend level points, ${r.levelPoints} to spend")
    }
    ActionButton("📊 Stats", { onPage(RunPage.stats); Speech.announce(statsSpoken(model), 0.6) }, spoken = "View character stats")
    ActionButton("📖 Skills", { onPage(RunPage.skills) }, spoken = "Open skill book, view and reorder your unlocked skills")
    ActionButton("✨ Spirits", { onPage(RunPage.spirits) }, spoken = "Your spirits: choose your companion")
    ActionButton("🏠 Home", model::openHome, spoken = "Open your home: rest, store gold, upgrade skills")
    ActionButton("⚒ Blacksmith", model::openBlacksmith, spoken = "Open blacksmith, upgrade your equipped weapon or armor")
    ActionButton("✨ Arcane Shop", {
        onSpells(SpellPage.shop)
        Speech.announce("Arcane Shop. ${Spells.shop.size} items. You have ${r.gold} gold.", 0.6)
    }, spoken = "Open Arcane Shop, buy spell scrolls")
    ActionButton("📖 Spell Book", {
        onSpells(SpellPage.book)
        Speech.announce("Spell Book. ${r.learnedSpells.size} spells learned.", 0.6)
    }, spoken = "Open Spell Book, view your learned spells")
    ActionButton("💾 Save", model::manualSave, spoken = "Save progress")
    ActionButton("⚙ Settings", onSettings, spoken = "Settings")
    ActionButton(if (r.hunter != null) "🏹 Hunter Mode: on" else "🏹 Hunter Mode: off", model::toggleHunter,
        spoken = if (r.hunter != null) "Hunter Mode is on. Turn it off" else "Hunter Mode is off. Turn it on: something will hunt you")
    val ears = model.game.settings.hunterEars
    ActionButton("👂 Hunter Ears Only: ${if (ears) "on" else "off"}", model::toggleHunterEars,
        spoken = "Hunter Ears Only is ${if (ears) "on" else "off"}. It hides his distance, so you listen for his footsteps. Turn it ${if (ears) "off" else "on"}")
    ActionButton("🚪 Flee Dungeon", {
        onPage(RunPage.flee)
        Speech.announce("Flee dungeon? Press Flee to escape or Keep Fighting to continue. Your progress to floor ${r.floor} will be saved.", 0.6)
    }, spoken = "Flee the dungeon and return to character select")
}

/** Level 5: the subclass, a permanent choice for the run (SubclassOverlay). */
@Composable
private fun SubclassChoice(model: RunModel) {
    val r = model.run
    val cls = Subclasses.pendingClass(r) ?: r.cls
    val options = Subclasses.options(cls)
    val second = cls != r.cls
    LaunchedEffect(cls) {
        if (options.size >= 2) Speech.announce("Level 5 reached. Choose your subclass as a ${Multiclass.name(cls)}. " +
            options.mapIndexed { i, o -> "Option ${i + 1}: ${o.name}. ${o.desc}." }.joinToString(" "), 0.8)
    }
    Heading("Choose Your Path")
    InfoText(if (second) "Your ${Multiclass.name(cls)} training reaches level 5. Choose its path. Your ${Multiclass.name(r.cls)} path stays. This choice is permanent for this run."
        else "You are a ${Multiclass.name(r.cls)}. Your training diverges at level 5. This choice is permanent for this run.")
    for (sub in options) {
        ActionButton("${sub.icon} ${sub.name}", { model.chooseSubclass(sub.id) },
            spoken = "${sub.name}. ${sub.desc}. Passive: ${sub.passive}. Press to choose this subclass.")
        InfoText("${sub.desc} Passive: ${sub.passive}", color = Dim)
    }
}

enum class SpellPage { cast, shop, book }

/** Casting in a fight, or the Arcane Shop and Spell Book while exploring (SpellViews.swift). */
@Composable
private fun SpellsPanel(model: RunModel, page: SpellPage, onPage: (SpellPage?) -> Unit) {
    val r = model.run
    val ch = model.character
    var tab by remember { mutableStateOf("all") }
    @Composable
    fun Tabs() {
        val types = Spells.typesPresent(r.learnedSpells)
        if (types.size > 1) {
            ChoiceGroup(listOf(Choice("all", "All (${r.learnedSpells.size})")) +
                types.map { t -> Choice(t.id, "${t.icon} ${t.title} (${r.learnedSpells.count { Spells.type(it) == t }})") }, tab) { tab = it }
        }
    }
    val shown = r.learnedSpells.filter { tab == "all" || Spells.type(it).id == tab }
    fun turns(id: String) = if (id in Spells.powerful) "Powerful, 6 turn cooldown" else "3 turn cooldown"
    when (page) {
        SpellPage.cast -> {
            Heading("✨ Cast a Spell")
            Tabs()
            for (id in shown) {
                val s = Spells.entry(id) ?: continue
                ActionButton("${s.icon} ${s.name}", { onPage(null); model.castSpell(id) },
                    spoken = "Cast ${s.name}. ${s.desc} ${turns(id)}.")
            }
            ActionButton("Cancel", { onPage(null) }, spoken = "Cancel spell casting")
        }
        SpellPage.shop -> {
            Heading("✨ Arcane Shop")
            ActionButton("← Back", { onPage(null) }, spoken = "Back to the dungeon")
            InfoText("💰 ${r.gold} gold", color = Gold)
            InfoText(if (Spells.hasBook(ch)) "📖 Spell Book owned · ${Math.round(Spells.learnChance(ch.cls) * 100)}% learn chance as ${ch.cls}"
                else "No Spell Book — buy one to learn spells permanently", color = Dim)
            ActionButton("📖 View Spell Book", { onPage(SpellPage.book); Speech.announce("Spell Book. ${r.learnedSpells.size} spells learned.", 0.6) },
                spoken = "Open Spell Book, view your learned spells")
            for (item in Spells.shop) {
                val known = item.spellId?.let { it in r.learnedSpells } ?: false
                if (known) { InfoText("${item.icon} ${item.name}: known", color = Dim); continue }
                ActionButton("${item.icon} ${item.name} [${item.rarity.uppercase()}] ${item.cost}g", { Speech.announce(model.buySpell(item)) },
                    spoken = "${item.name}. ${item.rarity}. ${item.desc} Cost ${item.cost} gold." + if (r.gold < item.cost) " Cannot afford." else "")
            }
        }
        SpellPage.book -> {
            Heading("📖 Spell Book")
            ActionButton("← Back", { onPage(null) }, spoken = "Back to the dungeon")
            val n = r.learnedSpells.size
            InfoText(if (Spells.hasBook(ch)) "📖 ${ch.cls} · ${Math.round(Spells.learnChance(ch.cls) * 100)}% learn chance · $n spell${if (n == 1) "" else "s"} learned"
                else "${ch.cls} · No Spell Book owned · $n spell${if (n == 1) "" else "s"} learned", color = Dim)
            ActionButton("✨ Arcane Shop", { onPage(SpellPage.shop) }, spoken = "Open Arcane Shop")
            if (n == 0) InfoText("No spells learned yet. Visit the Arcane Shop to buy spell scrolls.")
            Tabs()
            for (id in shown) {
                val s = Spells.entry(id) ?: continue
                val pos = r.learnedSpells.indexOf(id) + 1
                InfoText("${s.icon} ${s.name} [${s.rarity.uppercase()}]: ${s.desc} ${turns(id)}.",
                    spoken = "${s.name}. ${Spells.type(id).title}. ${s.desc} ${s.rarity}. ${turns(id)}. Position $pos of $n.")
                if (n > 1) ButtonRow(
                    "▲ Up" to { model.moveSpell(id, -1) }, "Move ${s.name} up", pos > 1,
                    "▼ Down" to { model.moveSpell(id, 1) }, "Move ${s.name} down", pos < n)
            }
        }
    }
}

/** Two small buttons side by side, each with its own spoken label. */
@Composable
internal fun ButtonRow(a: Pair<String, () -> Unit>, aSpoken: String, aOn: Boolean,
                      b: Pair<String, () -> Unit>, bSpoken: String, bOn: Boolean) {
    Row(Modifier.fillMaxWidth()) {
        OutlinedButton(a.second, Modifier.weight(1f).padding(2.dp).semantics { contentDescription = aSpoken }, enabled = aOn) { Text(a.first) }
        OutlinedButton(b.second, Modifier.weight(1f).padding(2.dp).semantics { contentDescription = bSpoken }, enabled = bOn) { Text(b.first) }
    }
}

/** 12.1: the Conductor's hall. Step only while the music plays. */
@Composable
private fun ConductorPanel(model: RunModel) {
    val h = model.run.conductor ?: return
    Heading("🎻 The Conductor")
    InfoText(h.status, spoken = "Step ${h.step} of ${h.length}. " + (if (h.silent) "Silence. Don't move. " else "The music plays. ") +
        "Heard ${h.caught} of ${ConductorHall.catchesAllowed} times.", color = if (h.silent) Danger else Gold)
    ActionButton("👣 Step Forward", model::conductorStep, spoken = "Step forward. Only while the music plays.", primary = true)
    ActionButton("👂 Hold Still and Listen", model::conductorListen, spoken = "Hold still and listen. Doesn't move you. Says where you are.")
}

/** The Shadow World's stalker floor: reach the edge of the room three times, or turn and fight. */
@Composable
private fun StalkerPanel(model: RunModel) {
    val s = model.run.stalker ?: return
    Heading("🌑 The Darkness Swallower")
    InfoText(s.status, spoken = "Darkness Swallower ${s.distance} step${if (s.distance != 1) "s" else ""} away to the ${s.direction}. " +
        "Escapes: ${s.escapes} of ${StalkerFloor.escapesNeeded}.", color = Danger)
    Row(Modifier.fillMaxWidth()) {
        for (d in listOf("north", "east", "south", "west")) {
            OutlinedButton({ model.stalkerMove(d) }, Modifier.weight(1f).padding(2.dp).semantics { contentDescription = "Move $d" }) {
                Text(d.replaceFirstChar { it.uppercase() })
            }
        }
    }
    if (s.distance <= 1) {
        ActionButton("⚔ Turn and Fight", model::stalkerFight, spoken = "Turn and fight the Darkness Swallower", primary = true)
    }
}

@Composable
private fun EventPanel(model: RunModel) {
    val e = model.pendingEvent ?: run {
        InfoText("Nothing waits here.")
        return
    }
    Heading(e.title)
    InfoText(e.text)
    e.choices.forEachIndexed { i, c -> ActionButton(c, { model.chooseEvent(i) }) }
}

/** 12.5: the Echo Chamber. Listen to the notes, then play them back. */
@Composable
private fun EchoPanel(model: RunModel) {
    val g = model.run.echo ?: return
    Heading("The Echo Chamber")
    InfoText("Round ${g.round + 1} of ${EchoChamber.rounds}, ${g.length} notes. " +
        "${g.missesLeft} wrong note${if (g.missesLeft == 1) "" else "s"} left." +
        if (g.entered > 0) " ${g.entered} of ${g.length} played." else "")
    ActionButton(
        if (model.echoPlaying) "Listen…" else "▶ Play the notes", model::echoListen,
        spoken = when {
            model.echoPlaying -> "Listen"
            g.canListen -> "Play the notes. ${EchoChamber.listensPerRound - g.listens} listen${if (EchoChamber.listensPerRound - g.listens == 1) "" else "s"} left this round."
            else -> "Play the notes. You've heard this round twice."
        },
        enabled = !model.echoPlaying, primary = true,
    )
    Heading("Notes, low to high")
    Row(Modifier.fillMaxWidth()) {
        for (n in 0 until EchoChamber.notes) {
            val lit = model.echoLit == n
            Button(
                { model.echoPress(n) },
                Modifier.weight(1f).padding(2.dp).semantics { contentDescription = EchoChamber.noteNames[n] },
                enabled = !model.echoPlaying,
                colors = ButtonDefaults.buttonColors(containerColor = if (lit) Gold else noteColors[n]),
            ) { Text(EchoChamber.noteNames[n], color = Color.Black) }
        }
    }
}

private val noteColors = listOf(Color(0xFF6A5ACD), Color(0xFF4682B4), Color(0xFF3CB371), Color(0xFFDAA520))

@Composable
private fun Fight(model: RunModel, onSpells: () -> Unit) {
    val r = model.run
    val e = r.enemy ?: return
    Heading("Combat")
    model.bossTimerLeft?.let { left ->
        // Said in whole minutes, so TalkBack isn't read a new number every second.
        InfoText("⏱ Boss timer ${left / 60}:${"%02d".format(left % 60)}",
            spoken = if (left >= 60) "Boss timer: about ${left / 60 + 1} minutes left" else "Boss timer: less than a minute left",
            color = if (left <= 30) Danger else Gold)
    }
    InfoText("${e.icon} ${e.name}: ${e.hp}/${e.maxHp} HP", spoken = "${e.name}, ${e.hp} of ${e.maxHp} HP.", color = Danger)
    if (model.clockTicking) InfoText("⏰ The clock is striking. Wait for it to pause.", color = Danger)
    if (r.foes.isNotEmpty()) {
        Heading("Other enemies")
        r.foes.forEachIndexed { i, f ->
            ActionButton("🎯 ${f.name} (${f.hp} HP)", { model.target(i) }, spoken = "Target ${f.name}, ${f.hp} HP")
        }
    }
    Heading("Actions")
    FightVoice(model)
    ActionButton("⚔ Attack", { model.act(PlayerAction.attack) }, spoken = "Attack", primary = true)
    ActionButton("💥 Heavy strike", { model.act(PlayerAction.heavy) }, spoken = "Heavy strike, powerful but can miss")
    ActionButton("🛡 Defend", { model.act(PlayerAction.defend) }, spoken = "Defend, reduces incoming damage")
    ActionButton("🏃 Flee", { model.act(PlayerAction.flee) }, spoken = "Attempt to flee combat")
    if (model.canSoulTrap) ActionButton("🪤 Soul Trap", model::soulTrap, spoken = "Use a Soul Trap to capture ${e.name} as a minion")
    if (model.canEaglesCry) ActionButton("🦅 Eagle's Cry", model::eaglesCry,
        spoken = "Eagle's Cry. The enemy's attack is reduced by 30 percent for 3 turns. Doesn't use your turn")
    if (model.canGrito) ActionButton("🇲🇽 ¡El Grito!", model::grito,
        spoken = "El Grito, Mexican Independence battle cry. Plus 30 percent attack for 3 turns, once a fight. Doesn't use your turn")
    model.gun?.let { g ->
        val (text, spoken) = GunBelt.label(g)
        ActionButton(text, model::pullTrigger, spoken = spoken)
    }
    if (model.canCast) {
        val cd = r.spellCooldown
        ActionButton(if (cd > 0) "✨ Spells ($cd)" else "✨ Spells", {
            if (cd > 0) Speech.announce("Spells on cooldown. $cd turns remaining.")
            else {
                onSpells()
                Speech.announce("Spell casting. ${r.learnedSpells.size} spells available. Choose one to cast.", 0.6)
            }
        }, spoken = if (cd > 0) "Spells, on cooldown, $cd turns" else "Cast a spell from your spell book")
    }
    val skills = model.skills
    // 12.8: silenced skills aren't shown, so there's nothing to press that can't work.
    if (skills.isNotEmpty() && com.dungeon.descent.core.HollowAbyssal.silenced(r)) {
        InfoText("🔇 Your skills are silenced this turn. Attack or defend.", color = Dim)
    } else if (skills.isNotEmpty()) {
        Heading("Skills")
        for (s in skills) {
            val cost = model.skillCost(s)
            val short = cost > r.sp
            ActionButton("✨ ${s.name} ($cost SP)", { model.useSkill(s.effect) },
                spoken = "${s.name}. ${s.desc} Costs $cost SP." + if (short) " Not enough SP." else "")
        }
    }
}

@Composable
private fun FloorCleared(model: RunModel) {
    Heading("Floor Cleared")
    InfoText("The stairs lead down.")
    ActionButton("⬇ Descend", model::descend, spoken = "Descend to the next floor", primary = true)
    if (model.canWander) ActionButton("Keep exploring this floor", model::wander)
    ActionButton("💾 Save", model::manualSave, spoken = "Save progress")
}

@Composable
private fun Shop(model: RunModel) {
    val r = model.run
    Heading("Merchant")
    InfoText("You have ${r.gold} gold.")
    for (entry in model.shop) {
        val it = entry.item
        val p = model.price(entry)
        if (entry.sold) InfoText("${it.name}: sold", color = Dim)
        else ActionButton("${it.icon} ${it.name}: $p gold", { model.buy(entry.id) },
            spoken = "Buy ${it.name} for $p gold. ${it.desc}" + if (p > r.gold) " Not enough gold." else "")
    }
    ActionButton("🔄 New stock", model::refreshShop, spoken = "Refresh the merchant's stock")
    if (r.inventory.isNotEmpty()) {
        Heading("Sell")
        r.inventory.forEachIndexed { i, item ->
            ActionButton("Sell ${item.name}", { model.sell(i) }, spoken = "Sell ${item.name}")
        }
    }
    ActionButton("Leave the shop", model::leaveShop, primary = true)
}

@Composable
private fun Victory(model: RunModel, onLeave: () -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<String?>(null) }
    val list = model.game.unlockedDungeons()
    if (choosing) {
        val d = picked
        if (d != null) {
            Heading("🗺 $d")
            InfoText("How do you want to face it?")
            ActionButton("⚔ Normal", { model.travel(d, false) }, spoken = "Normal, enter $d with your current level", primary = true)
            ActionButton("🔄 New Game+", { model.travel(d, true) }, spoken = "New Game Plus, enter $d with harder enemies")
            ActionButton("← Back", { picked = null; Speech.announce("Choose a dungeon.") }, spoken = "Back to the dungeon list")
        } else {
            Heading("🗺 Choose a Dungeon")
            for (name in list) {
                val here = name == model.run.dungeon
                ActionButton(if (here) "$name · just cleared" else name, {
                    picked = name
                    Speech.announce("$name. Normal or New Game Plus?")
                }, spoken = if (here) "$name, the dungeon you just cleared" else name)
            }
            ActionButton("← Cancel", { choosing = false; Speech.announce("Victory.") }, spoken = "Cancel and return to the end screen")
        }
        return
    }
    Heading("👑 Dungeon Cleared")
    RunSummary(model, victory = true)
    if (model.canContinueJourney) ActionButton("Continue your journey", model::continueJourney, primary = true)
    if (list.size > 1) ActionButton("🗺 Choose a Dungeon", {
        choosing = true
        Speech.announce("Choose a dungeon. ${list.size} unlocked.")
    }, spoken = "Choose any unlocked dungeon, normal or New Game Plus")
    ActionButton("New Game+", model::startNewGamePlus, spoken = "Start New Game Plus")
    ActionButton("Return to characters", onLeave)
}

/** The run summary (RunSummaryView): the closing line, the run's numbers and its skills. */
@Composable
private fun RunSummary(model: RunModel, victory: Boolean) {
    val r = model.run
    val t = model.elapsed
    InfoText("${r.name} · ${r.race} ${r.cls} · ${r.difficulty.id} · ${r.dungeon}")
    InfoText(if (victory) com.dungeon.descent.core.UIText.shared.closingLine(r.dungeon, r.cls)
        else "The dungeon claimed you on floor ${r.floor}. It will not forget your name. Neither should you.", color = Gold)
    InfoText("Enemies slain: ${r.kills}. Floor reached: ${r.floor}. Level ${r.level}. Gold: ${r.gold}. Time: ${t / 60} minutes ${t % 60} seconds." +
        (if (r.bestHit > 0) " Best hit: ${r.bestHit}." else "") + (if (r.potionsUsed > 0) " Potions used: ${r.potionsUsed}." else ""))
    val skills = Skills.unlocked(r)
    if (skills.isNotEmpty()) InfoText("Skills: " + skills.joinToString(", ") { it.name } + ".", color = Dim)
}

@Composable
private fun Defeat(model: RunModel, onLeave: () -> Unit) {
    val r = model.run
    Heading("💀 The Dark Claims You")
    if (model.deathLine.isNotEmpty()) InfoText(model.deathLine, color = Danger)
    InfoText("${r.name} was slain by ${model.killer} on floor ${r.floor}.", color = Danger)
    RunSummary(model, victory = false)
    if (model.characterGone) InfoText("Hardcore: this character is gone forever.", color = Danger)
    ActionButton("Return to characters", onLeave, primary = true)
}

@Composable
private fun LevelUp(model: RunModel) {
    val r = model.run
    Heading(if (model.pointsOnly) "Level Points" else "Level Up! Level ${r.level}")
    InfoText("${r.levelPoints} level point${if (r.levelPoints == 1) "" else "s"} to spend.")
    if (r.levelPoints > 0) {
        for (s in Progression.Stat.entries) {
            ActionButton("${s.label}: ${s.summary}", { model.spend(s) }, spoken = "${s.label}. ${s.summary.replace("—", ",")}")
        }
    }
    ActionButton("Continue", model::continueAfterLevelUp, primary = true)
}

@Composable
private fun ClassLevel(model: RunModel) {
    val r = model.run
    Heading("Choose a Class Level")
    InfoText("You are ${Multiclass.summary(r)}.")
    for (cls in Multiclass.classes(r)) {
        ActionButton("Level up ${Multiclass.name(cls)}", { model.takeClassLevel(cls) })
    }
}

@Composable
private fun SkillChoice(model: RunModel) {
    val r = model.run
    Heading("Choose a Skill")
    for (effect in r.skillChoices) {
        val s = Skills.skill(effect, r.cls) ?: continue
        ActionButton(s.name, { model.pickSkill(effect) }, spoken = "${s.name}. ${s.desc}")
        Text(s.desc, color = Dim, modifier = Modifier.padding(bottom = 6.dp))
    }
}

@Composable
private fun Bag(model: RunModel) {
    val r = model.run
    Heading("Inventory")
    r.equippedWeapon?.let { ActionButton("Unequip ${it.name}", model::unequipWeapon) }
    r.equippedArmor?.let { ActionButton("Unequip ${it.name}", model::unequipArmor) }
    if (r.inventory.isEmpty()) InfoText("Your bag is empty.")
    if (r.inventory.count { it.type == "elixir" } >= 2) ActionButton("Combine elixirs", model::combineElixirs)
    r.inventory.forEachIndexed { i, item ->
        Block {
            InfoText("${item.icon} ${item.name}", spoken = "${item.name}. ${item.desc}")
            Row(Modifier.fillMaxWidth()) {
                OutlinedButton({ model.useItem(i) }, Modifier.weight(1f).padding(end = 4.dp)
                    .semantics { contentDescription = "${verb(item)} ${item.name}" }) { Text(verb(item)) }
                OutlinedButton({ model.drop(i) }, Modifier.weight(1f).padding(start = 4.dp)
                    .semantics { contentDescription = "Drop ${item.name}" }) { Text("Drop") }
            }
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
}

private fun verb(item: Item) = if (item.isEquippable == true || item.type == "weapon" || item.type == "armor") "Equip" else "Use"


/**
 * 12.8 voice commands in fights (VoiceCommands.swift): Speak, then say
 * attack, heavy, defend, potion, shoot or a skill's name. With Automatic
 * Voice Commands on (Settings), it listens again after every turn.
 */
@Composable
private fun FightVoice(model: RunModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val can = androidx.compose.runtime.remember {
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(context.packageManager) != null
    }
    if (!can) return
    val store = model.game.store
    fun options(): List<com.dungeon.descent.core.VoiceCommands.Option> =
        com.dungeon.descent.core.VoiceCommands.basics + model.skills.map { com.dungeon.descent.core.VoiceCommands.Option(it.name, "skill:" + it.effect) }
    fun run(action: String) {
        val r = model.run
        when {
            action == "attack" -> model.act(PlayerAction.attack)
            action == "heavy" -> model.act(PlayerAction.heavy)
            action == "defend" -> model.act(PlayerAction.defend)
            action == "gun" -> if (model.gun != null) model.pullTrigger() else Speech.announce("You have no gun equipped.")
            action == "potion" -> {
                val i = r.inventory.indexOfFirst { it.type == "potion" || it.type == "heal" }
                if (i >= 0) model.useItem(i) else Speech.announce("You have no potions.")
            }
            action.startsWith("skill:") -> model.useSkill(action.removePrefix("skill:"))
        }
    }
    val listen = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { res ->
        val heard = if (res.resultCode == android.app.Activity.RESULT_OK)
            res.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
        if (heard.isNullOrBlank()) return@rememberLauncherForActivityResult
        val action = com.dungeon.descent.core.VoiceCommands.match(heard, options())
        if (action == null) Speech.announce("Didn't catch a move in \"$heard\". Say attack, heavy, defend, potion, or a skill's name.") else run(action)
    }
    fun start() = runCatching {
        listen.launch(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Say your move"))
    }
    val auto = store.getItem("swift_auto_voice") == "1"
    // Automatic: listen again once the turn has been read out.
    androidx.compose.runtime.LaunchedEffect(model.version, auto) {
        if (!auto) return@LaunchedEffect
        kotlinx.coroutines.delay(2500)
        start()
    }
    ActionButton("🎙 Speak a Move", { start() }, spoken = "Speak a move: attack, heavy, defend, potion, shoot, or a skill's name")
}
