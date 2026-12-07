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
import com.dungeon.descent.core.RewardCodes
import com.dungeon.descent.core.SystemDice
import com.dungeon.descent.core.VoidMode
import com.dungeon.descent.core.WorldBoss

/** Void Mode (VoidModeView): you are the Void Commander; five waves of heroes. */
@Composable
fun VoidModeScreen(game: GameModel, back: () -> Unit) {
    var v by remember { mutableStateOf<VoidMode?>(null) }
    var log by remember { mutableStateOf(listOf<String>()) }
    var prize by remember { mutableStateOf("") }
    var leveled by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    val dice = remember { SystemDice() }
    LaunchedEffect(Unit) { Speech.announce("Void Mode. You are the darkness. Five waves of heroes are coming.", 0.6) }

    fun start() {
        val fresh = VoidMode()
        v = fresh
        log = listOf("Wave 1: " + fresh.heroes.joinToString(", ") { it.name })
        Speech.announce("Void Mode begins. Wave 1 of 5. ${fresh.hero?.name ?: ""} approaches. You have 500 HP. Choose your action.")
    }

    /** voidVictory: every character +3 levels (once a day) and a prize (once a day). */
    fun win() {
        val today = WorldBoss.day().date
        val notes = mutableListOf<String>()
        var n = 0
        if (game.store.getItem("dd_void_level_day") != today) {
            for (i in game.characters.indices) { game.updateCharacter(i) { it.persistLevel = minOf(50, (it.persistLevel ?: 1) + 3) }; n++ }
            game.store.setItem("dd_void_level_day", today)
            notes += "All $n characters leveled up by 3."
        } else notes += "Your characters already gained their levels from Void Mode today. Come back tomorrow for more."
        leveled = n
        prize = if (game.store.getItem("dd_void_code_day") != today) {
            game.store.setItem("dd_void_code_day", today)
            val won = RewardCodes.give(VoidMode.victoryPrize(dice), game.store)
            if (won.gold > 0) game.wallet.addGold(won.gold)
            if (won.coins > 0) game.addMysteryCoins(won.coins)
            won.message
        } else "You already collected today's Void Mode prize. Come back tomorrow."
        game.achievements.setMax("voidConqueror", 1.0)
        game.achievements.check()
        Sfx.play(R.raw.sfx_unlock)
        Speech.announce("THE VOID PREVAILS! All five waves defeated. ${notes.joinToString(" ")} $prize")
    }

    fun act(cur: VoidMode, a: VoidMode.Action) {
        val s = cur.act(a, dice)
        tick++
        if (!s.acted) { Speech.announce(s.log.joinToString(" ")); return }
        log = log + s.log
        Sfx.play(if (s.heroFell != null) R.raw.sfx_heavy_hit else R.raw.sfx_attack)
        if (cur.won) { win(); return }
        if (cur.lost) {
            Speech.announce("The Void has fallen. ${cur.hero?.name ?: "The heroes"} defeated you on wave ${cur.wave + 1}. Try again.")
            return
        }
        Speech.announce(s.log.joinToString(" ") + if (cur.waveCleared) " Press Continue for wave ${cur.wave + 2}." else "")
    }

    val cur = v
    Place("🌑 Void Mode", back) {
        when {
            cur == null -> {
                Heading("You Are The Darkness")
                InfoText("Five waves of heroes are coming to defeat you. They carry torches and hope. They will find neither. As the Void Commander you have 500 HP and four abilities. Survive all five waves to win a prize — gold, Mystery Coins, a Blacksmith discount or double XP — and every one of your characters goes up 3 levels.")
                Heading("Your Abilities")
                InfoText("🌑 Void Blast — 40-70 damage. Cooldown: 2 turns.\n🛡 Shadow Shield — Reduce all damage by 60% for 2 turns. Cooldown: 3 turns.\n💀 Soul Drain — Steal 30-50 HP from target. Cooldown: 3 turns.\n⚔ Dark Strike — 20-35 damage. No cooldown.")
                InfoText("Wave 1 — A lone Warrior. Weak. Overconfident.\nWave 2 — A Paladin and an Archer. They think numbers will save them.\nWave 3 — Two Warriors and a Mage. Getting serious.\nWave 4 — Three heroes including an Elite. They have a plan.\nWave 5 — A full party of 4. One of them is legendary.", color = Dim)
                ActionButton("🌑 Become The Void", ::start, spoken = "Begin Void Mode, face five waves of heroes", primary = true)
            }
            cur.won -> {
                Heading("🌑 THE VOID PREVAILS")
                InfoText("Five waves defeated. All heroes broken. The dungeons remember this.")
                InfoText("Your prize: $prize", color = Gold)
                InfoText(if (leveled > 0) "$leveled character${if (leveled == 1) "" else "s"} leveled up by 3!" else "Your levels from Void Mode come once a day.")
            }
            cur.lost -> {
                Heading("THE VOID HAS FALLEN")
                InfoText("${cur.hero?.name ?: "The heroes"} ended your reign on wave ${cur.wave + 1}. The Void retreats — for now.")
                ActionButton("↩ Try Again", ::start, spoken = "Try Void Mode again", primary = true)
            }
            else -> {
                InfoText("Wave ${cur.wave + 1} of 5. Turn ${cur.turn}. Void Commander: ${cur.hp} of ${VoidMode.maxHp} HP.")
                val e = cur.hero
                if (e != null && !cur.waveCleared) {
                    Heading(e.title)
                    InfoText("${e.hp} of ${e.maxHp} HP. ${e.desc}", color = Danger)
                }
                if (cur.waveCleared) ActionButton("Continue → Next Wave", {
                    val line = cur.nextWave(); tick++; log = log + line; Speech.announce(line)
                }, spoken = "Continue to next wave", primary = true)
                else {
                    fun label(t: String, cd: Int) = if (cd > 0) "$t ($cd)" else t
                    fun said(l: String, cd: Int) = if (cd > 0) "$l. On cooldown, $cd turn${if (cd == 1) "" else "s"}" else l
                    ActionButton(label("🌑 Void Blast", cur.blastCooldown), { act(cur, VoidMode.Action.blast) },
                        spoken = said("Void Blast, 40 to 70 damage, 2 turn cooldown", cur.blastCooldown), primary = true)
                    ActionButton(label("🛡 Shadow Shield", cur.shieldCooldown), { act(cur, VoidMode.Action.shield) },
                        spoken = said("Shadow Shield, reduce damage by 60 percent for 2 turns", cur.shieldCooldown))
                    ActionButton(label("💀 Soul Drain", cur.drainCooldown), { act(cur, VoidMode.Action.drain) },
                        spoken = said("Soul Drain, steal 30 to 50 HP from enemy", cur.drainCooldown))
                    ActionButton("⚔ Dark Strike", { act(cur, VoidMode.Action.strike) }, spoken = "Dark Strike, basic attack 20 to 35 damage")
                }
                Heading("Log")
                for (l in log.takeLast(10).reversed()) InfoText(l, color = Dim)
            }
        }
    }
}
