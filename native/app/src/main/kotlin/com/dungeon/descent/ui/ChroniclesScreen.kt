package com.dungeon.descent.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.GameModel
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.dungeon.descent.Speech
import com.dungeon.descent.core.ChroniclesData
import com.dungeon.descent.core.PlayerCharacter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** The Chronicles (ChroniclesView.swift): Lore, the Library and each character's Journal. */
@Composable
fun ChroniclesScreen(game: GameModel, back: () -> Unit) {
    val data = ChroniclesData.shared
    var tab by remember { mutableStateOf("lore") }
    var reading by remember { mutableStateOf<ChroniclesData.Shelved?>(null) }
    var journalChar by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { Speech.announce("The Chronicles.", 0.6) }

    reading?.let { r ->
        fun close() { reading = null; Speech.announce("Story closed. Back to library.") }
        BackHandler { close() }
        val s = r.story
        Place("📜 ${s.title}", back) {
            InfoText("${s.dungeon} · ${s.version} · By ${s.author}", color = Dim)
            for (p in s.body) InfoText(p)
            ActionButton("← Back to Library", ::close, spoken = "Close story and return to library")
        }
        return
    }

    Place("📜 The Chronicles", back) {
        ChoiceGroup(listOf(Choice("lore", "Lore"), Choice("library", "Library"), Choice("journal", "Journal"), Choice("music", "Music")), tab) { id ->
            tab = id
            Speech.announce(when (id) {
                "library" -> "Library. ${ChroniclesData.library(game.store).size} stories available. Swipe through to find one and double tap to read."
                "journal" -> "Character journal."
                "music" -> "Music Player. ${ChroniclesData.shared.music.size} tracks available. Select a track then press Play."
                else -> "Lore."
            })
        }
        when (tab) {
            "music" -> MusicPlayerPanel(game)
            "library" -> {
                InfoText("Stories from the world of Dungeon Descent. Written by the creators and submitted by players.", color = Dim)
                for (sh in ChroniclesData.library(game.store)) {
                    ActionButton(sh.title, {
                        reading = sh
                        ChroniclesData.markRead(sh.story, game.store, game.achievements)
                        Speech.announce("Reading: ${sh.story.title}.")
                    }, spoken = (if (sh.isNew) "New. " else "") + "${sh.story.title}. ${sh.story.dungeon}. ${sh.story.excerpt}")
                    // The button already reads all this.
                    Text("${sh.meta}\n${sh.story.excerpt}", color = Dim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clearAndSetSemantics { })
                }
            }
            "journal" -> {
                InfoText("An auto-written record of each character's descent. Updates after every run.", color = Dim)
                val chars = game.characters
                if (chars.isEmpty()) InfoText("No characters yet. Create a character and begin your descent.")
                else {
                    val idx = journalChar.coerceAtMost(chars.size - 1)
                    ChoiceGroup(chars.mapIndexed { i, c -> Choice("$i", c.name, "journal") }, "$idx") { id ->
                        journalChar = id.toInt()
                        val c = chars[journalChar]
                        val n = journalEntries(c).size
                        Speech.announce(if (n == 0) "Journal for ${c.name}. No entries yet." else "${c.name} journal. $n entries.")
                    }
                    val list = journalEntries(chars[idx])
                    if (list.isEmpty()) InfoText("${chars[idx].name} has not yet descended. Enter the dungeon to begin the journal.")
                    for ((time, text) in list) InfoText(if (time.isEmpty()) text else "$time. $text")
                }
            }
            else -> for (l in data.lore) {
                Heading(l.title)
                for (p in l.paragraphs) InfoText(p)
            }
        }
    }
}

/** A character's journal: a list of {time, text}, or one old-style string. */
fun journalEntries(ch: PlayerCharacter): List<Pair<String, String>> = when (val j = ch.extra["journal"]) {
    is JsonArray -> j.mapNotNull { v ->
        val o = v as? JsonObject ?: return@mapNotNull null
        val text = o["text"]?.jsonPrimitive?.contentOrNull ?: ""
        if (text.isEmpty()) null else (o["time"]?.jsonPrimitive?.contentOrNull ?: "") to text
    }
    is JsonPrimitive -> j.contentOrNull?.takeIf { it.isNotEmpty() }?.let { listOf("" to it) } ?: emptyList()
    else -> emptyList()
}
