package com.dungeon.descent.ui

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.dungeon.descent.GameModel
import com.dungeon.descent.Music
import com.dungeon.descent.Speech
import com.dungeon.descent.core.Lair
import com.dungeon.descent.core.LairStory

/**
 * 12.7 Raid Stories (RaidStoryView.swift): a raid on your Lair, told room by
 * room. Each scene is read aloud by the device's voice over the music you
 * pick, then the next one starts. Back and Next skip between scenes, or press
 * a scene to hear it again.
 */
@Composable
fun RaidStoryScreen(report: Lair.Report, game: GameModel, close: () -> Unit) {
    val scenes = remember(report.id) { LairStory.story(report) }
    val context = LocalContext.current
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    var at by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val trackKey = "swift_raid_story_track"
    var track by remember { mutableStateOf(game.store.getItem(trackKey) ?: Lair.sneakTrack) }
    var picking by remember { mutableStateOf(false) }
    val tts = remember { arrayOfNulls<TextToSpeech>(1) }

    fun speak(i: Int) {
        val t = tts[0] ?: return
        if (i !in scenes.indices) { playing = false; Speech.announce("The end of the story."); return }
        at = i
        playing = true
        val s = scenes[i]
        t.speak("${s.title}. ${s.text}", TextToSpeech.QUEUE_FLUSH, null, "scene-$i")
    }

    DisposableEffect(report.id) {
        Music.track(track)
        val engine = TextToSpeech(context.applicationContext) { status ->
            main.post {
                ready = status == TextToSpeech.SUCCESS
                if (ready) speak(0) else Speech.announce("The story can't be read aloud on this device. Its scenes are on the screen.")
            }
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { playing = false } }
            override fun onDone(id: String?) {
                val i = id?.removePrefix("scene-")?.toIntOrNull() ?: return
                // The next scene follows a short pause, unless the listener moved on.
                main.postDelayed({ if (playing && at == i) speak(i + 1) }, 900)
            }
        })
        tts[0] = engine
        onDispose {
            playing = false
            main.removeCallbacksAndMessages(null)
            engine.stop(); engine.shutdown()
            tts[0] = null
            Music.track(Lair.sneakTrack)
        }
    }

    if (picking) {
        Place("🎵 Story Music", { picking = false }, "Back to the story") {
            ChoiceGroup(LairStory.tracks.map { Choice(it.first, it.second) }, track) { id ->
                track = id
                game.store.setItem(trackKey, id)
                Music.track(id)
                Speech.announce("${LairStory.tracks.firstOrNull { it.first == id }?.second ?: "Music"} playing.")
            }
        }
        return
    }

    Place("📻 Raid Story", { tts[0]?.stop(); close() }, "Back to your Lair") {
        InfoText("${report.raider} — " + (if (report.won) "they robbed your vault." else "your Lair stopped them."), color = Dim)
        if (ready) {
            ButtonPair(if (playing) "⏸ Pause" else "▶ Play", {
                if (playing) { playing = false; tts[0]?.stop(); Speech.announce("Paused.") } else speak(at)
            }, "⏭ Next", { if (at + 1 < scenes.size) speak(at + 1) else Speech.announce("That's the last scene.") })
            ActionButton("⏮ Back a scene", { speak(maxOf(0, at - 1)) }, spoken = "Back a scene")
        }
        ActionButton("🎵 Music: ${LairStory.tracks.firstOrNull { it.first == track }?.second ?: "Heist"}", { picking = true },
            spoken = "Choose the music under the story. Now: ${LairStory.tracks.firstOrNull { it.first == track }?.second ?: "Heist"}")
        Heading("Scenes")
        scenes.forEachIndexed { i, s ->
            ActionButton((if (i == at && playing) "🔊 " else "") + "${s.title}: ${s.text}", { if (ready) speak(i) else Speech.announce(s.text) },
                spoken = "${s.title}. ${s.text}")
        }
    }
}
