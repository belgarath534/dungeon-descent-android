package com.dungeon.descent.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.GameModel
import com.dungeon.descent.R
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.DailyDescent

/** The menu's Daily Descent badge: what it says, and what TalkBack reads. */
fun dailyBadge(d: DailyDescent.Status): Pair<String, String> =
    if (d.claimed) "🔥 Day ${d.streak} Streak ✓ Claimed" to "Daily Descent. Day ${d.streak} streak. Already claimed today. Come back tomorrow."
    else "🔥 Day ${d.next.day} — Claim!" to "Daily Descent. Day ${d.next.day} reward ready. Open to claim."

/** #ov-daily-descent: today's offering and the streak. */
@Composable
fun DailyScreen(game: GameModel, back: () -> Unit) {
    var status by remember { mutableStateOf(DailyDescent.status(game.store)) }
    LaunchedEffect(Unit) {
        val d = status
        Speech.announce(if (d.claimed) "You already claimed today's reward. Come back tomorrow for Day ${d.streak + 1}."
            else "Daily Descent. Day ${d.next.day} streak. Today's reward: ${d.next.name}. Press Claim Reward to collect.", 0.6)
    }
    Place("🔥 Daily Descent", back) {
        val d = status
        val r = d.next
        if (d.claimed) {
            InfoText("Day ${d.streak} streak. Today's reward is claimed. Come back tomorrow for Day ${d.streak + 1}.")
            return@Place
        }
        Heading("Today's Offering")
        InfoText("🔥 Day ${r.day} Streak", color = Gold)
        InfoText("${r.icon} ${r.name}", spoken = r.name)
        InfoText(r.desc, color = Dim)
        InfoText(r.parts.joinToString("   "),
            spoken = "Rewards: " + r.parts.joinToString(", ") { it.substringAfter(" ") })
        val pos = (r.day - 1) % 7 + 1
        InfoText((1..7).joinToString(" ") { if (it == pos && (r.day - 1) % 30 == 29) "👑" else if (it <= pos) "●" else "○" },
            spoken = "Weekly streak progress: day $pos of 7")
        ActionButton("⚔ Claim Reward", {
            val got = DailyDescent.claim(game.store, game.wallet) ?: return@ActionButton
            Sfx.play(R.raw.sfx_unlock)
            game.refresh()
            status = DailyDescent.status(game.store)
            Speech.announce("Claimed! ${got.gold} gold added. ${if (got.bonus != null) "Bonus reward also added. " else ""}Come back tomorrow to continue your streak.")
        }, spoken = "Claim your daily reward", primary = true)
    }
}
