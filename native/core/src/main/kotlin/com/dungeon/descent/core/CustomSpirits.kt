package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The Spirit Builder (CustomSpirits.swift): 40% of kills drop a Soul Fragment,
 * and 25 of them forge a spirit of your own (a name, an icon and one of twenty
 * abilities) that every character can pick, saved in "dd_custom_spirits".
 */
object CustomSpirits {
    data class Ability(val id: String, val label: String, val desc: String)

    const val COST = 25
    val icons = listOf("🐺", "🦅", "🌑", "🔥", "💀", "⚡", "🌿", "👁️", "🌊", "🐉", "🦋", "❄️")

    val abilities = listOf(
        Ability("heal-kill", "Soul Mend", "Restore 8 HP on every kill."),
        Ability("bonus-dmg", "Surge Strike", "20% chance to deal bonus damage each attack."),
        Ability("sp-kill", "Essence Drain", "Restore 3 SP on every kill."),
        Ability("block", "Spirit Ward", "15% chance to block incoming damage completely."),
        Ability("gold-boost", "Fortune's Veil", "Earn 25% more gold from all sources."),
        Ability("poison-start", "Venom Aura", "Poison the enemy at the start of every combat."),
        Ability("instakill", "Final Judgment", "10% chance to finish enemies below 20% HP."),
        Ability("corruption", "Purifying Song", "Reduce corruption by 5% each floor."),
        Ability("xp-boost", "Scholar's Mark", "Earn 20% more XP from all sources."),
        Ability("crit-boost", "Predator's Eye", "Increase critical hit chance by 15%."),
        Ability("def-boost", "Iron Veil", "Gain +4 DEF permanently while active."),
        Ability("atk-boost", "Wrath Brand", "Gain +3 ATK permanently while active."),
        Ability("flee-boost", "Wind Step", "Increase flee chance by 30%."),
        Ability("heal-floor", "Floor Blessing", "Restore 10 HP at the start of each new floor."),
        Ability("sp-regen", "Mana Spring", "Restore 2 SP at the start of each combat."),
        Ability("luck-boost", "Lucky Charm", "Increase luck by 10, improving loot drops."),
        Ability("lifesteal", "Blood Pact", "Steal 10% of damage dealt as HP."),
        Ability("tank", "Stone Skin", "Reduce all incoming damage by 3."),
        Ability("double-gold", "Gilded Touch", "10% chance to double gold from any source."),
        Ability("burn-start", "Ember Spirit", "Burn the enemy for 2 turns at combat start."),
    )

    // Soul Fragments

    fun fragments(store: GameStore) = maxOf(0, jsParseInt(store.getItem("dd_soul_fragments")) ?: 0)

    /** 40% of kills. Returns what to say, if anything (the 1st, every 5th, the 25th). */
    fun killDrop(store: GameStore, dice: Dice): String? {
        if (!dice.chance(0.40)) return null
        val n = fragments(store) + 1
        store.setItem("dd_soul_fragments", n.toString())
        if (n == 1) return "🔮 Soul Fragment collected. You collected your first Soul Fragment. Collect 25 to build a custom spirit in the Bestiary."
        if (n == COST) return "🔮 Soul Fragment collected. You have 25 Soul Fragments! Go to the Bestiary Builder to create your own spirit companion."
        return if (n % 5 == 0) "🔮 Soul Fragment collected. $n of 25." else null
    }

    // The forged spirits

    /** Loaded by the app; the dungeon looks spirits up here as well. */
    @Volatile var loaded: List<Spirit> = emptyList()

    private fun saved(store: GameStore): List<JsonObject> =
        store.getItem("dd_custom_spirits")?.let { runCatching { (GameJson.parseToJsonElement(it) as JsonArray).map { e -> e as JsonObject } }.getOrNull() } ?: emptyList()

    fun reload(store: GameStore) {
        loaded = saved(store).mapNotNull { c ->
            val ab = abilities.firstOrNull { it.id == c.str("abilityId") } ?: return@mapNotNull null
            val id = c.str("id") ?: return@mapNotNull null
            val name = c.str("name") ?: return@mapNotNull null
            val icon = c.str("icon") ?: return@mapNotNull null
            Spirit(id, name, icon, "rare", c.str("desc") ?: "A spirit forged from 25 Soul Fragments. ${ab.desc}",
                ab.desc, ab.label, minLevel = 5, strike = 0.0, customAbility = ab.id)
        }
    }

    /** confirmBuildSpirit. Null when it worked, or the problem. */
    fun build(name: String, icon: String, ability: String, store: GameStore, now: Long = System.currentTimeMillis()): String? {
        val trimmed = name.trim()
        val n = if (trimmed.codePointCount(0, trimmed.length) > 24) trimmed.substring(0, trimmed.offsetByCodePoints(0, 24)) else trimmed
        if (n.isEmpty()) return "Please enter a name."
        val ab = abilities.firstOrNull { it.id == ability } ?: return "Please choose an ability."
        if (fragments(store) < COST) return "Not enough fragments."
        if (CommunityEnemies.hasBadWord(n)) return "That name is not allowed. Please choose another."
        val slug = n.lowercase().map { if (it.isLetterOrDigit()) it else '-' }.joinToString("")
        val entry = JsonObject(mapOf(
            "id" to JsonPrimitive("custom-$slug-$now"), "name" to JsonPrimitive(n), "icon" to JsonPrimitive(icon),
            "rarity" to JsonPrimitive("rare"), "isCustomBuilt" to JsonPrimitive(true), "abilityId" to JsonPrimitive(ab.id),
            "desc" to JsonPrimitive("A spirit forged from 25 Soul Fragments. ${ab.desc}"), "ability" to JsonPrimitive(ab.desc),
            "passiveDesc" to JsonPrimitive(ab.label),
        ))
        store.setItem("dd_custom_spirits", JsonArray(saved(store) + entry).toString())
        store.setItem("dd_soul_fragments", (fragments(store) - COST).toString())
        reload(store)
        return null
    }

    // In the dungeon

    internal fun ability(run: Run): String? = Spirits.awake(run)?.customAbility

    internal fun combatStart(run: Run, e: Enemy, log: MutableList<String>) {
        when (ability(run)) {
            "poison-start" -> { e.dotDamage = maxOf(e.dotDamage, 5); e.dotTurns = maxOf(e.dotTurns, 4); log.add("✨ Venom Aura — enemy poisoned for 4 turns!") }
            "burn-start" -> { e.dotDamage = maxOf(e.dotDamage, 6); e.dotTurns = maxOf(e.dotTurns, 2); log.add("✨ Ember Spirit — enemy burning for 2 turns!") }
            "def-boost" -> { run.fight.def += 4; log.add("✨ Iron Veil — +4 DEF!") }
            "atk-boost" -> { run.fight.atk += 3; log.add("✨ Wrath Brand — +3 ATK!") }
            "sp-regen" -> { run.sp = minOf(run.maxSp, run.sp + 2); log.add("✨ Mana Spring — +2 SP!") }
            "heal-floor" -> if (run.spiritHealFloor != run.floor) {
                run.spiritHealFloor = run.floor
                run.hp = minOf(run.maxHp, run.hp + 10)
                log.add("✨ Floor Blessing — restored 10 HP!")
            }
            "block" -> log.add("✨ Spirit Ward active — 15% chance to block attacks.")
            "tank" -> log.add("✨ Stone Skin — damage reduced by 3!")
        }
    }

    /** After your attack. */
    internal fun attack(run: Run, e: Enemy, base: Int, dice: Dice, log: MutableList<String>) {
        when (ability(run)) {
            "bonus-dmg" -> if (dice.chance(0.20)) {
                val d = (base * 0.4).toInt()
                e.hp = maxOf(0, e.hp - d)
                log.add("✨ Surge Strike — $d bonus damage!")
            }
            "instakill" -> if (!e.isBoss && e.hp.toDouble() <= e.maxHp * 0.20 && dice.chance(0.10)) {
                e.hp = 0
                log.add("✨ Final Judgment — instant kill!")
            }
            "lifesteal" -> {
                val steal = base / 10
                if (steal > 0) { run.hp = minOf(run.maxHp, run.hp + steal); log.add("✨ Blood Pact — stole $steal HP!") }
            }
        }
    }

    internal fun blocks(run: Run, dice: Dice, log: MutableList<String>): Boolean {
        if (ability(run) != "block" || !dice.chance(0.15)) return false
        log.add("✨ Spirit Ward blocks the attack!")
        return true
    }

    internal fun incoming(run: Run, taken: Int) = if (ability(run) == "tank" && taken > 0) maxOf(1, taken - 3) else taken

    internal fun crit(run: Run) = if (ability(run) == "crit-boost") 0.15 else 0.0
    internal fun flee(run: Run) = if (ability(run) == "flee-boost") 0.30 else 0.0

    internal fun gold(run: Run, g: Int, dice: Dice, log: MutableList<String>): Int = when (ability(run)) {
        "gold-boost" -> jsRound(g * 1.25)
        "luck-boost" -> jsRound(g * 1.10)
        "double-gold" -> if (dice.chance(0.10)) { log.add("✨ Gilded Touch — gold doubled!"); g * 2 } else g
        else -> g
    }

    internal fun xp(run: Run, xp: Int) = if (ability(run) == "xp-boost") jsRound(xp * 1.2) else xp

    internal fun kill(run: Run, log: MutableList<String>) {
        when (ability(run)) {
            "heal-kill" -> { run.hp = minOf(run.maxHp, run.hp + 8); log.add("✨ Spirit heals 8 HP on kill!") }
            "sp-kill" -> { run.sp = minOf(run.maxSp, run.sp + 3); log.add("✨ Spirit restores 3 SP on kill!") }
        }
    }

    /** A new floor: Purifying Song. */
    fun newFloor(run: Run): String? {
        if (ability(run) != "corruption") return null
        var did = false
        run.corruption?.let { c -> if (c > 0) { run.corruption = maxOf(0, c - 5); did = true } }
        if (run.forestCorruption > 0) { run.forestCorruption = maxOf(0, run.forestCorruption - 5); did = true }
        return if (did) "✨ Purifying Song reduces corruption by 5%." else null
    }
}
