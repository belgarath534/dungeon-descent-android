package com.dungeon.descent.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.BlacksmithModel
import com.dungeon.descent.GameModel
import com.dungeon.descent.GunBelt
import com.dungeon.descent.Speech
import com.dungeon.descent.SpireModel
import com.dungeon.descent.core.Guns
import com.dungeon.descent.core.Spire

/** The Spire (SpireView): 1800 floors, Auto Mode, the Blacksmith on the way up. */
@Composable
fun SpireScreen(game: GameModel, back: () -> Unit, onBeyond: () -> Unit) {
    val model = remember { SpireModel(game) }
    var smith by remember { mutableStateOf<BlacksmithModel?>(null) }
    DisposableEffect(Unit) { onDispose { model.stopTimer() } }
    @Suppress("UNUSED_EXPRESSION") model.version
    fun menu() { model.leave(); back() }

    smith?.let { b ->
        BackHandler { smith = null; game.refresh(); model.closeBlacksmith() }
        BlacksmithScreen(b) { smith = null; game.refresh(); model.closeBlacksmith() }
        return
    }
    if (model.stage != SpireModel.Stage.setup) BackHandler { menu() }

    when (model.stage) {
        SpireModel.Stage.setup -> {
            val best = Spire.bestFloor(game.store)
            LaunchedEffect(Unit) {
                Speech.announce("The Spire. Your highest floor: $best. Choose your champion and enter. 1800 floors stand between you and The Time Eater.", 0.6)
            }
            Place("🗼 The Spire", back) {
                InfoText("1800 floors. One final enemy at the top. Your progress is never lost. Death only sends you back one floor.", color = Dim)
                InfoText("Your highest floor: $best of ${Spire.top}.", color = Gold)
                Heading("Choose Your Champion")
                if (game.characters.isEmpty()) InfoText("Create a character first to enter The Spire.")
                else ChoiceGroup(game.characters.mapIndexed { i, c -> Choice("$i", "${c.name} — ${c.cls}", "Level ${c.persistLevel ?: 1}") }, "${model.characterIndex}") {
                    model.characterIndex = it.toInt()
                    Speech.announce("${game.characters[model.characterIndex].name} selected for The Spire.")
                }
                val locked = model.characterLevel < 5
                ActionButton(if (locked) "⚡ Auto Mode: 🔒 Level 5" else "⚡ Auto Mode: ${if (model.autoMode) "On" else "Off"}", model::toggleAuto,
                    spoken = if (locked) "Auto Mode locked. Requires Level 5 character. Current level: ${model.characterLevel}."
                        else if (model.autoMode) "Auto mode on, press to disable" else "Auto mode off, press to enable. The Spire advances by itself every 4 seconds.")
                ActionButton("🗼 Enter The Spire", model::start, spoken = "Enter The Spire", primary = true, enabled = game.characters.isNotEmpty())
                if (model.message.isNotEmpty()) InfoText(model.message, color = Danger)
            }
        }
        SpireModel.Stage.climbing -> {
            val r = model.run ?: return
            Place("🗼 Floor ${r.floor} of ${Spire.top}", ::menu) {
                InfoText("HP ${r.hp} of ${r.maxHp}. Gold ${r.gold}. Potions ${r.potions}." + if (model.autoMode) " Auto Mode on." else "")
                val e = r.enemy
                if (e != null && !r.cleared) {
                    Heading("${e.icon} ${e.name}${if (e.isBoss) " ⚡ BOSS" else ""}")
                    InfoText("Enemy HP ${e.hp} of ${e.maxHp}.", color = Danger)
                }
                if (r.cleared) ActionButton("⬆ Next Floor", model::next, spoken = "Advance to next floor", primary = true)
                else {
                    ActionButton("⚔ Attack", { model.act(Spire.Action.attack) }, spoken = "Attack the enemy", primary = true)
                    ActionButton("💥 Heavy", { model.act(Spire.Action.heavy) }, spoken = "Heavy strike, more damage but may miss")
                    ActionButton("🛡 Defend", { model.act(Spire.Action.defend) }, spoken = "Defend and counterattack")
                    ActionButton("🧪 Potion (${r.potions})", model::potion, spoken = "Use health potion, ${r.potions} left")
                    Guns.equipped(game.store)?.let { g ->
                        val (text, spoken) = GunBelt.label(g)
                        ActionButton(text, model::shoot, spoken = spoken)
                    }
                }
                Heading("Log")
                for (l in model.log.take(12)) InfoText(l, color = Dim)
                ActionButton("⚒ Blacksmith", { model.openBlacksmith(); smith = BlacksmithModel.menu(game) }, spoken = "Open blacksmith")
            }
        }
        SpireModel.Stage.dead -> Place("💀 You Have Fallen", ::menu) {
            InfoText("Fell on floor ${model.run?.floor ?: 1}.")
            InfoText(model.deathLine, color = Dim)
            val asc = Spire.ascension(game.store)
            InfoText((if (asc > 0) "Your best floor, Ascension $asc: " else "Your best floor this attempt: ") + "floor ${Spire.bestFloor(game.store)}.", color = Gold)
            ActionButton("🗼 Ascend Again", model::start, spoken = "Ascend again from your saved floor", primary = true)
        }
        SpireModel.Stage.won -> Place("⏳ The Time Eater Falls", ::menu) {
            InfoText("You have climbed all 1800 floors. The thing at the top did not expect you. It has consumed centuries of time. It did not consume you.")
            InfoText("Reward: 1000 gold and 25 Mystery Coins. 25% off at the Blacksmith for 2 hours.", color = Gold)
            if (Spire.isTimebreaker(game.store)) InfoText("⌛ Timebreaker · Best Ascension ${Spire.bestAscension(game.store)}", color = Gold)
            ActionButton("⭐ Ascend: climb again, 25% stronger", model::ascend,
                spoken = "Ascend. Climb the Spire again from floor 1, at Ascension ${Spire.ascension(game.store) + 1}. Enemies 25 percent stronger each Ascension, gold 20 percent richer, and the Time Eater, Unbound at the top.")
            ActionButton("🗼 The Spire Beyond", { model.leave(); onBeyond() },
                spoken = "The Spire Beyond. An automatic climb past floor 1800, on the Endless Descent screen.")
        }
    }
}
