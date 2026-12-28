package com.dungeon.descent.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.dungeon.descent.Account
import com.dungeon.descent.Friends
import com.dungeon.descent.GameModel
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.CoinShop
import com.dungeon.descent.core.FriendGifts
import com.dungeon.descent.core.Guns
import com.dungeon.descent.core.Item

/**
 * 12.8 Friends (FriendsView.swift): add friends by username, answer
 * requests, see who's online and send gifts. Friends work across iPhone,
 * Android and the website. Each part is its own page, with Back at the top.
 */
@Composable
fun FriendsScreen(game: GameModel, back: () -> Unit) {
    val f = Friends
    var page by remember { mutableStateOf("home") }
    var who by remember { mutableStateOf<Friends.Friend?>(null) }
    var profile by remember { mutableStateOf<Friends.Profile?>(null) }
    var addName by remember { mutableStateOf("") }
    var opened by remember { mutableStateOf(listOf<String>()) }
    var kind by remember { mutableStateOf("gold") }
    var amount by remember { mutableStateOf("") }
    var item by remember { mutableStateOf<Item?>(null) }
    var gun by remember { mutableStateOf<String?>(null) }
    var part by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<FriendGifts.Gift?>(null) }
    var askBlock by remember { mutableStateOf(false) }
    var askRemove by remember { mutableStateOf(false) }

    fun status(p: Friends.Friend) = if (p.online) "online" + (if (p.activity.isNotEmpty()) ", ${p.activity}" else "") else "offline"

    fun announceHome() {
        Speech.announce(when {
            f.uid == null -> "Friends. Sign in under Settings, Account, to add friends and send gifts."
            else -> "Friends. ${f.friends.size} friend${if (f.friends.size == 1) "" else "s"}, ${f.friends.count { it.online }} online." +
                (if (f.waiting.isNotEmpty()) " ${f.waiting.size} gift${if (f.waiting.size == 1) "" else "s"} waiting." else "") +
                (if (f.incoming.isNotEmpty()) " ${f.incoming.size} friend request${if (f.incoming.size == 1) "" else "s"}." else "")
        }, 0.3)
    }

    fun go(p: String) {
        f.message = ""
        page = p
        Sfx.named("sfx-select")
        when (p) {
            "home" -> announceHome()
            "online" -> { Speech.announce("Who's Online. Loading.", 0.3); f.loadOnline { Speech.announce(if (f.online.isEmpty()) "Nobody else is online right now." else "${f.online.size} player${if (f.online.size == 1) "" else "s"} online.") } }
            "player" -> who?.let { w ->
                profile = null
                Speech.announce("${w.name}. ${status(w)}." + if (f.isFriend(w.id)) " Your friend." else "", 0.3)
                f.profile(w.id) { profile = it }
            }
            "gift" -> who?.let { w ->
                kind = "gold"; amount = ""; item = null; gun = null; part = null; note = ""
                Speech.announce("Send a gift to ${w.name}. ${f.leftToday()} gifts left today. Choose what to send.", 0.3)
            }
        }
    }

    fun openPlayer(p: Friends.Friend) { who = p; go("player") }

    fun makeGift(): FriendGifts.Gift? {
        val n = amount.trim().toIntOrNull() ?: 0
        val me = Account.displayName
        return when (kind) {
            "gold" -> if (n > 0) FriendGifts.Gift(me, gold = n, note = note.take(140)) else null
            "coins" -> if (n > 0) FriendGifts.Gift(me, coins = n, note = note.take(140)) else null
            "item" -> item?.let { FriendGifts.Gift(me, item = it, note = note.take(140)) }
            "gun" -> gun?.let { FriendGifts.Gift(me, gun = it, note = note.take(140)) }
            "part" -> part?.let { if (n > 0) FriendGifts.Gift(me, part = it, parts = n, note = note.take(140)) else null }
            else -> null
        }
    }

    LaunchedEffect(Unit) { announceHome() }

    confirm?.let { g ->
        val to = who
        AlertDialog(onDismissRequest = { confirm = null },
            title = { Text("Send ${g.spoken}?") },
            text = { Text("It goes to ${to?.name ?: "them"} and leaves your save. You can't take it back.") },
            confirmButton = { TextButton({
                confirm = null
                if (to != null) f.send(g, to) { ok -> if (ok) go("player") }
            }) { Text("Send") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } })
    }
    if (askBlock) who?.let { w ->
        AlertDialog(onDismissRequest = { askBlock = false },
            title = { Text("Block ${w.name}?") },
            text = { Text("They're removed from your friends and can't send you friend requests or gifts.") },
            confirmButton = { TextButton({ askBlock = false; f.block(w.id, w.name); go("home") }) { Text("Block") } },
            dismissButton = { TextButton({ askBlock = false }) { Text("Cancel") } })
    }
    if (askRemove) who?.let { w ->
        AlertDialog(onDismissRequest = { askRemove = false },
            title = { Text("Remove ${w.name}?") },
            text = { Text("They're removed from your friends. You can add them again later.") },
            confirmButton = { TextButton({ askRemove = false; f.remove(w); go("home") }) { Text("Remove") } },
            dismissButton = { TextButton({ askRemove = false }) { Text("Cancel") } })
    }

    key(page) {
        when (page) {
            "online" -> Place("🟢 Who's Online", { go("home") }, "Back to Friends") {
                ActionButton("↻ Refresh", { go("online") }, spoken = "Refresh Who's Online")
                when {
                    !f.onlineLoaded -> InfoText("Loading...", color = Dim)
                    f.online.isEmpty() -> InfoText("Nobody else is online right now.", color = Dim)
                    else -> for (p in f.online) ActionButton("🟢 ${p.name}" + (if (p.activity.isNotEmpty()) " — ${p.activity}" else ""), { openPlayer(p) },
                        spoken = "${p.name}, ${status(p)}." + (if (f.isFriend(p.id)) " Your friend." else "") + " Open their page.")
                }
            }

            "player" -> who?.let { w ->
                Place("👤 ${w.name}", { go("home") }, "Back to Friends") {
                    InfoText(status(w).replaceFirstChar { it.uppercase() } + if (f.isFriend(w.id)) ". Your friend." else ".")
                    profile?.let { p ->
                        if (p.about.isNotEmpty()) InfoText("About: ${p.about}")
                        if (p.favoriteClass.isNotEmpty()) InfoText("Favorite class: ${p.favoriteClass}")
                    }
                    when {
                        f.isFriend(w.id) -> {}
                        f.asked(w.id) -> InfoText("Friend request sent.", color = Dim)
                        else -> ActionButton("➕ Add Friend", { f.add(w) }, spoken = "Add ${w.name} as a friend", enabled = !f.busy, primary = true)
                    }
                    ActionButton("🎁 Send Gift", { go("gift") }, spoken = "Send ${w.name} a gift. ${f.leftToday()} left today.", enabled = f.leftToday() > 0)
                    if (f.isFriend(w.id)) ActionButton("Remove Friend", { askRemove = true }, spoken = "Remove ${w.name} from your friends")
                    ActionButton("🚫 Block", { askBlock = true }, spoken = "Block ${w.name}")
                    if (f.message.isNotEmpty()) InfoText(f.message, color = Dim)
                }
            }

            "gift" -> who?.let { w ->
                Place("🎁 Gift for ${w.name}", { go("player") }, "Back to ${w.name}") {
                    InfoText("${f.leftToday()} of ${FriendGifts.perDay} gifts left today. Spirits, levels and skills stay yours.", color = Dim)
                    ChoiceGroup(listOf(
                        Choice("gold", "💰 Gold", "You have ${game.gold}. Up to ${FriendGifts.maxGold}."),
                        Choice("coins", "🪙 Mystery Coins", "You have ${CoinShop.coins(game.store)}. Up to ${FriendGifts.maxCoins}."),
                        Choice("item", "🎒 An item", "From your saved items."),
                        Choice("gun", "🔫 A gun", "One you own and haven't equipped."),
                        Choice("part", "🔩 Gun parts", "Up to ${FriendGifts.maxParts} of one kind."),
                    ), kind) { kind = it; amount = ""; Sfx.named("sfx-select") }
                    when (kind) {
                        "gold", "coins" -> OutlinedTextField(amount, { amount = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(),
                            label = { Text(if (kind == "gold") "How much gold" else "How many Mystery Coins") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        "item" -> {
                            val items = FriendGifts.giftableItems(game.store)
                            if (items.isEmpty()) InfoText("No saved items to give.", color = Dim)
                            else ChoiceGroup(items.mapIndexed { i, it -> Choice("$i", "${it.icon} ${it.name}" + (if (it.isWeapon || it.isArmor) ", level ${FriendGifts.fullLevel(it)}" else ""), it.desc.take(80)) },
                                items.indexOf(item).takeIf { it >= 0 }?.toString()) { item = items[it.toInt()] }
                        }
                        "gun" -> {
                            val guns = FriendGifts.giftableGuns(game.store)
                            if (guns.isEmpty()) InfoText("No guns to give. You can't send the one you have equipped.", color = Dim)
                            else ChoiceGroup(guns.map { Choice(it.id, "${it.icon} ${it.name}", "${it.damage.first} to ${it.damage.last} damage") }, gun) { gun = it }
                        }
                        "part" -> {
                            val have = Guns.partCounts(game.store).filter { it.value > 0 }
                            if (have.isEmpty()) InfoText("No gun parts to give.", color = Dim)
                            else {
                                ChoiceGroup(have.mapNotNull { (id, n) -> Guns.part(id)?.let { Choice(id, "${it.icon} ${it.name}", "You have $n.") } }, part) { part = it }
                                OutlinedTextField(amount, { amount = it.filter(Char::isDigit).take(2) }, Modifier.fillMaxWidth(),
                                    label = { Text("How many, 1 to ${FriendGifts.maxParts}") }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            }
                        }
                    }
                    OutlinedTextField(note, { note = it.take(140) }, Modifier.fillMaxWidth(), label = { Text("A note, optional") })
                    ActionButton(if (f.busy) "Sending..." else "🎁 Send Gift", {
                        val g = makeGift()
                        val problem = if (g == null) "Choose what to send first." else FriendGifts.problem(g, game.store, game.wallet)
                        if (problem != null) { f.message = problem; Speech.announce(problem); Sfx.named("sfx-error") } else confirm = g
                    }, spoken = "Send the gift", enabled = !f.busy, primary = true)
                    if (f.message.isNotEmpty()) InfoText(f.message, color = Dim)
                }
            }

            else -> Place("👥 Friends", back) {
                if (f.uid == null) {
                    InfoText("Sign in to your Dungeon Descent account (Settings, Account) to add friends, see who's online and send gifts.", color = Dim)
                    return@Place
                }
                if (f.waiting.isNotEmpty()) {
                    Heading("🎁 Gifts for You")
                    ActionButton("Open ${f.waiting.size} gift${if (f.waiting.size == 1) "" else "s"}", {
                        val lines = f.openGifts()
                        opened = lines
                        if (lines.isNotEmpty()) Speech.announce(lines.joinToString(" "), 0.5)
                    }, spoken = "Open ${f.waiting.size} gifts from friends", primary = true)
                }
                for (l in opened) InfoText(l)
                if (f.incoming.isNotEmpty()) {
                    Heading("📨 Friend Requests")
                    for (r in f.incoming) {
                        InfoText("${r.fromName} wants to be friends.")
                        ButtonPair("Accept", { f.accept(r) }, "Decline", { f.decline(r) })
                    }
                }
                Heading("➕ Add a Friend")
                OutlinedTextField(addName, { addName = it.take(24) }, Modifier.fillMaxWidth(), label = { Text("Their username") }, singleLine = true)
                ActionButton(if (f.busy) "Looking..." else "Send Friend Request", { f.add(addName); addName = "" }, enabled = !f.busy && addName.isNotBlank(), primary = true)
                if (f.message.isNotEmpty()) InfoText(f.message, color = Dim)
                ActionButton("🟢 Who's Online", { go("online") }, spoken = "Who's Online: every player online right now")
                Heading("Your Friends (${f.friends.size})")
                if (f.friends.isEmpty()) InfoText("No friends yet. Add someone by their username, or find them in Who's Online.", color = Dim)
                for (p in f.friends.sortedByDescending { it.online }) ActionButton((if (p.online) "🟢 " else "⚫ ") + p.name, { openPlayer(p) },
                    spoken = "${p.name}, ${status(p)}. Open their page.")
                if (f.outgoing.isNotEmpty()) {
                    Heading("Requests You Sent")
                    for (r in f.outgoing) ActionButton("Cancel request to ${r.toName}", { f.decline(r) })
                }
            }
        }
    }
}
