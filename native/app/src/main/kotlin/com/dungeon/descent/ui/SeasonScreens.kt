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
import com.dungeon.descent.core.Advent
import com.dungeon.descent.core.Events
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** An hour of the day in UTC as this phone's clock shows it ("7:00 PM"): shared times stay in UTC. */
fun utcHour(hour: Int, minute: Int = 0): String =
    ZonedDateTime.now(ZoneOffset.UTC).withHour(hour).withMinute(minute).withSecond(0)
        .withZoneSameInstant(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()))

/** Seasonal Events (EventsView): every event, the one running now marked. */
@Composable
fun EventsScreen(back: () -> Unit) {
    val active = Events.active()
    LaunchedEffect(Unit) {
        Speech.announce("Seasonal Events. " + (Events.current()?.label?.let { "$it is active now." } ?: "No event is active right now."), 0.6)
    }
    fun dates(e: Events.ListEntry): String = when (e.id) {
        "eclipse" -> "Active: one evening a month, ${utcHour(18)} to ${utcHour(22)}, your time"
        "easter" -> {
            val start = Events.easter(LocalDate.now().year)
            val f = DateTimeFormatter.ofPattern("MMMM d", Locale.US)
            "Active: ${start.format(f)} — ${start.plusDays(2).format(f)}"
        }
        else -> e.dates
    }
    Place("🎃 Seasonal Events", back) {
        InfoText("Special events change the dungeon. Active events apply automatically when you play.", color = Dim)
        for (e in Events.list.sortedByDescending { it.id == active }) {
            val on = e.id == active
            val days = if (on) Events.daysLeft(e.id) else Events.daysUntil(e.id)
            Block {
                Heading(e.title)
                InfoText(
                    (if (on) "✦ ACTIVE NOW. $days days remaining.\n" else "Next occurrence in $days days.\n") +
                        "${e.desc}\nBonuses: ${e.bonuses}\n${dates(e)}",
                    color = if (on) Gold else androidx.compose.ui.graphics.Color.Unspecified,
                )
            }
        }
    }
}

/** The seasonal shop (SeasonalShopView): spend the event's currency. */
@Composable
fun SeasonalShopScreen(game: GameModel, back: () -> Unit) {
    val cur = Events.current()?.currency
    var coins by remember { mutableIntStateOf(cur?.let { Events.currency(it.key, game.store) } ?: 0) }
    var message by remember { mutableStateOf("") }
    var bought by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(Unit) {
        Speech.announce(if (cur == null) "No seasonal shop available right now."
            else "${cur.shop}. You have $coins ${cur.name}. ${Events.shop(cur.key).size} items available.", 0.6)
    }
    if (cur == null) {
        Place("Seasonal Shop", back) { InfoText("No seasonal shop available right now.") }
        return
    }
    Place(cur.shop, back) {
        InfoText("${cur.icon} $coins ${cur.name}", spoken = "You have $coins ${cur.name}.", color = Gold)
        if (message.isNotEmpty()) InfoText(message, color = Gold)
        for (item in Events.shop(cur.key)) {
            val done = item.id in bought
            val afford = coins >= item.cost
            ActionButton("${item.icon} ${if (done) "✅ Purchased!" else item.name} · ${item.cost}${cur.icon}\n${item.desc}", {
                val msg = Events.buy(item, cur.key, game.store, game.wallet)
                if (msg == null) Speech.announce("Not enough ${cur.name}.")
                else {
                    Sfx.play(R.raw.sfx_unlock)
                    bought = bought + item.id
                    coins = Events.currency(cur.key, game.store)
                    message = msg
                    Speech.announce(msg)
                }
            }, spoken = "${item.name}. ${item.desc}. Cost: ${item.cost} ${cur.name}" + if (afford) "" else ". Cannot afford.", enabled = !done)
        }
        InfoText("Earn ${cur.name} by defeating enemies during the event: 30% of kills drop one.", color = Dim)
    }
}

/** 12.3's Advent Calendar (AdventView): 25 doors, one a day in December. */
@Composable
fun AdventScreen(game: GameModel, back: () -> Unit) {
    var opened by remember { mutableStateOf(Advent.opened(game.store)) }
    var last by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val ready = Advent.ready(game.store)
        Speech.announce("Advent Calendar. " + if (ready > 0) "$ready door${if (ready == 1) "" else "s"} ready to open." else "No doors ready right now.", 0.6)
    }
    Place("🎄 Advent Calendar", back) {
        InfoText("A door opens every day from December 1 to 25. Missed one? Open it any time until December 31.", color = Dim)
        last?.let { InfoText(it, color = Gold) }
        for (p in Advent.days) {
            val isOpen = p.day in opened
            val can = Advent.canOpen(p.day, game.store)
            ActionButton("${if (isOpen) p.icon else if (can) "🎁" else "🔒"} Door ${p.day}" + if (isOpen) ": ${Advent.text(p)}" else "", {
                when (val r = Advent.open(p.day, game.store, game.wallet)) {
                    is Advent.Result.Opened -> {
                        Sfx.play(R.raw.sfx_unlock)
                        last = r.text
                        opened = Advent.opened(game.store)
                        Speech.announce(r.text)
                    }
                    is Advent.Result.Already -> Speech.announce(r.text)
                    is Advent.Result.Locked -> Speech.announce(r.text)
                }
            }, spoken = "Door ${p.day}" + (if (isOpen) ", opened: ${Advent.text(p)}" else if (can) ", ready to open" else ", opens December ${p.day}") +
                (if (p.day == 25) ". The Christmas door." else ""), primary = can && !isOpen)
        }
    }
}
