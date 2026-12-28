package com.dungeon.descent.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.dungeon.descent.GameModel
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.Familiar

/** 12.8: your familiar (the iPhone's familiar picker): its bond, its name, and which one walks with you, with what each does. */
@Composable
fun FamiliarScreen(game: GameModel, back: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val t = tick
    val f = Familiar.load(game.store)
    var name by remember { mutableStateOf(f.name) }
    LaunchedEffect(Unit) {
        Speech.announce("Your familiar: ${f.displayName}${if (f.title.isEmpty()) "" else ", ${f.title}"}. Bond level ${f.level}. ${Familiar.helps(f.speciesId)}", 0.6)
    }
    Place("🐾 Your Familiar", back) {
        InfoText("${f.kind.icon} ${f.displayName}${if (f.title.isEmpty()) "" else ", ${f.title}"}. Bond level ${f.level}, ${f.intoLevel} of 30 toward the next.")
        InfoText(Familiar.helps(f.speciesId) + " It grows a little every 5 bond levels.", color = Dim)
        OutlinedTextField(name, { name = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Its name, optional") }, singleLine = true)
        ActionButton("Save Name", { Familiar.rename(name, game.store); tick++; Speech.announce(if (name.isBlank()) "Name cleared." else "Your familiar is now called ${name.trim()}.") })
        Heading("Choose Your Familiar")
        for (sp in Familiar.species) {
            val active = sp.id == f.speciesId
            val open = Familiar.isUnlocked(sp, f, game.achievements)
            if (!open) InfoText("🔒 ${sp.label}. Locked: ${sp.unlock}. ${Familiar.helps(sp.id)}", color = Dim)
            else ActionButton("${sp.icon} ${sp.label}" + (if (active) " (active)" else "") + " — " + Familiar.helps(sp.id), {
                if (!active && Familiar.choose(sp.id, game.store, game.achievements)) {
                    Sfx.named("sfx-confirm"); tick++
                    Speech.announce("${sp.label} is now your familiar. ${Familiar.helps(sp.id)}")
                }
            }, spoken = (if (active) "${sp.label}, currently active. " else "Choose ${sp.label} as your familiar. ") + Familiar.helps(sp.id))
        }
    }
}
