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
        tick++
        Speech.announce("$name ${if (on) "on" else "off"}.")
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading("⚙ Settings", big = true)
        ActionButton("← Back", close, spoken = "Close settings")

        Heading("🔊 Audio")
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

        Heading("♿ Accessibility")
        Option("Verbose Room Descriptions", "Say the full room text when you enter a room.", s.verboseRooms) { flip("verbose_rooms", "Verbose room descriptions", it) }
        Option("Combat Announcements", "Say every hit and miss in combat.", s.combatAnnouncements) { flip("combat_announcements", "Combat announcements", it) }
        Option("Short Combat Lines", "Read each exchange in a few words: Hit 12. Took 5. HP 40 of 90. Skeleton 22.", s.briefCombat) { flip("brief_combat", "Short combat lines", it) }

        Heading("🎮 Gameplay")
        Option("⚔️ Class Traits", "Unique passive abilities per class. Turn off for a classic experience.", s.classTraits) { flip("class_traits", "Class traits", it) }
        Option("🎲 Run Modifiers", "Each run gets a random modifier like Burning Dungeon or Death March. High risk, high reward. Turn off for a classic experience.",
            RunModifiers.enabled(game.store)) {
            RunModifiers.setEnabled(it, game.store)
            tick++
            Speech.announce("Run modifiers ${if (it) "enabled" else "disabled"}.")
        }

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
        ActionButton("← Back", close, spoken = "Close settings")
    }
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
