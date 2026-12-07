package com.dungeon.descent.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.GameModel
import com.dungeon.descent.Speech
import com.dungeon.descent.core.BattlePass
import com.dungeon.descent.core.Bounties
import com.dungeon.descent.core.SystemDice

/** The Bounty Board (BountyBoardView): today's three bounties, one active at a time. */
@Composable
fun BountyBoardScreen(game: GameModel, back: () -> Unit, onHunting: (() -> Unit)? = null) {
    val dice = remember { SystemDice() }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    val today = Bounties.today(game.store, dice)
    val active = Bounties.active(game.store)
    val progress = Bounties.progress(game.store)
    val refreshes = Bounties.refreshesLeft(game.store)
    LaunchedEffect(Unit) {
        Speech.announce("Bounty Board. ${today.size} bounties available. " +
            (active?.let { "Active bounty: ${it.title}." } ?: "No active bounty.") + " $refreshes refreshes remaining.", 0.6)
    }
    Place("📋 The Bounty Board", back) {
        InfoText("$refreshes refreshes remaining today", color = Dim)
        active?.let { InfoText("📋 Active: ${it.title} — $progress / ${it.count} ${it.progressLabel}", color = Gold) }
        if (today.isEmpty()) InfoText("No bounties available. Refresh to generate new ones.")
        for (b in today) {
            val isActive = active?.id == b.id
            Block {
                Heading("${b.icon} ${b.title}${if (isActive) " · ACTIVE" else ""}")
                InfoText("${b.desc}\n📍 ${b.dungeon}\nReward: ${b.gold} gold and ${b.trophies} ${if (b.trophies == 1) "trophy" else "trophies"}." +
                    if (isActive) "\nProgress: $progress of ${b.count} ${b.progressLabel}." else "")
                if (isActive) ActionButton("Abandon Bounty", {
                    Bounties.abandon(game.store); tick++
                    Speech.announce("Bounty abandoned. You can register for a new one.")
                }, spoken = "Abandon ${b.title}")
                else if (active == null) ActionButton("📋 Register", {
                    if (Bounties.register(b.id, game.store) != null) {
                        tick++
                        Speech.announce("Bounty registered. ${b.title}. ${b.desc} Good luck.")
                    }
                }, spoken = "Register for ${b.title}", primary = true)
            }
        }
        ActionButton("🔄 Refresh Bounties", {
            if (!Bounties.refresh(game.store, dice)) Speech.announce("No refreshes remaining today. Come back tomorrow.")
            else {
                tick++
                Speech.announce("Bounties refreshed. ${Bounties.refreshesLeft(game.store)} refreshes remaining today. " +
                    Bounties.today(game.store, dice).joinToString(", ") { it.title } + ".")
            }
        }, spoken = "Refresh bounties. $refreshes refreshes remaining today.", enabled = refreshes > 0)
        InfoText("Completing a bounty rewards gold and trophies. Only one active bounty at a time.", color = Dim)
        onHunting?.let { ActionButton("🌲 Enter The Hunting Grounds", it, spoken = "Enter the Hunting Grounds — send your character on an AFK forest hunt") }
    }
}

/** The Battle Pass (BattlePassView): the season, your tier, this week's quests and every reward. */
@Composable
fun BattlePassScreen(game: GameModel, back: () -> Unit) {
    var showAll by remember { mutableStateOf(false) }
    val season = BattlePass.season()
    val p = BattlePass.load(game.store)
    val week = BattlePass.quests()
    fun rewardText(t: Int) = BattlePass.reward(t, season.number).joinToString(" and ") { it.text }
    LaunchedEffect(Unit) {
        Speech.announce("Battle Pass. ${BattlePass.status(game.store)} ${p.questsDone.size} of 5 weekly quests done.", 0.6)
    }
    if (showAll) {
        BackHandler { showAll = false }
        Place("🎁 Every Tier's Reward", back) {
            ActionButton("← Back to the Battle Pass", { showAll = false }, spoken = "Back to the Battle Pass")
            for (t in 1..BattlePass.tiers) {
                val earned = t <= p.paid
                InfoText("${if (earned) "✓" else "○"} Tier $t: ${rewardText(t)}", spoken = "Tier $t, ${if (earned) "earned" else "not yet"}: ${rewardText(t)}",
                    color = if (earned) Gold else androidx.compose.ui.graphics.Color.Unspecified)
            }
        }
        return
    }
    Place("🏆 Battle Pass", back) {
        InfoText("Season ${season.number} · ${season.daysLeft()} days left · earned by playing, never bought", color = Dim)
        val next = if (p.tier < BattlePass.tiers) rewardText(p.tier + 1) else null
        InfoText(
            "Tier ${p.tier} of ${BattlePass.tiers}. " +
                (if (p.tier >= BattlePass.tiers) "Every tier is yours this season." else "${p.xpIntoTier} of ${BattlePass.xpPerTier} XP to tier ${p.tier + 1}.") +
                (next?.let { "\nNext: $it" } ?: ""),
            spoken = BattlePass.status(game.store) + (next?.let { " Next reward: $it." } ?: ""), color = Gold,
        )
        Heading("📜 This Week's Quests")
        InfoText("+${BattlePass.questXP} Pass XP each. New quests every Monday.", color = Dim)
        for (q in week.quests) {
            val done = q.id in p.questsDone
            val have = minOf(q.target, p.quest[q.id] ?: 0)
            InfoText(if (done) "✓ ${q.text}. Done." else "• ${q.text}. $have of ${q.target}.", color = if (done) Gold else androidx.compose.ui.graphics.Color.Unspecified)
        }
        Heading("How to earn Pass XP")
        InfoText("Enemies 5, elites 15, bosses 60 · each new floor 10 · clearing a dungeon 150 · World Boss strike 10 · Weekly Ladder run 100 · Endless Descent floor 2 · Spire floor 5 · daily quest 50.")
        ActionButton("🎁 Every tier's reward", { showAll = true }, spoken = "Every tier's reward")
    }
}
