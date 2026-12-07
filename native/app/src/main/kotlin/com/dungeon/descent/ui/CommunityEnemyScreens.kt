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
import com.dungeon.descent.Account
import com.dungeon.descent.CommunityEnemyStore
import com.dungeon.descent.GameModel
import com.dungeon.descent.GlobalChat
import com.dungeon.descent.R
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.CommunityEnemies
import com.dungeon.descent.core.SystemDice

private const val TERMS = "Chat messages and community enemies are seen by all players. By continuing you agree to the Dungeon Descent Terms of Service at dungen-descent.org/terms. There is no tolerance for objectionable content or abusive players. Content that breaks the rules is removed. You can report or block anyone. Do you agree?"

/** #screen-enemy-creator (EnemyCreatorView): build an enemy and set it loose in everyone's dungeons. */
@Composable
fun EnemyCreatorScreen(game: GameModel, back: () -> Unit) {
    val chat = remember { GlobalChat(game.store, game.chatBackend) }
    val dice = remember { SystemDice() }
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(CommunityEnemies.Kind.entries.first()) }
    var dungeon by remember { mutableStateOf("all") }
    var regen by remember { mutableIntStateOf(0) }
    var creator by remember { mutableStateOf(chat.username ?: "") }
    var stats by remember { mutableStateOf(CommunityEnemies.roll(kind, dice)) }
    var error by remember { mutableStateOf("") }
    var done by remember { mutableStateOf<String?>(null) }
    var askingTerms by remember { mutableStateOf(false) }

    fun roll(announce: Boolean) {
        stats = CommunityEnemies.roll(kind, dice)
        if (announce) Speech.announce("Stats rolled. HP: ${stats.hp}. ATK: ${stats.atk}. DEF: ${stats.def}.")
    }

    fun submit() {
        CommunityEnemies.problem(name, desc, creator)?.let { error = it; Speech.announce(it); return }
        if (!chat.agreed) { askingTerms = true; return }
        val n = name.trim()
        val c = creator.trim()
        CommunityEnemyStore.submit(game, CommunityEnemies.Entry(name = n, desc = desc.trim(), type = kind.id, dungeon = dungeon, creator = c,
            icon = kind.icon, hp = stats.hp, atk = stats.atk, def = stats.def).withRegen(regen))
        game.achievements.increment("enemyCreated")
        game.achievements.check()
        Sfx.play(R.raw.sfx_unlock)
        error = ""
        done = "\"$n\" has been added to the dungeon pool. Players will encounter your enemy in ${if (dungeon == "all") "all dungeons" else dungeon}. " +
            "When they do, the dungeon will announce: \"$n, unleashed by $c.\""
        Speech.announce("$n has been unleashed into the dungeon. Players will encounter your creation soon.")
    }

    LaunchedEffect(Unit) { Speech.announce("Enemy Creator. Build an enemy. Set it loose. Let the dungeon remember your name.", 0.4) }
    if (askingTerms) AlertDialog(
        onDismissRequest = { askingTerms = false },
        title = { Text("Before you post") },
        text = { Text(TERMS) },
        confirmButton = { TextButton({ askingTerms = false; chat.agree(); submit() }) { Text("I agree") } },
        dismissButton = { TextButton({ askingTerms = false; Speech.announce("You need to agree to the Terms of Service to post.") }) { Text("Cancel") } },
    )

    Place("⚔ Enemy Creator", back) {
        InfoText("Build an enemy. Set it loose. Let the dungeon remember your name.", color = Dim)
        val msg = done
        if (msg != null) {
            Heading("Enemy Unleashed.")
            InfoText(msg)
            ActionButton("Create Another", {
                name = ""; desc = ""; kind = CommunityEnemies.Kind.entries.first(); dungeon = "all"; regen = 0; error = ""; done = null
                roll(false)
            }, spoken = "Create another enemy")
            return@Place
        }
        OutlinedTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Enemy name, maximum 30 characters") })
        OutlinedTextField(desc, { desc = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Enemy description, maximum 120 characters") })
        Heading("Enemy Type")
        ChoiceGroup(CommunityEnemies.Kind.entries.map { Choice(it.id, "${it.icon} ${it.label}") }, kind.id) { id ->
            kind = CommunityEnemies.Kind.of(id) ?: kind
            roll(true)
        }
        Heading("Regeneration")
        ChoiceGroup(CommunityEnemies.regenChoices.mapIndexed { i, c -> Choice("$i", c.first) }, "$regen") { regen = it.toInt() }
        Heading("Dungeon")
        ChoiceGroup(CommunityEnemies.dungeons.map { Choice(it, if (it == "all") "All Dungeons" else it) }, dungeon) { dungeon = it }
        OutlinedTextField(creator, { creator = it.take(24) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Your creator name, shown when your enemy appears") })
        Heading("Auto-rolled Stats")
        InfoText("HP ${stats.hp} · ATK ${stats.atk} · DEF ${stats.def}", spoken = "Stats. HP ${stats.hp}, attack ${stats.atk}, defense ${stats.def}.", color = Gold)
        ActionButton("🎲 Reroll Stats", { roll(true) }, spoken = "Reroll enemy stats")
        if (error.isNotEmpty()) InfoText(error, color = Danger)
        ActionButton("⚔ Unleash This Enemy", { submit() }, spoken = "Submit your enemy to the community pool", primary = true)
        InfoText("Your enemy will appear in dungeons for all players after passing a content filter. By creating one you agree to the Terms of Service (dungen-descent.org/terms). Players can report or block any community enemy in the Bestiary, Community tab.", color = Dim)
    }
}

/** #be-section-community: the pool, each with Report and Block, and My Enemies. */
@Composable
fun CommunityBestiary(game: GameModel, create: () -> Unit) {
    var reporting by remember { mutableStateOf<CommunityEnemies.Entry?>(null) }
    var reason by remember { mutableStateOf("") }
    var blocking by remember { mutableStateOf<CommunityEnemies.Entry?>(null) }
    var managing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CommunityEnemies.Entry?>(null) }

    LaunchedEffect(Unit) {
        CommunityEnemyStore.load(game) {
            val n = CommunityEnemyStore.visible(game).size
            if (n > 0) Speech.announce("$n community enemies loaded. Each one has Report and Block buttons.")
        }
    }
    reporting?.let { e ->
        AlertDialog(
            onDismissRequest = { reporting = null },
            title = { Text("Report this enemy") },
            text = { OutlinedTextField(reason, { reason = it }, label = { Text("Reason (optional): offensive, harassment, spam") }) },
            confirmButton = { TextButton({ CommunityEnemyStore.report(game, e, reason); reporting = null; Speech.announce("Reported. ${e.name} is hidden.") }) { Text("Send report") } },
            dismissButton = { TextButton({ reporting = null; Speech.announce("Report cancelled.") }) { Text("Cancel") } },
        )
    }
    blocking?.let { e ->
        AlertDialog(
            onDismissRequest = { blocking = null },
            title = { Text("Block ${e.creator}?") },
            text = { Text("You will no longer see their chat messages or community enemies. You can unblock everyone later in Settings, Chat.") },
            confirmButton = { TextButton({
                GlobalChat(game.store, game.chatBackend).block(e.creator)
                CommunityEnemyStore.refreshPool(game)
                blocking = null
            }) { Text("Block") } },
            dismissButton = { TextButton({ blocking = null }) { Text("Cancel") } },
        )
    }

    val e = editing
    if (e != null) { EditEnemy(game, e) { editing = null; CommunityEnemyStore.loadMine(game) }; return }
    if (managing) { MyEnemies(game, { editing = it }) { managing = false }; return }

    InfoText("Enemies created by the community. They walk among the others now.", color = Dim)
    ActionButton("⚔ Create Your Own Enemy", create, spoken = "Create your own community enemy")
    ActionButton("🛠 My Enemies", { managing = true }, spoken = "My enemies. Rename, make stronger or delete the enemies you made")
    val list = CommunityEnemyStore.visible(game)
    when {
        CommunityEnemyStore.loading && CommunityEnemyStore.entries.isEmpty() -> InfoText("Loading community enemies...", color = Dim)
        CommunityEnemyStore.failed && CommunityEnemyStore.entries.isEmpty() -> InfoText("Failed to load community enemies. Check your connection.", color = Dim)
        CommunityEnemyStore.entries.isEmpty() -> InfoText("No community enemies yet. Be the first to create one!", color = Dim)
        list.isEmpty() -> InfoText("No community enemies to show.", color = Dim)
    }
    for (x in list) {
        InfoText("${x.icon} ${x.name}\nCreated by ${x.creator}" + (if (x.desc.isNotEmpty()) "\n${x.desc}" else "") +
            "\n${if (x.dungeon == "all") "All Dungeons" else x.dungeon} · ${x.type} · HP ${x.hp} · ATK ${x.atk} · ⚔ ${x.kills} kills",
            spoken = "${x.name}, created by ${x.creator}, ${x.kills} kills. ${x.desc}")
        ButtonRow("Report" to { reason = ""; reporting = x }, "Report enemy by ${x.creator}", true,
            "Block" to { blocking = x }, "Block ${x.creator}", true)
    }
}

/** 12.2 My Enemies: the community enemies you made, each with Edit. */
@Composable
private fun MyEnemies(game: GameModel, edit: (CommunityEnemies.Entry) -> Unit, close: () -> Unit) {
    var loading by remember { mutableStateOf(true) }
    val signedIn = Account.signedIn || Account.isDeveloper
    LaunchedEffect(Unit) {
        CommunityEnemyStore.loadMine(game) {
            loading = false
            Speech.announce(when {
                !signedIn -> "My Enemies. Sign in to edit your enemies."
                CommunityEnemyStore.mine.isEmpty() -> "My Enemies. You have no enemies to edit yet."
                else -> "My Enemies. ${CommunityEnemyStore.mine.size}. Choose one to edit it."
            })
        }
    }
    ActionButton("← Back to Community Enemies", close, spoken = "Back to community enemies")
    Heading("My Enemies")
    InfoText(if (Account.isDeveloper) "Developer: every community enemy. Editing one keeps it with the player who made it."
        else "The enemies you made. Rename them, make them stronger, or delete them.", color = Dim)
    when {
        loading -> InfoText("Finding your enemies...", color = Dim)
        !signedIn -> InfoText("Sign in (Settings, Account) to edit your enemies. Enemies you make while signed in are yours to edit, on any device.", color = Dim)
        CommunityEnemyStore.mine.isEmpty() -> InfoText("You haven't made any enemies to edit yet. Enemies you make while signed in are yours to edit. For an older one, ask the developer on Discord.", color = Dim)
    }
    for (x in CommunityEnemyStore.mine) ActionButton("${x.icon} ${x.name} — ${x.type} · HP ${x.hp} · ATK ${x.atk} · DEF ${x.def} · ⚔ ${x.kills} kills",
        { edit(x) }, spoken = "Edit ${x.name}, by ${x.creator}. ${x.type}, HP ${x.hp}, attack ${x.atk}, defense ${x.def}. ${x.kills} kills.")
}

@Composable
private fun EditEnemy(game: GameModel, enemy: CommunityEnemies.Entry, close: () -> Unit) {
    val dice = remember { SystemDice() }
    var name by remember { mutableStateOf(enemy.name) }
    var desc by remember { mutableStateOf(enemy.desc) }
    var kind by remember { mutableStateOf(CommunityEnemies.Kind.of(enemy.type) ?: CommunityEnemies.Kind.entries.first()) }
    var regen by remember { mutableIntStateOf(enemy.regen) }
    var preview by remember { mutableStateOf<CommunityEnemies.Entry?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }
    val shown = preview ?: enemy

    fun roll(reroll: Boolean) {
        val (entry, problem) = CommunityEnemies.edit(preview ?: enemy, name.ifEmpty { enemy.name }, desc, kind, reroll, dice)
        if (problem != null) return
        preview = (preview ?: enemy).copy(type = entry.type, icon = entry.icon, hp = entry.hp, atk = entry.atk, def = entry.def)
        val p = preview!!
        Speech.announce("New stats. HP ${p.hp}, attack ${p.atk}, defense ${p.def}. Save to keep them.")
    }

    LaunchedEffect(Unit) { Speech.announce("Edit ${enemy.name}.", 0.3) }
    if (confirmingDelete) AlertDialog(
        onDismissRequest = { confirmingDelete = false },
        title = { Text("Delete ${enemy.name}?") },
        text = { Text("It will leave every player's dungeon. This can't be undone from the game.") },
        confirmButton = { TextButton({
            confirmingDelete = false
            busy = true
            CommunityEnemyStore.delete(game, enemy) { err ->
                busy = false
                if (err != null) { message = err; Speech.announce(err) }
                else { Speech.announce("${enemy.name} has been deleted from every dungeon."); close() }
            }
        }) { Text("Delete") } },
        dismissButton = { TextButton({ confirmingDelete = false }) { Text("Cancel") } },
    )

    ActionButton("← Back to My Enemies", close, spoken = "Back to my enemies without saving")
    Heading("Edit ${enemy.name}")
    InfoText("Changes reach every player's dungeon.", color = Dim)
    OutlinedTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Enemy name") })
    OutlinedTextField(desc, { desc = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Enemy description") })
    Heading("Type")
    InfoText("A new type rolls new stats in that type's range.", color = Dim)
    ChoiceGroup(CommunityEnemies.Kind.entries.map { Choice(it.id, "${it.icon} ${it.label}") }, kind.id) { id ->
        kind = CommunityEnemies.Kind.of(id) ?: kind
        roll(false)
    }
    Heading("Regeneration")
    ChoiceGroup(CommunityEnemies.regenChoices.mapIndexed { i, c -> Choice("$i", c.first) }, "$regen") { regen = it.toInt() }
    InfoText("Stats: HP ${shown.hp} · ATK ${shown.atk} · DEF ${shown.def}", spoken = "Stats. HP ${shown.hp}, attack ${shown.atk}, defense ${shown.def}.", color = Gold)
    ActionButton("🎲 Re-roll Stats", { roll(true) }, spoken = "Re-roll stats within this type's range")
    ActionButton(if (busy) "Saving..." else "💾 Save Changes", {
        val base = (preview ?: enemy).copy(type = kind.id, regen = regen)
        val (entry, problem) = CommunityEnemies.edit(base, name, desc, kind, false, dice)
        if (problem != null) { message = problem; Speech.announce(problem); return@ActionButton }
        busy = true
        CommunityEnemyStore.save(game, entry) { err ->
            busy = false
            message = err ?: "Saved. ${entry.name} is updated in every dungeon."
            Speech.announce(message)
        }
    }, spoken = "Save changes", enabled = !busy, primary = true)
    if (message.isNotEmpty()) InfoText(message)
    ActionButton("🗑 Delete This Enemy", { confirmingDelete = true }, spoken = "Delete ${enemy.name} from every dungeon")
}
