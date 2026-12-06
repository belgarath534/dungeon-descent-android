package com.dungeon.descent.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** BOSS LOOT (BossRelics.swift): every dungeon boss drops its own relic. */
object BossRelics {
    private fun relic(name: String, icon: String, desc: String, extra: Map<String, JsonElement>) =
        Item(name = name, icon = icon, type = "relic", desc = desc, extra = extra + ("bossRelic" to JsonPrimitive(true)))

    private fun n(v: Number) = JsonPrimitive(v.toDouble())
    private val yes = JsonPrimitive(true)

    val table: Map<String, Item> = mapOf(
        "Crypt of Malachar" to relic("Malachar's Crown Fragment", "👑", "A shard of the Undying King's crown. Grants +15 max HP and 10% chance to ignore death once per run.", mapOf("maxHpBonus" to n(15), "hasCrownShield" to yes)),
        "The Ashbound Wastes" to relic("Ember Heart", "❤️‍🔥", "The smoldering core of the Ash boss. Burns enemies for 3 extra damage each turn you attack.", mapOf("ashBurn" to n(3))),
        "Frosthold Abyss" to relic("Frostbite Shard", "🧊", "A frozen splinter from the Frost boss. Each attack has 20% chance to freeze the enemy, skipping their next turn.", mapOf("frostChance" to n(0.20))),
        "The Sunken Archives" to relic("Drowned Tome", "📖", "A waterlogged grimoire. Grants +20 max SP and spells cost 1 fewer SP.", mapOf("maxSpBonus" to n(20), "spellDiscount" to n(1))),
        "The Hollow" to relic("Hollow Mask", "🎭", "A mask worn by the Hollow boss. Grants 15% dodge chance and makes you invisible to the Stalker for 3 floors.", mapOf("hollowDodge" to n(0.15), "stalkerImmunity" to n(3))),
        "The Whispering Forest" to relic("Sylvan Heart", "🌿", "The forest boss's life essence. Heals 3 HP every room you enter.", mapOf("roomHealBonus" to n(3))),
        "The Infernal Descent" to relic("Infernal Brand", "🔱", "Seared into your palm by the Infernal boss. Grants +8 ATK and makes all fire damage deal 25% more.", mapOf("atkBonus" to n(8), "fireAmp" to n(0.25))),
        "The Abyssal Deep" to relic("Leviathan Scale", "🐉", "A scale from the deep boss. Grants +25 max HP and reduces all incoming damage by 3.", mapOf("maxHpBonus" to n(25), "dmgReduction" to n(3))),
        "The Shadow World" to relic("Shadow Tear", "🌑", "A crystallized drop of shadow. Boosts all damage by 12% and makes the Stalker hesitate once.", mapOf("dmgAmp" to n(0.12), "stalkerHesitate" to yes)),
    )

    fun isRelic(i: Item) = i.extra["bossRelic"] == yes || table.values.any { it.name == i.name && i.type == "relic" }

    /** The sum of a number on every relic you carry. */
    fun sum(run: Run, key: String): Double = run.inventory.sumOf { it.extra[key].asNumber() ?: 0.0 }

    fun has(run: Run, key: String) = run.inventory.any { it.extra[key] != null }

    /** Stat bonuses, when a relic is picked up or a run starts with it. */
    fun grant(run: Run, item: Item) {
        fun n(k: String) = item.extra[k].asNumber()?.toInt() ?: 0
        run.maxHp += n("maxHpBonus"); run.hp = minOf(run.maxHp, run.hp + n("maxHpBonus"))
        run.maxSp += n("maxSpBonus"); run.sp = minOf(run.maxSp, run.sp + n("maxSpBonus"))
        run.atkBonus += n("atkBonus")
    }

    /** The start of a run: relics from your stash give their stats. */
    fun start(run: Run) { for (i in run.inventory.toList()) if (isRelic(i)) grant(run, i) }

    /** The boss falls: its relic, unless you already carry it. */
    fun drop(run: Run): Item? {
        val r = table[run.dungeon] ?: return null
        if (run.inventory.any { it.name == r.name }) return null
        run.inventory.add(r)
        grant(run, r)
        return r
    }

    /** Your attack: Shadow Tear's 12% (on the roll). */
    fun attackRoll(run: Run, a: Int): Int { val amp = sum(run, "dmgAmp"); return if (amp > 0) jsRound(a * (1 + amp)) else a }

    /** After your attack lands: Ember Heart's burn and the Frostbite Shard. */
    fun afterAttack(run: Run, dice: Dice, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (e.isDead) return
        val burn = sum(run, "ashBurn").toInt()
        if (burn > 0) {
            e.hp = maxOf(0, e.hp - burn)
            log += "❤️‍🔥 Ember Heart burns for $burn extra damage!"
        }
        if (!e.isDead && has(run, "frostChance") && dice.chance(0.20)) {
            e.stunTurns = maxOf(e.stunTurns, 1)
            log += "🧊 Frostbite Shard freezes ${e.name}! It skips its next turn."
        }
        run.enemy = e
    }

    /** The Hollow Mask's dodge. */
    fun dodges(run: Run, dice: Dice, log: MutableList<String>): Boolean {
        if (!has(run, "hollowDodge") || !dice.chance(0.15)) return false
        log += "🎭 The Hollow Mask — you slip out of reach!"
        return true
    }

    /** The Leviathan Scale. */
    fun incoming(run: Run, taken: Int): Int { val dr = sum(run, "dmgReduction").toInt(); return if (dr > 0 && taken > 0) maxOf(1, taken - dr) else taken }

    /** The Drowned Tome: skills cost 1 less SP. */
    fun skillCostCut(run: Run) = sum(run, "spellDiscount").toInt()

    /** The Infernal Brand: fire spells hit 25% harder. */
    fun fireAmp(run: Run) = sum(run, "fireAmp")

    /** The Sylvan Heart, entering a room. */
    fun roomHeal(run: Run): String? {
        val h = sum(run, "roomHealBonus").toInt()
        if (h <= 0 || run.hp >= run.maxHp) return null
        run.hp = minOf(run.maxHp, run.hp + h)
        return "🌿 Sylvan Heart pulses — +$h HP."
    }

    /** Malachar's Crown Fragment: 10% to refuse death, once a run. */
    fun crownSaves(run: Run, dice: Dice): Boolean {
        if (!has(run, "hasCrownShield") || run.crownUsed || !dice.chance(0.10)) return false
        run.crownUsed = true
        run.hp = maxOf(1, jsRound(run.maxHp * 0.20))
        return true
    }
}
