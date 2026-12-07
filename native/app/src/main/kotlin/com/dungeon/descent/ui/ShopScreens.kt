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
import com.dungeon.descent.core.CoinShop
import com.dungeon.descent.core.DailyDeals

/** The Mystery Coin Shop (CoinShopView.swift): daily deals, permanent upgrades and mastery ranks. */
@Composable
fun CoinShopScreen(game: GameModel, back: () -> Unit) {
    val store = game.store
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    var section by remember { mutableStateOf("deals") }
    var message by remember { mutableStateOf("") }
    val coins = CoinShop.coins(store)
    val owned = CoinShop.owned(store)
    LaunchedEffect(Unit) {
        val available = CoinShop.upgrades.count { it.id !in owned }
        Speech.announce("Mystery Coin Shop. You have $coins coins. $available upgrades available. " +
            "Sections: Daily Deals, Dungeon Runs, Endless and Mastery. Showing Daily Deals.", 0.6)
    }
    fun done(msg: String, ok: Boolean) {
        if (ok) Sfx.play(R.raw.sfx_unlock)
        message = msg
        tick++
        Speech.announce(msg)
    }
    Place("🪙 Mystery Coin Shop", back) {
        InfoText("$coins Mystery Coin${if (coins != 1) "s" else ""}. Earned by completing daily raids. Permanent upgrades apply to all future runs.",
            spoken = "Your Mystery Coins: $coins.", color = Gold)
        ChoiceGroup(listOf(Choice("deals", "Daily Deals", "Three new deals every day at midnight"),
            Choice("dungeon", "Dungeon Runs", "Permanent upgrades for every dungeon run"),
            Choice("endless", "Endless", "Permanent upgrades for Endless Descent"),
            Choice("mastery", "Mastery", "Ranks that never run out")), section) { section = it }
        if (message.isNotEmpty()) InfoText(message, color = Gold)
        when (section) {
            "deals" -> {
                Heading("🌅 Today's Deals")
                val bought = DailyDeals.bought(store)
                for (d in DailyDeals.today(DailyDeals.Shop.coins)) {
                    val have = d.id in bought
                    val can = coins >= d.cost
                    ActionButton((if (have) "✓ " else "") + "${d.icon} ${d.name} · ${d.cost} 🪙", {
                        val (msg, ok) = DailyDeals.buy(d, DailyDeals.Shop.coins, store, game.wallet)
                        done(msg, ok)
                    }, spoken = "${d.name}. ${d.desc} " + if (have) "Bought today." else "Costs ${d.cost} Mystery Coins." + if (can) "" else " Not enough.",
                        enabled = !have && can)
                    InfoText(d.desc, color = Dim)
                }
                val waiting = DailyDeals.pending(DailyDeals.Shop.coins, store)
                if (waiting.isNotEmpty()) InfoText("Waiting for your next run: " +
                    waiting.mapNotNull { id -> DailyDeals.pool(DailyDeals.Shop.coins).firstOrNull { it.id == id }?.name }.joinToString(", ") + ".")
            }
            "dungeon", "endless" -> {
                Heading(if (section == "dungeon") "⚔️ Dungeon Runs" else "⬇ Endless Descent")
                for (u in CoinShop.upgrades.filter { CoinShop.isEndless(it) == (section == "endless") }) {
                    val have = u.id in owned
                    val can = coins >= u.cost
                    ActionButton(if (have) "✦ ${u.icon} ${u.name} · Owned" else "${u.icon} ${u.name} · ${u.cost} 🪙", {
                        if (CoinShop.buy(u, store)) done("${u.name} purchased! ${u.desc}", true) else done("Not enough Mystery Coins.", false)
                    }, spoken = "${u.name}. ${u.desc}" + if (have) " Already purchased." else
                        " Cost: ${u.cost} coin${if (u.cost != 1) "s" else ""}." + if (can) "" else " Not enough coins.",
                        enabled = !have && can)
                    InfoText(u.desc, color = Dim)
                }
            }
            else -> {
                Heading("Mastery")
                InfoText("Each rank costs a little more than the last.", color = Dim)
                val ranks = CoinShop.ranks(store)
                for (m in CoinShop.masteries) {
                    val r = ranks[m.id] ?: 0
                    val cost = CoinShop.rankCost(r)
                    val can = coins >= cost
                    ActionButton("${m.icon} ${m.name}, rank $r · $cost 🪙", {
                        if (CoinShop.buyRank(m, store)) done("${m.name} rank ${r + 1}! ${m.perRank} more on every run.", true)
                        else done("Not enough Mystery Coins.", false)
                    }, spoken = "${m.name}, rank $r. ${m.perRank} a rank on every run. Next rank costs $cost coins." + if (can) "" else " Not enough coins.",
                        enabled = can)
                }
            }
        }
    }
}
