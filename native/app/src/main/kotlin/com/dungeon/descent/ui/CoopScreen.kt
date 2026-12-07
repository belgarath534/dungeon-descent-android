package com.dungeon.descent.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.dungeon.descent.CoopModel
import com.dungeon.descent.CoopModel.Stage
import com.dungeon.descent.GameModel
import com.dungeon.descent.Speech
import com.dungeon.descent.core.Coop
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.Prestige

/** #screen-coop (CoopView.swift): host or join a co-op run, the lobby, the fight and the end. */
@Composable
fun CoopScreen(game: GameModel, back: () -> Unit) {
    val model = remember { CoopModel(game) }
    var charIndex by remember { mutableIntStateOf(0) }
    var dungeonIndex by remember { mutableIntStateOf(0) }
    var raidIndex by remember { mutableIntStateOf(0) }
    var joinCode by remember { mutableStateOf("") }
    val dungeons = remember { GameData.dungeons.take(6) }
    LaunchedEffect(Unit) {
        Speech.announce("Co-op Dungeon. Fight through ten floors with up to four friends, on the web, iPhone or Android. Choose a character, then host a room or join one with its code.", 0.6)
    }
    DisposableEffect(Unit) { onDispose { model.stop() } }

    Place("🤝 Co-op Dungeon", { model.leave(); back() }) {
        when (model.stage) {
            Stage.choose -> {
                if (game.characters.isEmpty()) { InfoText("Create a character first.", color = Dim); return@Place }
                Heading("Your Character")
                game.characters.forEachIndexed { i, ch ->
                    ActionButton("${if (i == charIndex) "✓ " else ""}${Prestige.label(ch)} — ${ch.cls} (Lv ${ch.persistLevel ?: 1})",
                        { charIndex = i; Speech.announce("${ch.name} selected.") },
                        spoken = "${Prestige.label(ch)}, ${ch.cls}, level ${ch.persistLevel ?: 1}" + if (i == charIndex) ", selected" else "", primary = i == charIndex)
                }
                val ch = game.characters.getOrNull(charIndex) ?: game.characters[0]
                Heading("Host a Room")
                dungeons.forEachIndexed { i, d ->
                    ActionButton("${if (i == dungeonIndex) "✓ " else ""}$d", { dungeonIndex = i; Speech.announce("$d selected.") },
                        spoken = d + if (i == dungeonIndex) ", selected" else "", primary = i == dungeonIndex)
                }
                ActionButton("🤝 Host a Room", { model.host(ch, dungeons[dungeonIndex]) }, spoken = "Host a co-op room in ${dungeons[dungeonIndex]}", primary = true)
                Heading("🐉 Raid Boss")
                InfoText("One giant boss, fought together. It has three times a dungeon boss's HP and enrages after ${Coop.raidEnrageRound} rounds. Win for 2,500 gold and 1,200 XP, plus 5 diamonds and a piece of raid gear once a day.", color = Dim)
                Coop.raidBosses.forEachIndexed { i, b ->
                    ActionButton("${if (i == raidIndex) "✓ " else ""}${b.icon} ${b.name}", { raidIndex = i; Speech.announce("${b.name} selected. ${b.lore}") },
                        spoken = "${b.name}${if (i == raidIndex) ", selected" else ""}. ${b.lore}", primary = i == raidIndex)
                }
                ActionButton("🐉 Host a Raid", { val b = Coop.raidBosses[raidIndex]; model.host(ch, b.home, b) },
                    spoken = "Host a raid against ${Coop.raidBosses[raidIndex].name}", primary = true)
                Heading("Join a Friend")
                OutlinedTextField(joinCode, { joinCode = it.take(4).uppercase() }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Room code, 4 letters") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false))
                ActionButton("Join", { model.join(joinCode, ch) }, spoken = "Join the room")
                if (model.status.isNotEmpty()) InfoText(model.status, color = Gold)
            }
            Stage.lobby -> {
                val code = model.code ?: ""
                InfoText("Room code: $code", spoken = "Room code: ${code.toList().joinToString(" ")}", color = Gold)
                InfoText(model.raid?.let { "🐉 Raid: ${it.icon} ${it.name} · up to ${model.roomMax} players" } ?: "${model.dungeon} · up to ${model.roomMax} players", color = Dim)
                model.raid?.let { InfoText(it.lore, color = Dim) }
                Heading("The Party")
                for (p in model.party) InfoText("${if (p.ready || (model.isHost && p.id == model.myId)) "✓" else "…"} ${p.name} — ${p.cls}, Lv ${p.level}, ${p.maxHp} HP${if (p.id == model.myId) " (you)" else ""}",
                    spoken = "${p.name}, ${p.cls}, level ${p.level}, ${p.maxHp} HP${if (p.id == model.myId) ", you" else ""}. " + if (p.ready || (model.isHost && p.id == model.myId)) "Ready." else "Not ready yet.")
                model.me?.let { m ->
                    Heading("Your Potions")
                    InfoText("You have ${m.potions} potion${if (m.potions == 1) "" else "s"} from your bag. Potions you drink are used up; ones you buy and don't use go into your bag.", color = Dim)
                    ActionButton("🧪 Buy a Potion (${Coop.potionPrice}g)", { model.buyPotion() },
                        spoken = "Buy a potion for ${Coop.potionPrice} gold. You have ${m.potions} and ${game.gold} gold.")
                }
                when {
                    model.isHost -> ActionButton("⚔ Start the Run", { model.start() }, spoken = "Start the run", primary = true)
                    model.me?.ready != true -> ActionButton("✓ Ready", { model.ready() }, spoken = "Ready", primary = true)
                    else -> InfoText("Waiting for the host to start.", color = Dim)
                }
                ActionButton("Leave the Room", { model.leave() }, spoken = "Leave the room")
                if (model.status.isNotEmpty()) InfoText(model.status, color = Gold)
            }
            Stage.playing -> {
                val f = model.foe
                InfoText(model.raid?.let { "🐉 Raid Boss · ${it.name}" }
                    ?: "Floor ${model.floor} of ${Coop.floors} · Fight ${if (f?.boss == true) "BOSS" else "${model.fight} of ${Coop.fightsPerFloor}"} · ${model.dungeon}", color = Gold)
                if (f != null) InfoText("${f.icon} ${f.name}${if (f.boss) " — BOSS, phase ${f.phase}" else ""}${if (f.stun > 0) " · stunned" else ""}\n${f.hp} / ${f.maxHp} HP",
                    spoken = "${f.name}${if (f.boss) ", the boss, phase ${f.phase} of 3" else ""}. ${f.hp} of ${f.maxHp} HP.${if (f.stun > 0) " Stunned." else ""}", color = Danger)
                Heading("The Party")
                for (p in model.party) InfoText("${p.name}${if (p.id == model.myId) " (you)" else ""}${if (p.alive) " — ${p.hp}/${p.maxHp} HP" else " — DOWN"}",
                    spoken = "${p.name}${if (p.id == model.myId) ", you" else ""}. " + if (p.alive) "${p.hp} of ${p.maxHp} HP, ${p.sp} SP, ${p.potions} potions${if (p.shield > 0) ", ${p.shield} shield" else ""}." else "Down. A potion can revive them.")
                val m = model.me
                when {
                    model.shopOpen -> {
                        Heading("The Merchant")
                        InfoText("Potions are ${Coop.potionPrice} gold each, paid with your own gold. They're added when the next floor starts.", color = Dim)
                        ActionButton("🧪 Buy a Potion (${Coop.potionPrice}g)", { model.buyPotion() },
                            spoken = "Buy a potion for ${Coop.potionPrice} gold. You have ${game.gold} gold${if (model.bought > 0) ", ${model.bought} bought" else ""}.", primary = true)
                    }
                    m != null && m.alive -> CoopActions(model, m)
                    else -> InfoText("You're down. A friend can revive you with a potion, or you get back up on the next floor.", color = Dim)
                }
                Heading("What Happened")
                for (l in model.log.take(12)) InfoText(l.text, color = Dim)
                ActionButton("Leave the Run", { model.leave() }, spoken = "Leave the run")
            }
            Stage.over -> {
                Heading(if (model.roomStatus == "won") "👑 VICTORY" else "The run is over")
                if (model.status.isNotEmpty()) InfoText(model.status)
                ActionButton("🤝 Play Again", { model.leave() }, spoken = "Play again", primary = true)
            }
        }
    }
}

/** Your buttons: the basics, your skills, your gun, and team moves for each friend. They stay on
 *  screen after you choose (dimmed), so TalkBack stays on the one you pressed. */
@Composable
private fun CoopActions(model: CoopModel, m: Coop.Player) {
    val chosen = model.myAction
    @Composable
    fun act(a: Coop.Action, title: String, label: String, off: Boolean = false, primary: Boolean = false) =
        ActionButton(title, { model.act(a) }, spoken = if (chosen == a) "$label. Chosen." else label, enabled = chosen == null && !off, primary = primary || chosen == a)
    act(Coop.Action.Attack, "⚔ Attack", "Attack, ${m.atkLo} to ${m.atkHi} damage", primary = true)
    act(Coop.Action.Heavy, "💥 Heavy", "Heavy strike, much harder but can miss")
    act(Coop.Action.Defend, "🛡 Defend", "Defend: strike for half and take half")
    act(Coop.Action.Potion, "🧪 Potion (${m.potions})", "Potion, heal 40 percent. ${m.potions} left.", off = m.potions <= 0)
    if (m.skills.isNotEmpty()) {
        Heading("Skills · ${m.sp} of ${m.maxSp} SP")
        for (sk in m.skills) act(Coop.Action.Skill(sk.id), "${sk.icon} ${sk.name} (${sk.sp} SP)", "${sk.name}, ${sk.sp} SP: ${sk.summary}", off = m.sp < sk.sp)
    }
    if (m.hasGun) act(Coop.Action.Gun, "🔫 ${m.gunName} (${m.shots})", "Fire ${m.gunName}, ${m.gunLo} to ${m.gunHi} damage. ${m.shots} shots left this fight.", off = m.shots <= 0)
    val friends = model.party.filter { it.id != model.myId }
    if (friends.isNotEmpty()) {
        Heading("Team Moves")
        for (f in friends) {
            if (f.alive) act(Coop.Action.Protect(f.id), "🛡 Protect ${f.name}", "Protect ${f.name}: take the enemy's hit for them this round, at half damage")
            else act(Coop.Action.Revive(f.id), "💫 Revive ${f.name}", "Revive ${f.name} with one of your potions. ${m.potions} left.", off = m.potions <= 0)
        }
    }
    if (chosen != null) InfoText("You chose ${model.name(chosen)}. Waiting for ${if (model.waitingOn.isEmpty()) "the round" else model.waitingOn.joinToString(", ")}.", color = Dim)
}
