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
import com.dungeon.descent.MineModel
import com.dungeon.descent.Speech
import com.dungeon.descent.core.Mine
import com.dungeon.descent.core.Mountainbreaker

/** The Mine (MineView.swift): choose a character, dig, fight, and surface with the haul. */
@Composable
fun MineScreen(game: GameModel, back: () -> Unit) {
    val m = remember { MineModel(game) }
    @Suppress("UNUSED_EXPRESSION") m.version
    var confirmLeave by remember { mutableStateOf(false) }
    fun leave() {
        if (m.stage == MineModel.Stage.mining && m.leaveLoses > 0 && !confirmLeave) {
            confirmLeave = true
            Speech.announce("Leave the mine? You will lose the ${m.leaveLoses} items you carry and in the chest. Press Leave again to leave, or Surface to keep them.")
            return
        }
        confirmLeave = false
        m.abandon()
        back()
    }
    BackHandler(m.stage == MineModel.Stage.mining) { leave() }

    when (m.stage) {
        MineModel.Stage.choose -> Place("⛏ The Mine", back) {
            InfoText("Dig for gold, diamonds, Rubies, Mystery Coins, potions and gun parts. Go deeper for better loot and harder enemies. Surface to keep what you found. You can carry ${Mine.maxCarry} items; a chest appears deeper down.")
            InfoText("Heartstone Shards: ${Mountainbreaker.shards(game.store)} of ${Mountainbreaker.shardsNeeded} for the Mountainbreaker.", color = Dim)
            var pick by remember { mutableIntStateOf(0) }
            if (game.characters.isEmpty()) InfoText("No characters available. Create a character first.")
            else {
                ChoiceGroup(game.characters.mapIndexed { i, c -> Choice("$i", "${c.name} — ${c.cls}", "Level ${c.persistLevel ?: 1}") }, "$pick") {
                    pick = it.toInt()
                    Speech.announce("${game.characters[pick].name} selected for the mine.")
                }
                ActionButton("⛏ Enter the Mine", { m.start(pick) }, spoken = "Enter the mine", primary = true)
            }
        }
        MineModel.Stage.mining -> {
            val r = m.run ?: return
            Place("⛏ The Mine — Depth ${r.depth}", { leave() }) {
                InfoText(r.atmosphere, color = Dim)
                InfoText("HP ${r.hp} of ${r.maxHp}. Carrying ${r.hand.size} of ${Mine.maxCarry}." +
                    if (r.hasChest) " Chest: ${r.chest.size} items." else "")
                val e = r.enemy
                val fighting = e != null
                LaunchedEffect(fighting) { com.dungeon.descent.Music.track(if (fighting) "mine-combat" else "mine-explore") }
                if (e != null) {
                    Heading("${e.icon} ${e.name}")
                    InfoText("HP ${e.hp} of ${e.maxHp}." + (e.special?.let { " $it" } ?: ""))
                    if (m.choosingSkill) {
                        Heading("Skills")
                        for (s in Mine.skills(r)) ActionButton("${s.icon} ${s.name}", { m.skill(s.effect) }, spoken = "${s.name}. ${s.desc}")
                        ActionButton("← Cancel", { m.choosingSkill = false; Speech.announce("Skills closed.") }, spoken = "Close skills")
                    } else {
                        ActionButton("⚔ Attack", { m.act(Mine.Action.attack) }, primary = true)
                        ActionButton("💥 Heavy Attack", { m.act(Mine.Action.heavy) })
                        ActionButton("🛡 Defend", { m.act(Mine.Action.defend) })
                        if (Mine.skills(r).isNotEmpty()) ActionButton("✨ Skills", { m.choosingSkill = true; Speech.announce("Choose a skill.") })
                        ActionButton("🔫 Gun", { m.shoot() }, spoken = "Use your gun")
                        ActionButton("🧪 Potion", { m.act(Mine.Action.potion) }, spoken = "Drink a potion")
                        ActionButton("🏃 Flee", { m.act(Mine.Action.flee) })
                    }
                    Heading("Battle")
                    for (l in m.fightLog.takeLast(8)) InfoText(l, color = Dim)
                } else {
                    ActionButton(if (m.digging) "⛏ Digging…" else "⛏ Dig", { m.dig() }, spoken = "Dig", enabled = !m.digging, primary = true)
                    ActionButton("⬇ Descend", { m.descend() }, spoken = "Descend to depth ${r.depth + 1}", enabled = !m.digging)
                    if (r.hasChest) ActionButton("📦 Use Chest", { m.stash() }, spoken = "Put what you carry in the chest", enabled = r.hand.isNotEmpty())
                    ActionButton("⬆ Surface", { m.surface() }, spoken = "Surface and keep your haul", enabled = !m.digging)
                    if (confirmLeave) ActionButton("Leave and lose items", { leave() }, spoken = "Leave the mine and lose your items")
                }
                if (r.hand.isNotEmpty()) {
                    Heading("In Hand")
                    InfoText(r.hand.joinToString(", ") { "${it.icon} ${it.name}" }, spoken = r.hand.joinToString(", ") { it.name } + ".")
                }
                Heading("Mine Log")
                for (l in m.log.takeLast(10).asReversed()) InfoText(l, color = Dim)
            }
        }
        MineModel.Stage.summary -> Place("⛏ Back on the Surface", { m.abandon(); back() }) {
            val h = m.haul ?: return@Place
            InfoText("Depth reached: ${h.depth}." + if (h.defeated) " You were defeated; only the chest came home." else "")
            if (h.gold > 0) InfoText("🪙 ${h.gold} gold")
            if (h.diamonds > 0) InfoText("💎 ${h.diamonds} diamonds")
            if (h.rubies > 0) InfoText("♦ ${h.rubies} Rubies")
            if (h.coins > 0) InfoText("🔮 ${h.coins} Mystery Coins")
            if (h.potions.isNotEmpty()) InfoText("🧪 ${h.potions.size} potions, saved to your items")
            for ((p, n) in h.parts.toSortedMap()) InfoText("🔩 ${Mine.partNames[p] ?: p}: $n")
            if (h.herbs > 0) InfoText("🌿 ${h.herbs} alchemy herbs")
            if (h.heartstones > 0) InfoText("❤ ${h.heartstones} Heartstone Shards")
            if (h.isEmpty) InfoText("Nothing found this run.", color = Dim)
            ActionButton("⛏ Mine Again", { m.stage = MineModel.Stage.choose }, primary = true)
        }
    }
}
