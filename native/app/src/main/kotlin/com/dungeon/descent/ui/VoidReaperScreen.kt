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
import com.dungeon.descent.VoidReaperLive
import com.dungeon.descent.core.DamageType
import com.dungeon.descent.core.DamageTypes
import com.dungeon.descent.core.Familiar
import com.dungeon.descent.core.GunState
import com.dungeon.descent.core.Guns
import com.dungeon.descent.core.Run
import com.dungeon.descent.core.SystemDice
import com.dungeon.descent.core.VoidReaper

/**
 * #screen-void-reaper (VoidReaperView.swift): the world boss everyone fights.
 * You fight as your character, with real HP, attack, weapon, crits,
 * enchantments, damage type and gun.
 */
@Composable
fun VoidReaperScreen(game: GameModel, back: () -> Unit) {
    val dice = remember { SystemDice() }
    var pick by remember { mutableIntStateOf(0) }
    var fight by remember { mutableStateOf<VoidReaper.Fight?>(null) }
    var stage by remember { mutableIntStateOf(0) } // 0 choose, 1 fight, 2 victory, 3 death
    var log by remember { mutableStateOf(listOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    var dealt by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    val live = VoidReaperLive.state
    val gun = Guns.equipped(game.store)

    LaunchedEffect(Unit) {
        val s = VoidReaperLive.state
        if (s != null && VoidReaperLive.awake) Speech.announce("Global Void Reaper. HP: ${"%,d".format(s.currentHp)} of ${"%,d".format(s.totalHp)}. " +
            "${s.hoursLeft(VoidReaperLive.now)} hours remaining. ${s.killCount} strikes so far. You fight as your character, with your real weapon and gear. Choose a character and fight.", 0.6)
    }

    /** Your character as they are: the saved run, or a fresh one wearing your saved gear. */
    fun champion(i: Int): Run = game.savedRun(i) ?: Run(game.characters[i]).also {
        game.globalInventory.loadInto(it)
        it.applyMilestoneBuffs(game.milestoneEffects)
    }

    fun begin() {
        val s = VoidReaperLive.state
        if (pick !in game.characters.indices || s == null || !VoidReaperLive.awake || s.currentHp <= 0) {
            Speech.announce("The Void Reaper has not awakened yet."); return
        }
        val f = VoidReaper.Fight(champion(pick))
        fight = f; log = emptyList(); dealt = 0; stage = 1
        GunBelt.reset()
        val type = if (f.attackType == DamageType.physical) "" else " Your attacks carry ${f.attackType.name}."
        Speech.announce("You face the Void Reaper as ${f.name}, level ${f.level}. Global HP: ${"%,d".format(s.currentHp)}. Your HP: ${f.hp}.$type Bring it down together.")
        Speech.announce(Familiar.recognizesVoidReaper(game.store), 0.8)
    }

    fun fell() {
        stage = 3
        Sfx.play(R.raw.sfx_hurt)
        Speech.announce("You have fallen. Your damage to the global boss carries on. Return and attack again — every hit counts.")
    }

    fun swing(type: VoidReaper.Swing) {
        val f = fight ?: return
        val shared = VoidReaperLive.state ?: return
        if (busy) return
        busy = true
        val phase = shared.phase
        val name = game.store.getItem("dd_chat_username")?.takeIf { it.isNotEmpty() } ?: game.characters.getOrNull(pick)?.name ?: "Hero"
        if (type != VoidReaper.Swing.gun) Sfx.play(if (type == VoidReaper.Swing.heavy) R.raw.sfx_heavy_hit else R.raw.sfx_attack)
        val blow = VoidReaper.strike(f, type, shared, gun, dice)
        val lines = blow.log.toMutableList()
        fun counterAndShow() {
            busy = false
            DamageTypes.remember(f.run, game.store)
            VoidReaper.counter(f, phase, dice, lines)
            log = (lines.reversed() + log).take(40)
            tick++
            if (f.dead) fell()
            else Speech.announce(lines.joinToString(" ") + " Global HP: ${"%,d".format(VoidReaperLive.state?.currentHp ?: 0)}.")
        }
        if (blow.missed || blow.damage == 0) { counterAndShow(); return }
        VoidReaperLive.strike(blow.damage, name) { r ->
            when (r) {
                VoidReaperLive.Strike.Gone -> {
                    busy = false; stage = 0
                    Speech.announce("The Void Reaper has already fallen.")
                }
                VoidReaperLive.Strike.Failed -> {
                    busy = false
                    Speech.announce("Your strike didn't reach the Void. Check your connection and try again.")
                }
                VoidReaperLive.Strike.KillingBlow -> {
                    busy = false
                    dealt += maxOf(0, blow.damage)
                    DamageTypes.remember(f.run, game.store)
                    stage = 2
                    Sfx.play(R.raw.sfx_victory)
                    Speech.announce("Victory! You dealt the killing blow. The Void Reaper has been defeated! You and everyone who struck earn ${"%,d".format(VoidReaper.goldReward)} gold and ${VoidReaper.coinReward} Mystery Coins. The dungeons are safe. For now.")
                }
                is VoidReaperLive.Strike.Hit -> {
                    dealt += maxOf(0, blow.damage)
                    if (VoidReaper.Post.phase2 in r.posts) lines += "⚡ Phase 2 — The Void Hungers!"
                    if (VoidReaper.Post.phase3 in r.posts) lines += "🔥 FINAL PHASE — The Void Consumes!"
                    counterAndShow()
                }
            }
        }
    }

    Place("🌑 The Void Reaper", back) {
        val n = VoidReaperLive.now
        @Composable fun bossInfo(s: VoidReaper.State) {
            InfoText("World boss, all players. ${"%,d".format(s.currentHp)} / ${"%,d".format(s.totalHp)} HP. ${s.hoursLeft(n)}h remaining · ${"%,d".format(s.killCount)} strikes.\n" +
                "Weak to ✨ Holy. It drinks in 🌑 Corruption." + (s.lastKiller?.let { "\nLast strike by: $it" } ?: "") +
                "\nKill reward: ${"%,d".format(VoidReaper.goldReward)} gold + ${VoidReaper.coinReward} Mystery Coins for everyone who struck")
        }
        val f = fight
        when {
            stage == 1 && f != null && live != null -> {
                Heading(when (live.phase) { 1 -> "Phase 1 — The Void Watches"; 2 -> "Phase 2 — The Void Hungers"; else -> "Final Phase — The Void Consumes" })
                bossInfo(live)
                val dark = f.run.darkness ?: 0
                InfoText("${f.name} · Lv ${f.level}\n${f.hp} / ${f.maxHp} HP · 🧪 ${f.potions} · dealt ${"%,d".format(dealt)}" + if (dark > 0) "\n🌑 Darkness $dark" else "",
                    spoken = "Your HP ${f.hp} of ${f.maxHp}. ${f.potions} potions. You've dealt $dealt damage this fight." + if (dark > 0) " Darkness $dark." else "")
                ActionButton("⚔ Attack", { swing(VoidReaper.Swing.attack) }, spoken = "Attack with your weapon", enabled = !busy, primary = true)
                ActionButton("💥 Heavy", { swing(VoidReaper.Swing.heavy) }, spoken = "Heavy strike. 70% more damage, but it can miss", enabled = !busy)
                ActionButton("🛡 Defend", { swing(VoidReaper.Swing.defend) }, spoken = "Defend and strike back for half damage, take far less", enabled = !busy)
                ActionButton("🧪 Potion (${f.potions})", {
                    val out = VoidReaper.heal(f, live.phase, dice)
                    if (out == null) Speech.announce("No potions remaining. Fight on.")
                    else {
                        Sfx.play(R.raw.sfx_potion)
                        log = (out.second.reversed() + log).take(40)
                        tick++
                        if (f.dead) fell() else Speech.announce(out.second.joinToString(" "))
                    }
                }, spoken = "Use a health potion. ${f.potions} remaining. It also clears your Darkness.", enabled = !busy)
                if (gun != null) {
                    val (label, said) = GunBelt.label(gun)
                    ActionButton(label, {
                        when (val st = GunBelt.pull(gun)) {
                            GunState.Step.Charged -> Speech.announce("${gun.name} charged. ${gun.shots} shots.")
                            is GunState.Step.Reloading -> Speech.announce("Reloading. ${st.seconds} seconds.")
                            GunState.Step.Fire -> swing(VoidReaper.Swing.gun)
                        }
                    }, spoken = said, enabled = !busy)
                }
                if (log.isNotEmpty()) {
                    Heading("Combat log, newest first")
                    for (l in log.take(12)) InfoText(l, color = Dim)
                }
            }
            stage == 2 -> {
                Heading("🌑 THE VOID REAPER IS DEFEATED")
                InfoText("+${"%,d".format(VoidReaper.goldReward)} gold and +${VoidReaper.coinReward} Mystery Coins for you and everyone who struck.")
            }
            stage == 3 -> {
                Heading("💀 Fallen to the Void")
                InfoText("Your damage to the global boss carries on. You dealt ${"%,d".format(dealt)}. Return and attack again — every hit counts.")
                ActionButton("↩ Fight Again", ::begin, spoken = "Fight again", primary = true)
            }
            live != null && VoidReaperLive.awake -> {
                bossInfo(live)
                Heading("Choose your champion")
                if (game.characters.isEmpty()) InfoText("No characters. Create one first.")
                else ChoiceGroup(game.characters.mapIndexed { i, c ->
                    Choice("$i", "${c.name} — ${c.cls}", "Level ${game.savedRun(i)?.level ?: c.persistLevel ?: 1}")
                }, "$pick") { pick = it.toInt(); Speech.announce("${game.characters[pick].name} selected.") }
                ActionButton("🌑 Face The Void Reaper", ::begin, spoken = "Face the Void Reaper", enabled = game.characters.isNotEmpty(), primary = true)
            }
            else -> InfoText(VoidReaperLive.banner ?: "The Void Reaper has not yet awakened.")
        }
    }
}
