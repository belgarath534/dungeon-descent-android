package com.dungeon.descent.ui

import androidx.compose.ui.semantics.clearAndSetSemantics

import androidx.compose.ui.semantics.contentDescription

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.dp
import com.dungeon.descent.GameModel
import com.dungeon.descent.Speech
import com.dungeon.descent.WebSaveImporter
import com.dungeon.descent.core.PlayerCharacter

/** The character list: the first screen. */
@Composable
fun MenuScreen(game: GameModel, onPlay: (index: Int, resume: Boolean) -> Unit, onCreate: () -> Unit, onEndless: () -> Unit,
               onSettings: () -> Unit = {}, onPlace: (String) -> Unit = {}) {
    val chars = game.characters
    // Which characters have a run waiting: read once per change of the list, not every frame.
    val saved = remember(chars) { chars.indices.associateWith { game.savedRun(it) } }
    var deleting by remember { mutableStateOf<Int?>(null) }
    // The old Android app's save, offered once (iOS asks the same about the web version's).
    var oldSave by remember { mutableStateOf<Map<String, String>?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (game.shouldOfferWebImport) WebSaveImporter(context).read { data ->
            if (data.isEmpty() || (data[com.dungeon.descent.core.StoreKey.globalGold] == null &&
                    com.dungeon.descent.core.CharacterRoster(com.dungeon.descent.core.MemoryStore(data)).characters.isEmpty())) game.skipWebImport()
            else { oldSave = data; Speech.announce("Your save from the old Dungeon Descent app was found. Import it?") }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading("Dungeon Descent", big = true)
        InfoText(
            "💰 ${game.gold}   💎 ${game.diamonds}   🔴 ${game.rubies}",
            spoken = "Wallet: ${game.gold} gold, ${game.diamonds} diamonds, ${game.rubies} rubies.",
        )
        OnlineCount()

        // 12.8: Leo's holiday gift.
        if (game.holidayNotes.isNotEmpty()) {
            Heading("🎄 A Holiday Gift from Leo")
            for (l in game.holidayNotes) InfoText(l)
            ActionButton("Thanks, Leo!", { game.holidayNotes = emptyList() }, spoken = "Dismiss the holiday gift")
        }
        // 12.5: gifts other players left at this player's graves.
        if (game.graveGiftNotes.isNotEmpty()) {
            Heading("🕯 Gifts at Your Graves")
            for (l in game.graveGiftNotes) InfoText(l)
            ActionButton("Thank the dead", { game.graveGiftNotes = emptyList() }, spoken = "Dismiss the grave gifts")
        }
        val daily = remember { com.dungeon.descent.core.DailyDescent.status(game.store) }
        dailyBadge(daily).let { (label, said) -> ActionButton(label, { onPlace("daily") }, spoken = said) }

        val afk = game.afk.run?.takeIf { it.running }
        @Suppress("UNUSED_VARIABLE") val v = game.afk.version
        ActionButton(
            if (afk != null) "⬇ Endless Descent: floor ${afk.floor}" else "⬇ Endless Descent",
            onEndless,
            spoken = if (afk != null) "Endless Descent, running. ${afk.charName} on floor ${afk.floor}, ${afk.hp} of ${afk.maxHp} HP."
                else "Endless Descent, automatic combat that keeps going when you leave",
        )

        Heading("Your Characters")
        if (chars.isEmpty()) InfoText("No characters yet. Create one to begin your descent.")
        chars.forEachIndexed { i, ch ->
            val run = saved[i]
            Block {
                Heading(ch.name)
                val shown = remember(ch, run) { game.preview(i) }
                InfoText(describe(ch) + (shown?.let { "\nHP ${it.maxHp} · ATK ${it.atk.first + it.totalAtkBonus}-${it.atk.last + it.totalAtkBonus} · DEF ${it.totalDef}" } ?: "") +
                    (run?.let { "\nRun in progress: floor ${it.floor}, ${it.hp} of ${it.maxHp} HP." } ?: ""))
                if (run != null) {
                    ActionButton("Continue run", { onPlay(i, true) },
                        spoken = "Continue ${ch.name}'s run on floor ${run.floor}", primary = true)
                    ActionButton("Start over", { game.clearRun(i); onPlay(i, false) },
                        spoken = "Abandon the saved run and start ${ch.name} over")
                } else {
                    ActionButton("Enter ${ch.dungeon}", { onPlay(i, false) },
                        spoken = "Play ${ch.name}: enter ${ch.dungeon}", primary = true)
                }
                ActionButton("Delete", { deleting = i }, spoken = "Delete ${ch.name}")
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        }
        ActionButton(
            if (game.isRosterFull) "Roster full" else "Create a character",
            onCreate,
            spoken = if (game.isRosterFull) "Roster full. Delete a character to make room." else "Create a new character",
            enabled = !game.isRosterFull,
            primary = chars.isEmpty(),
        )
        Heading("More")
        com.dungeon.descent.VoidReaperLive.banner?.let { b ->
            InfoText(b, color = if (com.dungeon.descent.VoidReaperLive.cursed) Danger else Gold)
            if (com.dungeon.descent.VoidReaperLive.awake)
                ActionButton("🌑 Face The Void Reaper", { onPlace("voidreaper") }, spoken = "Face the Void Reaper, the world boss all players fight together")
        }
        ActionButton(if (com.dungeon.descent.Account.signedIn) "☁ Account: ${com.dungeon.descent.Account.displayName}" else "☁ Account", { onPlace("account") },
            spoken = if (com.dungeon.descent.Account.signedIn) "Account, signed in as ${com.dungeon.descent.Account.displayName}" else "Account: sign in for leaderboards and shared World Boss damage")
        ActionButton("💬 Global Chat", { onPlace("chat") }, spoken = "Global Chat: talk with players on iPhone, Android and the web")
        // The event banner, December's Advent Calendar and the event's shop.
        val banner = com.dungeon.descent.core.Events.bannerLines()
        if (banner.isNotEmpty()) InfoText(banner.joinToString("\n"), color = Gold)
        if (com.dungeon.descent.core.Advent.isOn(game.store)) {
            val ready = com.dungeon.descent.core.Advent.ready(game.store)
            ActionButton("🎄 Advent Calendar" + if (ready > 0) " ($ready)" else "", { onPlace("advent") },
                spoken = "Advent Calendar. " + if (ready > 0) "$ready door${if (ready == 1) "" else "s"} ready to open." else "No doors ready right now.")
        }
        com.dungeon.descent.core.Events.current()?.currency?.let { cur ->
            ActionButton(cur.shop, { onPlace("seasonalshop") }, spoken = "Open seasonal shop, ${cur.shop}")
        }
        ActionButton("🎃 Events", { onPlace("events") }, spoken = "Seasonal events, see active and upcoming events")
        ActionButton("🗼 The Spire", { onPlace("spire") }, spoken = "The Spire: 1800 floors, your best floor is saved")
        ActionButton("🌑 Void Mode", { onPlace("voidmode") }, spoken = "Void Mode: play as the darkness against five waves of heroes")
        if (com.dungeon.descent.core.ShadowRealm.unlocked(game.store))
            ActionButton("🌑 The Shadow Realm", { onPlace("shadowrealm") }, spoken = "The Shadow Realm: endless waves of shadow, a secret mode")
        ActionButton("🏰 The Siege", { onPlace("siege") }, spoken = "The Siege: defend your fortress through ten waves")
        ActionButton("⛏ The Mine", { onPlace("mine") }, spoken = "The Mine: dig for gold, diamonds and gun parts, and surface to keep them")
        ActionButton("🕯️ Hide and Seek", { onPlace("hideseek") }, spoken = "Hide and Seek: find the way out before the Darkness Swallower finds you. Use headphones")
        if (game.store.getItem("dd_command_center") != "off") ActionButton("⌨️ Command Center", { onPlace("commandcenter") }, spoken = "Command Center: type or speak commands to control the game")
        ActionButton("🏰 Community Dungeons", { onPlace("community") }, spoken = "Community Dungeons, play dungeons other players built or build your own")
        ActionButton("🗡 Heists", { onPlace("heists") }, spoken = "Heists: build a Lair to guard your gold, and raid other players' Lairs")
        ActionButton("🤝 Co-op Dungeon", { onPlace("coop") }, spoken = "Co-op Dungeon, fight through ten floors or a raid boss with up to four friends")
        ActionButton("⚔️ PVP Arena", { onPlace("pvp") }, spoken = "PVP Arena, fight another player with a room code")
        ActionButton("🐾 Your Familiar: " + com.dungeon.descent.core.Familiar.load(game.store).menuBadge, { onPlace("familiar") },
            spoken = "Your familiar, ${com.dungeon.descent.core.Familiar.load(game.store).displayName}, bond level ${com.dungeon.descent.core.Familiar.load(game.store).level}. Choose or rename it.")
        ActionButton("👥 Friends" + (if (com.dungeon.descent.Friends.waiting.isNotEmpty() || com.dungeon.descent.Friends.incoming.isNotEmpty()) " •" else ""), { onPlace("friends") },
            spoken = "Friends. Add friends by username, see who's online and send gifts." +
                (if (com.dungeon.descent.Friends.waiting.isNotEmpty()) " ${com.dungeon.descent.Friends.waiting.size} gifts waiting." else "") +
                (if (com.dungeon.descent.Friends.incoming.isNotEmpty()) " ${com.dungeon.descent.Friends.incoming.size} friend requests." else ""))
        ActionButton("🛡 Guilds", { onPlace("guilds") }, spoken = "Guilds, up to 20 players with their own chat and a weekly Guild Boss")
        ActionButton("🐉 World Boss", { onPlace("worldboss") }, spoken = "Daily World Boss, one boss a day that every player fights together")
        ActionButton("🏆 Tournament", { onPlace("tournament") }, spoken = "Tournament, compete against other players for the highest score")
        ActionButton("⚔️ Daily Raid", { onPlace("raid") }, spoken = "Daily Raid: survive five waves of enemies for Mystery Coins, once a day")
        ActionButton("👑 Boss Rush", { onPlace("bossrush") }, spoken = "Boss Rush: nine bosses back to back for Mystery Coins")
        ActionButton("🔥 Challenges", { onPlace("challenges") }, spoken = "Challenges: the Gauntlet, the Daily Dungeon and the Weekly Ladder")
        ActionButton("📋 Bounty Board", { onPlace("bounty") }, spoken = "Bounty Board: daily bounties for gold and trophies")
        ActionButton("🏆 Battle Pass", { onPlace("battlepass") }, spoken = "Battle Pass: your season tier, weekly quests and rewards")
        ActionButton("🧙 Character", { onPlace("character") }, spoken = "Character: reset level points, change difficulty, add a second class")
        ActionButton("📜 Quests & Achievements", { onPlace("quests") }, spoken = "Quests and achievements, and the Daily Challenge")
        ActionButton("🏛 Hall of Records", { onPlace("records") }, spoken = "Hall of Records: lifetime stats, milestone awards and legends")
        ActionButton("✨ Arcane Shop", { onPlace("arcane") }, spoken = "Arcane Shop: buy a spell book and spell scrolls with your saved gold")
        ActionButton("📖 Spell Book", { onPlace("spellbook") }, spoken = "Spell Book: each character's learned spells, and their order")
        ActionButton("🔮 Enchanter's Sanctum", { onPlace("sanctum") }, spoken = "The Enchanter's Sanctum: enchant your saved weapon and armor")
        ActionButton("⚒ Blacksmith", { onPlace("blacksmith") }, spoken = "Blacksmith: upgrade your saved weapon and armor, buy and sell gear")
        ActionButton("🪙 Mystery Coin Shop", { onPlace("coinshop") }, spoken = "Mystery Coin Shop: daily deals and permanent upgrades")
        ActionButton("📖 Bestiary", { onPlace("bestiary") }, spoken = "Bestiary: the creatures you have faced, and your spirits")
        ActionButton("🏆 High Score", { onPlace("highscore") }, spoken = "High score: your points and rank")
        ActionButton("☠️ Obituary", { onPlace("obituary") }, spoken = "Obituary, see recent deaths from players around the world")
        ActionButton("☠ Death Log", { onPlace("deathlog") }, spoken = "Death log: every character's falls")
        ActionButton("📜 The Chronicles", { onPlace("chronicles") }, spoken = "The Chronicles: lore, stories and your journals")
        ActionButton("📚 Codex", { onPlace("codex") }, spoken = "Codex: world lore, enemy lore and artifacts")
        ActionButton("⚰️ Graveyard", { onPlace("graveyard") }, spoken = "Graveyard: characters you have deleted or lost")
        ActionButton("❓ Help & Guide", { onPlace("help") }, spoken = "Help and guide")
        ActionButton("📰 What's New", { onPlace("whatsnew") }, spoken = "What's new: patch notes")
        ActionButton("📜 Credits", { onPlace("credits") }, spoken = "Credits")
        ActionButton("⚙ Settings", onSettings, spoken = "Settings: audio, accessibility, gameplay and 3D Mode")
    }

    oldSave?.let { data ->
        AlertDialog(
            onDismissRequest = { oldSave = null },
            title = { Text("Import your save from the old app?") },
            text = { Text("Found on this phone: ${game.summarizeWebSave(data)} Importing replaces what's in this version. You can do it later from Settings.") },
            confirmButton = { TextButton({
                game.importWebSave(data); oldSave = null
                Speech.announce("Save imported. ${game.characters.size} characters ready.")
            }) { Text("Import") } },
            dismissButton = { TextButton({ game.skipWebImport(); oldSave = null; Speech.announce("Not imported. You can import it later from Settings.") }) { Text("Not now") } },
        )
    }
    deleting?.let { i ->
        val name = chars.getOrNull(i)?.name ?: return@let
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete $name?") },
            text = { Text("$name goes to the Graveyard. This cannot be undone.") },
            confirmButton = {
                TextButton({ deleting = null; game.buryCharacter(i); Speech.announce("$name was laid to rest in the Graveyard.") }) { Text("Delete") }
            },
            dismissButton = { TextButton({ deleting = null }) { Text("Keep") } },
            modifier = Modifier.fillMaxWidth().semantics { traversalIndex = -1f },
        )
    }
}

private fun describe(ch: PlayerCharacter): String {
    val level = ch.persistLevel ?: 1
    val parts = mutableListOf("Level $level ${ch.race} ${ch.cls}, ${ch.prof}.", "${ch.dungeon}, ${ch.difficulty}.")
    if (ch.hardcoreMode) parts += "Hardcore."
    if (ch.completed) parts += "Conquered."
    return parts.joinToString(" ")
}

/** #menu-online-count: its own composable, so a player coming online redraws only this line.
 *  It keeps its place even at 0, so nothing appears or disappears under TalkBack's focus. */
@Composable
private fun OnlineCount() {
    val n = com.dungeon.descent.Presence.online
    androidx.compose.material3.Text(
        if (n > 0) "⚔ $n player${if (n == 1) "" else "s"} online" else " ",
        color = Dim,
        modifier = if (n > 0) Modifier.semantics { contentDescription = "$n players currently online" } else Modifier.clearAndSetSemantics {},
    )
}
