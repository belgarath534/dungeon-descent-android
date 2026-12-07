package com.dungeon.descent.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dungeon.descent.GameModel
import com.dungeon.descent.Speech
import com.dungeon.descent.core.BestiaryData
import com.dungeon.descent.core.CustomSpirits
import com.dungeon.descent.core.DamageTypes
import com.dungeon.descent.core.GameJson
import com.dungeon.descent.core.Spirit
import com.dungeon.descent.core.Spirits
import com.dungeon.descent.core.Statics
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** A menu place: a scrolling page with its title and a way back at the top. */
@Composable
fun Place(title: String, back: () -> Unit, backSpoken: String = "Back to the main menu", content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading(title, big = true)
        ActionButton("← Back", back, spoken = backSpoken)
        content()
    }
}

// MARK: The Graveyard

data class Stone(val name: String, val race: String, val cls: String, val dungeon: String, val difficulty: String,
                 val killedBy: String, val journal: String, val date: String, val level: Int, val topFloor: Int)

/** "dd_graveyard": the characters you deleted or lost, newest first. */
fun graveyard(game: GameModel): List<Stone> {
    val list = runCatching { GameJson.parseToJsonElement(game.store.getItem("dd_graveyard") ?: "[]") as JsonArray }.getOrNull() ?: return emptyList()
    return list.mapNotNull { v ->
        val o = v as? JsonObject ?: return@mapNotNull null
        fun s(k: String): String = when (val x = o[k]) {
            is JsonPrimitive -> x.contentOrNull?.let { c -> x.doubleOrNull?.takeIf { !x.isString }?.toInt()?.toString() ?: c } ?: ""
            is JsonArray -> x.mapNotNull { e -> ((e as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull ?: (e as? JsonPrimitive)?.contentOrNull }.joinToString(" · ")
            is JsonObject -> (x["text"] as? JsonPrimitive)?.contentOrNull ?: ""
            else -> ""
        }
        fun n(k: String) = (o[k] as? JsonPrimitive)?.doubleOrNull?.toInt() ?: 0
        Stone(s("name").ifEmpty { "Unknown" }, s("race"), s("cls"), s("dungeon"), s("difficulty"),
            s("killedBy").ifEmpty { "unknown causes" }, s("journal"), s("date"), maxOf(1, n("level")), n("topFloor"))
    }
}

@Composable
fun GraveyardScreen(game: GameModel, back: () -> Unit) {
    val list = remember { graveyard(game) }
    LaunchedEffect(Unit) {
        Speech.announce(if (list.isEmpty()) "The Graveyard. No fallen characters yet. The graveyard waits."
            else "The Graveyard. ${list.size} fallen champion${if (list.size != 1) "s" else ""}. Swipe through to read each tombstone.", 0.6)
    }
    Place("⚰️ The Graveyard", back) {
        InfoText("The dungeon remembers what you forget. Characters you have deleted or lost to the dark.", color = Dim)
        if (list.isEmpty()) InfoText("No one has fallen yet. The graveyard waits.")
        for (e in list) {
            val fell = e.killedBy != "unknown causes"
            Heading("⚰ ${e.name}")
            InfoText(
                "${e.race} ${e.cls}, level ${e.level}\n${e.dungeon}${if (e.difficulty.isEmpty()) "" else " " + e.difficulty}\n" +
                    (if (fell) "Fell to ${e.killedBy}${if (e.topFloor > 0) " on floor ${e.topFloor}" else ""}" else "Removed from the roster.") +
                    (if (e.journal.isEmpty()) "" else "\n${e.journal}") + (if (e.date.isEmpty()) "" else "\n${e.date}"),
                spoken = "${e.name} the ${e.race} ${e.cls}. Level ${e.level}. ${if (fell) "Fell to ${e.killedBy}." else "Deleted."}" +
                    (if (e.topFloor > 0) " Reached floor ${e.topFloor}." else "") + (if (e.journal.isEmpty()) "" else " ${e.journal}") +
                    (if (e.date.isEmpty()) "" else " ${e.date}."),
            )
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
        }
    }
}

// MARK: The Bestiary

private data class Filter(val id: String, val label: String, val voice: String? = null)

private val filters = listOf(
    Filter("all", "All"), Filter("crypt", "Crypt"), Filter("ash", "Ashbound"), Filter("frost", "Frosthold"),
    Filter("sunken", "Archives"), Filter("hollow", "Hollow"), Filter("nightmare", "Nightmare"), Filter("elite", "Elite"),
    Filter("mine", "⛏ Mine"), Filter("whisper", "🌲 Forest", "Whispering Forest"), Filter("spire", "🗼 Spire", "The Spire"),
    Filter("type-undead", "💀 Undead"), Filter("type-beast", "🐺 Beast"), Filter("type-demon", "😈 Demon"),
    Filter("type-elemental", "⚡ Elemental"), Filter("type-spirit", "👻 Spirit"), Filter("infernal", "🔥 Infernal", "The Infernal"),
    Filter("abyssal", "🌊 Abyssal", "The Abyssal Deep"), Filter("shadow", "🌑 Shadow", "The Shadow World"),
    Filter("special", "✨ Special", "Special: Void Mode, Boss Rush, Endless Descent and seasonal"),
)

@Composable
fun BestiaryScreen(game: GameModel, back: () -> Unit, createEnemy: () -> Unit = {}) {
    var tab by remember { mutableStateOf("enemies") }
    Place("📖 The Bestiary", back) {
        ChoiceGroup(listOf(Choice("enemies", "Enemies"), Choice("spirits", "Spirits"), Choice("community", "Community")), tab) {
            tab = it
            if (it == "enemies") Speech.announce("Enemies.")
        }
        when (tab) {
            "spirits" -> SpiritBestiary(game)
            "community" -> CommunityBestiary(game, createEnemy)
            else -> EnemyBestiary(game)
        }
    }
}

@Composable
private fun EnemyBestiary(game: GameModel) {
    var building by remember { mutableStateOf(false) }
    if (building) {
        SpiritBuilder(game) { building = false; CustomSpirits.reload(game.store); Speech.announce("Spirit builder closed.") }
        return
    }
    val kills = remember { game.bestiaryKills }
    var filter by remember { mutableStateOf("all") }
    var choosing by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var visible by remember { mutableIntStateOf(40) }
    val q = search.trim().lowercase()
    val list = BestiaryData.shared.entries.filter { e ->
        when {
            filter == "elite" -> e.isElite == true
            filter.startsWith("type-") -> e.enemyType == filter.removePrefix("type-")
            filter != "all" -> e.dungeon == filter
            else -> true
        }
    }.filter { q.isEmpty() || q in it.name.lowercase() || q in it.desc.lowercase() || q in it.tier.lowercase() }
    val revealed = list.count { (kills[it.id] ?: 0) > 0 }
    LaunchedEffect(Unit) { Speech.announce("Bestiary. $revealed of ${list.size} enemies revealed.", 0.6) }

    InfoText("A record of the creatures you have faced in the dark.", color = Dim)
    ActionButton("🔮 Spirit Builder: Craft Your Own Companion", { building = true },
        spoken = "Spirit Builder: craft your own spirit using Soul Fragments")
    InfoText("Enemies revealed: $revealed of ${list.size}")
    OutlinedTextField(search, { search = it; visible = 40 }, label = { Text("Search enemies") }, singleLine = true,
        modifier = Modifier.fillMaxWidth())
    val current = filters.first { it.id == filter }
    ActionButton("Filter: ${current.label}", { choosing = !choosing },
        spoken = if (choosing) "Hide filters" else "Filter by dungeon or type. Now showing ${current.voice ?: current.label}")
    if (choosing) {
        ChoiceGroup(filters.map { Choice(it.id, it.label, it.voice ?: "") }, filter) { id ->
            filter = id
            visible = 40
            choosing = false
            val f = filters.first { it.id == id }
            Speech.announce("${f.voice ?: f.label}.")
        }
    }
    if (list.isEmpty()) InfoText("No enemies match.", color = Dim)
    for (e in list.take(visible)) {
        val k = kills[e.id] ?: 0
        val seen = k > 0
        val nightmare = e.dungeon == "nightmare"
        val name = if (seen) e.name else if (nightmare) "It has no name" else "Unknown Creature"
        val desc = if (seen) e.desc else if (nightmare) "The dungeon refuses to speak of this. Face it in Nightmare Mode to reveal the truth."
            else "Venture deeper to reveal this entry."
        val weak = if (seen) DamageTypes.bestiaryLine(e.name, game.store) else null
        val m = BestiaryData.shared.milestones[e.id]
        val badge = if (seen && e.isBoss == true) " · BOSS" else if (seen && e.isElite == true) " · ★ ELITE" else ""
        Heading("${if (seen) e.icon else if (nightmare) "🟣" else "❓"} $name$badge")
        InfoText(
            "${e.tier}\n$desc" + (weak?.let { "\n$it" } ?: "") +
                "\n" + (if (seen) "Defeated: $k time${if (k != 1) "s" else ""}" else "Not yet encountered") +
                (if (seen && m != null) "\n" + (if (k >= m.kills) "✦ ${m.reward}" else "${m.reward} ($k/${m.kills})") else ""),
            spoken = if (seen) "${e.tier}. ${e.desc} ${weak?.let { "$it. " } ?: ""}Defeated $k time${if (k != 1) "s" else ""}." +
                (m?.let { " Milestone: ${it.reward} ${minOf(k, it.kills)} of ${it.kills}." } ?: "")
            else "${e.tier}. $desc",
        )
    }
    if (list.size > visible) {
        val left = list.size - visible
        ActionButton("Load More ($left remaining)", { visible += 40 },
            spoken = "Load ${minOf(40, left)} more entries. $left remaining.")
    }
}

private val spiritGroups = listOf("starter" to "Starter Spirits", "rare" to "Rare Spirits: Dungeon Rewards",
    "elite" to "Elite Spirits: Elite Enemy Drops", "custom" to "Your Forged Spirits")
private val rareHints = mapOf("bone-hound-prime" to "Complete Crypt of Malachar", "inferno-hawk" to "Complete Ashbound Wastes",
    "glacial-wolf" to "Complete Frosthold Abyss", "crystal-serpent" to "Complete Frosthold Abyss",
    "void-wraith" to "Complete Nightmare Mode", "ash-phoenix" to "Complete Ashbound Wastes",
    "shadow-stalker" to "Complete Crypt of Malachar")

/** renderSpiritBestiary: every spirit, grouped by rarity, unlocked once any character has earned it. */
@Composable
private fun SpiritBestiary(game: GameModel) {
    val got = remember {
        CustomSpirits.reload(game.store)
        game.characters.flatMap { ch -> (ch.extra["earnedSpirits"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList() }.toSet()
    }
    LaunchedEffect(Unit) {
        val others = Spirits.all.filter { it.rarity != "starter" }
        Speech.announce("Spirit Bestiary. ${others.count { it.id in got }} of ${others.size} non-starter spirits earned across all characters.", 0.6)
    }
    for ((rarity, label) in spiritGroups) {
        val list: List<Spirit> = if (rarity == "custom") CustomSpirits.loaded else Spirits.all.filter { it.rarity == rarity }
        if (list.isEmpty()) continue
        Heading(label)
        for (sp in list) {
            val earned = rarity == "starter" || rarity == "custom" || sp.id in got
            val hint = if (earned) "" else if (sp.rarity == "rare") rareHints[sp.id] ?: "Complete a dungeon to unlock"
                else if (sp.rarity == "elite") "Defeat elite enemies for a chance to unlock" else ""
            InfoText(
                "${if (earned) sp.icon else "🔒"} ${sp.name}\n${sp.rarity.uppercase()}${if (sp.rarity != "starter") " · LV ${sp.minLevel}+" else ""}\n" +
                    (if (earned) "${sp.desc}\n✦ ${sp.ability}" else "???") + (if (hint.isNotEmpty()) "\n🔒 $hint" else ""),
                spoken = "${sp.name}. ${sp.rarity}. " + if (earned) "${sp.desc} Ability: ${sp.ability}" else "Locked. $hint",
            )
        }
    }
}

// MARK: Help, Credits, What's New

@Composable
fun HelpScreen(back: () -> Unit) {
    val help = Statics.shared?.help
    var tab by remember { mutableStateOf(help?.tabs?.firstOrNull()?.id ?: "") }
    LaunchedEffect(Unit) { Speech.announce("Help and guide.", 0.6) }
    Place("❓ Help & Guide", back) {
        if (help == null) { InfoText("Help couldn't be loaded."); return@Place }
        InfoText(help.intro, color = Dim)
        ChoiceGroup(help.tabs.map { Choice(it.id, it.label, "${it.entries.size} topics") }, tab) { id ->
            tab = id
            help.tabs.firstOrNull { it.id == id }?.let { Speech.announce("${it.label}. ${it.entries.size} topics.") }
        }
        for (e in help.tabs.firstOrNull { it.id == tab }?.entries ?: emptyList()) {
            Heading(e.title)
            InfoText(e.body)
        }
    }
}

@Composable
fun CreditsScreen(back: () -> Unit) {
    val c = Statics.shared?.credits
    LaunchedEffect(Unit) { Speech.announce("Credits. Dungeon Descent. Created by Leo. Built with Claude. Certified by the DDDI.", 0.6) }
    Place("Credits", back) {
        if (c == null) return@Place
        Heading(c.title, big = true)
        InfoText(c.sub, color = Dim)
        for (s in c.sections) {
            Heading(s.title)
            for (l in s.lines) InfoText(l.text, color = if (l.kind == "name") Gold else Dim)
        }
    }
}

@Composable
fun WhatsNewScreen(back: () -> Unit) {
    val versions = Statics.shared?.whatsnew ?: emptyList()
    var visible by remember { mutableIntStateOf(10) }
    LaunchedEffect(Unit) { Speech.announce("What's New. Patch notes for every version.", 0.6) }
    Place("What's New", back) {
        for (v in versions.take(visible)) {
            Heading(v.num)
            if (v.date.isNotEmpty()) InfoText(v.date, color = Dim)
            for (ch in v.changes) InfoText("• $ch")
        }
        if (versions.size > visible) ActionButton("Load More (${versions.size - visible} remaining)", { visible += 10 })
    }
}

/** #spirit-builder-overlay: 25 Soul Fragments make a spirit of your own. */
@Composable
fun SpiritBuilder(game: GameModel, close: () -> Unit) {
    val frags = CustomSpirits.fragments(game.store)
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(CustomSpirits.icons[0]) }
    var ability by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    var built by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        Speech.announce(if (frags >= CustomSpirits.COST) "Spirit Builder. You have $frags fragments. Name your spirit, choose an icon and ability, then press Build."
            else "Spirit Builder. $frags of ${CustomSpirits.COST} fragments. Keep killing enemies.", 0.6)
    }
    Heading("🔮 Spirit Builder")
    ActionButton("✕ Close", close, spoken = "Close spirit builder")
    InfoText("$frags of ${CustomSpirits.COST} Soul Fragments collected.", color = Gold)
    val done = built
    when {
        done != null -> {
            InfoText(done)
            ActionButton("Done", close, primary = true)
        }
        frags < CustomSpirits.COST -> InfoText("Soul Fragments drop from 40% of the enemies you defeat. Collect 25 to forge a spirit companion of your own: " +
            "any character can take it into the dungeon. ${CustomSpirits.COST - frags} more needed.")
        else -> {
            OutlinedTextField(name, { name = it.take(24) }, label = { Text("Spirit name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Heading("Icon")
            ChoiceGroup(CustomSpirits.icons.map { Choice(it, it) }, icon) { icon = it; Speech.announce("Icon $it selected.") }
            Heading("Ability")
            ChoiceGroup(CustomSpirits.abilities.map { Choice(it.id, it.label, it.desc) }, ability) { id ->
                ability = id
                CustomSpirits.abilities.firstOrNull { it.id == id }?.let { Speech.announce("${it.label} selected.") }
            }
            if (error.isNotEmpty()) InfoText(error, color = Danger)
            ActionButton("🔮 Build Spirit: 25 Fragments", {
                val a = ability ?: ""
                val problem = CustomSpirits.build(name, icon, a, game.store)
                if (problem != null) {
                    error = problem
                    Speech.announce(problem)
                } else {
                    game.achievements.increment("customSpiritBuilt")
                    game.achievements.check()
                    com.dungeon.descent.Sfx.play(com.dungeon.descent.R.raw.sfx_unlock)
                    val desc = CustomSpirits.abilities.firstOrNull { it.id == a }?.desc ?: ""
                    val msg = "Spirit created! $icon ${name.trim()}. $desc Every character can pick it from the spirit picker. It wakes at level 5."
                    built = msg
                    Speech.announce(msg)
                }
            }, spoken = "Build spirit for 25 soul fragments", primary = true)
        }
    }
}
