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
import com.dungeon.descent.R
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.Enchantments
import com.dungeon.descent.core.Item
import com.dungeon.descent.core.SystemDice

/**
 * 12.4's Enchanter's Sanctum (SanctumView): Morwen enchants your saved gear,
 * the equipped weapon and armor and the stash. Gold, diamonds and Rubies
 * pay; an Enchanted Tome is free.
 */
@Composable
fun SanctumScreen(game: GameModel, back: () -> Unit) {
    // Where an item lives: "weapon", "armor" or a place in the stash ("3").
    var selected by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    val stash = game.globalInventory
    val weapon = stash.equippedWeapon
    val armor = stash.equippedArmor
    val bag = stash.items
    val tomes = bag.count { it.type == "enchanted-tome" }
    LaunchedEffect(Unit) {
        Speech.announce("The Enchanter's Sanctum. Morwen looks up from the candles. \"${GREETINGS.random()}\" " +
            "You have ${game.gold} gold, ${game.diamonds} diamonds and ${game.rubies} Rubies.", 0.6)
    }

    fun item(ref: String): Item? = when (ref) {
        "weapon" -> weapon
        "armor" -> armor
        else -> ref.toIntOrNull()?.let { bag.getOrNull(it) }
    }
    fun save(ref: String, it: Item, usedTome: Boolean = false) {
        val b = bag.toMutableList()
        when (ref) {
            "weapon" -> stash.saveEquipped(it, armor)
            "armor" -> stash.saveEquipped(weapon, it)
            else -> ref.toIntOrNull()?.let { i -> if (i in b.indices) b[i] = it }
        }
        if (usedTome) b.indexOfFirst { t -> t.type == "enchanted-tome" }.takeIf { t -> t >= 0 }?.let { t -> b.removeAt(t) }
        stash.save(b)
        tick++
    }
    fun say(out: Enchantments.Outcome) {
        message = out.message
        if (out.ok) Sfx.play(R.raw.sfx_unlock)
        Speech.announce(out.message)
    }

    val ref = selected
    val it = ref?.let(::item)
    if (it != null) BackHandler { selected = null; message = "" }

    Place("🔮 The Enchanter's Sanctum", back) {
        InfoText("Morwen, the Enchanter, works by candlelight. She has seen what corruption does to people.", color = Dim)
        InfoText("💰 ${game.gold}   💎 ${game.diamonds}   ♦️ ${game.rubies}" + if (tomes > 0) "   📕 $tomes" else "",
            spoken = "Gold ${game.gold}. Diamonds ${game.diamonds}. Rubies ${game.rubies}." + if (tomes > 0) " Enchanted Tomes $tomes." else "", color = Gold)
        if (message.isNotEmpty()) InfoText(message, color = Gold)
        if (ref == null || it == null) {
            Heading("Choose a weapon or armor")
            val gear = listOfNotNull(weapon?.let { "weapon" to it }, armor?.let { "armor" to it }) +
                bag.mapIndexedNotNull { i, b -> if (b.isWeapon || b.isArmor) "$i" to b else null }
            if (gear.isEmpty()) InfoText("You have no weapons or armor saved. Equip or keep gear from a run, or buy some from the Blacksmith, then come back.")
            for ((r, g) in gear) {
                val worn = if (r == "weapon") " (equipped weapon)" else if (r == "armor") " (equipped armor)" else ""
                val n = Enchantments.list(g).size
                val slots = Enchantments.slots(g)
                val desc = Enchantments.describe(g) ?: "No enchantments"
                ActionButton("${g.icon} ${g.name}$worn\n$desc\nSlots: $n of $slots", {
                    selected = r; message = ""
                    Speech.announce("${g.name}. $n of $slots enchantment slots used.")
                }, spoken = "${g.name}$worn. $desc. $n of $slots slots used.")
            }
        } else {
            val have = Enchantments.list(it)
            val full = have.size >= Enchantments.slots(it)
            ActionButton("← All gear", { selected = null; message = "" }, spoken = "Back to all your gear")
            Heading("${it.icon} ${it.name}")
            InfoText("Enchantment slots: ${have.size} of ${Enchantments.slots(it)}. Rarer items hold more.", color = Dim)
            if (have.isNotEmpty()) {
                Heading("On this item")
                for (id in have) {
                    val k = Enchantments.kind(id) ?: continue
                    InfoText("${k.icon} ${k.name}: ${k.desc}")
                    ActionButton("Remove ${k.name}", {
                        val out = Enchantments.remove(it, id, game.wallet)
                        if (out.ok) save(ref, it)
                        message = out.message
                        Speech.announce(out.message)
                    }, spoken = "Remove ${k.name} for ${Enchantments.removeCost} gold")
                }
            }
            if (tomes > 0 && !full) ActionButton("📕 Use an Enchanted Tome (a free, random enchantment)", {
                val out = Enchantments.useTome(it, game.wallet, SystemDice())
                if (out.ok) {
                    save(ref, it, usedTome = true)
                    game.achievements.increment("enchantmentsApplied")
                    game.achievements.check()
                }
                say(out)
            }, spoken = "Use an Enchanted Tome on ${it.name} for a free, random enchantment. You have $tomes.")
            Heading(if (full) "No free slot. Remove an enchantment to add another." else "Enchantments you can add")
            if (!full) for (k in Enchantments.available(it)) {
                ActionButton("${k.icon} ${k.name} · ${k.price}\n${k.desc}", {
                    val out = Enchantments.enchant(it, k.id, game.wallet)
                    if (out.ok) {
                        save(ref, it)
                        game.achievements.increment("enchantmentsApplied")
                        if (Enchantments.list(it).size >= 3) game.achievements.setGlobalMax("enchantmentsOnOneItem", 3.0)
                        game.achievements.check()
                    }
                    say(out)
                }, spoken = "${k.name}. ${k.desc} Costs ${k.price}. Press to enchant ${it.name}.")
            }
        }
    }
}

private val GREETINGS = listOf(
    "Fire remembers being a star. Be gentle with it.",
    "Every blade wants to be more than metal. Let's see what yours wants.",
    "Corruption is a gift that keeps asking for payment. Choose carefully.",
    "Bring me something worth enchanting, and I'll make it worth fearing.",
)
