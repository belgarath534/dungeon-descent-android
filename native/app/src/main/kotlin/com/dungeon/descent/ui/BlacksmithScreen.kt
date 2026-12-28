package com.dungeon.descent.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dungeon.descent.BlacksmithModel
import com.dungeon.descent.Speech
import com.dungeon.descent.core.Blacksmith
import com.dungeon.descent.core.GameStore
import com.dungeon.descent.core.Guns
import com.dungeon.descent.core.Inventory
import com.dungeon.descent.core.Item
import com.dungeon.descent.core.Mountainbreaker
import com.dungeon.descent.core.Rarity
import com.dungeon.descent.core.Wallet
import com.dungeon.descent.core.WeaponGrowth
import kotlin.math.roundToInt

private val tabs = listOf(
    Choice("upgrade", "⬆ Upgrade", "Upgrade your equipped gear"),
    Choice("shop", "⚔ Weapons", "Buy weapons"),
    Choice("armor", "🛡 Armor", "Buy armor"),
    Choice("sell", "💰 Sell", "Sell items"),
    Choice("inv", "🎒 Inventory", "Equip gear"),
    Choice("reforge", "✨ Reforge", "Change weapon rarity"),
    Choice("guns", "🔫 Guns", "Buy guns with diamonds"),
)

private val tabSaid = mapOf(
    "upgrade" to "Upgrade tab. Upgrade your equipped gear.", "shop" to "Buy Weapons tab.",
    "armor" to "Armor tab. Buy armor to increase defense.", "sell" to "Sell tab. Sell items from your inventory for gold.",
    "inv" to "Inventory tab. View your items and equip gear.", "reforge" to "Reforge tab. Spend gold to reroll your weapon rarity.",
    "guns" to "Guns tab.",
)

/** The Blacksmith (BlacksmithView.swift): one page, a radio group of tabs, every row a labelled button. */
@Composable
fun BlacksmithScreen(model: BlacksmithModel, close: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = model.version
    val f = model.forge
    val isSmith = f.prof == "Blacksmith"
    var tab by remember { mutableStateOf("upgrade") }
    var guide by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (guide) {
            ActionButton("← Back to Reforge", { guide = false }, spoken = "Close rarity guide")
            RarityGuide()
            return@Column
        }
        ActionButton(if (model.fromMenu) "← Back to Menu" else "← Back to Dungeon", close,
            spoken = if (model.fromMenu) "Close blacksmith and return to main menu" else "Close blacksmith")
        Heading("⚒ Blacksmith", big = true)
        InfoText("💰 Gold: ${f.gold}g", color = Gold)
        ChoiceGroup(tabs, tab) {
            tab = it
            model.message = ""
            Speech.announce(tabSaid[it] ?: "")
        }
        when (tab) {
            "upgrade" -> Upgrade(model)
            "shop" -> Weapons(model, isSmith)
            "armor" -> Armor(model)
            "sell" -> Sell(model)
            "inv" -> Bag(model)
            "reforge" -> Reforge(model) { guide = true; Speech.announce("Rarity Effects Guide.") }
            else -> GunWorkshop(craft = false, model.game.store, model.game.wallet, model::said)
        }
        if (model.message.isNotEmpty()) InfoText(model.message, color = Gold)
    }
}

@Composable
private fun Upgrade(model: BlacksmithModel) {
    val f = model.forge
    f.weapon?.let { GearCard(model, it, Blacksmith.Slot.weapon) }
        ?: InfoText("No weapon equipped. Buy a weapon from the Weapons tab and equip it from your inventory.", color = Dim)
    f.armor?.let { GearCard(model, it, Blacksmith.Slot.armor) }
        ?: InfoText("No armor equipped. Equip armor from your inventory first.", color = Dim)
    f.weapon?.let { w ->
        val d = Blacksmith.durability(w)
        if (d >= Blacksmith.maxDurability) InfoText("✅ Weapon durability: Perfect (100/100)")
        else {
            InfoText("⚠ Durability: ${Blacksmith.durabilityLabel(d)} ($d/100)", color = Danger)
            val cost = Blacksmith.repairCost(w)
            ActionButton("🔧 Repair — ${cost}g", model::repair, spoken = "Repair weapon for $cost gold")
        }
    }
}

@Composable
private fun GearCard(model: BlacksmithModel, item: Item, slot: Blacksmith.Slot) {
    val f = model.forge
    val lvl = item.level ?: 1
    val cost = Blacksmith.upgradeCost(lvl, f.prof, model.game.store)
    val enchanter = Blacksmith.hasEnchanter(f)
    val can = f.gold >= cost || enchanter
    val stat = if (slot == Blacksmith.Slot.weapon) "ATK ${item.weaponAttack.first}-${item.weaponAttack.last}" else "DEF +${item.armorDefense}"
    Heading("${item.icon} ${item.name} — Level $lvl")
    InfoText("${item.desc} $stat")
    if (slot == Blacksmith.Slot.weapon && lvl >= WeaponGrowth.freeLevels) {
        InfoText("Past level 10 every upgrade costs more, and enemies grow with your weapon: ${WeaponGrowth.percent(lvl + 1)}% tougher at level ${lvl + 1}.", color = Dim)
    }
    val what = if (slot == Blacksmith.Slot.weapon) "weapon" else "armor"
    ActionButton(if (enchanter) "🪄 Free upgrade (Enchanter)" else "⬆ Upgrade to Level ${lvl + 1} — ${cost}g", { model.upgrade(slot) },
        spoken = "Upgrade $what to level ${lvl + 1} for " + (if (enchanter) "free with the Enchanter" else "$cost gold") +
            if (!can) ". Not enough gold." else "",
        enabled = can)
}

@Composable
private fun Weapons(model: BlacksmithModel, isSmith: Boolean) {
    val f = model.forge
    val store = model.game.store
    val d = Blacksmith.discount(store)
    val pct = (d.pct * 100).roundToInt()
    val label = when {
        d.pct > 0 && isSmith -> " (10% Blacksmith + $pct% ${d.source} discount!)"
        isSmith -> " (10% Blacksmith discount)"
        d.pct > 0 -> " ($pct% ${d.source} discount!)"
        else -> ""
    }
    InfoText("💰 ${f.gold} gold available$label", color = Gold)
    for (w in Blacksmith.weapons) {
        val free = (w.cost ?: 0) == 0
        val claimed = free && Blacksmith.starterClaimed(store)
        val cost = Blacksmith.price(w, f, store)
        val atk = "${w.weaponAttack.first} to ${w.weaponAttack.last} attack"
        when {
            claimed -> InfoText("${w.icon} ${w.name}: claimed", color = Dim)
            free -> ActionButton("${w.icon} ${w.name} — Claim free", { model.buyWeapon(w) }, spoken = "Claim free ${w.name}. $atk. ${w.desc}")
            else -> ActionButton("${w.icon} ${w.name} (${w.weaponAttack.first}-${w.weaponAttack.last} atk) — ${cost}g", { model.buyWeapon(w) },
                spoken = "Buy ${w.name} for $cost gold. $atk. ${w.desc}" + if (f.gold < cost) " Not enough gold." else "")
        }
    }
    // 12.2: the Mine's legendary warhammer.
    Heading("🔨 The Mountainbreaker")
    InfoText(Mountainbreaker.weapon.desc, color = Dim)
    val have = Mountainbreaker.shards(store)
    val need = Mountainbreaker.shardsNeeded
    val forged = Mountainbreaker.forged(store)
    InfoText(if (forged) "Forged. There is only one." else "🔶 Heartstone Shards: $have of $need")
    val name = Mountainbreaker.weapon.name
    val carried = f.bag.any { it.name == name } || f.weapon?.name == name
    if (Mountainbreaker.isLost(store, carried)) {
        InfoText("Your Mountainbreaker isn't in your items.", color = Danger)
        ActionButton("Recover the Mountainbreaker", model::recoverMountainbreaker,
            spoken = "Recover the Mountainbreaker. It's missing from your items; the Blacksmith gives it back.")
    }
    if (!forged) {
        ActionButton("Forge the Mountainbreaker", model::forgeMountainbreaker,
            spoken = if (have >= need) "Forge the Mountainbreaker from $need Heartstone Shards"
                else "Forge the Mountainbreaker. You have $have of $need Heartstone Shards. Mine bosses from depth 100 drop them.",
            enabled = have >= need)
    }
}

@Composable
private fun Armor(model: BlacksmithModel) {
    val f = model.forge
    InfoText("Buy Armor — ${f.gold}g available", color = Dim)
    for (a in Blacksmith.armors) {
        val cost = a.cost ?: 0
        if (Blacksmith.owns(a, f)) InfoText("${a.icon} ${a.name}: owned", color = Dim)
        else ActionButton("${a.icon} ${a.name} — ${cost}g", { model.buyArmor(a) },
            spoken = "Buy ${a.name} for $cost gold. ${a.desc}" + if (f.gold < cost) " Not enough gold." else "")
    }
}

/** 12.2: the same item once, with how many you have; selling sells one. */
private fun stacks(bag: List<Item>): List<Triple<Int, Item, Int>> {
    val seen = LinkedHashMap<String, Triple<Int, Item, Int>>()
    bag.forEachIndexed { i, it ->
        val key = "${it.name}|${it.level}|${it.type}"
        seen[key] = seen[key]?.let { s -> Triple(s.first, s.second, s.third + 1) } ?: Triple(i, it, 1)
    }
    return seen.values.toList()
}

@Composable
private fun Sell(model: BlacksmithModel) {
    val bag = model.forge.bag
    if (bag.isEmpty()) { InfoText("Inventory empty. Find items in dungeons or buy from the shop.", color = Dim); return }
    InfoText("${bag.size} items — tap to sell", color = Dim)
    for ((index, item, count) in stacks(bag)) {
        val price = Inventory.sellPrice(item)
        val lv = if ((item.level ?: 1) > 1) " Lv${item.level}" else ""
        ActionButton("${item.icon} ${item.name}$lv${if (count > 1) " ×$count" else ""} — 💰 ${price}g", { model.sell(index) },
            spoken = (if (count > 1) "Sell one ${item.name} for $price gold. You have $count" else "Sell ${item.name} for $price gold") +
                (item.statSpoken?.let { ", $it" } ?: ""))
    }
}

@Composable
private fun Bag(model: BlacksmithModel) {
    val f = model.forge
    Heading("Equipped")
    for (slot in Blacksmith.Slot.entries) {
        val item = if (slot == Blacksmith.Slot.weapon) f.weapon else f.armor
        if (item != null) ActionButton("${item.icon} ${item.name} — Unequip", { model.unequip(slot) },
            spoken = "Unequip ${item.name}" + (item.statSpoken?.let { ", $it" } ?: ""))
        else InfoText("No ${slot.name} equipped", color = Dim)
    }
    // 12.8 (The Big Guy): only weapons and armor here, weapons first.
    val gear = f.bag.withIndex().filter { it.value.isWeapon || it.value.isArmor }.sortedBy { if (it.value.isWeapon) 0 else 1 }
    val others = f.bag.size - gear.size
    Heading("Weapons and Armor (${gear.size})")
    if (gear.isEmpty()) InfoText("No spare weapons or armor. Buy them from the other tabs.", color = Dim)
    for ((i, item) in gear) {
        val lv = if ((item.level ?: 1) > 1) " Level ${item.level}" else ""
        ActionButton("${item.icon} ${item.name}$lv — Equip", { model.equip(i) },
            spoken = "Equip ${item.name}$lv" + (item.statSpoken?.let { ", $it" } ?: "") + ". ${item.desc}")
    }
    if (others > 0) InfoText("$others other item${if (others == 1) "" else "s"} (potions, scrolls and more) ${if (others == 1) "is" else "are"} in your inventory, and in the Sell tab.", color = Dim)
}

@Composable
private fun Reforge(model: BlacksmithModel, openGuide: () -> Unit) {
    Heading("✨ Reforge")
    InfoText("Spend gold to reroll your equipped weapon's rarity. Higher rarities have better stats and special effects. Results are random.", color = Dim)
    ActionButton("📖 View All Rarity Effects", openGuide, spoken = "View every rarity effect for weapons and armor")
    val w = model.forge.weapon
    if (w == null) { InfoText("No weapon equipped. Equip a weapon from the Inventory tab first.", color = Dim); return }
    val tier = Rarity.tiers[Blacksmith.rarityIndex(w)]
    InfoText("${w.icon} ${w.name}", color = Gold)
    InfoText("Current rarity: ${tier.symbol} ${tier.label}")
    val cost = Blacksmith.reforgeCost(w)
    ActionButton("🎲 Reforge — ${cost}g (Random rarity)", model::reforge, spoken = "Reforge weapon for $cost gold — random new rarity")
    Blacksmith.rarityUpCost(w)?.let { up ->
        val next = Rarity.tiers[Blacksmith.rarityIndex(w) + 1]
        ActionButton("⬆ Upgrade to ${next.label} — ${up}g", model::raiseRarity, spoken = "Upgrade to ${next.label} for $up gold")
    }
    // 12.8 (Pinkalicious): armor goes up a rarity too.
    Heading("🛡 Armor")
    val a = model.forge.armor
    if (a == null) { InfoText("No armor equipped. Equip armor from the Inventory tab first.", color = Dim); return }
    val at = Rarity.tiers[Blacksmith.rarityIndex(a)]
    InfoText("${a.icon} ${a.name}, defense plus ${a.armorDefense}. Current rarity: ${at.symbol} ${at.label}")
    val aup = Blacksmith.rarityUpCost(a)
    if (aup == null) InfoText("Your armor is Mythic, the highest rarity.", color = Dim)
    else {
        val next = Rarity.tiers[Blacksmith.rarityIndex(a) + 1]
        ActionButton("⬆ Upgrade Armor to ${next.label} — ${aup}g", model::raiseArmorRarity, spoken = "Upgrade your armor to ${next.label} for $aup gold")
    }
}

@Composable
private fun RarityGuide() {
    Heading("📖 Rarity Effects", big = true)
    InfoText("Every special effect a weapon or armor piece can roll, by tier. Reforging rerolls both the tier and, at Uncommon or above, a random effect from that tier.")
    for (t in Rarity.tiers.drop(1)) {
        Heading("${t.symbol} ${t.label}")
        for (e in Rarity.effects(t, true)) InfoText("⚔ ${e.name} — ${e.desc}", spoken = "Weapon: ${e.name}. ${e.desc}")
        for (e in Rarity.effects(t, false)) InfoText("🛡 ${e.name} — ${e.desc}", spoken = "Armor: ${e.name}. ${e.desc}")
    }
}

/**
 * The Gun Workshop (Home: craft from parts) and the Blacksmith's gun shop
 * (buy with diamonds); both list your guns to equip (GunWorkshop in GunViews.swift).
 */
@Composable
fun GunWorkshop(craft: Boolean, store: GameStore, wallet: Wallet, say: (String) -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val t = tick
    var selling by remember { mutableStateOf<com.dungeon.descent.core.Gun?>(null) }
    val parts = Guns.partCounts(store)
    val owned = Guns.owned(store)
    val equipped = Guns.equipped(store)
    fun act(msg: String) { tick++; say(msg) }
    selling?.let { g ->
        androidx.compose.material3.AlertDialog(onDismissRequest = { selling = null },
            title = { androidx.compose.material3.Text("Sell the ${g.name}?") },
            text = { androidx.compose.material3.Text("You get ${Guns.sellPrice(g)} diamonds, half its price. Any rarity upgrades on it are lost.") },
            confirmButton = { androidx.compose.material3.TextButton({ selling = null; act(Guns.sell(g.id, wallet, store)) }) { androidx.compose.material3.Text("Sell") } },
            dismissButton = { androidx.compose.material3.TextButton({ selling = null }) { androidx.compose.material3.Text("Cancel") } })
    }
    Heading(if (craft) "🔫 Gun Workshop" else "🔫 Gun Shop")
    InfoText("💎 Diamonds: ${wallet.diamonds}")
    if (craft) {
        if (Guns.parts.all { (parts[it.id] ?: 0) == 0 }) InfoText("No parts yet. Defeat enemies in dungeons (8% drop chance) or dig in the Mine to find gun parts.", color = Dim)
        else InfoText(Guns.parts.joinToString("   ") { "${it.icon} ${it.name}: ${parts[it.id] ?: 0}" },
            spoken = "Parts: " + Guns.parts.joinToString(", ") { "${it.name} ${parts[it.id] ?: 0}" })
    }
    Heading("Your guns")
    if (owned.isEmpty()) InfoText("No guns yet. Craft them at Home or buy them from the Blacksmith.", color = Dim)
    for (id in owned) {
        val base = Guns.gun(id) ?: continue
        val g = Guns.atRarity(base, store)
        val on = equipped?.id == id
        ActionButton("${g.icon} ${g.name}${if (on) " ✓ — Unequip" else " — Equip"}", {
            Guns.equip(if (on) null else id, store)
            act(if (on) "${g.name} unequipped." else "${g.name} equipped. A gun button will appear in combat.")
        }, spoken = if (on) "Unequip ${g.name}" else "Equip ${g.name}. ${g.damage.first} to ${g.damage.last} damage, ${g.shots} shot${if (g.shots == 1) "" else "s"}, ${g.cooldown} second reload")
        // 12.8 (Pinkalicious): rarity upgrades for diamonds, and selling back.
        val up = Guns.rarityUpCost(base, store)
        if (up != null) {
            val next = com.dungeon.descent.core.Rarity.tiers[Guns.rarity(id, store) + 1]
            ActionButton("⬆ ${next.label} — 💎$up", { act(Guns.raiseRarity(id, wallet, store)) },
                spoken = "Upgrade ${g.name} to ${next.label} for $up diamonds. More damage.", enabled = wallet.diamonds >= up)
        } else InfoText("🔴 Mythic, the highest rarity.", color = Dim)
        if (!on) ActionButton("Sell — 💎${Guns.sellPrice(base)}", { selling = base }, spoken = "Sell ${g.name} for ${Guns.sellPrice(base)} diamonds")
    }
    Heading(if (craft) "Craft" else "Buy more guns")
    for (g in Guns.all.filter { it.id !in owned }) {
        InfoText("${g.icon} ${g.name}: ${g.desc} Damage ${g.damage.first}-${g.damage.last}, shots ${g.shots}, reload ${g.cooldown}s.",
            spoken = "${g.name}. ${g.desc} ${g.damage.first} to ${g.damage.last} damage, ${g.shots} shots, ${g.cooldown} second reload.")
        if (craft) {
            val need = g.partCounts.entries.sortedBy { it.key }
            val can = Guns.canCraft(g, store)
            ActionButton(if (can) "⚙️ Craft ${g.name}" else "Need more parts", { act(Guns.craft(g.id, store)) },
                spoken = if (can) "Craft ${g.name}" else "Need more parts to craft ${g.name}. " +
                    need.joinToString(". ") { "${Guns.part(it.key)?.name ?: it.key}: have ${parts[it.key] ?: 0}, need ${it.value}" },
                enabled = can)
        } else {
            val can = wallet.diamonds >= g.diamondCost
            ActionButton(if (can) "💎 Buy — ${g.diamondCost} diamonds" else "💎 ${g.diamondCost} diamonds (need more)", { act(Guns.buy(g.id, wallet, store)) },
                spoken = "${g.name}. Costs ${g.diamondCost} diamonds. " + if (can) "Press to buy." else "Cannot afford.", enabled = can)
        }
    }
    if (!craft && owned.isEmpty()) InfoText("Earn diamonds by defeating dungeon bosses or digging in the Mine, or craft guns at Home from gun parts.", color = Dim)
}
