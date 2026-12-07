package com.dungeon.descent.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dungeon.descent.RunModel
import com.dungeon.descent.Speech
import com.dungeon.descent.core.Alchemy
import com.dungeon.descent.core.ElixirVendor
import com.dungeon.descent.core.Events
import com.dungeon.descent.core.Home
import com.dungeon.descent.core.Skills
import com.dungeon.descent.core.WeaponForge
import com.dungeon.descent.core.forgeEffect

private val homeTabs = listOf(
    Choice("home", "🏠 Home", "Bed, safe and skill upgrades"),
    Choice("minions", "👾 Minions", "The enemies you captured"),
    Choice("forge", "🔨 Forge", "Weapons from materials"),
    Choice("alchemy", "⚗️ Alchemy", "Potions from ingredients"),
    Choice("elixirs", "🏪 Vendor", "The Elixir Vendor"),
    Choice("gunshop", "🔫 Guns", "The Gun Workshop"),
)

/** Home during a run (HomeOverlay.swift): one page, a radio group of tabs, every row a labelled button. */
@Composable
fun HomeScreen(model: RunModel) {
    @Suppress("UNUSED_VARIABLE") val v = model.version
    var tab by remember { mutableStateOf("home") }
    var refresh by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val rf = refresh
    var msg by remember { mutableStateOf("") }
    fun done(m: String) { msg = m; refresh++ }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        model.dream?.let { d ->
            Heading(when (d.type) { "buff" -> "✦ Dream — Buff"; "lore" -> "✦ Dream — Lore"; else -> "✦ Dream — Dark" })
            Heading("${d.icon} ${d.title}", big = true)
            InfoText(d.story)
            InfoText(d.buff, color = if (d.type == "dark") Danger else Gold)
            ActionButton("Wake up", { model.dream = null; refresh++ }, spoken = "Wake up and close the dream", primary = true)
            return@Column
        }
        ActionButton("✕ Back", model::closeHome, spoken = "Close home and return to dungeon")
        Heading("🏠 Your Home", big = true)
        ChoiceGroup(homeTabs, tab) { tab = it; msg = ""; Speech.announce(homeTabs.first { c -> c.id == it }.detail + ".") }
        when (tab) {
            "home" -> HomeTab(model, ::done)
            "minions" -> MinionsTab(model, ::done)
            "forge" -> ForgeTab(model, ::done)
            "alchemy" -> AlchemyTab(model, ::done)
            "elixirs" -> VendorTab(model, ::done)
            else -> GunWorkshop(craft = true, model.game.store, model.game.wallet) { m -> done(m); Speech.announce(m) }
        }
        if (msg.isNotEmpty()) InfoText(msg, color = Gold)
    }
}

@Composable
private fun HomeTab(model: RunModel, done: (String) -> Unit) {
    val store = model.game.store
    val wallet = model.game.wallet
    if (!Home.owned(store)) {
        Heading("Claim Your Home")
        InfoText("A small dwelling on the edge of the dungeon. A fire. A bed. A safe. Yours for 500 gold.")
        ActionButton("🏠 Buy Home — 500g", { done(model.buyHome()) }, spoken = "Buy your home for 500 gold", primary = true)
        return
    }
    if (Events.active() == "july4") {
        Heading("🎆 Fireworks Corner")
        InfoText("Launch fireworks into the night sky and earn bonus XP. Recharges every 8 seconds.", color = Dim)
        ActionButton("🎆 Launch Fireworks!", { done(model.launchFireworks()) }, spoken = "Launch fireworks for XP")
    }
    Heading("🛏 Bed")
    if (!Home.hasBed(store)) {
        InfoText("You need a bed to sleep. Buy one for 75 gold.", color = Dim)
        ActionButton("🛏 Buy Bed — 75g", { done(model.buyBed()) }, spoken = "Buy a bed for 75 gold")
    } else {
        val left = Home.roomsBeforeSleep(model.run, store)
        InfoText(if (left == 0) "The bed is ready. Sleep to fully restore HP and SP." else "Explore $left more rooms before resting again.", color = Dim)
        ActionButton("😴 Sleep — Restore HP & SP", { model.sleep(); done("") }, spoken = "Sleep to restore HP and SP" +
            if (left > 0) ". Explore $left more rooms first." else "", enabled = left == 0)
    }

    Heading("🏦 The Safe")
    InfoText("Stored: ${Home.safe(store)}g · On hand: ${wallet.gold}g")
    var draft by remember { mutableStateOf("") }
    OutlinedTextField(draft, { draft = it.filter(Char::isDigit).take(9) }, label = { Text("Gold amount") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
    ButtonPair("Deposit", {
        val m = model.deposit(draft.toIntOrNull() ?: 0)
        if (m.startsWith("Deposited")) draft = "" else Speech.announce(m)
        done(m)
    }, "Withdraw", {
        val m = model.withdraw(draft.toIntOrNull() ?: 0)
        if (m.startsWith("Withdrew")) draft = "" else Speech.announce(m)
        done(m)
    })

    Heading("⬆️ Skill Upgrade")
    InfoText("Upgrade a skill up to level 5. Each level above 1 adds 10% to that skill's damage.", color = Dim)
    val cls = model.run.cls
    val list = Skills.all(cls).take(8)
    val levels = Home.skillLevels(store)
    val cooldown = Home.skillCooldownLeft(store)
    if (list.isEmpty()) InfoText("No upgradeable skills found.", color = Dim)
    for (s in list) {
        val level = levels[Home.skillKey(cls, s.name)] ?: 1
        val maxed = level >= Home.maxSkillLevel
        val cost = level * 80
        val can = !maxed && cooldown == 0 && wallet.gold >= cost
        ActionButton("${s.icon} ${s.name} — Lv $level/${Home.maxSkillLevel}" + if (maxed) " (maxed)" else " — ${cost}g ↑",
            { done(model.upgradeSkill(s.name)) },
            spoken = "${s.name} level $level. " + when {
                maxed -> "Maxed."
                cooldown > 0 -> "Upgrade for $cost gold after the cooldown."
                wallet.gold < cost -> "Upgrade for $cost gold. Not enough gold."
                else -> "Upgrade for $cost gold."
            }, enabled = can)
    }
    if (cooldown > 0) InfoText("⏳ Cooldown — ${(cooldown + 59) / 60} min remaining.", color = Dim)
    val orbs = Home.skillOrbs(store)
    if (orbs.isNotEmpty()) {
        Heading("✨ Skill Orbs")
        InfoText("Upgraded skills left by fallen characters. Use one on a character of the same class.", color = Dim)
        orbs.forEachIndexed { i, o ->
            val mine = o.className == cls
            ActionButton("✨ ${o.skillName} — Lv ${o.level} (${o.className}, from ${o.fromChar})", { done(model.useSkillOrb(i)) },
                spoken = "Skill Orb, ${o.skillName} level ${o.level}, ${o.className}, from ${o.fromChar}. " + if (mine) "Use." else "Needs a ${o.className}.")
        }
    }
}

@Composable
private fun MinionsTab(model: RunModel, done: (String) -> Unit) {
    val store = model.game.store
    InfoText("Enemies you have captured. Activate one to fight alongside you.", color = Dim)
    val list = Home.minions(store)
    val active = Home.activeMinion(store)?.id
    if (list.isEmpty()) InfoText("No minions yet. Use a Soul Trap in combat to capture enemies.")
    for (m in list) {
        val on = m.id == active
        val elite = if (m.tier == "elite") "Elite " else ""
        InfoText("${m.icon} $elite${m.name}${if (on) " [active]" else ""} — ATK ${m.atk} per round",
            spoken = "$elite${m.name}${if (on) ", active" else ""}. Attack ${m.atk} per round.")
        ButtonPair(if (on) "Deactivate" else "Activate", { done(model.toggleMinion(m)) }, "Release", { model.releaseMinion(m); done("") })
    }
    Heading("🪤 How to Capture")
    InfoText("Find a Soul Trap in chests or buy one from the shop. Use it during combat to capture the current enemy. Captured enemies become permanent minions. You can keep up to ${Home.maxMinions}.", color = Dim)
}

@Composable
private fun ForgeTab(model: RunModel, done: (String) -> Unit) {
    val store = model.game.store
    val stash = WeaponForge.stash(store)
    InfoText("Kill enemies to collect materials. Combine them into weapons with random special effects. Keep a weapon and it goes to your inventory and your stash.", color = Dim)
    Heading("📦 Materials")
    val have = WeaponForge.materials.filter { (stash[it.id] ?: 0) > 0 }
    InfoText(if (have.isEmpty()) "None yet. Kill enemies to find materials." else have.joinToString("   ") { "${it.icon} ${it.name} x${stash[it.id] ?: 0}" })
    model.forged?.let { w ->
        val fx = w.forgeEffect?.let { WeaponForge.effect(it) }
        Heading("${w.icon} ${w.name}")
        InfoText("ATK: ${w.weaponAttack.first} – ${w.weaponAttack.last}" + (fx?.let { ". ✨ Effect: ${it.name} — ${it.desc}" } ?: ""))
        val scraps = stash["iron-scrap"] ?: 0
        ActionButton("✓ Keep", { done(model.forgeKeep()) }, spoken = "Keep ${w.name}", primary = true)
        ActionButton("🎲 Reroll Effect (2 Iron Scrap)", { done(model.forgeReroll()) }, spoken = "Reroll the special effect for 2 Iron Scraps. You have $scraps.")
    }
    Heading("⚒️ Recipes")
    for (r in WeaponForge.recipes) {
        val can = WeaponForge.canCraft(r, stash) && model.forged == null
        ActionButton("${r.icon} ${r.name} — ATK ${r.atk.first}-${r.atk.last}" + if (can) "" else " (need mats)", { done(model.forgeCraft(r.id)) },
            spoken = "Craft ${r.name}. Attack ${r.atk.first} to ${r.atk.last}. Needs ${WeaponForge.needs(r)}." +
                if (model.forged != null) " Keep the weapon on the anvil first." else if (!can) " Not enough materials." else "",
            enabled = can)
    }
    InfoText("Forged so far: ${WeaponForge.count(store)}", color = Dim)
}

@Composable
private fun AlchemyTab(model: RunModel, done: (String) -> Unit) {
    val store = model.game.store
    val stock = Alchemy.stock(store)
    val alch = model.run.cls == "Alchemist"
    InfoText(if (alch) "⚗️ Alchemist detected. Full recipe access. Your potions are stronger than normal."
        else "Craft potions from ingredients. As a non-Alchemist your results are weaker and some recipes are locked.", color = Dim)
    Heading("🌿 Your Ingredients")
    val have = Alchemy.ingredients.filter { (stock[it.id] ?: 0) > 0 }
    InfoText(if (have.isEmpty()) "None yet. Buy from the shop or find them in dungeons." else have.joinToString("  ·  ") { "${it.icon} ${it.name} ×${stock[it.id] ?: 0}" })
    Heading("⚗️ Recipes")
    for (r in Alchemy.recipes(alch)) {
        val can = Alchemy.canCraft(r, stock)
        ActionButton("${r.icon} ${r.name}" + (if (r.alchemistOnly) " [Alchemist only]" else "") + if (can) "" else " (need ingredients)",
            { done(model.brew(r.id)) },
            spoken = "Craft ${r.name}${if (r.alchemistOnly) ", Alchemist only" else ""}. ${r.desc} Needs ${Alchemy.needs(r, stock)}.",
            enabled = can)
    }
    Heading("🛒 Ingredient Shop")
    InfoText("Your gold: ${model.game.wallet.gold}g", color = Gold)
    for (ing in Alchemy.ingredients) {
        val n = stock[ing.id] ?: 0
        ActionButton("${ing.icon} ${ing.name} ×$n — ${ing.cost}g", { done(model.buyIngredient(ing.id)) },
            spoken = "Buy ${ing.name} for ${ing.cost} gold. You have $n. ${ing.desc}")
    }
}

@Composable
private fun VendorTab(model: RunModel, done: (String) -> Unit) {
    val daily = ElixirVendor.daily()
    val bought = ElixirVendor.boughtToday(model.game.store)
    val spares = ElixirVendor.spares(model.run)
    InfoText("The vendor buys spare elixirs and sells one special elixir a day.", color = Dim)
    Heading("🌟 Today's Elixir")
    InfoText("${daily.icon} ${daily.name}: ${daily.desc}")
    ActionButton(if (bought) "✓ Bought Today" else "🛒 Buy — ${ElixirVendor.BUY_PRICE}g", { done(model.buyDailyElixir()) },
        spoken = if (bought) "Already bought today's elixir. Come back tomorrow." else "Buy today's elixir, ${daily.name}, for ${ElixirVendor.BUY_PRICE} gold",
        enabled = !bought)
    Heading("💰 Sell Elixirs — ${ElixirVendor.SELL_PRICE}g each")
    if (spares.isEmpty()) InfoText("No spare elixirs to sell. Find them on dungeon floors.", color = Dim)
    for (e in spares) {
        ActionButton("${e.icon} ${e.name} ×${e.count} — Sell", { model.sellElixir(e.name); done("") },
            spoken = "Sell ${e.name} for ${ElixirVendor.SELL_PRICE} gold. You have ${e.count}.")
    }
}
