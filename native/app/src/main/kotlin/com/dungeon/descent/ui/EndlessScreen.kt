package com.dungeon.descent.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dungeon.descent.AFKModel
import com.dungeon.descent.AFKModel.Phase
import com.dungeon.descent.GameModel
import com.dungeon.descent.core.AFKRun
import com.dungeon.descent.core.AFKSave
import com.dungeon.descent.core.AFKStats
import com.dungeon.descent.core.DailyDeals
import com.dungeon.descent.core.Spire
import kotlinx.coroutines.delay

private val Violet = Color(0xFFAA99FF)

/**
 * Endless Descent, like iOS's AFKView: pick a character and begin, watch the
 * run (it keeps going when you leave), choose skills for the levels gained,
 * see the summary, and spend Descent Points in the shop.
 */
@Composable
fun EndlessScreen(game: GameModel, onBegin: (beyond: Boolean) -> Unit, onBack: () -> Unit) {
    val model = game.afk
    @Suppress("UNUSED_VARIABLE") val v = model.version
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        when (model.phase) {
            Phase.setup -> Setup(game, model, onBegin, onBack)
            Phase.running -> Running(model)
            Phase.skills -> SkillPick(model)
            Phase.summary -> Summary(model)
            Phase.shop -> Shop(game, model)
        }
    }
}

@Composable
private fun Setup(game: GameModel, model: AFKModel, onBegin: (Boolean) -> Unit, onBack: () -> Unit) {
    ActionButton("← Menu", onBack, spoken = "Back to main menu")
    Heading("Endless Descent", big = true)
    InfoText("The dungeon has no end. Leave it running. See how far you fall.")
    InfoText("It keeps descending when you leave the app. Your notifications show the run.", color = Dim)

    Heading("Choose Your Champion")
    if (game.characters.isEmpty()) InfoText("Create a character first.")
    Column(Modifier.fillMaxWidth()) {
        game.characters.forEachIndexed { i, ch ->
            val lvl = ch.persistLevel ?: 1
            val on = model.picked == i
            OutlinedButton(
                { model.picked = i; com.dungeon.descent.Speech.announce("${ch.name} selected.") },
                Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    .semantics { contentDescription = "${ch.name}, ${ch.cls}, Level $lvl"; selected = on },
            ) { Text((if (on) "✓ " else "") + "${ch.name} — ${ch.cls} (Lv $lvl)", color = if (on) Gold else Color.Unspecified) }
        }
    }

    val s = model.save
    val c = AFKSave.todaysChallenge()
    val done = s.challengeDone()
    Heading("Daily Challenge")
    InfoText((if (done) "✓ " else "🎯 ") + c.desc + if (done) " (done)" else " — +${c.bonus} points")
    Heading("Descent Points")
    InfoText("${s.totalPoints} available to spend", spoken = "Descent points available to spend: ${s.totalPoints}.", color = Violet)

    if (game.characters.isNotEmpty()) {
        StatPoints(model)
        ActionButton("⬇ Begin Endless Descent", { onBegin(false) }, spoken = "Begin Endless Descent AFK mode", primary = true)
        if (Spire.beyondUnlocked(game.store)) {
            val best = AFKRun.beyondBest(game.store)
            ActionButton("🗼 Climb the Spire Beyond (best: floor $best)", { onBegin(true) },
                spoken = "Climb the Spire Beyond, an automatic climb past floor 1800. Your best is floor $best.")
        }
    }
    ActionButton("🛒 Descent Shop", model::openShop, spoken = "Open Descent Points shop")
}

@Composable
private fun Running(model: AFKModel) {
    val r = model.run ?: return
    // The countdown to the next fight, redrawn each second.
    var now by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now++ } }
    @Suppress("UNUSED_EXPRESSION") now
    val next = model.nextFightIn.toInt()

    Heading((if (r.beyond == true) "The Spire Beyond" else "Endless Descent") + " · Floor ${r.floor}", big = true)
    InfoText("${r.charName}, ${r.cls}. Level ${r.level}.", color = Dim)
    val pct = if (r.maxHp > 0) r.hp * 100 / r.maxHp else 0
    InfoText("❤️ HP ${r.hp} / ${r.maxHp}", spoken = "Health ${r.hp} of ${r.maxHp}, $pct percent")
    LinearProgressIndicator(
        progress = { r.hp.toFloat() / maxOf(1, r.maxHp) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clearAndSetSemantics {},
        color = if (pct > 50) Color(0xFF44CC66) else if (pct > 25) Gold else Danger,
    )
    val need = r.xpNeeded
    InfoText(if (need == null) "XP: max level" else "XP ${r.xp} / $need",
        spoken = if (need == null) "Experience: max level" else "Experience ${r.xp} of $need")
    InfoText("⬇ ${r.points} points · 🧪 ${r.potions} potions · ⚔ ${r.enemiesDefeated} defeated",
        spoken = "${r.points} points this run. ${r.potions} potions. ${r.enemiesDefeated} enemies defeated.")
    InfoText("Next fight in ${next}s", spoken = "Next fight in $next seconds", color = Dim)
    model.awayReport?.let { InfoText(it, color = Violet) }

    Heading("Stance")
    Row(Modifier.fillMaxWidth()) {
        for (st in AFKRun.Stance.entries) {
            val on = r.currentStance == st
            OutlinedButton({ model.setStance(st) }, Modifier.weight(1f).padding(2.dp)
                .semantics { contentDescription = "${st.title} stance. ${st.summary}"; selected = on }) {
                Text((if (on) "✓ " else "") + st.title, color = if (on) Gold else Color.Unspecified)
            }
        }
    }
    ActionButton("🧪 Potion (${r.potions})", { model.usePotion() }, spoken = "Use health potion, ${r.potions} left")
    ActionButton("■ End Run", model::endRun, spoken = "End the run and see the summary")

    Heading("Combat Log")
    if (r.log.isEmpty()) InfoText("Awaiting your descent...", color = Dim)
    for (line in r.log.take(30)) Text(line.text, color = Color(0xFF000000L or line.color.toLong()), modifier = Modifier.padding(vertical = 2.dp))
}

@Composable
private fun SkillPick(model: AFKModel) {
    val r = model.run ?: return
    val n = r.levelsGainedThisRun
    Heading("Level Up!", big = true)
    InfoText("$n level${if (n > 1) "s" else ""} gained. Choose ${model.skillsToChoose} skill${if (model.skillsToChoose > 1) "s" else ""}.")
    for (sk in model.skillChoices) {
        val chosen = sk.effect in model.skillsChosen
        ActionButton((if (chosen) "✓ " else "") + "${sk.icon} ${sk.name} · ${sk.spCost} SP", { model.pickSkill(sk) },
            spoken = "${sk.name}. ${sk.desc}. Cost ${sk.spCost} SP." + if (chosen) " Selected." else "")
    }
}

@Composable
private fun Summary(model: AFKModel) {
    val r = model.run
    val s = model.save
    Heading("The Descent Ends", big = true)
    val rows = listOf(
        "Floor reached" to "${r?.floor ?: 1}",
        "Level reached" to "${r?.level ?: 1}",
        "Levels gained this run" to "+${r?.levelsGainedThisRun ?: 0}",
        "Skills unlocked" to "${r?.skills?.size ?: 0}",
        "Enemies defeated" to "${r?.enemiesDefeated ?: 0}",
        "Bosses defeated" to "${r?.bossesDefeated ?: 0}",
        "Total damage dealt" to "${r?.totalDmgDealt ?: 0}",
        "Total damage taken" to "${r?.totalDmgTaken ?: 0}",
        "Descent points earned" to "+${r?.points ?: 0}",
        "Total descent points" to "${s.totalPoints}",
        "Best floor ever" to "${s.bestFloor}",
    )
    for ((k, v) in rows) InfoText("$k: $v")
    StatPoints(model)
    ActionButton("⬇ Descend Again", { model.phase = Phase.setup }, spoken = "Descend again", primary = true)
}

@Composable
private fun StatPoints(model: AFKModel) {
    val t = model.trained
    Heading("Stat Points: ${t.points}")
    InfoText("One point for every level gained. Each one makes this character stronger in every Endless run.", color = Dim)
    for (s in AFKStats.Stat.entries) {
        ActionButton("${s.label} (×${t.count(s)})", { model.train(s) },
            spoken = if (t.points > 0) "${s.label.drop(2).trim()}. Trained: ${t.count(s)}." else "${s.label.drop(2).trim()}. Trained: ${t.count(s)}. No points to spend.",
            enabled = t.points > 0)
    }
}

@Composable
private fun Shop(game: GameModel, model: AFKModel) {
    val s = model.save
    ActionButton("← Back", { model.phase = Phase.setup }, spoken = "Back to Endless Descent")
    Heading("Descent Shop", big = true)
    InfoText("⬇ ${s.totalPoints} Descent Points", spoken = "${s.totalPoints} descent points.", color = Violet)
    if (model.shopMessage.isNotEmpty()) InfoText(model.shopMessage, color = Gold)

    Heading("Today's Deals")
    val done = DailyDeals.bought(game.store)
    for (d in DailyDeals.today(DailyDeals.Shop.endless)) {
        val have = d.id in done
        val can = s.totalPoints >= d.cost
        ActionButton((if (have) "✓ " else "") + "${d.icon} ${d.name} · ${d.cost} points", { model.buyDeal(d) },
            spoken = "${d.name}. ${d.desc} " + if (have) "Bought today." else "Costs ${d.cost} descent points." + if (can) "" else " Not enough.",
            enabled = !have && can)
    }

    Heading("Upgrades")
    val up = s.upgrades
    for (item in AFKRun.shop) {
        val owned = up[item.id] ?: 0
        val maxed = owned >= item.max
        val afford = s.totalPoints >= item.cost
        Block {
            ActionButton(
                if (maxed) "${item.icon} ${item.name} · ✓ Maxed" else "${item.icon} ${item.name} · ${item.cost} points",
                { model.buy(item) },
                spoken = "${item.name}. ${item.desc} Cost: ${item.cost} points." +
                    (if (owned > 0 && item.max > 1) " Owned: $owned${if (item.max < 99) " of ${item.max}" else ""}." else "") +
                    if (maxed) " Already maxed." else if (afford) "" else " Not enough points.",
                enabled = !maxed && afford,
            )
            // 12.5: buy several at once.
            val many = s.affordable(item)
            if (many > 1) ActionButton("×$many", { model.buy(item, many) },
                spoken = "Buy $many ${item.name} for ${many * item.cost} points.")
        }
    }
}
