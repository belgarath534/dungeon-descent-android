package com.dungeon.descent.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import com.dungeon.descent.Account
import com.dungeon.descent.GameModel
import com.dungeon.descent.GlobalChat
import com.dungeon.descent.GuildStore
import com.dungeon.descent.R
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.Guilds
import com.dungeon.descent.core.SystemDice

/** A yes-or-no question before something that can't be undone. */
private class Ask(val title: String, val text: String?, val yes: String, val danger: Boolean, val go: () -> Unit)

/**
 * 12.2 Guilds (GuildsView.swift): find or start a guild of up to 20 players,
 * talk in its own chat, and fight the weekly Guild Boss together. Each part
 * is its own page, with Back at the top.
 */
@Composable
fun GuildsScreen(game: GameModel, back: () -> Unit) {
    val g = GuildStore
    val chat = remember { GlobalChat(game.store, game.chatBackend) }
    val dice = remember { SystemDice() }
    var page by remember { mutableStateOf("home") }
    var loadingList by remember { mutableStateOf(false) }
    var listFailed by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var nameDraft by remember { mutableStateOf("") }
    var descDraft by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    var askingTerms by remember { mutableStateOf(false) }
    var reportingMessage by remember { mutableStateOf<GuildStore.Message?>(null) }
    var reportingGuild by remember { mutableStateOf<GuildStore.Guild?>(null) }
    var reason by remember { mutableStateOf("") }
    var blocking by remember { mutableStateOf<GuildStore.Message?>(null) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var week by remember { mutableStateOf(Guilds.week()) }
    var pick by remember { mutableIntStateOf(0) }
    var log by remember { mutableStateOf(listOf<String>()) }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick

    fun announceHome() {
        if (!g.checked) return
        val mine = g.mine
        Speech.announce(when {
            mine != null -> "${mine.name}. ${mine.members.size} of ${Guilds.maxMembers} members. This week's Guild Boss: ${week.boss.name}."
            !g.signedIn -> "Guilds. Sign in under Settings, Account, to join or create a guild."
            else -> "Guilds. You're not in a guild yet. Find one to join, or create your own."
        }, 0.3)
    }

    fun loadList(p: String) {
        loadingList = true
        g.loadAll(game) { ok ->
            loadingList = false
            listFailed = !ok
            if (!ok) return@loadAll Speech.announce("Couldn't load the guilds. Check your connection.")
            if (p == "browse") Speech.announce(if (g.all.isEmpty()) "No guilds yet. Create the first one!" else "${g.all.size} guilds.")
            else {
                val n = g.all.count { it.thisWeek > 0 }
                Speech.announce(if (n == 0) "No guild has struck this week's boss yet." else "$n guilds ranked this week.")
            }
        }
    }

    fun collect(w: Guilds.Week, total: Int?, members: Int) {
        val r = Guilds.claim(w, total ?: return, members, game.store, game.wallet) ?: return
        game.refresh()
        Sfx.play(R.raw.sfx_victory)
        Speech.announce("${w.boss.name} has fallen! Your guild did it. You earn ${r.first} gold and ${r.second} Soul Fragments.", 1.0)
    }

    fun loadBoss(announce: Boolean) {
        g.loadBoss(game, week) {
            val members = g.mine?.members?.size ?: 1
            if (announce) Speech.announce(week.boss.intro + " " + Guilds.status(week, g.bossTotal, members) +
                " You have ${Guilds.strikesLeft(game.store)} strikes left today.", 0.3)
            collect(week, g.bossTotal, members)
            val last = Guilds.lastWeek()
            if (Guilds.myDamage(last, game.store) > 0) g.total(game, last) { t -> collect(last, t, members) }
            tick++
        }
    }

    fun go(p: String, say: String? = null) {
        message = ""
        page = p
        Sfx.named("sfx-select")
        when (p) {
            "home" -> { g.closeChat(); com.dungeon.descent.Music.track("tavern"); if (say != null) { message = say; Speech.announce(say, 0.3) } else announceHome() }
            "browse", "rankings" -> {
                Speech.announce(if (p == "browse") "Find a Guild. Loading guilds." else "Guild Rankings. Loading.", 0.3)
                loadList(p)
            }
            "create" -> Speech.announce("Create a Guild. Type a name, then Create Guild.", 0.3)
            "chat" -> { g.openChat(game); Speech.announce("Guild Chat. New messages are read out as they arrive.", 0.3) }
            "boss" -> { week = Guilds.week(); com.dungeon.descent.Music.track("boss"); loadBoss(true) }
            "members" -> Speech.announce("Members. ${g.mine?.members?.size ?: 0} of ${Guilds.maxMembers}.", 0.3)
            "manage" -> { descDraft = g.mine?.desc ?: ""; Speech.announce("Manage Guild.", 0.3) }
        }
    }

    /** Runs an online change: a problem is read out and shown, otherwise [done]. */
    fun act(work: ((String?) -> Unit) -> Unit, done: () -> Unit) {
        busy = true
        work { problem ->
            busy = false
            if (problem != null) { message = problem; Speech.announce(problem) } else done()
        }
    }

    fun sendDraft() {
        val problem = g.send(game, draft)
        if (problem == null) draft = ""
        else { Speech.announce(problem); if (problem.startsWith("Your message contains")) draft = "" }
    }
    fun trySend() {
        if (!chat.agreed) {
            if (draft.isNotBlank()) askingTerms = true else Speech.announce("Please type a message first.")
            return
        }
        sendDraft()
    }

    LaunchedEffect(Account.user?.uid) { g.loadMine(game) { announceHome() } }
    DisposableEffect(Unit) { onDispose { g.closeChat() } }

    val mine = g.mine
    val homeBack = if (mine == null) "Back to Guilds" else "Back to your guild"
    key(page) {
        when (page) {
            "create" -> Place("➕ Create a Guild", { go("home") }, homeBack) {
                InfoText("You'll be its leader. 3 to 24 letters, numbers, spaces, apostrophes or hyphens.", color = Dim)
                OutlinedTextField(nameDraft, { nameDraft = it.take(24) }, Modifier.fillMaxWidth(), label = { Text("Guild name, 3 to 24 characters") }, singleLine = true)
                OutlinedTextField(descDraft, { descDraft = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Description, optional, up to 120 characters") }, minLines = 2)
                ActionButton(if (busy) "Creating..." else "🛡 Create Guild", {
                    val name = nameDraft.trim()
                    act({ g.create(game, nameDraft, descDraft, it) }) {
                        Sfx.play(R.raw.sfx_victory)
                        nameDraft = ""; descDraft = ""
                        go("home", "$name is founded. You are its leader. Share the name so friends can find it.")
                    }
                }, spoken = "Create guild", enabled = !busy, primary = true)
                if (message.isNotEmpty()) InfoText(message, color = Danger)
            }

            "browse" -> Place("🔍 Find a Guild", { go("home") }, homeBack) {
                InfoText("Choose one to join. The strongest this week are first.", color = Dim)
                when {
                    loadingList -> InfoText("Loading guilds...", color = Dim)
                    listFailed -> InfoText("Couldn't load the guilds. Check your connection.", color = Dim)
                    g.all.isEmpty() -> InfoText("No guilds yet. Create the first one!", color = Dim)
                }
                for (x in g.all) {
                    val full = x.members.size >= Guilds.maxMembers
                    Heading("🛡 ${x.name}")
                    InfoText((if (x.desc.isEmpty()) "" else x.desc + "\n") +
                        "${x.members.size} of ${Guilds.maxMembers} members · Leader: ${x.leaderName} · ${"%,d".format(x.thisWeek)} damage this week")
                    ButtonRow(
                        (if (full) "Full" else "Join") to {
                            act({ g.join(game, x, it) }) { Sfx.named("sfx-confirm"); go("home", "You joined ${x.name}! Say hello in Guild Chat.") }
                        }, if (full) "${x.name} is full" else "Join ${x.name}", !full && !busy,
                        "Report" to { reason = ""; reportingGuild = x }, "Report ${x.name}", true)
                    if (Account.isDeveloper) ActionButton("Remove", {
                        ask = Ask("Remove ${x.name}?", "Developer: this disbands the guild for every member.", "Remove Guild", true) {
                            act({ g.disband(game, x, it) }) { Speech.announce("${x.name} was removed.") }
                        }
                    }, spoken = "Developer: remove ${x.name}")
                }
                if (message.isNotEmpty()) InfoText(message, color = Danger)
            }

            "chat" -> Place("💬 Guild Chat", { go("home") }, homeBack) {
                InfoText("Only members of ${mine?.name ?: "your guild"} see these messages. Every message has Report and Block.", color = Dim)
                OutlinedTextField(draft, { draft = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Guild message, ${draft.length} of 200") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { trySend() }))
                ActionButton("Send", ::trySend, spoken = "Send message", primary = true)
                Heading("Messages, newest last")
                if (g.chat.isEmpty()) InfoText("No messages yet. Say hello!", color = Dim)
                for (m in g.chat) {
                    val ago = if (m.timestamp > 0) GlobalChat.ago(m.timestamp) else ""
                    val me = m.uid == g.uid()
                    InfoText("${m.username} · $ago\n${m.message}", spoken = "${m.username} said ${m.message}. $ago",
                        color = if (me) Gold else androidx.compose.ui.graphics.Color.Unspecified)
                    if (!me) ButtonRow(
                        "Report" to { reason = ""; reportingMessage = m }, "Report message by ${m.username}", true,
                        "Block" to { blocking = m }, "Block ${m.username}", true)
                    if (g.canDelete(m)) ActionButton("Delete", { g.delete(game, m); Speech.announce("Message deleted.") }, spoken = "Delete message by ${m.username}")
                }
            }

            "boss" -> Place("🐉 ${week.boss.name}", { go("home") }, homeBack) {
                val members = mine?.members?.size ?: 1
                val total = g.bossTotal
                val hp = Guilds.remaining(total ?: 0, members)
                val left = Guilds.strikesLeft(game.store)
                val myDmg = Guilds.myDamage(week, game.store)
                InfoText(week.boss.intro, color = Dim)
                InfoText("Guild Boss, this week. " + (if (total == null) "Loading..." else "${"%,d".format(hp)} / ${"%,d".format(Guilds.hp(members))} HP.") +
                    "\nYour damage this week: ${"%,d".format(myDmg)} · $left of ${Guilds.strikesPerDay} strikes left today · ${Guilds.daysLeft()} days until the next boss" +
                    "\nKill reward: ${"%,d".format(Guilds.goldReward)} gold + ${Guilds.fragmentReward} Soul Fragments for every member who struck. Its HP grows with the guild.",
                    spoken = Guilds.status(week, total, members) + " Your damage this week: $myDmg. $left strikes left today.")
                when {
                    total != null && hp == 0 ->
                        InfoText("It has fallen. Every member who struck it collects the reward. A new boss comes in ${Guilds.daysLeft()} days.", color = Gold)
                    left > 0 -> {
                        Heading("Choose your champion")
                        if (game.characters.isEmpty()) InfoText("No characters. Create one first.", color = Dim)
                        else ChoiceGroup(game.characters.mapIndexed { i, c -> Choice("$i", "${c.name} — ${c.cls}", "Level ${c.persistLevel ?: 1}") }, "$pick") {
                            pick = it.toInt(); Speech.announce("${game.characters[pick].name} selected.")
                        }
                        ActionButton("⚔ Strike ($left left today)", {
                            val ch = game.characters.getOrNull(pick) ?: run { Speech.announce("Please select a character."); return@ActionButton }
                            val s = Guilds.strike(week, ch.persistLevel ?: 1, game.store, dice = dice) ?: run { Speech.announce("No strikes left today."); return@ActionButton }
                            Sfx.play(if (s.crit) R.raw.sfx_heavy_hit else R.raw.sfx_attack)
                            val line = (if (s.crit) "💥 Critical! " else "⚔ ") + "${ch.name} deals ${s.damage} damage. ${s.taunt}"
                            log = listOf(line) + log
                            val after = Guilds.remaining((g.bossTotal ?: 0) + s.damage, members)
                            Speech.announce(line + " ${"%,d".format(after)} HP left. ${Guilds.strikesLeft(game.store)} strikes left today.", latest = true)
                            g.record(game, s.damage, week) { loadBoss(false) }
                            tick++
                        }, spoken = "Strike ${week.boss.name}. $left strikes left today.", enabled = game.characters.isNotEmpty() && total != null, primary = true)
                    }
                    else -> InfoText("You've used all ${Guilds.strikesPerDay} strikes today. Come back tomorrow.")
                }
                if (log.isNotEmpty()) {
                    Heading("Strike log")
                    for (l in log.take(10)) InfoText(l, color = Dim)
                }
                if (g.hits.isNotEmpty()) {
                    Heading("⚔ This week's damage")
                    g.hits.forEachIndexed { i, h -> InfoText("${i + 1}. ${h.name} — ${"%,d".format(h.damage)}", color = if (i == 0) Gold else Dim) }
                }
            }

            "members" -> Place("👥 Members", { go("home") }, homeBack) {
                InfoText("${mine?.members?.size ?: 0} of ${Guilds.maxMembers}." + if (g.isLeader) " As leader you can remove a member or make them the leader." else "", color = Dim)
                for ((uid, name) in mine?.roster.orEmpty()) {
                    val leader = uid == mine?.leader
                    val me = uid == g.uid()
                    InfoText("${if (leader) "👑 " else ""}$name${if (me) " (you)" else ""}",
                        spoken = "$name${if (leader) ", leader" else ""}${if (me) ", you" else ""}", color = if (leader) Gold else androidx.compose.ui.graphics.Color.Unspecified)
                    if (g.isLeader && !me) ButtonRow(
                        "Make Leader" to {
                            ask = Ask("Make $name the leader?", "You stay in the guild as a member.", "Make Leader", false) {
                                act({ g.makeLeader(game, uid, it) }) { Speech.announce("$name now leads the guild.") }
                            }
                        }, "Make $name the leader", true,
                        "Remove" to {
                            ask = Ask("Remove $name?", null, "Remove", true) {
                                act({ g.remove(game, uid, it) }) { Speech.announce("$name was removed from the guild.") }
                            }
                        }, "Remove $name from the guild", true)
                }
                if (message.isNotEmpty()) InfoText(message, color = Danger)
            }

            "rankings" -> Place("🏆 Guild Rankings", { go("home") }, homeBack) {
                InfoText("Guild Boss damage this week (${week.key}), every member's strikes added up.", color = Dim)
                val ranked = g.all.filter { it.thisWeek > 0 }
                when {
                    loadingList -> InfoText("Loading guilds...", color = Dim)
                    listFailed -> InfoText("Couldn't load the rankings. Check your connection.", color = Dim)
                    ranked.isEmpty() -> InfoText("No guild has struck this week's boss yet.", color = Dim)
                }
                ranked.take(50).forEachIndexed { i, x ->
                    InfoText("${i + 1}. ${x.name} — ${"%,d".format(x.thisWeek)} damage · ${x.members.size} members", color = if (x.id == mine?.id) Gold else Dim)
                }
            }

            "manage" -> Place("⚙ Manage Guild", { go("home") }, homeBack) {
                InfoText(mine?.name ?: "", color = Dim)
                OutlinedTextField(descDraft, { descDraft = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Guild description, up to 120 characters") }, minLines = 2)
                ActionButton("💾 Save Description", {
                    act({ g.setDesc(game, descDraft, it) }) { Sfx.named("sfx-confirm"); message = "Description saved."; Speech.announce(message) }
                }, spoken = "Save description", enabled = !busy, primary = true)
                InfoText("To hand the guild to someone else, open Members and choose Make Leader.", color = Dim)
                ActionButton("🗑 Disband Guild", {
                    ask = Ask("Disband ${mine?.name ?: "the guild"}?", "The guild ends for every member. This can't be undone.", "Disband", true) {
                        act({ g.disband(game, null, it) }) { go("home", "The guild has been disbanded.") }
                    }
                }, spoken = "Disband ${mine?.name ?: "the guild"} for every member")
                if (message.isNotEmpty()) InfoText(message, color = if (message == "Description saved.") Gold else Danger)
            }

            else -> Place(if (mine != null) "🛡 ${mine.name}" else "🛡 Guilds", back) {
                if (mine != null) {
                    if (mine.desc.isNotEmpty()) InfoText(mine.desc, color = Dim)
                    InfoText("${mine.members.size} of ${Guilds.maxMembers} members · Leader: ${mine.leaderName}", color = Gold)
                    InfoText("This week: ${week.boss.name} · ${"%,d".format(mine.thisWeek)} damage", color = Dim)
                    ActionButton("💬 Guild Chat", { go("chat") }, spoken = "Guild chat, talk to your guild", primary = true)
                    ActionButton("🐉 Guild Boss", { go("boss") }, spoken = "Guild Boss, this week's boss: ${week.boss.name}")
                    ActionButton("👥 Members (${mine.members.size})", { go("members") }, spoken = "Members, ${mine.members.size} of ${Guilds.maxMembers}")
                    ActionButton("🏆 Guild Rankings", { go("rankings") }, spoken = "Guild rankings, the strongest guilds this week")
                    if (g.isLeader) ActionButton("⚙ Manage Guild", { go("manage") }, spoken = "Manage guild: description, or disband it")
                    ActionButton("🚪 Leave Guild", {
                        if (g.isLeader && mine.members.size > 1)
                            Speech.announce("You lead ${mine.name}. Make another member the leader first (Members), or disband the guild (Manage Guild).")
                        else ask = Ask("Leave ${mine.name}?", null, "Leave", true) {
                            act({ g.leave(game, it) }) { go("home", "You left the guild.") }
                        }
                    }, spoken = "Leave guild")
                } else {
                    InfoText("Up to ${Guilds.maxMembers} players under one banner, with their own chat and a Guild Boss every week.", color = Dim)
                    when {
                        !g.signedIn -> InfoText("Guilds need an account, so everyone knows who's who. Sign in under Settings, Account, then come back.")
                        !g.checked -> InfoText("Looking for your guild...", color = Dim)
                        else -> {
                            ActionButton("🔍 Find a Guild", { go("browse") }, spoken = "Find a guild to join", primary = true)
                            ActionButton("➕ Create a Guild", { go("create") }, spoken = "Create a guild and lead it")
                            ActionButton("🏆 Guild Rankings", { go("rankings") }, spoken = "Guild rankings, the strongest guilds this week")
                        }
                    }
                }
                if (message.isNotEmpty()) InfoText(message, color = Gold)
            }
        }
    }

    if (askingTerms) AlertDialog(
        onDismissRequest = { askingTerms = false },
        title = { Text("Before you post") },
        text = { Text("Guild chat is seen by every member of your guild. By continuing you agree to the Dungeon Descent Terms of Service at dungen-descent.org/terms. There is no tolerance for objectionable content or abusive players. You can report or block anyone. Do you agree?") },
        confirmButton = { TextButton({ askingTerms = false; chat.agree(); sendDraft() }) { Text("I agree") } },
        dismissButton = { TextButton({ askingTerms = false; Speech.announce("You need to agree to the Terms of Service to post.") }) { Text("Cancel") } },
    )
    if (reportingMessage != null || reportingGuild != null) AlertDialog(
        onDismissRequest = { reportingMessage = null; reportingGuild = null },
        title = { Text("Report") },
        text = {
            OutlinedTextField(reason, { reason = it.take(200) }, Modifier.fillMaxWidth(),
                label = { Text("Reason (optional): for example offensive, harassment, spam") })
        },
        confirmButton = {
            TextButton({
                reportingMessage?.let { g.report(it, reason, chat.username) }
                reportingGuild?.let { g.report(it, reason, chat.username) }
                reportingMessage = null; reportingGuild = null
            }) { Text("Send report") }
        },
        dismissButton = { TextButton({ reportingMessage = null; reportingGuild = null; Speech.announce("Report cancelled.") }) { Text("Cancel") } },
    )
    blocking?.let { m ->
        AlertDialog(
            onDismissRequest = { blocking = null },
            title = { Text("Block ${m.username}?") },
            text = { Text("You will no longer see their messages. You can unblock everyone later in Settings, Chat.") },
            confirmButton = {
                TextButton({ chat.block(m.username); blocking = null; g.closeChat(); g.openChat(game) },
                    Modifier.semantics { contentDescription = "Block ${m.username}, confirm" }) { Text("Block", color = Danger) }
            },
            dismissButton = { TextButton({ blocking = null }) { Text("Cancel") } },
        )
    }
    ask?.let { a ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(a.title) },
            text = a.text?.let { t -> { Text(t) } },
            confirmButton = { TextButton({ ask = null; a.go() }) { Text(a.yes, color = if (a.danger) Danger else Gold) } },
            dismissButton = { TextButton({ ask = null }) { Text("Cancel") } },
        )
    }
}
