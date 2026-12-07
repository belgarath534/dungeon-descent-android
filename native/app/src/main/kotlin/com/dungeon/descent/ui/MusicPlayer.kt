package com.dungeon.descent.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.ColumnScope
import com.dungeon.descent.GameModel
import com.dungeon.descent.Music
import com.dungeon.descent.Speech
import com.dungeon.descent.core.ChroniclesData
import com.dungeon.descent.core.Soundtrack

/**
 * The music player (MusicPlayerPanel in ChroniclesView.swift): every track in
 * the game, by dungeon. In the Chronicles, and from the Music Player item in a run.
 */
@Composable
fun ColumnScope.MusicPlayerPanel(game: GameModel) {
    val tracks = remember { ChroniclesData.shared.music }
    var key by rememberSaveable { mutableStateOf(if (Music.playerActive) Music.wanted else null) }
    var playing by rememberSaveable { mutableStateOf(Music.playerActive) }
    var shuffle by rememberSaveable { mutableStateOf(false) }

    fun label(k: String) = tracks.firstOrNull { it.key == k }?.label ?: k
    fun play() {
        val k = key ?: return Speech.announce("Select a track first.")
        if (Soundtrack.fileForTrack(k) == null) return Speech.announce("Track not uploaded yet. Add the audio file to play this track.")
        Music.choose(k)
        playing = true
        Speech.announce(if (Music.installed) "Now playing: ${label(k)}" else "${label(k)} chosen. The music isn't installed on this device: install the game from Google Play to hear it.")
    }
    fun stop() {
        Music.stop()
        playing = false
        Speech.announce("Music stopped.")
    }
    fun step(d: Int) {
        val keys = tracks.map { it.key }
        if (keys.isEmpty()) return
        key = if (shuffle) keys.random() else {
            val i = key?.let { keys.indexOf(it) }?.takeIf { it >= 0 } ?: if (d > 0) -1 else 0
            keys[(i + d + keys.size) % keys.size]
        }
        play()
    }

    InfoText("Browse and play any track from Dungeon Descent. Select a track then press Play.", color = Dim)
    Heading("Now playing")
    val k = key
    InfoText(if (k == null) "Select a track below" else if (!playing) "Nothing playing" else label(k), color = Gold)
    ButtonRow("⏮" to { step(-1) }, "Previous track", true, "⏭" to { step(1) }, "Next track", true)
    ButtonRow("▶ Play" to ::play, "Play selected track", true, "■ Stop" to ::stop, "Stop music", true)
    ActionButton("🔀 Shuffle ${if (shuffle) "On" else "Off"}", {
        shuffle = !shuffle
        Speech.announce("Shuffle ${if (shuffle) "on" else "off"}.")
    }, spoken = "Shuffle, currently ${if (shuffle) "on" else "off"}")
    Level("Music volume", game.settings.musicVolume) { game.settings.setLevel("music_volume", it); Music.apply(game.settings) }
    for ((dungeon, list) in tracks.groupBy { it.dungeon }) {
        Heading(dungeon)
        for (t in list) {
            val on = playing && key == t.key
            ActionButton((if (on) "♪ " else "") + t.label, { key = t.key; play() },
                spoken = t.label + if (on) ", playing" else "", primary = on)
        }
    }
}
