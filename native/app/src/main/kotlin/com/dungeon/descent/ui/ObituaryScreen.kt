package com.dungeon.descent.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.Cloud
import com.dungeon.descent.GameModel
import com.dungeon.descent.Speech
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** ObituaryView: the newest deaths worldwide, or this device's Graveyard when offline. */
@Composable
fun ObituaryScreen(game: GameModel, back: () -> Unit) {
    var deaths by remember { mutableStateOf<List<Cloud.Obituary>?>(null) }
    var loads by remember { mutableIntStateOf(0) }

    /** getGraveyardAsObituary */
    fun graveyard(): List<Cloud.Obituary> = runCatching {
        Json.parseToJsonElement(game.store.getItem("dd_graveyard") ?: "[]").jsonArray.mapIndexedNotNull { i, v ->
            val o = v as? JsonObject ?: return@mapIndexedNotNull null
            fun s(k: String) = o[k]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() && o[k]?.jsonPrimitive?.isString == true }
            Cloud.Obituary("local-$i", s("name") ?: "Unknown", s("dungeon") ?: "Unknown dungeon", s("killedBy") ?: "unknown causes",
                maxOf(1, o["topFloor"]?.jsonPrimitive?.content?.toDoubleOrNull()?.toInt() ?: 1), 0.0, true)
        }
    }.getOrDefault(emptyList())

    LaunchedEffect(loads) {
        deaths = null
        Cloud.obituary(game) { list ->
            val l = list?.takeIf { it.isNotEmpty() } ?: graveyard()
            deaths = l
            Speech.announce(if (l.isEmpty()) "The obituary is empty. No one has fallen yet." else "${l.size} deaths recorded. Swipe through to read each entry.")
        }
    }

    fun ago(ts: Double): String {
        if (ts <= 0) return ""
        val mins = ((System.currentTimeMillis() - ts) / 60000).toInt()
        if (mins < 1) return "Just now"
        if (mins < 60) return "${mins}m ago"
        val hrs = mins / 60
        return if (hrs < 24) "${hrs}h ago" else "${hrs / 24}d ago"
    }

    Place("☠️ Obituary", back) {
        InfoText("The fallen. Your deaths and those of players worldwide.", color = Dim)
        val list = deaths
        when {
            list == null -> InfoText("Loading deaths...", color = Dim)
            list.isEmpty() -> InfoText("The dungeon has claimed no one yet.", color = Dim)
            else -> for (d in list) {
                val time = if (d.isLocal) "Local" else ago(d.timestamp)
                InfoText("☠ ${d.name}\nFloor ${d.floor} · ${d.dungeon}\nSlain by ${d.killedBy} · $time",
                    spoken = "${d.name} fell on Floor ${d.floor} of ${d.dungeon}, slain by ${d.killedBy}. $time")
            }
        }
        ActionButton("↻ Refresh", { loads++ }, spoken = "Refresh obituary")
    }
}
