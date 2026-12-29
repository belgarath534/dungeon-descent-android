package com.dungeon.descent.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.dungeon.descent.GameModel
import com.dungeon.descent.Speech
import com.dungeon.descent.core.Difficulty
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.PlayerCharacter
import com.dungeon.descent.core.Spirits
import com.dungeon.descent.core.asString
import kotlinx.serialization.json.JsonArray

private val diffDescs = mapOf(
    "Wanderer" to "3 lives · Normal damage", "Ironblood" to "1 life · +10% damage",
    "Condemned" to "1 life · +25% damage", "Forsaken" to "1 life · +50% damage",
    "Nightmare" to "1 life · Nightmare enemies", "Insane" to "1 life · Sanity bar",
    "Impossible" to "1 life · No revives · Everything stronger", "Endless" to "Infinite floors · No victory",
)

/** Character creation on one page: every choice is a radio group under its own heading. */
@Composable
fun CreateScreen(game: GameModel, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var cls by remember { mutableStateOf(GameData.classes.first().id) }
    var race by remember { mutableStateOf(GameData.races.first().id) }
    var prof by remember { mutableStateOf(GameData.professions.first().id) }
    val dungeons = remember { game.unlockedDungeons() }
    var dungeon by remember { mutableStateOf(dungeons.first()) }
    var diff by remember { mutableStateOf(Difficulty.WANDERER) }
    var hardcore by remember { mutableStateOf(false) }
    var hunter by remember { mutableStateOf(false) }
    var ears by remember { mutableStateOf(game.settings.hunterEars) }
    val spirits = remember {
        val earned = game.characters.flatMap { ch -> (ch.extra["earnedSpirits"] as? JsonArray)?.mapNotNull { it.asString() } ?: emptyList() }.toSet()
        Spirits.all.filter { it.rarity == "starter" || it.id in earned }
    }
    var spirit by remember { mutableStateOf(spirits.firstOrNull()?.id) }
    var error by remember { mutableStateOf("") }

    fun create() {
        val n = name.trim()
        if (!PlayerCharacter.isValidName(n)) {
            error = "Your name needs 2 to 24 characters."
            Speech.announce(error)
            return
        }
        val ch = PlayerCharacter.create(n, cls, race, prof, dungeon, diff, spirit = spirit, hunterMode = hunter, hardcoreMode = hardcore)
        if (!game.create(ch)) {
            error = "Your roster is full."
            Speech.announce(error)
            return
        }
        val sp = spirits.firstOrNull { it.id == spirit }?.name
        Speech.announce("$n created. $race $cls, $diff difficulty${sp?.let { ". Spirit: $it" } ?: ""}" +
            (if (hardcore) ". Hardcore Mode on" else "") +
            (if (hunter) ". Hunter Mode on. Something will be hunting you" else "") + ". Returning to character list.")
        onDone()
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading("Forge Your Legend", big = true)
        ActionButton("← Cancel", onDone, spoken = "Cancel and return to character list")

        Heading("Name")
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(24); error = "" },
            label = { Text("Character name") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Heading("Class")
        ChoiceGroup(GameData.classes.map { Choice(it.id, it.id, it.tagline) }, cls) { cls = it }

        Heading("Race")
        ChoiceGroup(GameData.races.map { Choice(it.id, it.id, it.desc) }, race) { race = it }

        Heading("Profession")
        ChoiceGroup(GameData.professions.map { Choice(it.id, it.id, it.desc) }, prof) { prof = it }

        Heading("Dungeon")
        ChoiceGroup(dungeons.map { Choice(it, it) }, dungeon) { dungeon = it }

        Heading("Difficulty")
        ChoiceGroup(Difficulty.entries.map { Choice(it.id, it.id, diffDescs[it.id] ?: "") }, diff.id) { id ->
            diff = Difficulty.entries.first { it.id == id }
            if (diff == Difficulty.IMPOSSIBLE) Speech.announce("Impossible. One life. Everything is stronger. Most players will not finish a single floor.")
        }

        if (spirits.isNotEmpty()) {
            Heading("Spirit Companion")
            ChoiceGroup(spirits.map { Choice(it.id, "${it.icon} ${it.name}", it.ability) }, spirit) { spirit = it }
        }

        Heading("Hardcore Mode")
        Row(
            Modifier.fillMaxWidth()
                .toggleable(value = hardcore, role = Role.Switch, onValueChange = { hardcore = it })
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Hardcore: one life. If you die, the character is deleted forever.",
                 modifier = Modifier.weight(1f), color = if (hardcore) Danger else Dim)
            Switch(checked = hardcore, onCheckedChange = null)
        }

        Heading("Hunter Mode")
        Row(
            Modifier.fillMaxWidth()
                .toggleable(value = hunter, role = Role.Switch, onValueChange = { hunter = it })
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Hunter: something follows you through the dungeon, a room closer every move. Fight it or run.",
                 modifier = Modifier.weight(1f), color = if (hunter) Danger else Dim)
            Switch(checked = hunter, onCheckedChange = null)
        }
        Row(
            Modifier.fillMaxWidth()
                .toggleable(value = ears, role = Role.Switch, onValueChange = {
                    val said = game.settings.toggleHunterEars()
                    ears = game.settings.hunterEars
                    Speech.announce(said)
                })
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Hunter Ears Only: his distance is hidden. Listen for his footsteps.",
                 modifier = Modifier.weight(1f), color = if (ears) Danger else Dim)
            Switch(checked = ears, onCheckedChange = null)
        }

        Heading("Review")
        InfoText(
            (if (name.isBlank()) "Unnamed" else name.trim()) + ", $race $cls, $prof. $dungeon on ${diff.id}." +
                (spirits.firstOrNull { it.id == spirit }?.let { " Spirit: ${it.name}." } ?: "") +
                (if (hardcore) " Hardcore." else "") + (if (hunter) " Hunter Mode." else "")
        )
        if (error.isNotEmpty()) InfoText(error, color = Danger)
        ActionButton("Create character", ::create, primary = true)
    }
}
