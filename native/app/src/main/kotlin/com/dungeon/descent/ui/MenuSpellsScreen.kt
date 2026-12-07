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
import com.dungeon.descent.core.Spells
import com.dungeon.descent.core.SystemDice

/** The menu's Arcane Shop and Spell Book (MenuSpellsScreen): your saved gold, a chosen hero. */
@Composable
fun MenuSpellsScreen(game: GameModel, back: () -> Unit, startWithBook: Boolean) {
    var book by remember { mutableStateOf(startWithBook) }
    var index by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    val dice = remember { SystemDice() }
    LaunchedEffect(Unit) {
        val ch = game.characters.firstOrNull()
        Speech.announce(if (book) "Spell Book. ${ch?.let { Spells.learned(it).size } ?: 0} spells learned."
            else "Arcane Shop. ${Spells.shop.size} items. You have ${game.gold} gold.", 0.6)
    }
    fun turns(id: String) = if (id in Spells.powerful) "Powerful, 6 turn cooldown" else "3 turn cooldown"

    Place(if (book) "📖 Spell Book" else "✨ Arcane Shop", back) {
        if (game.characters.isEmpty()) { InfoText("Create a character first."); return@Place }
        index = index.coerceAtMost(game.characters.size - 1)
        ChoiceGroup(game.characters.mapIndexed { i, c -> Choice("$i", "${c.name} — ${c.cls}") }, "$index") {
            index = it.toInt(); message = ""
            Speech.announce("${game.characters[index].name} selected.")
        }
        val ch = game.characters[index]
        val learned = Spells.learned(ch)
        if (message.isNotEmpty()) InfoText(message, color = Gold)
        if (!book) {
            InfoText("💰 ${game.gold} gold", color = Gold)
            InfoText(if (Spells.hasBook(ch)) "📖 Spell Book owned · ${Math.round(Spells.learnChance(ch.cls) * 100)}% learn chance as ${ch.cls}"
                else "No Spell Book — buy one to learn spells permanently", color = Dim)
            ActionButton("📖 View Spell Book", { book = true; message = ""; Speech.announce("Spell Book. ${learned.size} spells learned.") },
                spoken = "Open Spell Book, view your learned spells")
            for (item in Spells.shop) {
                val known = item.spellId?.let { it in learned } ?: false
                if (known) { InfoText("${item.icon} ${item.name}: known", color = Dim); continue }
                ActionButton("${item.icon} ${item.name} [${item.rarity.uppercase()}] ${item.cost}g", {
                    val copy = ch.copy(extra = ch.extra.toMutableMap())
                    val (res, got) = Spells.buy(item, copy, game.gold, null, dice)
                    message = when (res) {
                        Spells.Purchase.TOO_POOR -> "Not enough gold. Need ${item.cost} gold."
                        Spells.Purchase.ALREADY_HAVE_BOOK -> "You already have a Spell Book."
                        Spells.Purchase.ALREADY_KNOWN -> "You already know ${item.name}."
                        Spells.Purchase.BOOK -> "Spell Book acquired."
                        Spells.Purchase.LEARNED -> "${item.name} learned permanently! It is now in your spell book."
                        Spells.Purchase.FAILED_TO_LEARN -> "Failed to learn ${item.name}. The scroll dissolved."
                        Spells.Purchase.SCROLL -> "${item.name} added to your items. One time use in combat."
                    }
                    if (res !in setOf(Spells.Purchase.TOO_POOR, Spells.Purchase.ALREADY_HAVE_BOOK, Spells.Purchase.ALREADY_KNOWN)) {
                        game.wallet.spendGold(item.cost)
                        got?.let { game.globalInventory.add(it) }
                        game.updateCharacter(index) {
                            copy.extra["spellBook"]?.let { v -> it.extra["spellBook"] = v }
                            copy.extra["learnedSpells"]?.let { v -> it.extra["learnedSpells"] = v }
                        }
                        Sfx.play(R.raw.sfx_unlock)
                    }
                    Speech.announce(message)
                }, spoken = "${item.name}. ${item.rarity}. ${item.desc} Cost ${item.cost} gold." + if (game.gold < item.cost) " Cannot afford." else "")
            }
        } else {
            val n = learned.size
            InfoText(if (Spells.hasBook(ch)) "📖 ${ch.cls} · ${Math.round(Spells.learnChance(ch.cls) * 100)}% learn chance · $n spell${if (n == 1) "" else "s"} learned"
                else "${ch.cls} · No Spell Book owned · $n spell${if (n == 1) "" else "s"} learned", color = Dim)
            ActionButton("✨ Arcane Shop", { book = false; message = ""; Speech.announce("Arcane Shop. ${Spells.shop.size} items. You have ${game.gold} gold.") },
                spoken = "Open Arcane Shop")
            if (n == 0) InfoText("No spells learned yet. Visit the Arcane Shop to buy spell scrolls.")
            learned.forEachIndexed { i, id ->
                val s = Spells.entry(id) ?: return@forEachIndexed
                InfoText("${s.icon} ${s.name} [${s.rarity.uppercase()}]: ${s.desc} ${turns(id)}.",
                    spoken = "${s.name}. ${Spells.type(id).title}. ${s.desc} ${s.rarity}. ${turns(id)}. Position ${i + 1} of $n.")
                fun move(by: Int) {
                    val (ids, to) = Spells.move(learned, id, by) ?: return
                    game.updateCharacter(index) { Spells.setLearned(ids, it) }
                    tick++
                    Speech.announce("${s.name} moved ${if (by < 0) "up" else "down"}. Now position ${to + 1} of ${ids.size}.")
                }
                if (n > 1) ButtonRow("▲ Up" to { move(-1) }, "Move ${s.name} up", i > 0, "▼ Down" to { move(1) }, "Move ${s.name} down", i < n - 1)
            }
        }
    }
}
