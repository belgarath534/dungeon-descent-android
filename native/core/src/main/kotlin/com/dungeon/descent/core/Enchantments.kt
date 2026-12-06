package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * 12.4: enchantments on weapons and armor (Enchantments.swift). An item keeps
 * them in extra["enchants"], so they travel wherever the item goes.
 */
object Enchantments {
    enum class Slot { weapon, armor }
    enum class Currency { gold, diamonds, rubies }

    data class Kind(
        val id: String, val name: String, val icon: String, val slot: Slot, val desc: String, val cost: Int,
        val currency: Currency, val type: DamageType? = null, val wards: DamageType? = null,
    ) {
        val price get() = when (currency) { Currency.gold -> "$cost gold"; Currency.diamonds -> "$cost diamonds"; Currency.rubies -> "$cost Rubies" }
    }

    private val W = Slot.weapon; private val A = Slot.armor
    private val G = Currency.gold; private val D = Currency.diamonds; private val R = Currency.rubies

    val all = listOf(
        Kind("staggering-blow", "Staggering Blow", "💫", W, "20% chance the enemy reels: it loses its next attack and takes 25% extra impact damage.", 1500, G),
        Kind("emberbrand", "Emberbrand", "🔥", W, "Your attacks become Fire. 25% chance to set the enemy burning for 3 turns.", 2000, G, type = DamageType.fire),
        Kind("rimebite", "Rimebite", "❄️", W, "Your attacks become Ice. 20% chance to slow the enemy so it skips a turn.", 2000, G, type = DamageType.ice),
        Kind("stormcall", "Stormcall", "⚡", W, "Your attacks become Storm. 15% chance a bolt jumps for 50% more damage.", 2000, G, type = DamageType.storm),
        Kind("venomkiss", "Venomkiss", "☠️", W, "Your attacks become Poison. Each hit adds poison that hurts the enemy every turn, stacking up to 5.", 2000, G, type = DamageType.poison),
        Kind("hallowed", "Hallowed", "✨", W, "Your attacks become Holy. Deadly against the undead, spirits and demons.", 12, D, type = DamageType.holy),
        Kind("bloodthirst", "Bloodthirst", "🩸", W, "Heals you for 12% of the damage you deal.", 15, D),
        Kind("sundering", "Sundering", "🪓", W, "Each hit makes the enemy take 6% more damage, up to 30%.", 18, D),
        Kind("twinstrike", "Twinstrike", "⚔️", W, "15% chance to strike twice.", 20, D),
        Kind("executioner", "Executioner", "🪦", W, "Two and a half times the damage to enemies below 20% of their health.", 8, R),
        Kind("corrupting", "Corrupting", "🌑", W, "Your attacks become Corruption: each hit fills the enemy's corruption meter, and builds your Darkness.", 12, R, type = DamageType.corruption),
        Kind("briarguard", "Briarguard", "🌿", A, "Enemies who hit you take 20% of the damage back.", 1800, G),
        Kind("warding-fire", "Warding (Fire)", "🛡️", A, "Fire creatures' attacks hurt you 50% less.", 2200, G, wards = DamageType.fire),
        Kind("warding-ice", "Warding (Ice)", "🛡️", A, "Ice creatures' attacks hurt you 50% less.", 2200, G, wards = DamageType.ice),
        Kind("warding-storm", "Warding (Storm)", "🛡️", A, "Storm creatures' attacks hurt you 50% less.", 2200, G, wards = DamageType.storm),
        Kind("warding-poison", "Warding (Poison)", "🛡️", A, "Poisonous creatures' attacks hurt you 50% less.", 2200, G, wards = DamageType.poison),
        Kind("warding-corruption", "Warding (Corruption)", "🛡️", A, "Void creatures' attacks hurt you 50% less.", 2200, G, wards = DamageType.corruption),
        Kind("second-wind", "Second Wind", "🌬️", A, "Once a fight, when you drop below 25% health, you heal 30%.", 15, D),
        Kind("clearmind", "Clearmind", "🧘", A, "Your Darkness builds half as fast.", 6, R),
    )

    fun kind(id: String) = all.firstOrNull { it.id == id }

    const val removeCost = 300

    fun list(item: Item): List<String> = (item.extra["enchants"] as? JsonArray)?.mapNotNull { it.asString() } ?: emptyList()

    fun set(item: Item, ids: List<String>) {
        item.extra = if (ids.isEmpty()) item.extra - "enchants" else item.extra + ("enchants" to JsonArray(ids.map(::JsonPrimitive)))
    }

    /** Slots by rarity: Common and Uncommon 1, Rare and Epic 2, Legendary and Mythic 3. */
    fun slots(item: Item): Int { val r = Blacksmith.rarityIndex(item); return if (r >= 4) 3 else if (r >= 2) 2 else 1 }

    fun slotOf(item: Item) = if (item.isWeapon) Slot.weapon else if (item.isArmor) Slot.armor else null

    /** What can still go on this item (one damage type per weapon). */
    fun available(item: Item): List<Kind> {
        val s = slotOf(item) ?: return emptyList()
        val have = list(item)
        var out = all.filter { it.slot == s && it.id !in have }
        if (have.any { kind(it)?.type != null }) out = out.filter { it.type == null }
        return out
    }

    data class Outcome(val ok: Boolean, val message: String)

    fun balance(c: Currency, w: Wallet) = when (c) { Currency.gold -> w.gold; Currency.diamonds -> w.diamonds; Currency.rubies -> w.rubies }
    fun spend(c: Currency, n: Int, w: Wallet) = when (c) { Currency.gold -> w.spendGold(n); Currency.diamonds -> w.spendDiamonds(n); Currency.rubies -> w.spendRubies(n) }

    /** Puts an enchantment on an item, paying for it (or with an Enchanted Tome). */
    fun enchant(item: Item, id: String, wallet: Wallet, free: Boolean = false): Outcome {
        val k = kind(id)
        if (k == null || slotOf(item) != k.slot) return Outcome(false, "That enchantment doesn't go on ${item.name}.")
        val have = list(item)
        if (id in have) return Outcome(false, "${item.name} already has ${k.name}.")
        if (have.size >= slots(item)) return Outcome(false, "${item.name} has no free enchantment slot. Remove one first, or find a rarer item.")
        if (k.type != null && have.any { kind(it)?.type != null }) return Outcome(false, "${item.name} already has a damage type. Remove it first.")
        if (!free) {
            if (balance(k.currency, wallet) < k.cost) return Outcome(false, "${k.name} costs ${k.price}. You have ${balance(k.currency, wallet)}.")
            spend(k.currency, k.cost, wallet)
        }
        set(item, have + id)
        return Outcome(true, "${k.icon} ${item.name} is enchanted with ${k.name}. ${k.desc}")
    }

    fun remove(item: Item, id: String, wallet: Wallet): Outcome {
        val k = kind(id)
        if (id !in list(item) || k == null) return Outcome(false, "${item.name} doesn't have that enchantment.")
        if (!wallet.spendGold(removeCost)) return Outcome(false, "Removing an enchantment costs $removeCost gold.")
        set(item, list(item).filter { it != id })
        return Outcome(true, "${k.name} fades from ${item.name}.")
    }

    fun describe(item: Item): String? =
        list(item).mapNotNull { kind(it)?.let { k -> "${k.icon} ${k.name}" } }.takeIf { it.isNotEmpty() }?.let { "Enchanted: " + it.joinToString(", ") }

    fun has(run: Run, id: String) =
        (run.equippedWeapon?.let { id in list(it) } ?: false) || (run.equippedArmor?.let { id in list(it) } ?: false)

    /** The type your basic and heavy attacks deal. */
    fun attackType(run: Run): DamageType = run.equippedWeapon?.let { w -> list(w).firstNotNullOfOrNull { kind(it)?.type } } ?: DamageType.physical

    /** How fast Darkness builds (Clearmind halves it). */
    fun darknessRate(run: Run) = if (has(run, "clearmind")) 0.5 else 1.0

    /** Your attack, before it lands: Executioner, Sundering, Staggering Blow, Stormcall and Twinstrike. */
    fun beforeHit(run: Run, dmg: Int, dice: Dice, log: MutableList<String>): Int {
        val e = run.enemy
        if (dmg <= 0 || e == null || run.equippedWeapon == null) return dmg
        var d = dmg.toDouble()
        if (has(run, "executioner") && e.hp > 0 && e.hp <= e.maxHp * 0.20) {
            d *= 2.5
            log.add("🪦 Executioner! The blow falls with the weight of a sentence.")
        }
        if (has(run, "sundering")) {
            val stacks = minOf(5, run.fight.sunderStacks ?: 0)
            if (stacks > 0) d *= 1 + 0.06 * stacks
            run.fight.sunderStacks = minOf(5, stacks + 1)
        }
        if (has(run, "staggering-blow") && dice.chance(0.20)) {
            d *= 1.25
            e.stunTurns = maxOf(e.stunTurns, 1)
            log.add("💫 Staggering Blow! ${e.name} reels and loses its next attack.")
        }
        if (has(run, "stormcall") && dice.chance(0.15)) { d *= 1.5; log.add("⚡ Stormcall: a bolt jumps from your weapon!") }
        if (has(run, "twinstrike") && dice.chance(0.15)) { d *= 2; log.add("⚔️ Twinstrike! You strike twice.") }
        return jsRound(d)
    }

    /** After your attack lands: Bloodthirst, Emberbrand, Rimebite, Venomkiss. */
    fun afterHit(run: Run, dealt: Int, dice: Dice, log: MutableList<String>) {
        if (dealt <= 0 || run.equippedWeapon == null) return
        if (has(run, "bloodthirst") && run.hp < run.maxHp) {
            val heal = maxOf(1, jsRound(dealt * 0.12))
            run.hp = minOf(run.maxHp, run.hp + heal)
            log.add("🩸 Bloodthirst: you heal $heal HP.")
        }
        val e = run.enemy ?: return
        if (e.isDead) return
        if (has(run, "emberbrand") && dice.chance(0.25)) {
            e.dotDamage = maxOf(e.dotDamage, maxOf(1, jsRound(e.maxHp * 0.04)))
            e.dotTurns = maxOf(e.dotTurns, 3)
            log.add("🔥 ${e.name} catches fire!")
        }
        if (has(run, "rimebite") && dice.chance(0.20)) {
            e.stunTurns = maxOf(e.stunTurns, 1)
            log.add("❄️ Rimebite: ${e.name} slows in the frost and skips its next turn.")
        }
        if (has(run, "venomkiss")) { e.dotDamage = minOf(10, e.dotDamage + 2); e.dotTurns = maxOf(e.dotTurns, 3) }
    }

    /** The type an enemy's attacks carry: what it's immune to or drinks in. Null: plain blows. */
    fun attackElement(e: Enemy, dungeon: String): DamageType? {
        val a = DamageTypes.affinities(e, dungeon)
        return DamageType.entries.firstOrNull { it != DamageType.physical && (a[it] ?: 1.0) <= 0 }
    }

    /** A hit on you: Warding against its type. */
    fun incoming(run: Run, taken: Int, log: MutableList<String>): Int {
        val e = run.enemy; val armor = run.equippedArmor
        if (taken <= 0 || e == null || armor == null) return taken
        val el = attackElement(e, run.dungeon) ?: return taken
        if (list(armor).none { kind(it)?.wards == el }) return taken
        log.add("🛡️ Your warding turns aside the ${el.name}.")
        return maxOf(1, jsRound(taken * 0.5))
    }

    /** After you're hit: Briarguard and Second Wind. */
    fun afterHurt(run: Run, taken: Int, log: MutableList<String>) {
        if (taken <= 0 || run.equippedArmor == null) return
        val e = run.enemy
        if (has(run, "briarguard") && e != null && !e.isDead) {
            val back = maxOf(1, jsRound(taken * 0.20))
            e.hp = maxOf(0, e.hp - back)
            log.add("🌿 Briarguard: thorns tear ${e.name} for $back.")
        }
        if (has(run, "second-wind") && run.hp > 0 && run.fight.secondWindUsed != true && run.hp < run.maxHp * 0.25) {
            run.fight.secondWindUsed = true
            val heal = jsRound(run.maxHp * 0.30)
            run.hp = minOf(run.maxHp, run.hp + heal)
            log.add("🌬️ Second Wind! You find your breath and heal $heal HP.")
        }
    }

    /** Rubies from a boss, by difficulty. */
    fun bossRubies(d: Difficulty) = when (d) {
        Difficulty.WANDERER, Difficulty.IRONBLOOD, Difficulty.ENDLESS -> 1
        Difficulty.CONDEMNED, Difficulty.FORSAKEN -> 2
        Difficulty.NIGHTMARE, Difficulty.INSANE -> 3
        Difficulty.IMPOSSIBLE -> 5
    }

    val tome get() = Item(name = "Enchanted Tome", icon = "📕", type = "enchanted-tome",
        desc = "A free enchantment of a random kind. Take it to the Enchanter's Sanctum.")

    /** A kill's Rubies and, now and then, an Enchanted Tome into your bag. */
    fun onKill(run: Run, e: Enemy, dice: Dice, log: MutableList<String>): Int {
        val rubies = if (e.isBoss) bossRubies(run.difficulty)
        else if (e.isElite) (if (dice.chance(0.15)) 1 else 0)
        else (if (dice.chance(if (run.has("cu-ruby-hunter")) 0.05 else 0.03)) 1 else 0)
        if (rubies > 0) {
            run.rubiesFound = (run.rubiesFound ?: 0) + rubies
            log.add("♦️ ${if (rubies == 1) "A Ruby" else "$rubies Rubies"} glint where ${e.name} fell.")
        }
        val tomes = if (run.has("cu-tome-finder")) 2.0 else 1.0
        if ((e.isBoss && dice.chance(0.20 * tomes)) || (e.isElite && dice.chance(0.05 * tomes))) {
            run.inventory.add(tome)
            log.add("📕 An Enchanted Tome! Take it to the Enchanter's Sanctum for a free enchantment.")
        }
        return rubies
    }

    /** An Enchanted Tome: a random enchantment that fits the item, for free. */
    fun useTome(item: Item, wallet: Wallet, dice: Dice): Outcome {
        val choices = available(item)
        if (choices.isEmpty() || list(item).size >= slots(item)) return Outcome(false, "${item.name} has no room for another enchantment.")
        return enchant(item, choices[dice.roll(0..choices.size - 1)].id, wallet, free = true)
    }
}
