package com.dungeon.descent.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dungeon.descent.RunModel
import com.dungeon.descent.RunModel.Phase
import com.dungeon.descent.core.Item
import com.dungeon.descent.core.Multiclass
import com.dungeon.descent.core.PlayerAction
import com.dungeon.descent.core.Progression
import com.dungeon.descent.core.Run
import com.dungeon.descent.core.Skills

/**
 * The run. Top to bottom: your status, what is happening (the room, the
 * fight, the event, the shop...), the actions for it, your bag, and the log.
 * Each part has a heading, so TalkBack's heading navigation moves between them.
 */
@Composable
fun DungeonScreen(model: RunModel, onLeave: () -> Unit) {
    // Kotlin's Run changes in place: reading the version makes this redraw after every action.
    @Suppress("UNUSED_VARIABLE") val v = model.version
    val r = model.run
    var bagOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading("Floor ${r.floor}: ${model.roomTitle}", big = true)
        Status(r)
        if (model.eventText.isNotEmpty()) InfoText(model.eventText, color = Dim)
        if (model.roomText.isNotEmpty() && model.phase == Phase.exploring) InfoText(model.roomText)

        val retry = model.bossRetry
        when {
            retry != null -> {
                Heading("Boss Retry")
                InfoText("${retry.boss} defeated you. Fight again from full strength for ${retry.penalty} gold?")
                ButtonPair("Retry", { model.acceptBossRetry(true) }, "Give up", { model.acceptBossRetry(false) })
            }
            model.levelUp != null -> LevelUp(model)
            Multiclass.choosing(r) -> ClassLevel(model)
            r.skillChoices.isNotEmpty() && model.phase != Phase.fighting -> SkillChoice(model)
            else -> when (model.phase) {
                Phase.exploring -> Exploring(model, onLeave)
                Phase.event -> EventPanel(model)
                Phase.fighting -> Fight(model)
                Phase.floorCleared -> FloorCleared(model)
                Phase.shopping -> Shop(model)
                Phase.victory -> Victory(model, onLeave)
                Phase.defeat -> Defeat(model, onLeave)
            }
        }

        if (model.phase != Phase.victory && model.phase != Phase.defeat) {
            ActionButton(if (bagOpen) "Close inventory" else "Inventory (${r.inventory.size})", { bagOpen = !bagOpen },
                spoken = if (bagOpen) "Close inventory" else "Open inventory, ${r.inventory.size} items")
            if (bagOpen) Bag(model)
        }

        Heading("Log")
        // Newest first: the line you just heard is the first one you reach.
        for (line in model.log.asReversed().take(40)) Text(line, modifier = Modifier.padding(vertical = 2.dp))
    }
}

@Composable
private fun Status(r: Run) {
    val need = Progression.xpNeeded(r.level)
    val weapon = r.equippedWeapon?.name ?: "no weapon"
    val armor = r.equippedArmor?.name ?: "no armor"
    InfoText(
        "❤️ ${r.hp}/${r.maxHp}   ✨ ${r.sp}/${r.maxSp}   💰 ${r.gold}   Lives ${r.lives}\n" +
            "Level ${r.level} · XP ${r.xp}/$need · Room ${r.roomsOnFloor} of ${r.floorRoomsNeeded}",
        spoken = "Health ${r.hp} of ${r.maxHp}. SP ${r.sp} of ${r.maxSp}. ${r.gold} gold. " +
            "${r.lives} ${if (r.lives == 1) "life" else "lives"}. Level ${r.level}, XP ${r.xp} of $need. " +
            "Room ${r.roomsOnFloor} of ${r.floorRoomsNeeded}." + if (r.hardcore) " Hardcore." else "",
    )
    InfoText("⚔ $weapon · 🛡 $armor", spoken = "Weapon: $weapon. Armor: $armor.", color = Dim)
}

@Composable
private fun Exploring(model: RunModel, onLeave: () -> Unit) {
    val r = model.run
    Heading("Directions")
    Row(Modifier.fillMaxWidth()) {
        for (d in listOf("north", "east", "south", "west")) {
            OutlinedButton({ model.move(d) }, Modifier.weight(1f).padding(2.dp)) {
                Text(d.replaceFirstChar { it.uppercase() })
            }
        }
    }
    ActionButton("🔍 Search the room", model::search, spoken = "Search this room")
    if (r.levelPoints > 0) {
        ActionButton("📊 Level points (${r.levelPoints})", model::openLevelPoints,
            spoken = "Spend level points, ${r.levelPoints} to spend")
    }
    ActionButton("💾 Save", model::manualSave, spoken = "Save progress")
    ActionButton("Leave the dungeon", { model.fleeDungeon(); onLeave() },
        spoken = "Leave the dungeon and return to character list. Your run is saved.")
}

@Composable
private fun EventPanel(model: RunModel) {
    val e = model.pendingEvent ?: run {
        InfoText("Nothing waits here.")
        return
    }
    Heading(e.title)
    InfoText(e.text)
    e.choices.forEachIndexed { i, c -> ActionButton(c, { model.chooseEvent(i) }) }
}

@Composable
private fun Fight(model: RunModel) {
    val r = model.run
    val e = r.enemy ?: return
    Heading("Combat")
    InfoText("${e.icon} ${e.name}: ${e.hp}/${e.maxHp} HP", spoken = "${e.name}, ${e.hp} of ${e.maxHp} HP.", color = Danger)
    if (r.foes.isNotEmpty()) {
        Heading("Other enemies")
        r.foes.forEachIndexed { i, f ->
            ActionButton("🎯 ${f.name} (${f.hp} HP)", { model.target(i) }, spoken = "Target ${f.name}, ${f.hp} HP")
        }
    }
    Heading("Actions")
    ActionButton("⚔ Attack", { model.act(PlayerAction.attack) }, spoken = "Attack", primary = true)
    ActionButton("💥 Heavy strike", { model.act(PlayerAction.heavy) }, spoken = "Heavy strike, powerful but can miss")
    ActionButton("🛡 Defend", { model.act(PlayerAction.defend) }, spoken = "Defend, reduces incoming damage")
    ActionButton("🏃 Flee", { model.act(PlayerAction.flee) }, spoken = "Attempt to flee combat")
    val skills = model.skills
    if (skills.isNotEmpty()) {
        Heading("Skills")
        for (s in skills) {
            val cost = model.skillCost(s)
            val short = cost > r.sp
            ActionButton("✨ ${s.name} ($cost SP)", { model.useSkill(s.effect) },
                spoken = "${s.name}. ${s.desc} Costs $cost SP." + if (short) " Not enough SP." else "")
        }
    }
}

@Composable
private fun FloorCleared(model: RunModel) {
    Heading("Floor Cleared")
    InfoText("The stairs lead down.")
    ActionButton("⬇ Descend", model::descend, spoken = "Descend to the next floor", primary = true)
    if (model.canWander) ActionButton("Keep exploring this floor", model::wander)
    ActionButton("💾 Save", model::manualSave, spoken = "Save progress")
}

@Composable
private fun Shop(model: RunModel) {
    val r = model.run
    Heading("Merchant")
    InfoText("You have ${r.gold} gold.")
    for (entry in model.shop) {
        val it = entry.item
        val p = model.price(entry)
        if (entry.sold) InfoText("${it.name}: sold", color = Dim)
        else ActionButton("${it.icon} ${it.name}: $p gold", { model.buy(entry.id) },
            spoken = "Buy ${it.name} for $p gold. ${it.desc}" + if (p > r.gold) " Not enough gold." else "")
    }
    ActionButton("🔄 New stock", model::refreshShop, spoken = "Refresh the merchant's stock")
    if (r.inventory.isNotEmpty()) {
        Heading("Sell")
        r.inventory.forEachIndexed { i, item ->
            ActionButton("Sell ${item.name}", { model.sell(i) }, spoken = "Sell ${item.name}")
        }
    }
    ActionButton("Leave the shop", model::leaveShop, primary = true)
}

@Composable
private fun Victory(model: RunModel, onLeave: () -> Unit) {
    Heading("Victory")
    InfoText("You have conquered ${model.run.dungeon}.")
    if (model.canContinueJourney) ActionButton("Continue your journey", model::continueJourney, primary = true)
    ActionButton("New Game+", model::startNewGamePlus, spoken = "Start New Game Plus")
    ActionButton("Return to characters", onLeave)
}

@Composable
private fun Defeat(model: RunModel, onLeave: () -> Unit) {
    val r = model.run
    Heading("Defeated")
    InfoText("${r.name} was slain by ${model.killer} on floor ${r.floor}. ${r.kills} enemies slain.", color = Danger)
    if (model.characterGone) InfoText("Hardcore: this character is gone forever.", color = Danger)
    ActionButton("Return to characters", onLeave, primary = true)
}

@Composable
private fun LevelUp(model: RunModel) {
    val r = model.run
    Heading(if (model.pointsOnly) "Level Points" else "Level Up! Level ${r.level}")
    InfoText("${r.levelPoints} level point${if (r.levelPoints == 1) "" else "s"} to spend.")
    if (r.levelPoints > 0) {
        for (s in Progression.Stat.entries) {
            ActionButton("${s.label}: ${s.summary}", { model.spend(s) }, spoken = "${s.label}. ${s.summary.replace("—", ",")}")
        }
    }
    ActionButton("Continue", model::continueAfterLevelUp, primary = true)
}

@Composable
private fun ClassLevel(model: RunModel) {
    val r = model.run
    Heading("Choose a Class Level")
    InfoText("You are ${Multiclass.summary(r)}.")
    for (cls in Multiclass.classes(r)) {
        ActionButton("Level up ${Multiclass.name(cls)}", { model.takeClassLevel(cls) })
    }
}

@Composable
private fun SkillChoice(model: RunModel) {
    val r = model.run
    Heading("Choose a Skill")
    for (effect in r.skillChoices) {
        val s = Skills.skill(effect, r.cls) ?: continue
        ActionButton(s.name, { model.pickSkill(effect) }, spoken = "${s.name}. ${s.desc}")
        Text(s.desc, color = Dim, modifier = Modifier.padding(bottom = 6.dp))
    }
}

@Composable
private fun Bag(model: RunModel) {
    val r = model.run
    Heading("Inventory")
    r.equippedWeapon?.let { ActionButton("Unequip ${it.name}", model::unequipWeapon) }
    r.equippedArmor?.let { ActionButton("Unequip ${it.name}", model::unequipArmor) }
    if (r.inventory.isEmpty()) InfoText("Your bag is empty.")
    if (r.inventory.count { it.type == "elixir" } >= 2) ActionButton("Combine elixirs", model::combineElixirs)
    r.inventory.forEachIndexed { i, item ->
        Block {
            InfoText("${item.icon} ${item.name}", spoken = "${item.name}. ${item.desc}")
            Row(Modifier.fillMaxWidth()) {
                OutlinedButton({ model.useItem(i) }, Modifier.weight(1f).padding(end = 4.dp)
                    .semantics { contentDescription = "${verb(item)} ${item.name}" }) { Text(verb(item)) }
                OutlinedButton({ model.drop(i) }, Modifier.weight(1f).padding(start = 4.dp)
                    .semantics { contentDescription = "Drop ${item.name}" }) { Text("Drop") }
            }
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
}

private fun verb(item: Item) = if (item.isEquippable == true || item.type == "weapon" || item.type == "armor") "Equip" else "Use"
