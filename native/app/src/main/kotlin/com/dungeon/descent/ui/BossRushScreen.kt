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
import com.dungeon.descent.core.BossRush
import com.dungeon.descent.core.BossRushScore
import com.dungeon.descent.core.CharacterRoster
import com.dungeon.descent.core.HighScore
import com.dungeon.descent.core.SystemDice
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.time.LocalDate

/** Boss Rush (BossRushView): pick a champion, then nine bosses back to back. */
@Composable
fun BossRushScreen(game: GameModel, back: () -> Unit) {
    var picked by remember { mutableIntStateOf(0) }
    var br by remember { mutableStateOf<BossRush?>(null) }
    var log by remember { mutableStateOf(listOf<String>()) }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    val dice = remember { SystemDice() }
    LaunchedEffect(Unit) {
        Speech.announce(if (game.characters.isEmpty()) "Boss Rush. No characters available. Create a character first."
            else "Boss Rush. Nine bosses back to back. Defeat 3 for 1 Mystery Coin, 6 for 3, all 9 for 6. Select a character and press Begin.", 0.6)
    }

    fun finish(b: BossRush) {
        val secs = (System.currentTimeMillis() / 1000.0 - b.startedAt).toInt()
        val d = LocalDate.now()
        if (b.won) {
            com.dungeon.descent.Music.track("raid-victory")
            BossRushScore.save(BossRushScore(9, secs, "${secs / 60}m ${secs % 60}s", b.cls, "${d.year}-${d.monthValue}-${d.dayOfMonth}"), game.store)
            game.achievements.markOnce("bossRushComplete")
            HighScore.add("boss_rush", 2000, game.store)
            game.achievements.check()
            Speech.announce("INCREDIBLE! You defeated all 9 bosses! Boss Rush complete! You earned ${b.coinsEarned} Mystery Coins total!")
        } else {
            game.characters.getOrNull(picked)?.let { ch ->
                CharacterRoster(game.store).addToGraveyard(buildJsonObject {
                    put("name", JsonPrimitive(ch.name)); put("cls", JsonPrimitive(ch.cls)); put("race", JsonPrimitive(ch.race))
                    put("level", JsonPrimitive((ch.persistLevel ?: 1).toDouble())); put("dungeon", JsonPrimitive("Boss Rush"))
                    put("difficulty", JsonPrimitive("Boss Rush")); put("killedBy", JsonPrimitive(b.boss.name))
                    put("topFloor", JsonPrimitive((b.bossIndex + 1).toDouble()))
                    put("date", JsonPrimitive("${d.monthValue}/${d.dayOfMonth}/${d.year}"))
                })
                game.postDeath(com.dungeon.descent.Cloud.DeathNotice(ch.name, ch.cls, "Boss Rush", b.boss.name, b.bossIndex + 1, b.bossIndex, 0))
            }
            Speech.announce("Defeated on boss ${b.bossIndex + 1}. You earned ${b.coinsEarned} Mystery Coins. Well fought.")
        }
    }

    fun apply(t: BossRush.Turn, b: BossRush, hpBefore: Int) {
        log = (log + t.log).takeLast(40)
        if (t.coins > 0) game.addMysteryCoins(t.coins)
        t.bossDefeated?.let { game.recordBestiaryKill(it); Sfx.play(R.raw.sfx_heavy_hit) }
        if (t.acted && t.bossDefeated == null && b.hp < hpBefore) Sfx.play(R.raw.sfx_attack)
        tick++
        if (t.acted && b.done) { finish(b); return }
        Speech.announce(t.spoken.joinToString(" "))
    }

    val b = br
    Place("👑 Boss Rush", back) {
        when {
            b == null -> {
                Block {
                    Heading("⚔ Nine Bosses. No Mercy.")
                    InfoText("Face every boss from every dungeon back to back. A small healing window between each fight. Defeat 3 for a Mystery Coin. Defeat 6 for 3 coins. Defeat all 9 for 6 coins. It has never been done.")
                }
                Heading("Choose Your Champion")
                if (game.characters.isEmpty()) InfoText("Create a character first.")
                else {
                    ChoiceGroup(game.characters.mapIndexed { i, ch -> Choice("$i", "${ch.name}, ${ch.race} ${ch.cls}", "Level ${ch.persistLevel ?: 1}") }, "$picked") {
                        picked = it.toInt()
                        Speech.announce("${game.characters[picked].name} selected for Boss Rush.")
                    }
                    ActionButton("⚔ Begin Boss Rush", {
                        val ch = game.characters.getOrNull(picked) ?: return@ActionButton
                        val upgrades = game.jsonObject("dd_coin_upgrades").filterValues { v ->
                            (v as? JsonPrimitive)?.let { it.content == "true" || (it.content.toDoubleOrNull() ?: 0.0) != 0.0 } == true
                        }.keys
                        val inv = game.globalInventory
                        val nb = BossRush.start(ch, inv.equippedWeapon, inv.equippedArmor, upgrades)
                        br = nb
                        log = listOf("Boss 1 of 9: ${nb.boss.name} emerges!")
                        Speech.announce("Boss Rush begins! 9 bosses await. Boss 1 of 9: ${nb.boss.name}. HP: ${nb.boss.hp}. Fight!")
                    }, spoken = "Begin Boss Rush", primary = true)
                }
            }
            !b.done -> {
                InfoText("Boss ${b.bossIndex + 1} of 9. HP ${b.hp} of ${b.maxHp}. SP ${b.sp} of ${b.maxSp}. Coins ${b.coinsEarned}. Potions ${b.potions}.")
                Heading("${b.boss.icon} ${b.boss.name}")
                InfoText("HP ${b.bossHp} of ${b.boss.hp}.", color = Danger)
                Heading("Combat log")
                for (l in log.takeLast(4)) InfoText(l, color = Dim)
                Heading("Actions")
                for ((label, spoken, a) in listOf(
                    Triple("⚔ Attack", "Attack", BossRush.Action.attack),
                    Triple("💥 Heavy", "Heavy strike", BossRush.Action.heavy),
                    Triple("🛡 Defend", "Defend", BossRush.Action.defend),
                    Triple("🧪 Potion (${b.potions})", "Use potion. ${b.potions} left.", BossRush.Action.potion),
                )) ActionButton(label, { val before = b.hp; apply(b.fight(a, dice), b, before) }, spoken = spoken)
                b.skills.forEachIndexed { i, s ->
                    val can = b.sp >= s.spCost
                    ActionButton("${s.icon} ${s.name} (${s.spCost} SP)", { val before = b.hp; apply(b.useSkill(i, dice), b, before) },
                        spoken = "${s.name}. Costs ${s.spCost} SP." + if (can) "" else " Not enough SP.", enabled = can)
                }
            }
            else -> {
                val secs = (System.currentTimeMillis() / 1000.0 - b.startedAt).toInt()
                Heading(if (b.won) "👑 All Nine Defeated" else "💀 Overwhelmed")
                InfoText(if (b.won) "You did the impossible. All nine bosses. No one will believe you."
                    else "You fell on boss ${b.bossIndex + 1} of 9. You already earned your coins though.")
                if (b.won) InfoText("Bosses defeated: 9 of 9.\nTime: ${secs / 60}m ${secs % 60}s.\nTotal coins earned: ${b.coinsEarned} Mystery Coins.\nAchievement: Boss Rush Legend.")
                else InfoText("Bosses defeated: ${b.bossIndex} of 9.\nMystery Coins earned: ${b.coinsEarned}.\nLast boss: ${b.boss.name}.")
                val scores = BossRushScore.load(game.store)
                if (b.won && scores.isNotEmpty()) {
                    Heading("Personal Best Runs")
                    scores.take(5).forEachIndexed { i, s -> InfoText("${i + 1}. ${s.cls}: ${s.bosses} of 9 bosses, ${s.timeStr}.") }
                }
            }
        }
    }
}
