package com.dungeon.descent.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.dungeon.descent.BuildConfig
import com.dungeon.descent.GameModel
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.RunModifiers
import com.dungeon.descent.core.ThreeDMode
import kotlin.math.roundToInt

/**
 * Settings (WebSettings.swift). One page, a heading per category, so
 * TalkBack's heading navigation jumps between them. Only settings that do
 * something on Android are here.
 */
@Composable
fun SettingsScreen(game: GameModel, close: () -> Unit) {
    val s = game.settings
    // Settings live in SharedPreferences and the store: this redraws after a change.
    var tick by remember { mutableStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    fun flip(key: String, name: String, on: Boolean) {
        s.set(key, on)
        Sfx.apply(s)
        com.dungeon.descent.Music.apply(s)
        tick++
        Speech.announce("$name ${if (on) "on" else "off"}.")
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading("⚙ Settings", big = true)
        ActionButton("← Back", close, spoken = "Close settings")

        Heading("🔊 Audio")
        Option("Music", "Each dungeon's music, battle and boss themes, and the menus'.", s.musicOn) { flip("music_on", "Music", it) }
        Level("Music volume", s.musicVolume, enabled = s.musicOn) { s.setLevel("music_volume", it); com.dungeon.descent.Music.apply(s) }
        Option("Sound Effects", "Hits, footsteps, the growl in the dark, 3D Mode's cues. The Echo Chamber's notes and the Conductor's song always play: you can't play them without sound.",
            s.sfxOn) { flip("sfx_on", "Sound effects", it) }
        var volume by remember { mutableFloatStateOf(s.sfxVolume) }
        val percent = (volume * 100).roundToInt()
        Text("Sound effects volume: $percent", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.clearAndSetSemantics { })
        Slider(
            value = volume,
            onValueChange = { volume = it },
            onValueChangeFinished = {
                s.setVolume(volume)
                Sfx.apply(s)
                Speech.announce("Sound effects volume $percent.", latest = true)
            },
            steps = 9,
            enabled = s.sfxOn,
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "Sound effects volume"
                stateDescription = "$percent percent"
            },
        )

        Option("Ambient Sound", "The forest of the Hunting Grounds, and other places' background sound.", s.ambientOn) { flip("ambient_on", "Ambient sound", it) }
        Level("Ambient volume", s.ambientVolume, enabled = s.ambientOn) { s.setLevel("ambient_volume", it); Sfx.apply(s) }
        Level("Narrator volume, for Lewis in the Hunting Grounds", s.narratorVolume) { s.setLevel("narrator_volume", it); Sfx.apply(s) }

        Heading("♿ Accessibility")
        Option("Verbose Room Descriptions", "Say the full room text when you enter a room.", s.verboseRooms) { flip("verbose_rooms", "Verbose room descriptions", it) }
        Option("Combat Announcements", "Say every hit and miss in combat.", s.combatAnnouncements) { flip("combat_announcements", "Combat announcements", it) }
        // 12.9: vibration for hits, getting hurt, low HP, bosses, walls, traps and more.
        Option("Vibration", "Feel the game: your hits and critical hits, getting hurt, a heartbeat at low health, bosses, walls, traps, level-ups and your gun being ready.", s.haptics) { flip("haptics", "Vibration", it) }
        // 12.8: listen for a move after every turn in fights (off unless chosen).
        var autoVoice by remember { mutableStateOf(game.store.getItem("swift_auto_voice") == "1") }
        Option("Automatic Voice Commands", "In fights, listen for your move after every turn, so you don't have to press Speak. Say attack, heavy, defend, potion, or a skill's name.", autoVoice) {
            autoVoice = it
            game.store.setItem("swift_auto_voice", if (it) "1" else "0")
            Speech.announce("Automatic voice commands ${if (it) "on" else "off"}.")
        }
        // 12.8: privacy. Big moments go to DD Chat's #hall-of-legends unless turned off.
        var shareLegends by remember { mutableStateOf(game.store.getItem("swift_share_legends") != "0") }
        Option("Share My Big Moments in DD Chat", "When you conquer a dungeon or reach an Endless Descent or Spire milestone, #hall-of-legends in DD Chat posts it. Turn this off to keep them to yourself.", shareLegends) {
            shareLegends = it
            game.store.setItem("swift_share_legends", if (it) "1" else "0")
            Speech.announce("Sharing big moments ${if (it) "on" else "off"}.")
        }
        Option("Short Combat Lines", "Read each exchange in a few words: Hit 12. Took 5. HP 40 of 90. Skeleton 22.", s.briefCombat) { flip("brief_combat", "Short combat lines", it) }

        Heading("🎮 Gameplay")
        Option("⚔️ Class Traits", "Unique passive abilities per class. Turn off for a classic experience.", s.classTraits) { flip("class_traits", "Class traits", it) }
        Option("🎲 Run Modifiers", "Each run gets a random modifier like Burning Dungeon or Death March. High risk, high reward. Turn off for a classic experience.",
            RunModifiers.enabled(game.store)) {
            RunModifiers.setEnabled(it, game.store)
            tick++
            Speech.announce("Run modifiers ${if (it) "enabled" else "disabled"}.")
        }

        Option("⌨️ Command Center", "Show the Command Center button on the main menu. Lets you type or speak commands to control the game, schedule AFK runs, and create characters.",
            game.store.getItem("dd_command_center") != "off") {
            game.store.setItem("dd_command_center", if (it) "on" else "off")
            tick++
            Speech.announce("Command Center ${if (it) "on" else "off"}.")
        }
        InfoText("Repair Dungeon Unlocks: if dungeons are not unlocking after completion, press Repair.", color = Dim)
        ActionButton("🔧 Repair", {
            game.unlockedDungeons()
            game.refresh()
            Sfx.play(com.dungeon.descent.R.raw.sfx_unlock)
            Speech.announce("Dungeon unlocks repaired. If you completed a dungeon your next dungeon should now be available.")
        }, spoken = "Repair dungeon unlocks now")

        Heading("💬 Chat")
        val chat = remember { com.dungeon.descent.GlobalChat(game.store, game.chatBackend) }
        var nameDraft by remember { mutableStateOf("") }
        var nameStatus by remember { mutableStateOf("") }
        androidx.compose.material3.OutlinedTextField(nameDraft, { nameDraft = it.take(20) }, Modifier.fillMaxWidth(),
            label = { Text("Chat username" + (chat.username?.let { ", currently $it" } ?: "")) }, singleLine = true)
        ActionButton("Save Username", {
            nameStatus = chat.setUsername(nameDraft)?.also { Speech.announce(it) } ?: "Username saved: ${nameDraft.trim()}"
        }, spoken = "Save chat username")
        if (nameStatus.isNotEmpty()) InfoText(nameStatus, color = Gold)
        InfoText(if (chat.blockedCount == 0) "You have not blocked anyone." else "You have blocked ${chat.blockedCount} player${if (chat.blockedCount == 1) "" else "s"}.", color = Dim)
        ActionButton("Unblock Everyone", { chat.unblockAll(); tick++ }, spoken = "Unblock everyone and show hidden messages again")

        Heading("🧪 Beta Features")
        InfoText("These features are experimental and still being tested. They may change or be removed in future updates.", color = Dim)
        Option("🧊 3D Mode", "Walls and doors are real: every door calls to you from where it is, and Echo-Location sounds out the room. Use headphones. Starts with the next floor, or your next step in a run.",
            ThreeDMode.isOn(game.store)) {
            ThreeDMode.setOn(it, game.store)
            tick++
            Speech.announce(if (it) "3D Mode on. Use headphones. Walk with the compass; walls stop you, and each open door sounds from where it is." else "3D Mode off.")
        }

        Heading("ℹ About")
        InfoText("Dungeon Descent ${BuildConfig.VERSION_NAME} for Android, build ${BuildConfig.VERSION_CODE}.")
        val uri = androidx.compose.ui.platform.LocalUriHandler.current
        ActionButton("Privacy Policy", { uri.openUri("https://dungen-descent.org/privacy") }, spoken = "Privacy Policy, opens in your browser")
        ActionButton("Terms of Service", { uri.openUri("https://dungen-descent.org/terms") }, spoken = "Terms of Service, opens in your browser")

        Heading("📥 Old App Save")
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var looking by remember { mutableStateOf(false) }
        var found by remember { mutableStateOf<Map<String, String>?>(null) }
        ActionButton(if (looking) "Looking for a save from the old app…" else "📥 Import Old App Save", {
            looking = true
            com.dungeon.descent.WebSaveImporter(ctx).read { data ->
                looking = false
                if (data.isEmpty()) Speech.announce("There's no save from the old Dungeon Descent app on this phone.")
                else { found = data; Speech.announce("Found a save from the old app. Import it?") }
            }
        }, spoken = "Import your save from the old Dungeon Descent app", enabled = !looking)
        found?.let { data ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { found = null },
                title = { Text("Import your save from the old app?") },
                text = { Text("Found on this phone: ${game.summarizeWebSave(data)} Importing replaces what's in this version.") },
                confirmButton = { androidx.compose.material3.TextButton({
                    game.importWebSave(data); found = null
                    Speech.announce("Save imported. ${game.characters.size} characters ready.")
                }) { Text("Import") } },
                dismissButton = { androidx.compose.material3.TextButton({ found = null; Speech.announce("Not imported.") }) { Text("Cancel") } },
            )
        }

        Heading("⚠ Reset Game")
        var confirming by remember { mutableStateOf(false) }
        ActionButton("Reset Everything", { confirming = true; Speech.announce("Reset all progress? This cannot be undone.") },
            spoken = "Reset game, delete all progress permanently")
        if (confirming) androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("⚠ Reset All Progress") },
            text = { Text("This will permanently delete everything: all characters and their histories, all achievements and stats, all bestiary entries, all Hall of Legends records, all Library story progress, all dungeon unlocks, all Mystery Coins and upgrades, and all settings and preferences. This cannot be undone. The dungeon will not remember your name.") },
            confirmButton = {
                androidx.compose.material3.TextButton({
                    confirming = false
                    game.resetEverything()
                    Sfx.apply(s)
                    Speech.announce("All progress deleted. The dungeon does not remember your name.")
                    close()
                }, Modifier.semantics { contentDescription = "Confirm reset, delete everything permanently" }) { Text("Delete Everything", color = Danger) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton({ confirming = false; Speech.announce("Kept all progress.") },
                    Modifier.semantics { contentDescription = "Cancel, keep all progress" }) { Text("Cancel") }
            },
        )
        ActionButton("← Back", close, spoken = "Close settings")
    }
}

/** A volume, read as a percentage and moved in 10% steps. */
@Composable
internal fun Level(name: String, start: Float, enabled: Boolean = true, save: (Float) -> Unit) {
    var v by remember { mutableFloatStateOf(start) }
    val percent = (v * 100).roundToInt()
    Text("$name: $percent", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.clearAndSetSemantics { })
    Slider(value = v, onValueChange = { v = it }, onValueChangeFinished = {
        save(v)
        Speech.announce("$name $percent.", latest = true)
    }, steps = 9, enabled = enabled, modifier = Modifier.fillMaxWidth().semantics {
        contentDescription = name
        stateDescription = "$percent percent"
    })
}

/** A setting: its name and what it does, read with its state as one switch. */
@Composable
private fun Option(name: String, desc: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp)
            .semantics { contentDescription = "$name. $desc" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(desc, style = MaterialTheme.typography.bodyMedium, color = Dim)
        }
        Switch(checked = on, onCheckedChange = null, modifier = Modifier.padding(start = 8.dp))
    }
}
