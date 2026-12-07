package com.dungeon.descent.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.dungeon.descent.CommunityDungeonStore
import com.dungeon.descent.CommunityEnemyStore
import com.dungeon.descent.GameModel
import com.dungeon.descent.GlobalChat
import com.dungeon.descent.RunModel
import com.dungeon.descent.Speech
import com.dungeon.descent.core.CommunityDungeons
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.Prestige
import com.dungeon.descent.core.RunModifiers

/**
 * 12.1 Community Dungeons (CommunityDungeonsView.swift): Browse (play, like,
 * report) and Create. Every choice in Create is a list of buttons, one choice
 * at a time, so it's quick with TalkBack.
 */
@Composable
fun CommunityDungeonsScreen(game: GameModel, back: () -> Unit, play: (index: Int) -> Unit, makeEnemy: () -> Unit = {}) {
    var tab by remember { mutableStateOf("browse") }
    var open by remember { mutableStateOf<CommunityDungeons.Dungeon?>(null) }
    var charIndex by remember { mutableIntStateOf(0) }
    var confirmReport by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var creator by remember { mutableStateOf(GlobalChat(game.store, game.chatBackend).username ?: "") }
    var base by remember { mutableStateOf("Crypt of Malachar") }
    var picked by remember { mutableStateOf(listOf<String>()) }
    var boss by remember { mutableStateOf<String?>(null) }
    var rule by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    var askingTerms by remember { mutableStateOf(false) }
    val chat = remember { GlobalChat(game.store, game.chatBackend) }
    @Suppress("UNUSED_VARIABLE") val liked = CommunityDungeonStore.version

    LaunchedEffect(Unit) {
        CommunityDungeonStore.load(game)
        CommunityEnemyStore.load(game)
        Speech.announce("Community Dungeons. Dungeons built by players. Play one, or build your own in the Create tab.", 0.6)
    }

    fun enemyName(id: String) = CommunityEnemyStore.entries.firstOrNull { it.id == id }?.let { "${it.icon} ${it.name}" } ?: "an enemy that was removed"

    @Composable
    fun choice(label: String, selected: Boolean, hint: String = "", action: () -> Unit) =
        ActionButton((if (selected) "✓ " else "") + label, { action(); Speech.announce("$label selected.") },
            spoken = label + (if (selected) ", selected" else "") + if (hint.isNotEmpty()) ". $hint" else "", primary = selected)

    fun publish() {
        val d = CommunityDungeons.Dungeon("", name.trim(), desc.trim(), creator.trim(), base, picked, boss, rule, null)
        CommunityDungeons.problem(d, picked)?.let { error = it; Speech.announce(it); return }
        if (!chat.agreed) { askingTerms = true; return }
        error = ""
        CommunityDungeonStore.submit(game, d) { problem ->
            if (problem != null) { error = problem; Speech.announce(problem); return@submit }
            com.dungeon.descent.Sfx.play(com.dungeon.descent.R.raw.sfx_unlock)
            Speech.announce("${d.name} is published! Other players can find it in Browse now.")
            name = ""; desc = ""; picked = emptyList(); boss = null; rule = null
            tab = "browse"
        }
    }

    if (askingTerms) AlertDialog(
        onDismissRequest = { askingTerms = false },
        title = { Text("Before you post") },
        text = { Text("Community dungeons are seen by all players. By continuing you agree to the Dungeon Descent Terms of Service at dungen-descent.org/terms. There is no tolerance for objectionable content. Content that breaks the rules is removed. Do you agree?") },
        confirmButton = { TextButton({ askingTerms = false; chat.agree(); publish() }) { Text("I agree") } },
        dismissButton = { TextButton({ askingTerms = false; Speech.announce("You need to agree to the Terms of Service to post.") }) { Text("Cancel") } },
    )
    open?.let { d ->
        if (confirmReport) AlertDialog(
            onDismissRequest = { confirmReport = false },
            title = { Text("Report ${d.name}?") },
            text = { Text("It's hidden for you now, and the developer reviews reports within 24 hours.") },
            confirmButton = { TextButton({ confirmReport = false; CommunityDungeonStore.report(game, d); open = null; Speech.announce("Reported. ${d.name} is hidden.") }) { Text("Report") } },
            dismissButton = { TextButton({ confirmReport = false }) { Text("Cancel") } },
        )
    }

    Place("🏰 Community Dungeons", back) {
        ChoiceGroup(listOf(Choice("browse", "Browse"), Choice("create", "Create")), tab) { id ->
            tab = id
            open = null
            Speech.announce(if (id == "create") "Create a dungeon." else "Browse community dungeons.")
        }
        val d = open
        when {
            tab == "create" -> {
                Heading("🏗 Build a Dungeon")
                InfoText("Pick a dungeon to build on, the community enemies that roam it, a boss and a rule. Enemies fight at the dungeon's own strength.", color = Dim)
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Dungeon name, up to ${CommunityDungeons.NAME_LIMIT} letters") })
                OutlinedTextField(desc, { desc = it }, Modifier.fillMaxWidth(),
                    label = { Text("Description, up to ${CommunityDungeons.DESC_LIMIT} letters") })
                OutlinedTextField(creator, { creator = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Your name as the creator") })
                Heading("Built on")
                for (b in GameData.dungeons.filter { it != "The Shadow World" }) choice(b, base == b) { base = b }
                Heading("Enemies (up to ${CommunityDungeons.MAX_ENEMIES})")
                val pool = CommunityEnemyStore.visible(game)
                if (pool.isEmpty()) InfoText(if (CommunityEnemyStore.loading) "Loading community enemies…" else "No community enemies to choose from yet.", color = Dim)
                for (e in pool) {
                    val on = e.id in picked
                    choice("${e.icon} ${e.name} — by ${e.creator}", on) {
                        when {
                            on -> { picked = picked - e.id; if (boss == e.id) boss = null }
                            picked.size < CommunityDungeons.MAX_ENEMIES -> picked = picked + e.id
                            else -> Speech.announce("You can choose up to ${CommunityDungeons.MAX_ENEMIES}. Unselect one first.")
                        }
                    }
                }
                ActionButton("⚔ Make Your Own Enemy", makeEnemy, spoken = "Make your own enemy")
                Heading("The Boss")
                choice("$base's own boss", boss == null) { boss = null }
                for (id in picked) choice(enemyName(id) + " as the boss", boss == id) { boss = id }
                Heading("Special Rule")
                choice("No special rule", rule == null) { rule = null }
                for (m in RunModifiers.all) choice("${m.icon} ${m.name}", rule == m.id, m.desc) { rule = m.id }
                if (error.isNotEmpty()) InfoText(error, color = Danger)
                ActionButton("🏰 Publish Dungeon", { publish() }, spoken = "Publish dungeon", primary = true)
            }
            d != null -> {
                ActionButton("← All Dungeons", { open = null }, spoken = "Back to all dungeons")
                Heading(d.name)
                InfoText("By ${d.creator}. ${d.plays} plays, ${d.clears} clears, ${d.likes} likes.", color = Dim)
                if (d.desc.isNotEmpty()) InfoText(d.desc)
                Heading("The Dungeon")
                InfoText("Built on ${d.base}: its rooms, its loot and its strength.", color = Dim)
                InfoText("Enemies: " + d.enemies.joinToString(", ") { enemyName(it) }, color = Dim)
                InfoText("Boss: " + (d.boss?.let { enemyName(it) } ?: "${d.base}'s own boss"), color = Dim)
                RunModifiers.modifier(d.rule)?.let { m -> InfoText("Rule: ${m.icon} ${m.name}. ${m.desc}", color = Dim) }
                Heading("Who Goes In")
                if (game.characters.isEmpty()) InfoText("Create a character first.", color = Dim)
                else {
                    game.characters.forEachIndexed { i, ch ->
                        ActionButton("${if (i == charIndex) "✓ " else ""}${Prestige.label(ch)} — ${ch.cls} (Lv ${ch.persistLevel ?: 1})",
                            { charIndex = i; Speech.announce("${ch.name} selected.") },
                            spoken = "${Prestige.label(ch)}, ${ch.cls}, level ${ch.persistLevel ?: 1}" + if (i == charIndex) ", selected" else "", primary = i == charIndex)
                    }
                    ActionButton("⚔ Enter ${d.name}", {
                        val ch = game.characters.getOrNull(charIndex) ?: return@ActionButton
                        game.clearRun(charIndex)
                        RunModel.pendingCommunity = d
                        play(charIndex)
                        Speech.announce("${ch.name} enters ${d.name}, built by ${d.creator}.", 1.5)
                    }, spoken = "Enter ${d.name}. A run in progress for this character is replaced.", primary = true)
                }
                Heading("What Did You Think")
                ActionButton(if (CommunityDungeonStore.isLiked(game, d.id)) "👍 Liked" else "👍 Like", { CommunityDungeonStore.like(game, d) },
                    spoken = if (CommunityDungeonStore.isLiked(game, d.id)) "Liked" else "Like ${d.name}")
                if (!CommunityDungeonStore.isMine(game, d.id)) {
                    ActionButton("🚫 Block ${d.creator}", { chat.block(d.creator); open = null }, spoken = "Block ${d.creator}. Hides everything they made.")
                    ActionButton("⚠️ Report", { confirmReport = true }, spoken = "Report ${d.name}")
                } else InfoText("You built this one. Its ID, if you need it: ${d.id}", color = Dim)
            }
            else -> {
                Heading("🏰 Community Dungeons")
                val list = CommunityDungeonStore.visible(game)
                when {
                    CommunityDungeonStore.loading && list.isEmpty() -> InfoText("Loading dungeons…", color = Dim)
                    CommunityDungeonStore.failed && list.isEmpty() -> InfoText("Couldn't load the dungeons. Check your connection.", color = Dim)
                    list.isEmpty() -> InfoText("No community dungeons yet. Be the first: build one in the Create tab.", color = Dim)
                    else -> {
                        InfoText("Most played and liked first. Playing one never changes your character's own dungeon progress.", color = Dim)
                        for (x in list) ActionButton("${x.name} — by ${x.creator}", { open = x; Speech.announce(x.summary + " " + x.desc) }, spoken = x.summary)
                    }
                }
                ActionButton("🔄 Refresh", { CommunityDungeonStore.load(game); Speech.announce("Refreshed.") }, spoken = "Refresh the list")
            }
        }
    }
}
