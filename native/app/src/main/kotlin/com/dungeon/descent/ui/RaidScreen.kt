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
import com.dungeon.descent.core.CharacterRoster
import com.dungeon.descent.core.Raid
import com.dungeon.descent.core.RaidSave
import com.dungeon.descent.core.SystemDice
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.time.LocalDate

/** The Daily Raid (RaidView.swift): five waves for Mystery Coins, once a day. */
@Composable
fun RaidScreen(game: GameModel, back: () -> Unit) {
    val dice = remember { SystemDice() }
    var picked by remember { mutableIntStateOf(0) }
    var hard by remember { mutableStateOf(false) }
    var raid by remember { mutableStateOf<Raid?>(null) }
    var log by remember { mutableStateOf(listOf<String>()) }
    var tier by remember { mutableIntStateOf(1) }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick

    LaunchedEffect(Unit) {
        Speech.announce(if (RaidSave.doneToday(game.store)) "Raid already completed today. You have ${game.mysteryCoins} Mystery Coins."
            else "Daily raid available. Select a character and press Begin Raid.", 0.6)
    }

    fun finish(r: Raid) {
        if (r.won) {
            com.dungeon.descent.Music.track("raid-victory")
            Sfx.play(R.raw.sfx_victory)
            val t = RaidSave.recordWin(game.store, r.gold)
            tier = t
            game.addMysteryCoins(t)
            game.achievements.trackGlobal("raidsWon")
            game.achievements.increment("raidsComplete")
            game.achievements.check()
            Speech.announce("Raid complete! You earned ${r.gold} gold and $t Mystery Coin${if (t == 1) "" else "s"}. Total coins: ${game.mysteryCoins}. Press Back to return.")
        } else {
            game.characters.getOrNull(picked)?.let { ch ->
                val d = LocalDate.now()
                CharacterRoster(game.store).addToGraveyard(buildJsonObject {
                    put("name", JsonPrimitive(ch.name)); put("cls", JsonPrimitive(ch.cls)); put("race", JsonPrimitive(ch.race))
                    put("level", JsonPrimitive((ch.persistLevel ?: 1).toDouble())); put("dungeon", JsonPrimitive("Daily Raid"))
                    put("difficulty", JsonPrimitive("Raid")); put("killedBy", JsonPrimitive("Wave ${r.wave} horde"))
                    put("topFloor", JsonPrimitive(r.wave.toDouble()))
                    put("date", JsonPrimitive("${d.monthValue}/${d.dayOfMonth}/${d.year}"))
                })
                game.postDeath(com.dungeon.descent.Cloud.DeathNotice(ch.name, ch.cls, "Daily Raid", "Wave ${r.wave} horde", r.wave, 0, r.gold))
            }
            Speech.announce("Defeated on wave ${r.wave}. Come back tomorrow to try again.")
        }
    }

    fun apply(t: Raid.Turn, r: Raid) {
        log = (log + t.log).takeLast(40)
        t.sounds.forEach { Sfx.named(it) }
        t.kills.forEach { game.recordBestiaryKill(it) }
        tick++
        if (r.done) finish(r) else Speech.announce(t.spoken.joinToString(" "))
    }

    Place("⚔️ Daily Raid", back) {
        val r = raid
        when {
            r == null -> {
                InfoText("Survive five waves of enemies. Complete the raid without dying to earn gold and a Mystery Coin.", color = Dim)
                InfoText(if (RaidSave.doneToday(game.store)) "You have already completed today's raid. Come back tomorrow. Mystery Coins: ${game.mysteryCoins}."
                    else "Mystery Coins: ${game.mysteryCoins}.")
                Heading("Choose Your Champion")
                if (game.characters.isEmpty()) InfoText("Create a character first to enter the raid.", color = Dim)
                else ChoiceGroup(game.characters.mapIndexed { i, c -> Choice("$i", "${c.name} — ${c.race} ${c.cls}", "Level ${c.persistLevel ?: 1}, ${c.difficulty}") }, "$picked") {
                    picked = it.toInt(); Speech.announce("${game.characters[picked].name} selected for raid.")
                }
                Heading("Raid Difficulty")
                ChoiceGroup(listOf(Choice("normal", "⚔ Normal", "5 to 7 enemies per wave"), Choice("hard", "💀 Hard (+50% gold)", "5 to 10 enemies per wave, bonus gold")),
                    if (hard) "hard" else "normal") { hard = it == "hard"; Speech.announce("${if (hard) "Hard" else "Normal"} difficulty selected.") }
                if (!RaidSave.doneToday(game.store) && game.characters.isNotEmpty())
                    ActionButton("⚔ Begin Raid", {
                        val ch = game.characters.getOrNull(picked) ?: return@ActionButton
                        val upgrades = game.jsonObject("dd_coin_upgrades").filterValues { v ->
                            (v as? JsonPrimitive)?.let { it.content == "true" || (it.content.toDoubleOrNull() ?: 0.0) != 0.0 } == true
                        }.keys
                        val inv = game.globalInventory
                        val nr = Raid.start(ch, inv.equippedWeapon, inv.equippedArmor, upgrades, hard, dice)
                        raid = nr
                        log = listOf("Wave 1 begins! ${nr.enemies.size} enemies surge forward.")
                        Speech.announce("Wave 1 of 5. ${nr.enemies.size} enemies in this wave. Currently facing: ${nr.enemies[0].name}. Use attack, heavy strike, defend, or potion to fight.")
                    }, spoken = "Begin today's raid", primary = true)
            }
            !r.done -> {
                Heading("Wave ${r.wave} of 5")
                InfoText("${r.remaining} remaining. HP ${r.hp} of ${r.maxHp}. SP ${r.sp} of ${r.maxSp}. Gold ${r.gold}. Potions ${r.potions}.")
                InfoText(r.enemies.joinToString("\n") { if (it.alive) "${it.icon} ${it.name}: ${it.hp} of ${it.maxHp} HP" else "✓ ${it.name}, defeated" },
                    spoken = "Enemies this wave. " + r.enemies.joinToString(". ") { if (it.alive) "${it.name}, HP ${it.hp} of ${it.maxHp}" else "${it.name}, defeated" })
                ActionButton("⚔ Attack", { apply(r.fight(Raid.Action.attack, dice), r) }, spoken = "Attack current enemy", primary = true)
                ActionButton("💥 Heavy", { apply(r.fight(Raid.Action.heavy, dice), r) }, spoken = "Heavy strike, powerful but may miss")
                ActionButton("🛡 Defend", { apply(r.fight(Raid.Action.defend, dice), r) }, spoken = "Defend and reduce damage this turn")
                ActionButton("🧪 Potion", { apply(r.fight(Raid.Action.potion, dice), r) }, spoken = "Use a health potion. ${r.potions} left.")
                r.skills.forEachIndexed { i, s ->
                    val can = r.sp >= s.spCost
                    ActionButton("${s.icon} ${s.name} (${s.spCost} SP)", { apply(r.useSkill(i, dice), r) },
                        spoken = "${s.name}. ${s.desc} Costs ${s.spCost} SP." + if (can) "" else " Not enough SP.", enabled = can)
                }
                Heading("Combat log")
                for (l in log.takeLast(4)) InfoText(l, color = Dim)
            }
            r.won -> {
                Heading("👑 Raid Complete!")
                InfoText("You survived all five waves. The horde has been repelled — for now.")
                val names = listOf("", "Standard", "Veteran", "Nightmare")
                InfoText("Raid tier: Tier $tier — ${names[minOf(tier, 3)]}\nGold earned: ${r.gold}\nMystery Coins: $tier (tier bonus)\n" +
                    "Total Mystery Coins: ${game.mysteryCoins}\nTotal raids won: ${RaidSave.totalWon(game.store)}\nWaves survived: 5 of 5")
            }
            else -> {
                Heading("💀 Overwhelmed")
                InfoText("The horde was too great. Come back tomorrow and try again.\nWave reached: ${r.wave} of 5\nGold earned: ${r.gold} (lost)\nMystery Coin: not earned")
            }
        }
    }
}
