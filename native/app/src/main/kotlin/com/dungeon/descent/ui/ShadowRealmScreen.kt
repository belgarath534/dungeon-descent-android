package com.dungeon.descent.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.GameModel
import com.dungeon.descent.R
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.ShadowRealm
import com.dungeon.descent.core.SystemDice

/** The Shadow Realm (ShadowRealmView): the secret mode, endless waves of shadow. */
@Composable
fun ShadowRealmScreen(game: GameModel, back: () -> Unit) {
    var stage by remember { mutableStateOf("intro") }
    var pick by remember { mutableIntStateOf(0) }
    var s by remember { mutableStateOf<ShadowRealm.State?>(null) }
    var log by remember { mutableStateOf(listOf<String>()) }
    var waveCleared by remember { mutableStateOf(false) }
    var board by remember { mutableStateOf(listOf<ShadowRealm.Record>()) }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    val dice = remember { SystemDice() }
    LaunchedEffect(Unit) {
        Speech.announce("The Shadow Realm. You were not supposed to find this. A secret mode — endless waves of shadow entities. How long can you survive?", 0.6)
    }

    fun spawnLine(st: ShadowRealm.State, line: String) =
        st.enemy?.let { "$line HP: ${it.hp}. Attack: ${it.atk.first} to ${it.atk.last}." } ?: line

    fun die() {
        val st = s ?: return
        board = ShadowRealm.record(st, game.store)
        stage = "dead"
        Speech.announce("You have been consumed by the shadow. Wave ${st.wave}. ${st.kills} enemies destroyed. Leaderboard updated.")
    }

    // Leaving mid-fight counts as falling.
    val leave = { if (stage == "fight" && !waveCleared) die() else back() }

    androidx.activity.compose.BackHandler(stage == "fight") { leave() }
    Place("🌑 The Shadow Realm", leave) {
        when (stage) {
            "intro" -> {
                InfoText("You were not supposed to find this.\nThis place exists between the dungeon floors — a rift where shadow entities drift endlessly, waiting for something strong enough to fight.\nThere are no floors here. No exits. Only waves. They will not stop. Neither will you — until you fall.")
                ActionButton("⚔ Enter the Shadow", {
                    pick = 0; stage = "choose"
                    Speech.announce("Shadow Realm. Choose your champion, then press Begin.")
                }, spoken = "Enter the Shadow Realm — select your character", primary = true)
            }
            "choose" -> {
                Heading("Choose Your Champion")
                if (game.characters.isEmpty()) InfoText("No characters found. Create one first.")
                else {
                    ChoiceGroup(game.characters.mapIndexed { i, c -> Choice("$i", c.name, "Level ${c.persistLevel ?: 1} ${c.race} ${c.cls}") }, "$pick") {
                        pick = it.toInt()
                        val c = game.characters[pick]
                        Speech.announce("${c.name}, level ${c.persistLevel ?: 1} ${c.race} ${c.cls}.")
                    }
                    ActionButton("🌑 Begin", {
                        val ch = game.characters.getOrNull(pick) ?: return@ActionButton
                        val st = ShadowRealm.start(ch, game.globalInventory.equippedWeapon, game.globalInventory.equippedArmor)
                        val line = ShadowRealm.spawn(st, dice)
                        log = listOf(line)
                        s = st
                        waveCleared = false
                        stage = "fight"
                        Speech.announce("Entering the Shadow Realm. ${st.name}. Wave 1. HP: ${st.hp}. The shadows stir. " + spawnLine(st, line))
                    }, spoken = "Begin the Shadow Realm with selected character", primary = true)
                }
            }
            "fight" -> {
                val st = s ?: return@Place
                InfoText("${st.name} the ${st.cls}. Wave ${st.wave}. Kills ${st.kills}. HP ${st.hp} of ${st.maxHp}. Potions ${st.potions}.")
                st.enemy?.let { e ->
                    Heading("${e.icon} ${e.name}${if (e.isBoss) " 👑" else ""}")
                    InfoText("HP ${e.hp} of ${e.maxHp}.", color = Danger)
                }
                if (waveCleared) ActionButton("⚔ Next Wave", {
                    st.wave += 1
                    val line = ShadowRealm.spawn(st, dice)
                    log = listOf(line)
                    waveCleared = false
                    tick++
                    Speech.announce(spawnLine(st, line))
                }, spoken = "Face the next wave", primary = true)
                else {
                    fun act(a: ShadowRealm.Action) {
                        val t = ShadowRealm.act(st, a, dice)
                        log = (log + t.lines).takeLast(8)
                        tick++
                        Sfx.play(if (t.killed || a == ShadowRealm.Action.heavy) R.raw.sfx_heavy_hit else R.raw.sfx_attack)
                        if (t.died) { die(); return }
                        if (t.killed) waveCleared = true
                        Speech.announce(t.lines.joinToString(" ") + if (t.killed) " Press Next Wave." else " Your HP: ${st.hp} of ${st.maxHp}.")
                    }
                    ActionButton("⚔ Attack", { act(ShadowRealm.Action.attack) }, spoken = "Attack the shadow entity", primary = true)
                    ActionButton("💥 Heavy", { act(ShadowRealm.Action.heavy) }, spoken = "Heavy strike — more damage, may miss")
                    ActionButton("🛡 Defend", { act(ShadowRealm.Action.defend) }, spoken = "Defend and counterattack")
                    ActionButton("🧪 Potion (${st.potions})", {
                        val line = ShadowRealm.drink(st)
                        if (line == null) Speech.announce("No potions left.")
                        else { log = (log + line).takeLast(8); tick++; Speech.announce(line) }
                    }, spoken = "Use health potion, ${st.potions} left")
                }
                Heading("Log")
                for (l in log) InfoText(l, color = Dim)
                if (!waveCleared) InfoText("Leaving now counts as falling; your score is saved.", color = Dim)
            }
            else -> {
                Heading("Consumed by Shadow")
                s?.let { InfoText("Fell on wave ${it.wave}. ${it.kills} shadow entit${if (it.kills == 1) "y" else "ies"} destroyed.") }
                Heading("🏆 Shadow Realm — Best Runs")
                if (board.isEmpty()) InfoText("No records yet.")
                board.forEachIndexed { i, r -> InfoText("${i + 1}. ${r.name} (${r.cls}): wave ${r.wave}, ${r.kills} kills.") }
                ActionButton("🌑 Try Again", { pick = 0; stage = "choose" }, spoken = "Enter the Shadow Realm again", primary = true)
            }
        }
    }
}
