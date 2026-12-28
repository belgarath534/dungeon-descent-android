package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * Using items, searching rooms, loot rooms, traps, gear and the shop.
 * Ports of useItem / searchRoom / enterRoom's loot branch / triggerTrap /
 * equipWeapon / equipArmor / openShop / buyItem.
 *
 * Where an item's description and the web code disagree, this follows the
 * description (see "Web bugs fixed" in swift/MIGRATION.md).
 */
object Inventory {
    // 12.1 combineElixirs (the web audit)

    val goldenElixir: Item
        get() = Item(name = "Golden Elixir", icon = "🏆", type = "potion",
            desc = "A perfect elixir, brewed from three lesser ones. Fully restores HP and grants +8 ATK for 3 turns.", heal = 9999,
            extra = mapOf("applyEffect" to JsonPrimitive("atk-boost"), "atkBoost" to JsonPrimitive(8.0), "boostTurns" to JsonPrimitive(3.0)))

    fun elixirCount(run: Run) = run.inventory.count { it.type == "elixir" }

    /** Three elixirs (any kind) become one Golden Elixir. */
    fun combineElixirs(run: Run): Boolean {
        val idx = run.inventory.indices.filter { run.inventory[it].type == "elixir" }.take(3)
        if (idx.size != 3) return false
        for (i in idx.sortedDescending()) run.inventory.removeAt(i)
        run.inventory.add(goldenElixir)
        return true
    }

    data class Outcome(
        var message: String,
        /** False when nothing happened and the item was kept. */
        var used: Boolean = true,
        var enemyDied: Boolean = false,
        var playerDied: Boolean = false,
        /** Gold for the caller to add to the shared wallet. */
        var gold: Int = 0,
    )

    // Using items

    private fun isHealing(type: String) = type.contains("potion") || type == "elixir" || type == "heal"

    /** Uses the item at [index]. Items never cost a combat turn, as in the web version. */
    fun use(run: Run, index: Int, dice: Dice = SystemDice()): Outcome {
        if (index !in run.inventory.indices) return Outcome("That item is gone.", used = false)
        val item = run.inventory[index]
        var out = Outcome("")

        if (ShapeshifterMask.isMask(item)) return ShapeshifterMask.use(run, index)
        Intros.use(run, index)?.let { return it }
        SkyRuins.use(run, index)?.let { return it }

        // Mirror Fragment (Shadow World): purges every corruption stack.
        if (item.extra["shadowItem"] == JsonPrimitive("mirrorFragment")) {
            if (run.shadowCorruption <= 0) return Outcome("You have no corruption to purge.", used = false)
            run.shadowCorruption = 0
            run.inventory.removeAt(index)
            return Outcome("🪞 The Mirror Fragment shatters. All corruption purged.")
        }

        // The Whispering Forest's Music Box: its melody clears the corruption.
        if (WhisperingForest.isMusicBox(item)) {
            if (!WhisperingForest.here(run)) return Outcome("The Music Box only works in the Whispering Forest.", used = false)
            run.forestCorruption = 0
            run.inventory.removeAt(index)
            return Outcome("🎵 You open the Music Box. The melody plays. The corruption inside you fades to nothing.")
        }

        if (HollowEvents.isBoxItem(item)) {
            return Outcome("The Music Box is for the Weeping Child. It will be offered when you meet her.", used = false)
        }

        // Daily Dungeon's Dry Run: no potions or elixirs at all.
        if (Challenges.has(run, "no-potions") && isHealing(item.type)) {
            return Outcome("Daily modifier Dry Run: potions cannot be used in this run.", used = false)
        }
        // Cursed Day: no potions in a fight.
        if (DailyChallenge.blocksPotions(run) && isHealing(item.type)) {
            return Outcome("Cursed Day: potions cannot be used in combat.", used = false)
        }
        // 12.4.1 Impossible: no healing in a fight. Drink between fights.
        if (Impossible.blocksPotion(run, item)) return Outcome(Impossible.potionMessage, used = false)
        SeasonalItems.use(run, index)?.let { return it }

        when (item.type) {
            "potion" -> {
                val cleanses = item.name == "Null Potion" && run.shadowCorruption > 0
                val clearsDarkness = CorruptionDamage.darkness(run) > 0
                if (!(run.hp < run.maxHp || cleanses || clearsDarkness || Alchemy.hasEffect(item)))
                    return Outcome("Your health is already full.", used = false)
                if (Alchemy.effect(item) == "life-steal" && !run.inCombat)
                    return Outcome("No enemy to drain. Use this in combat.", used = false)
                val fx = Alchemy.applyEffect(item, run)
                if (fx != null) {
                    val heal = if ((item.heal ?: 0) >= 9999) 0 else jsRound((item.heal ?: 0) * run.potionMult)
                    if (heal > 0) run.hp = minOf(run.maxHp, run.hp + heal)
                    out.message = "You drink ${item.name}." + (if (heal > 0) " Restored $heal HP." else "") + " " + fx + " HP: ${run.hp} of ${run.maxHp}."
                    out.enemyDied = run.inCombat && run.enemy?.isDead == true
                } else {
                    var heal = jsRound((item.heal ?: 40) * run.potionMult)
                    heal = Races.potionHeal(run, heal)
                    run.weather?.potionBoost?.let { b -> if (b > 0) heal = jsRound(heal * (1 + b)) }
                    run.hp = minOf(run.maxHp, run.hp + heal)
                    out.message = "You drink ${item.name}, restoring $heal HP. HP: ${run.hp} of ${run.maxHp}."
                    if (cleanses) {
                        run.shadowCorruption = 0
                        out.message += " All corruption removed."
                    }
                    CorruptionDamage.clear(run)?.let { out.message += " $it" }
                    if (WhisperingForest.here(run) && run.forestCorruption > 0) {
                        run.forestCorruption = maxOf(0, run.forestCorruption - WhisperingForest.potionCleanse)
                        out.message += " The forest's corruption recedes to ${run.forestCorruption} percent."
                    }
                }
            }
            "enchanted-tome" -> return Outcome("Take the Enchanted Tome to the Enchanter's Sanctum on the main menu, More tab, for a free enchantment.", used = false)
            "insanity" -> out.message = Sanity.drink(run, dice)
            "wishing-coin", "sheet-music" -> {
                val o = RareRooms.use(run, item) ?: return Outcome("Nothing happens.", used = false)
                if (!o.used) return o
                out.message = o.message
            }
            "elixir", "heal" -> {
                if (run.hp >= run.maxHp) return Outcome("Your health is already full. Save the elixir for when you need it.", used = false)
                val heal = jsRound(run.maxHp * (item.healPct ?: 0.6))
                run.hp = minOf(run.maxHp, run.hp + heal)
                out.message = "Elixir used. ${item.name}. Restored $heal HP. Current HP: ${run.hp} of ${run.maxHp}."
            }
            "sp-potion" -> {
                if (run.sp >= run.maxSp) return Outcome("Your SP is already full.", used = false)
                val before = run.sp
                run.sp = minOf(run.maxSp, run.sp + (item.sp ?: 15))
                out.message = "Used ${item.name}. +${run.sp - before} SP. SP: ${run.sp} of ${run.maxSp}."
            }
            "atk-potion" -> {
                val n = item.atk ?: 4
                run.tempAtk = n; run.tempAtkTurns = 3
                out.message = "Used ${item.name}. +$n attack for 3 turns."
            }
            "def-potion" -> {
                val n = item.def ?: 3
                run.tempDef = n; run.tempDefTurns = 3
                out.message = "Used ${item.name}. +$n defense for 3 turns."
            }
            "luck-potion" -> { run.luckKills = 3; out.message = "Lucky Potion used. Next 3 kills drop double gold." }
            "swift-potion" -> { run.swiftTurns = 2; out.message = "Swift Potion used. Flee is guaranteed for 2 turns." }
            "fire-potion" -> {
                val e = run.enemy
                if (e == null || !run.inCombat) return Outcome("No enemy to target. Use this in combat.", used = false)
                val dmg = jsRound(e.maxHp * 0.40)
                e.hp = maxOf(0, e.hp - dmg)
                out.message = "Fire Potion! $dmg fire damage to ${e.name} — ignores all defense!"
                out.enemyDied = e.isDead
            }
            "curse-potion" -> {
                val e = run.enemy
                if (e == null || !run.inCombat) return Outcome("No enemy to target. Use this in combat.", used = false)
                e.cursedTurns = 3
                out.message = "Curse Potion! ${e.name}'s attack is halved for 3 turns."
            }
            "rune" -> when (item.id) {
                "rune-strength" -> { run.atkBonus += 6; out.message = "Rune of Strength. Plus 6 attack for the rest of this run." }
                "rune-protection" -> { run.defBonus += 5; out.message = "Rune of Protection. Plus 5 defense for the rest of this run." }
                "rune-speed" -> { run.runeSpeed = true; out.message = "Rune of Speed. Flee guaranteed for the rest of this run." }
                "rune-fortune" -> { run.runeFortune = true; out.message = "Rune of Fortune. 25 percent bonus gold this run." }
                "rune-vitality" -> {
                    run.maxHp += 20
                    run.hp = minOf(run.maxHp, run.hp + 20)
                    out.message = "Rune of Vitality. Plus 20 max HP."
                }
                else -> return Outcome("Unknown rune.", used = false)
            }
            "scroll" -> when (item.id) {
                "scroll-smite" -> {
                    val e = run.enemy
                    if (e == null || !run.inCombat) return Outcome("No enemy to smite.", used = false)
                    e.hp = maxOf(0, e.hp - 80)
                    out.message = "Scroll of Smite. 80 unblockable damage to ${e.name}."
                    out.enemyDied = e.isDead
                }
                "scroll-mending" -> {
                    if (run.inCombat) return Outcome("Scroll of Mending only works outside combat.", used = false)
                    val h = jsRound(run.maxHp * 0.5)
                    run.hp = minOf(run.maxHp, run.hp + h)
                    out.message = "Scroll of Mending. Healed $h HP."
                }
                // Rolled when used, then consumed by the next rooms (see Rooms.next).
                "scroll-reveal" -> out.message = "Scroll of Reveal."
                else -> return Outcome("Unknown scroll.", used = false)
            }
            "weapon", "armor" -> return equip(run, index)
            "gem" -> return Outcome("${item.name} is worth ${item.gold ?: 0} gold. Sell it at the Blacksmith.", used = false)
            "phoenix-feather" -> return Outcome("The Phoenix Feather works on its own. It ignites if you would die.", used = false)
            "ring", "relic" -> return Outcome("${item.name} works while you carry it.", used = false)
            "enchanter" -> {
                val left = Blacksmith.charges(item)
                return Outcome("Enchanter. $left charge${if (left == 1) "" else "s"} remaining. Go to the Blacksmith and upgrade a weapon — the Enchanter will be used automatically instead of gold.", used = false)
            }
            "soul-trap" -> return Outcome("Use the Soul Trap button during a fight to capture the enemy.", used = false)
            "skill-orb" -> return Outcome("Skill Orbs are used from your Home, under Skill Upgrade.", used = false)
            "warding-bell" -> {
                run.wardingBell += 1
                out.message = "🔔 Warding Bell attuned. It will ring out and warn you the next time you search a room with a trap."
            }
            "cursed" -> {
                // Cursed Vial / Cursed Heirloom: one of six things, good or bad.
                when (dice.roll(0..5)) {
                    0 -> { run.hp = minOf(run.maxHp, run.hp + 60); out.message = "Massive heal! +60 HP. Lucky." }
                    1 -> { run.hp = maxOf(1, run.hp - 30); out.message = "Burns! -30 HP. Unlucky." }
                    2 -> { run.sp = minOf(run.maxSp, run.sp + 25); out.message = "SP surge! +25 SP." }
                    3 -> { run.atkBonus += 6; out.message = "Rage! +6 attack permanently this run." }
                    4 -> { run.defBonus = maxOf(0, run.defBonus - 2); run.hp = maxOf(1, run.hp - 15); out.message = "Weakness! -2 defense, -15 HP." }
                    else -> { run.gold += 40; out.gold = 40; out.message = "Gold appears from nowhere. +40 gold." }
                }
                out.message = "${item.name} consumed. " + out.message
            }
            in Alchemy.tacticalTypes -> {
                val o = Alchemy.useTactical(item, run) ?: Outcome("Use this in combat.", used = false)
                if (!o.used) return o
                out = o
            }
            else -> return Outcome("${item.name} can't be used in this version yet.", used = false)
        }

        // Healing breaks the "no potions" daily quest.
        if (item.type in setOf("potion", "elixir", "heal")) run.usedPotion = true
        run.inventory.removeAt(index)
        return out
    }

    /** Fills in which rooms a Scroll of Reveal shows. Call right after using one. */
    fun reveal(run: Run, dice: Dice): String {
        while (run.upcomingRooms.size < 3) {
            run.upcomingRooms = run.upcomingRooms + Rooms.roll(run.difficulty, (run.weather?.combatBonus ?: 0.0) + DailyChallenge.combatBonus(run), dice)
        }
        val names = run.upcomingRooms.take(3).map {
            when (it) {
                Rooms.Outcome.fight -> "Combat Room"
                Rooms.Outcome.loot -> "Treasure Room"
                Rooms.Outcome.event -> "Quiet Room"
            }
        }
        return "Next 3 rooms: " + names.joinToString(", ") + "."
    }

    // Gear

    /** Equips a weapon or armor from the inventory; whatever was equipped goes back in. */
    fun equip(run: Run, index: Int): Outcome {
        if (index !in run.inventory.indices) return Outcome("That item is gone.", used = false)
        val item = run.inventory[index]
        if (item.isWeapon) {
            run.inventory.removeAt(index)
            run.equippedWeapon?.let { run.inventory.add(it) }
            run.equippedWeapon = item
            if (item.weaponType == "staff") run.sp = minOf(run.maxSp, run.sp + 10)
            val r = item.weaponAttack
            return Outcome("Equipped ${item.icon} ${item.name} Level ${item.level ?: 1}. Weapon attack ${r.first} to ${r.last}.")
        }
        if (item.isArmor) {
            if (run.inCombat) return Outcome("Cannot change armor during combat.", used = false)
            run.inventory.removeAt(index)
            run.equippedArmor?.let { run.inventory.add(it) }
            run.equippedArmor = item
            return Outcome("Equipped ${item.icon} ${item.name} Level ${item.level ?: 1}. Defense increased by ${item.armorDefense}.")
        }
        return Outcome("${item.name} can't be equipped.", used = false)
    }

    fun unequipWeapon(run: Run): String {
        val w = run.equippedWeapon ?: return "No weapon equipped."
        run.inventory.add(w)
        run.equippedWeapon = null
        return "Weapon unequipped and returned to inventory."
    }

    fun unequipArmor(run: Run): String {
        if (run.inCombat) return "Cannot change armor during combat."
        val a = run.equippedArmor ?: return "No armor equipped."
        run.inventory.add(a)
        run.equippedArmor = null
        return "Armor unequipped and returned to inventory."
    }

    // Finding things

    data class Find(
        var message: String,
        var item: Item? = null,
        var gold: Int = 0,
        var trap: String? = null,
        var playerDied: Boolean = false,
        var mysteryCoin: Boolean = false,
    )

    /** Picks up a found item: gems turn into gold, everything else goes in the bag. Returns the gold and the kept item. */
    internal fun pickUp(run: Run, item: Item, wallet: Wallet): Pair<Int, Item?> {
        if (item.type == "gem") {
            val g = maxOf(0, item.gold ?: 0)
            run.gold += g
            wallet.addGold(g)
            return g to null
        }
        if ((item.isWeapon || item.isArmor) && run.inventory.any { it.name == item.name }) return 0 to null
        run.inventory.add(item)
        run.atkBonus += if (item.isWeapon) item.atkBonus ?: 0 else 0
        run.defBonus += if (item.isArmor) item.defBonus ?: 0 else 0
        return 0 to item
    }

    data class WeaponType(val id: String, val icon: String, val name: String, val atk: List<Int>, val desc: String)
    data class ArmorType(val id: String, val icon: String, val name: String, val def: Int, val desc: String)

    /** WEAPON_TYPES and ARMOR_TYPES: the gear enemies drop. */
    internal val weaponTypes = listOf(
        WeaponType("sword", "⚔️", "Sword", listOf(5, 8), "Balanced. Reliable damage."),
        WeaponType("mace", "🔨", "Mace", listOf(6, 10), "Slow but hits hard."),
        WeaponType("axe", "🪓", "Axe", listOf(7, 11), "High variance. Feast or famine."),
        WeaponType("dagger", "🗡️", "Dagger", listOf(3, 7), "Fast. 15% chance to strike twice."),
        WeaponType("staff", "🪄", "Staff", listOf(4, 9), "Boosts SP by 10 when equipped."),
        WeaponType("bow", "🏹", "Bow", listOf(5, 10), "First strike every combat."),
    )
    internal val armorTypes = listOf(
        ArmorType("light", "🥋", "Light Armor", 2, "Fast. +1 speed, low protection."),
        ArmorType("medium", "🛡️", "Medium Armor", 4, "Balanced protection."),
        ArmorType("heavy", "⛓️", "Heavy Armor", 7, "High protection. -1 ATK."),
    )

    /**
     * checkEquipmentDrop / rollEquipmentDrop: 15% of kills (20% with
     * Bloodhound's Nose) drop a weapon or armor a level higher every 3
     * floors, with a rolled rarity. It goes in the bag.
     */
    fun equipmentDrop(run: Run, dice: Dice): Item? {
        if (!dice.chance(0.15 + if (run.has("cu-bloodhound")) 0.05 else 0.0)) return null
        val item = equipment(maxOf(1, 1 + run.floor / 3), Rarity.roll(dice), dice)
        run.inventory.add(item)
        return item
    }

    /** A random weapon or armor of a level and rarity. */
    internal fun equipment(level: Int, tier: Rarity.Tier, dice: Dice, now: Long = System.currentTimeMillis()): Item {
        var item = if (dice.chance(0.5)) {
            val t = weaponTypes[dice.roll(0..weaponTypes.size - 1)]
            Item(id = "drop-weapon-$now-${dice.roll(0..9999)}", name = t.name, icon = t.icon, type = "weapon", desc = t.desc,
                atkBase = t.atk, level = level, weaponType = t.id, isEquippable = true)
        } else {
            val t = armorTypes[dice.roll(0..armorTypes.size - 1)]
            Item(id = "drop-armor-$now-${dice.roll(0..9999)}", name = t.name, icon = t.icon, type = "armor", desc = t.desc,
                defBase = t.def, level = level, armorType = t.id, isEquippable = true)
        }
        if (tier.id != "common") item = Rarity.apply(tier, item, dice)
        return item
    }

    /** getSellPrice: what the merchant or Blacksmith pays. */
    fun sellPrice(item: Item): Int {
        val level = item.level ?: 1
        return when (item.type) {
            "potion" -> item.heal?.let { it * 15 / 100 } ?: 5
            "gem" -> item.gold ?: 10
            "ring" -> 15
            "weapon" -> (item.cost?.let { it * 35 / 100 } ?: 20) + (level - 1) * 15
            "armor" -> (item.cost?.let { it * 35 / 100 } ?: 15) + (level - 1) * 10
            else -> 5
        }
    }

    /**
     * renderShopSell's sale: the item goes, its price joins your gold, and
     * "dd_total_sells" counts toward the selling achievements.
     */
    fun sell(run: Run, index: Int, wallet: Wallet, store: GameStore): Int? {
        if (index !in run.inventory.indices) return null
        // 12.8: legendary weapons can't be sold (there is only one).
        if (GlobalInventory.isLegendary(run.inventory[index])) return null
        val item = run.inventory.removeAt(index)
        val price = sellPrice(item)
        run.gold += price
        wallet.addGold(price)
        store.setItem("dd_total_sells", ((jsParseInt(store.getItem("dd_total_sells")) ?: 0) + 1).toString())
        return price
    }

    /** A loot room (28% of rooms): one random item from the dungeon's loot table. */
    fun lootRoom(run: Run, dice: Dice, wallet: Wallet): Find {
        val table = ItemTables.loot(run.dungeon)
        var item = table[dice.roll(0..table.size - 1)]
        var lucky = false
        if (item.isWeapon || item.isArmor) {
            var tier = Rarity.roll(dice)
            // Lucky Descent: the run's first weapon or armor is rare.
            val rare = Rarity.tiers.firstOrNull { it.id == "rare" }
            if (run.has("cu-lucky-descent") && !run.luckyDescentUsed && rare != null) {
                run.luckyDescentUsed = true
                tier = rare
                lucky = true
            }
            item = Rarity.apply(tier, item, dice)
        }
        // Void Pact: 5% chance of a Mystery Coin.
        val coin = run.has("cu-void-pact") && dice.chance(0.05)
        val found = lootRoomFind(run, item, wallet)
        if (lucky) found.message = "🌟 Lucky Descent — rare quality guaranteed! " + found.message
        if (coin) {
            found.mysteryCoin = true
            found.message += " 🌑 Void Pact — Mystery Coin found!"
        }
        return found
    }

    internal fun lootRoomFind(run: Run, item: Item, wallet: Wallet): Find {
        val (gold, kept) = pickUp(run, item, wallet)
        if (gold > 0) return Find("You find a ${item.name} worth $gold gold glinting in the dust.", gold = gold)
        if (kept == null) return Find("You already carry a ${item.name}. The duplicate fades back into the dark.")
        return Find("You discover: ${item.icon} ${item.name}. ${item.desc}", item = item)
    }

    /**
     * Searching a room, once per room. Finds something 35% of the time
     * (50% for a Thief); 20% of the time it's a trap; the first search of a
     * run always finds something.
     */
    fun search(run: Run, dice: Dice, wallet: Wallet): Find {
        if (run.searched) return Find("You have already searched this room. You find nothing more here.")
        run.searched = true
        val findChance = (if (run.prof == "Thief") 0.50 else 0.35) + (if (run.has("cu-loot-boost")) 0.08 else 0.0)
        val first = !run.firstSearchDone
        run.firstSearchDone = true

        if (first || dice.chance(findChance)) {
            val table = ItemTables.loot(run.dungeon)
            val item = table[dice.roll(0..table.size - 1)]
            val (gold, kept) = pickUp(run, item, wallet)
            if (gold > 0) return Find("Searching carefully, you find $gold gold hidden in the shadows.", gold = gold)
            if (kept == null) return Find("You find another ${item.name}, but you already carry one.")
            return Find("Searching carefully, you find ${item.icon} ${item.name}. ${item.desc}", item = item)
        }
        if (dice.chance(0.20 / (1 - findChance))) {
            // Trap sense: a Scholar, the Frost Sprite, or a Warding Bell's one ring.
            if (run.prof == "Scholar") return Find("Your scholarly instincts warn you. You step around the trap easily.", trap = "avoided")
            if (run.spirit == "frost-sprite") return Find("❄️ Frost Sprite senses the trap! You step around it easily.", trap = "avoided")
            if (run.wardingBell > 0) {
                run.wardingBell -= 1
                return Find("🔔 The Warding Bell rings sharply. You sense the trap and step around it.", trap = "avoided")
            }
            return triggerTrap(run, dice)
        }
        return Find("Dust. Silence. Nothing but old stone and older shadows.")
    }

    internal fun triggerTrap(run: Run, dice: Dice): Find {
        val pool = ItemTables.traps(run.dungeon, run.difficulty)
        val trap = pool[dice.roll(0..pool.size - 1)]
        run.hp = maxOf(0, run.hp - trap.damage)
        when (trap.effect) {
            "poison", "burn" -> if (!(trap.effect == "poison" && Races.immune(run))) {
                run.poisonTurns = trap.turns
                run.poisonDamage = if (trap.effect == "burn") 6 else 8
            }
            "sp" -> run.sp = maxOf(0, run.sp - 8)
            "freeze" -> if (run.armorEffect != "juggernaut" && !Races.immune(run)) run.frozen = true
            "pushback" -> if (run.roomsOnFloor > 1) run.roomsOnFloor -= 1
        }
        return Find("Trap! ${trap.name} — ${trap.msg} HP: ${run.hp} of ${run.maxHp}.", trap = trap.name, playerDied = run.isDead)
    }

    // Shop

    data class ShopItem(val id: Int, var item: Item, var sold: Boolean = false)

    /** Four random items from the dungeon's stock, like openShop(). */
    fun shopStock(run: Run, dice: Dice): List<ShopItem> {
        val stock = ItemTables.shop(run.dungeon).toMutableList()
        val picks = mutableListOf<ShopItem>()
        while (picks.size < 4 && stock.isNotEmpty()) {
            picks.add(ShopItem(picks.size, stock.removeAt(dice.roll(0..stock.size - 1))))
        }
        Intros.classShopItem(run)?.let { picks.add(ShopItem(picks.size, it)) }
        return picks
    }

    /** Price after the night discount (25% off from 8pm to 8am, as isNightTime()). */
    fun price(item: Item, hour: Int, event: String? = null): Int {
        val cost = item.cost ?: 0
        val night = hour >= 20 || hour < 8 || Festival.shopDiscount(event)
        return if (night) kotlin.math.floor(cost * 0.75).toInt() else cost
    }

    /** Buys a shop item with gold from the run and the shared wallet. */
    fun buy(run: Run, entry: ShopItem, wallet: Wallet, hour: Int): Outcome {
        if (entry.sold) return Outcome("Already sold.", used = false)
        val cost = Races.shopPrice(Spirits.shopPrice(RunModifiers.potionCost(entry.item, price(entry.item, hour, run.event), run), run), run)
        if (run.gold < cost || !wallet.spendGold(cost))
            return Outcome("Not enough gold. You need $cost gold. You have ${run.gold}.", used = false)
        run.gold -= cost
        entry.sold = true
        val item = entry.item.copy(cost = null)
        run.inventory.add(item)
        val hint = if (item.isWeapon || item.isArmor) " Open your inventory to equip it." else ""
        return Outcome("Bought ${item.name}.$hint Gold remaining: ${run.gold}.")
    }

    /** The cost of rerolling the shop's stock. */
    const val refreshCost = 50

    // Death

    /** A Phoenix Feather in the bag revives at 30% HP instead of losing a life. */
    internal fun usePhoenixFeather(run: Run): Boolean {
        val i = run.inventory.indexOfFirst { it.type == "phoenix-feather" }
        if (i < 0) return false
        run.inventory.removeAt(i)
        run.hp = maxOf(1, jsRound(run.maxHp * 0.30))
        return true
    }
}
