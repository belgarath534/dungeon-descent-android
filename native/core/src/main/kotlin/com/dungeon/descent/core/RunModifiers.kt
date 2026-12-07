package com.dungeon.descent.core

/** RUN MODIFIERS (RunModifiers.swift): each run can roll one twist. bossPrize comes with Inventory. */
object RunModifiers {
    data class Modifier(val id: String, val icon: String, val name: String, val desc: String)

    val all = listOf(
        Modifier("burning", "🔥", "Burning Dungeon", "Enemies deal fire damage (2 more each hit) but drop 50% more gold."),
        Modifier("frozen", "❄️", "Frozen Floors", "Enemies hit 20% less hard. Fewer rooms per floor."),
        Modifier("watching", "👁️", "The Watching", "No event rooms this run. Double XP from all kills."),
        Modifier("deathmarch", "💀", "Death March", "Enemies 25% stronger. The boss drops a legendary item."),
        Modifier("goldcurse", "💰", "Gold Curse", "Triple gold from all kills but potions cost double."),
        Modifier("phantom", "👻", "Phantom Run", "Enemies don't see you coming: your first strike in every fight is a critical hit."),
        Modifier("berserk", "😤", "Berserk Mode", "Your attacks deal 40% more damage but you cannot defend."),
        Modifier("blessed", "✨", "Blessed Run", "Start with four Health Potions and 100 bonus gold."),
    )

    fun modifier(id: String?) = all.firstOrNull { it.id == id }

    fun enabled(store: GameStore) = store.getItem("dd_run_modifiers") != "0"
    fun setEnabled(on: Boolean, store: GameStore) = store.setItem("dd_run_modifiers", if (on) "1" else "0")

    fun has(run: Run, id: String) = run.modifier == id

    /** rollRunModifier + applyRunModifier. Blessed Run's gold goes to the wallet. */
    fun start(run: Run, store: GameStore, wallet: Wallet, dice: Dice): Modifier? {
        // A Cursed Modifier from the Curse Shop applies even with modifiers turned off.
        if (!enabled(store) && !run.cursedModifier) return null
        val m = all[dice.roll(0..all.size - 1)]
        apply(run, m, wallet)
        return m
    }

    /** 12.1: a set modifier (a community dungeon's rule), replacing any rolled one. */
    fun force(run: Run, id: String, wallet: Wallet) {
        val m = modifier(id) ?: return
        if (run.modifier == id) return
        apply(run, m, wallet)
    }

    fun apply(run: Run, m: Modifier, wallet: Wallet) {
        run.modifier = m.id
        if (m.id == "blessed") {
            repeat(4) { run.inventory.add(Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "Restores 40 HP.", heal = 40)) }
            run.gold += 100
            wallet.addGold(100)
        }
        if (m.id == "frozen") run.floorRoomsNeeded = rooms(run.floorRoomsNeeded, run)
    }

    /** Frozen Floors: one room fewer (never under 4; the boss floor keeps its one). */
    fun rooms(n: Int, run: Run) = if (has(run, "frozen") && n > 1) maxOf(4, n - 1) else n

    fun goldMult(run: Run) = if (has(run, "burning")) 1.5 else if (has(run, "goldcurse")) 3.0 else 1.0
    fun xpMult(run: Run) = if (has(run, "watching")) 2 else 1
    fun enemyMult(run: Run) = if (has(run, "frozen")) 0.8 else if (has(run, "deathmarch")) 1.25 else 1.0
    fun fire(run: Run) = if (has(run, "burning")) 2 else 0
    fun attackMult(run: Run) = if (has(run, "berserk")) 1.4 else 1.0
    fun noDefend(run: Run) = has(run, "berserk")
    fun noEvents(run: Run) = has(run, "watching")
    fun firstStrikeCrit(run: Run) = has(run, "phantom")
    fun potionCost(item: Item, cost: Int, run: Run) =
        if (has(run, "goldcurse") && item.type in setOf("potion", "elixir", "heal", "sp-potion")) cost * 2 else cost

    /** Death March: the boss also drops a legendary item for your level. */
    fun bossPrize(run: Run, dice: Dice): Item? {
        if (!has(run, "deathmarch")) return null
        val legendary = Rarity.tiers.firstOrNull { it.id == "legendary" } ?: return null
        val item = Inventory.equipment(maxOf(1, 1 + run.floor / 3), legendary, dice)
        run.inventory.add(item)
        return item
    }
}
