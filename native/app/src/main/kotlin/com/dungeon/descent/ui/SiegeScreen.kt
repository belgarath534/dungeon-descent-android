package com.dungeon.descent.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.GameModel
import com.dungeon.descent.GunBelt
import com.dungeon.descent.R
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.GunState
import com.dungeon.descent.core.Guns
import com.dungeon.descent.core.Home
import com.dungeon.descent.core.Siege
import com.dungeon.descent.core.SystemDice

/** The Siege (SiegeView): the fortress hub, ten waves, and the result. */
@Composable
fun SiegeScreen(game: GameModel, back: () -> Unit) {
    var fortress by remember { mutableStateOf(Siege.load(game.store)) }
    var charIndex by remember { mutableIntStateOf(0) }
    var battle by remember { mutableStateOf<Siege.Battle?>(null) }
    var result by remember { mutableStateOf<Siege.Battle?>(null) }
    var log by remember { mutableStateOf(listOf<String>()) }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    val dice = remember { SystemDice() }
    fun hubLine() = "The Siege. Your fortress is at level ${fortress.level}. Base durability ${fortress.durability.toInt()} percent. ${fortress.wavePoints} Wave Points. Choose your difficulty and character then begin."
    LaunchedEffect(Unit) { Speech.announce(hubLine(), 0.6) }

    /** showSiegeResult: the gold home, the fortress saved, 3 trophies for a win. */
    fun end(b: Siege.Battle) {
        val f = Siege.finish(b)
        Siege.save(f, game.store)
        fortress = f
        game.wallet.addGold(b.gold)
        if (b.won) {
            game.store.setItem("dd_trophies", (game.achievements.trophies + 3).toString())
            game.achievements.check()
            Sfx.play(R.raw.sfx_unlock)
            Speech.announce("Victory! All 10 waves defeated. The Siege is complete! ${b.gold} gold and 3 trophies.")
        } else Speech.announce(if (b.lost == "base") "Your fortress has been destroyed! Durability reached zero. The siege is lost. ${b.gold} gold earned."
            else "You have fallen. The siege is lost. Your fortress survives. ${b.gold} gold earned.")
        battle = null
        result = b
    }

    fun act(b: Siege.Battle, a: Siege.Action) {
        val s = Siege.act(b, a, dice)
        tick++
        if (!s.acted) { Speech.announce(s.log.joinToString(" ")); return }
        log = (log + s.log).takeLast(30)
        if (s.enemyDied) { Sfx.play(R.raw.sfx_heavy_hit); GunBelt.killed() } else Sfx.play(R.raw.sfx_attack)
        if (b.won || b.lost != null) { end(b); return }
        Speech.announce(s.log.joinToString(" "))
    }

    val r = result
    val b = battle
    Place("🏰 The Siege", back) {
        when {
            r != null -> {
                Heading(if (r.won) "🏆 The Siege: Victory!" else if (r.lost == "base") "💥 Fortress Destroyed" else "💀 You Have Fallen")
                InfoText(when {
                    r.won -> "You defended your fortress through all 10 waves. The enemies have been repelled. Your base stands strong."
                    r.lost == "base" -> "Your fortress durability reached zero. The enemies broke through. Upgrade your base and try again."
                    else -> "You fought valiantly but were overwhelmed. Your fortress survives. Upgrade and return stronger."
                })
                InfoText("+${r.gold} gold earned." + (if (r.won) "\n+3 trophies awarded." else "") + "\n${r.fortress.wavePoints} Wave Points total.", color = Gold)
                ActionButton("🏰 Return to Fortress", { result = null; Speech.announce(hubLine()) }, spoken = "Return to fortress", primary = true)
            }
            b != null -> {
                InfoText("Wave ${b.wave} of ${Siege.maxWaves}. Gold ${b.gold}. Wave Points ${b.fortress.wavePoints}.")
                InfoText("🏰 Base durability ${b.fortress.durability.toInt()}%" + (if (b.baseUnderAttack) ". ⚠️ Base under attack!" else ".") +
                    "\n❤️ ${b.name}: ${b.hp} of ${b.maxHp} HP. Potions ${b.potions}.", color = if (b.baseUnderAttack) Danger else androidx.compose.ui.graphics.Color.Unspecified)
                Heading("Wave ${b.wave}: ${b.enemy.name}")
                InfoText("${b.enemy.hp} of ${b.enemy.maxHp} HP.", color = Danger)
                ActionButton("⚔️ Attack", { act(b, Siege.Action.Attack) }, spoken = "Attack the enemy", primary = true)
                ActionButton("💥 Heavy Strike", { act(b, Siege.Action.Heavy) }, spoken = "Heavy Strike — hits harder but 30 percent chance to miss")
                ActionButton("🧪 Potion (${b.potions})", {
                    val msg = Siege.potion(b); tick++; log = (log + msg).takeLast(30); Speech.announce(msg)
                }, spoken = "Use a health potion to restore HP. ${b.potions} left", enabled = b.potions > 0)
                ActionButton("👾 Minion Attack", { act(b, Siege.Action.Minion) },
                    spoken = if (b.fortress.stationed.isEmpty()) "Minion attack. No minions stationed" else "Call your stationed minions to attack. Takes your turn",
                    enabled = b.fortress.stationed.isNotEmpty())
                Guns.equipped(game.store)?.let { g ->
                    val (text, spoken) = GunBelt.label(g)
                    ActionButton(text, {
                        when (val st = GunBelt.pull(g)) {
                            GunState.Step.Charged -> Speech.announce("${g.name} charged. Ready to fire.")
                            is GunState.Step.Reloading -> Speech.announce("Gun reloading. ${st.seconds} seconds remaining.")
                            GunState.Step.Fire -> act(b, Siege.Action.Gun(Guns.damage(g, 0, dice)))
                        }
                        tick++
                    }, spoken = spoken)
                }
                Heading("Log")
                for (l in log.takeLast(10).reversed()) InfoText(l, color = Dim)
            }
            else -> {
                InfoText("Defend your fortress against 10 waves of enemies. Your base has durability — if it falls to zero you lose. Upgrade your base before battle. Earn Wave Points by dealing heavy damage.", color = Dim)
                Heading("🏰 Your Fortress")
                InfoText("Base level ${fortress.level}. Durability ${fortress.durability.toInt()}% of ${fortress.maxDurability}%. " +
                    "Wave Points ${fortress.wavePoints}. Stationed minions ${fortress.stationed.size}. Extra potions ${fortress.extraPotions}.")
                Heading("Base Upgrades")
                for (u in Siege.offered(fortress, Home.minions(game.store))) {
                    val can = game.gold >= u.gold && fortress.wavePoints >= u.wavePoints
                    val cost = "${u.gold} gold" + if (u.wavePoints > 0) " and ${u.wavePoints} Wave Points" else ""
                    ActionButton("${u.icon} ${u.name} · $cost\n${u.desc}", {
                        val f = fortress.copy()
                        val (ok, msg) = Siege.buy(u.id, f, game.gold, Home.minions(game.store))
                        if (ok) {
                            game.wallet.spendGold(u.gold)
                            Siege.save(f, game.store)
                            fortress = f
                            Sfx.play(R.raw.sfx_unlock)
                        }
                        Speech.announce(msg)
                    }, spoken = "${u.name}. ${u.desc} Cost: $cost." + if (can) "" else " Cannot afford.")
                }
                Heading("Difficulty")
                ChoiceGroup(Siege.Difficulty.entries.map { Choice(it.id, it.id.replaceFirstChar { c -> c.uppercase() }, it.blurb) }, fortress.difficulty.id) { id ->
                    val d = Siege.Difficulty.entries.first { it.id == id }
                    fortress = fortress.copy(difficulty = d)
                    Siege.save(fortress, game.store)
                    Speech.announce("Difficulty set to ${d.id}. ${d.blurb}")
                }
                Heading("Select Character")
                if (game.characters.isEmpty()) InfoText("No characters available. Create a character first.")
                else ChoiceGroup(game.characters.mapIndexed { i, c -> Choice("$i", "${c.name} — ${c.cls}", "Level ${c.persistLevel ?: 1}") }, "$charIndex") {
                    charIndex = it.toInt()
                    Speech.announce("${game.characters[charIndex].name} selected for The Siege.")
                }
                ActionButton("⚔️ Begin The Siege", {
                    val ch = game.characters.getOrNull(charIndex) ?: return@ActionButton
                    val nb = Siege.start(ch, fortress)
                    // Stocked potions go into this battle.
                    nb.fortress.extraPotions = 0
                    battle = nb
                    log = listOf("Wave 1 of ${Siege.maxWaves}: ${nb.enemy.name} approaches!",
                        "Enemy HP: ${nb.enemy.hp} | ATK: ${nb.enemy.atk.first}-${nb.enemy.atk.last} | DEF: ${nb.enemy.def}")
                    Speech.announce("Wave 1. ${nb.enemy.name} approaches. HP: ${nb.enemy.hp}. Your HP: ${nb.hp}. ${nb.potions} potions.")
                }, spoken = "Start The Siege — begin wave 1", enabled = game.characters.isNotEmpty(), primary = true)
            }
        }
    }
}
