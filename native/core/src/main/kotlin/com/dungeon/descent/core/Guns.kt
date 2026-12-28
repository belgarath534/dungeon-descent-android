package com.dungeon.descent.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.ceil

/** A gun (GUN_DEFS). */
data class Gun(
    val id: String, val name: String, val icon: String, val tier: Int, val damage: IntRange,
    /** Shots per charge before the reload. */
    val shots: Int,
    /** Reload, in seconds. */
    val cooldown: Int,
    val desc: String, val diamondCost: Int, val parts: List<String>,
    /** 12.2: what a shot does besides damage (pin, burn, spread, chain). */
    val effect: String? = null,
) {
    /** The parts it takes, counted ("barrel": 2 …). */
    val partCounts: Map<String, Int> get() = parts.groupingBy { it }.eachCount()
}

/**
 * GUNS: crafted from parts at Home, bought with diamonds at the Blacksmith,
 * and fired in fights. Charging is free; each shot is your turn; after the
 * last shot the gun reloads. Saved like the web version (dd_gun_parts,
 * dd_owned_guns, dd_equipped_gun).
 */
object Guns {
    data class Part(val id: String, val name: String, val icon: String, val desc: String)

    val parts = listOf(
        Part("barrel", "Gun Barrel", "🔩", "A steel barrel. Part of a gun."),
        Part("mechanism", "Firing Mechanism", "⚙️", "The internal firing component."),
        Part("stock", "Gun Stock", "🪵", "A wooden stock for grip and stability."),
        Part("trigger", "Trigger Assembly", "🔧", "The trigger and firing pin assembly."),
    )

    fun part(id: String) = parts.firstOrNull { it.id == id }

    private fun g(id: String, name: String, icon: String, tier: Int, dmg: IntRange, shots: Int, cd: Int, cost: Int,
                  parts: List<String>, desc: String, effect: String? = null) = Gun(id, name, icon, tier, dmg, shots, cd, desc, cost, parts, effect)

    val all: List<Gun> = listOf(
        g("flintlock", "Flintlock Pistol", "🔫", 1, 18..28, 1, 15, 5, listOf("barrel", "mechanism", "stock", "trigger"),
            "A classic single-shot flintlock. Reliable, slow. Must recharge after every shot."),
        g("revolver", "Revolver", "🔫", 2, 28..42, 1, 12, 10, listOf("barrel", "mechanism", "stock", "trigger"),
            "A six-chamber revolver. More power, slightly faster cooldown than the flintlock."),
        g("sawedoff", "Sawed-Off Shotgun", "💥", 3, 45..70, 1, 18, 18, listOf("barrel", "barrel", "mechanism", "trigger"),
            "Devastating at close range. Highest single-shot damage but longest cooldown."),
        g("repeater", "Repeater Rifle", "🔫", 4, 32..48, 3, 15, 28, listOf("barrel", "mechanism", "mechanism", "stock", "trigger"),
            "Fire 3 shots before reloading. Solid damage, good rhythm."),
        g("autorifle", "Automatic Rifle", "⚡", 5, 40..58, 5, 20, 45, listOf("barrel", "barrel", "mechanism", "mechanism", "stock", "trigger"),
            "Five shots before reload. High sustained damage output."),
        g("ak47", "AK-47", "☠️", 6, 65..95, 8, 25, 80, listOf("barrel", "barrel", "mechanism", "mechanism", "mechanism", "stock", "stock", "trigger"),
            "The god of guns. 8 shots before reload. Highest damage in the game. Extremely rare."),
        g("musket", "Musket", "🔫", 2, 55..80, 1, 22, 14, listOf("barrel", "stock", "trigger"),
            "Old school single shot. Massive damage but the longest cooldown of any single shot weapon. One shot, one kill."),
        g("doublebarrel", "Double Barrel Shotgun", "💥", 3, 38..55, 2, 16, 20, listOf("barrel", "barrel", "stock", "trigger"),
            "Two barrels, two shots, then reload. More controlled than the sawed-off. Two bangs before the silence."),
        g("sniper", "Sniper Rifle", "🎯", 5, 70..100, 1, 20, 50, listOf("barrel", "barrel", "mechanism", "stock", "trigger"),
            "Highest single shot damage in the game. One bullet. Make it count."),
        g("machinepistol", "Machine Pistol", "⚡", 4, 15..25, 10, 18, 35, listOf("barrel", "mechanism", "mechanism", "stock", "trigger"),
            "Weak per shot but 10 shots before reloading. Sustained pressure. Never lets the enemy breathe."),
        g("crossbow", "Crossbow", "🏹", 2, 25..40, 1, 10, 12, listOf("barrel", "stock", "trigger"),
            "Silent. Deadly. Fastest cooldown of any gun. A fantasy weapon in a dark dungeon — it fits perfectly."),
        g("magnum", "Magnum", "🔫", 3, 40..60, 1, 13, 22, listOf("barrel", "mechanism", "stock", "trigger"),
            "The revolver's bigger, angrier brother. More damage, slightly longer cooldown. A serious weapon."),
        g("glock", "Glock", "🔫", 3, 22..35, 3, 11, 18, listOf("barrel", "mechanism", "stock", "trigger"),
            "Reliable, fast, no nonsense. 3 shots before reload, short cooldown. The everyday carry of dungeon weapons."),
        // 12.2: four guns that do more than damage.
        g("harpoon", "Harpoon Gun", "🪝", 3, 30..45, 1, 14, 24, listOf("barrel", "mechanism", "stock", "trigger"),
            "Fires a barbed harpoon on a chain. It pins the enemy in place: it loses its next turn. Bosses break free half the time.", "pin"),
        g("flaregun", "Flare Gun", "🎆", 2, 15..24, 2, 12, 15, listOf("barrel", "mechanism", "trigger"),
            "Two burning flares. Weak on impact, but the enemy burns for 8 damage a turn for 3 turns.", "burn"),
        g("blunderbuss", "Blunderbuss", "💥", 4, 30..46, 1, 17, 30, listOf("barrel", "barrel", "mechanism", "stock", "trigger"),
            "A brass funnel full of everything. In an ambush the spray hits every enemy at once.", "spread"),
        g("teslacoil", "Tesla Coil", "⚡", 5, 20..30, 6, 22, 55, listOf("barrel", "mechanism", "mechanism", "mechanism", "stock", "trigger"),
            "Six crackling bolts. Every shot in a row in the same fight hits harder, up to double damage.", "chain"),
    )

    /** 12.2: how each gun sounds: the shot's file and pitch, and an echo or a second sound after it. */
    data class ShotSound(val file: String, val pitch: Double, val after: String? = null, val afterPitch: Double = 1.0,
                         val afterDelay: Double = 0.0, val afterVolume: Float = 0.5f)

    fun sound(id: String): ShotSound {
        val shot = "sfx-gun-shot.mp3"
        return when (id) {
            "flintlock" -> ShotSound(shot, 0.95, "sfx-gun-charge.mp3", 0.7, 0.25, 0.35f)
            "revolver" -> ShotSound("sfx-gun-revolver.mp3", 1.0)
            "magnum" -> ShotSound(shot, 0.82, shot, 0.6, 0.18, 0.3f)
            "glock" -> ShotSound(shot, 1.25)
            "machinepistol" -> ShotSound(shot, 1.45)
            "musket" -> ShotSound(shot, 0.72, shot, 0.5, 0.3, 0.35f)
            "sawedoff" -> ShotSound(shot, 0.68, "sfx-heavy-hit.mp3", 0.8, 0.04, 0.6f)
            "doublebarrel" -> ShotSound(shot, 0.78, shot, 0.8, 0.12, 0.7f)
            "repeater" -> ShotSound("sfx-gun-repeater.mp3", 1.0)
            "autorifle" -> ShotSound(shot, 1.2)
            "ak47" -> ShotSound(shot, 0.9, shot, 0.95, 0.08, 0.55f)
            "sniper" -> ShotSound(shot, 0.6, shot, 0.45, 0.45, 0.3f)
            "crossbow" -> ShotSound("sfx-attack.mp3", 1.35)
            "harpoon" -> ShotSound(shot, 0.75, "sfx-heavy-hit.mp3", 0.7, 0.22, 0.7f)
            "flaregun" -> ShotSound("sfx-firework.mp3", 1.1, "sfx-enemy-fire.mp3", 1.0, 0.3, 0.4f)
            "blunderbuss" -> ShotSound(shot, 0.58, shot, 0.7, 0.05, 0.65f)
            "teslacoil" -> ShotSound("sfx-gun-charge.mp3", 1.7, "sfx-enemy-fire.mp3", 1.5, 0.06, 0.5f)
            else -> ShotSound(shot, 1.0)
        }
    }

    fun gun(id: String) = all.firstOrNull { it.id == id }

    // Saves

    internal val strings = ListSerializer(String.serializer())

    fun partCounts(store: GameStore): Map<String, Int> {
        val o = store.getItem("dd_gun_parts")?.let { runCatching { GameJson.parseToJsonElement(it).jsonObject }.getOrNull() } ?: return emptyMap()
        return o.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.let { k to it.toInt() } }.toMap()
    }

    internal fun savePartCounts(p: Map<String, Int>, store: GameStore) =
        store.setItem("dd_gun_parts", JsonObject(p.mapValues { JsonPrimitive(it.value) }).toString())

    fun addPart(id: String, store: GameStore) {
        val p = partCounts(store).toMutableMap()
        p[id] = (p[id] ?: 0) + 1
        savePartCounts(p, store)
    }

    fun owned(store: GameStore): List<String> =
        store.getItem("dd_owned_guns")?.let { runCatching { GameJson.decodeFromString(strings, it) }.getOrNull() } ?: emptyList()

    internal fun addOwned(id: String, store: GameStore) {
        val o = owned(store)
        if (id in o) return
        store.setItem("dd_owned_guns", GameJson.encodeToString(strings, o + id))
    }

    /** The equipped gun, at its rarity (12.8). */
    fun equipped(store: GameStore): Gun? = store.getItem("dd_equipped_gun")?.let(::gun)?.let { atRarity(it, store) }

    // 12.8 rarity and selling back (Pinkalicious), the iPhone's swift_gun_rarity.
    internal const val rarityKey = "swift_gun_rarity"

    fun rarities(store: GameStore): Map<String, Int> {
        val o = store.getItem(rarityKey)?.let { runCatching { GameJson.parseToJsonElement(it).jsonObject }.getOrNull() } ?: return emptyMap()
        return o.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.doubleOrNull?.let { k to it.toInt() } }.toMap()
    }

    internal fun saveRarities(r: Map<String, Int>, store: GameStore) =
        store.setItem(rarityKey, JsonObject(r.mapValues { JsonPrimitive(it.value) }).toString())

    /** The gun's rarity tier (0 Common … 5 Mythic). */
    fun rarity(id: String, store: GameStore): Int = (rarities(store)[id] ?: 0).coerceIn(0, Rarity.tiers.size - 1)

    /** The gun with its rarity's damage boost (the same multipliers as weapons). */
    fun atRarity(g: Gun, store: GameStore): Gun {
        val i = rarity(g.id, store)
        if (i <= 0) return g
        val t = Rarity.tiers[i]
        val lo = jsRound(g.damage.first * t.multiplier)
        val hi = maxOf(lo, jsRound(g.damage.last * t.multiplier))
        return g.copy(name = "${t.label} ${g.name}", damage = lo..hi)
    }

    /** Diamonds for the next rarity, null at Mythic. */
    fun rarityUpCost(g: Gun, store: GameStore): Int? {
        val i = rarity(g.id, store)
        return if (i < Rarity.tiers.size - 1) maxOf(3, g.diamondCost / 2) * (i + 1) else null
    }

    fun raiseRarity(id: String, wallet: Wallet, store: GameStore): String {
        val g = gun(id)
        if (g == null || id !in owned(store)) return "You don't own that gun."
        val cost = rarityUpCost(g, store) ?: return "The ${g.name} is already Mythic."
        if (!wallet.spendDiamonds(cost)) return "Not enough diamonds. You need $cost to upgrade the ${g.name}."
        val next = rarity(id, store) + 1
        saveRarities(rarities(store) + (id to next), store)
        val now = atRarity(g, store)
        return "You upgraded the ${g.name} to ${Rarity.tiers[next].label}! It now hits for ${now.damage.first} to ${now.damage.last}."
    }

    /** Half its diamond price. */
    fun sellPrice(g: Gun): Int = maxOf(1, g.diamondCost / 2)

    /** Sells a gun you own (not the equipped one). Its rarity goes with it. */
    fun sell(id: String, wallet: Wallet, store: GameStore): String {
        val g = gun(id)
        if (g == null || id !in owned(store)) return "You don't own that gun."
        if (equipped(store)?.id == id) return "Unequip the ${g.name} before selling it."
        store.setItem("dd_owned_guns", GameJson.encodeToString(strings, owned(store).filter { it != id }))
        saveRarities(rarities(store) - id, store)
        val price = sellPrice(g)
        wallet.addDiamonds(price)
        return "You sold the ${g.name} for $price diamonds."
    }

    fun equip(id: String?, store: GameStore) {
        if (id != null && id in owned(store)) store.setItem("dd_equipped_gun", id) else store.removeItem("dd_equipped_gun")
    }

    fun canCraft(g: Gun, store: GameStore): Boolean {
        val have = partCounts(store)
        return g.partCounts.all { (have[it.key] ?: 0) >= it.value }
    }

    /** craftGunFromParts */
    fun craft(id: String, store: GameStore): String {
        val g = gun(id) ?: return ""
        if (id in owned(store)) return "You already own the ${g.name}."
        if (!canCraft(g, store)) return "Not enough parts to craft the ${g.name}."
        val have = partCounts(store).toMutableMap()
        for ((p, n) in g.partCounts) have[p] = (have[p] ?: 0) - n
        savePartCounts(have, store)
        addOwned(id, store)
        return "You crafted the ${g.name}! Equip it below."
    }

    /** buyGunWithDiamonds */
    fun buy(id: String, wallet: Wallet, store: GameStore): String {
        val g = gun(id) ?: return ""
        if (id in owned(store)) return "You already own the ${g.name}."
        if (!wallet.spendDiamonds(g.diamondCost)) return "Not enough diamonds. You need ${g.diamondCost} diamonds to buy the ${g.name}."
        addOwned(id, store)
        return "You bought the ${g.name}! Equip it below."
    }

    /** Gun part drop: 8% of dungeon kills. */
    fun drop(store: GameStore, dice: Dice): Part? {
        if (!dice.chance(0.08)) return null
        val p = parts[dice.roll(0..parts.size - 1)]
        addPart(p.id, store)
        return p
    }

    /** A shot's damage, with your attack bonus as a percentage like the web version. */
    fun damage(g: Gun, atkBonus: Int, dice: Dice) = maxOf(1, jsRound(dice.roll(g.damage) * (1 + atkBonus / 100.0)))

    /** A shot in a dungeon fight: it lands on your target, then the enemy answers. */
    fun shoot(run: Run, g: Gun, dice: Dice, options: Combat.Options = Combat.Options()): TurnResult {
        val r = TurnResult()
        if (!run.inCombat || run.enemy == null) { r.acted = false; return r }
        // 12.2: frozen, you can't pull the trigger: the turn passes.
        if (run.frozen) {
            run.frozen = false
            r.log += "You are frozen and cannot fire! The turn passes."
            return Combat.finishTurn(run, r, skipEnemy = false, dice = dice, options = options)
        }
        var dmg = Prestige.hit(run, damage(g, run.atkBonus, dice))
        // 12.2: the Tesla Coil builds charge with every shot in a row.
        if (g.effect == "chain") {
            val n = minOf(4, run.fight.teslaShots ?: 0)
            dmg = jsRound(dmg * (1 + 0.25 * n))
            run.fight.teslaShots = n + 1
        } else {
            run.fight.teslaShots = null
        }
        r.playerDamage = dmg
        r.log += "${g.icon} ${g.name} fires! $dmg damage!"
        Combat.dealDamage(run, dmg, r.log)
        effect(g, run, dmg, dice, r.log)
        return Combat.finishTurn(run, r, skipEnemy = false, dice = dice, options = options)
    }

    /** 12.2: what the newer guns do besides damage. */
    internal fun effect(g: Gun, run: Run, dmg: Int, dice: Dice, log: MutableList<String>) {
        val fx = g.effect ?: return
        val e = run.enemy?.copy() ?: return
        if (e.isDead) return
        when (fx) {
            "pin" -> if (!e.isBoss || dice.chance(0.5)) {
                e.stunTurns = maxOf(e.stunTurns, 1)
                log += "🪝 The harpoon pins ${e.name} in place! It loses its next turn."
            } else log += "🪝 ${e.name} tears the harpoon loose."
            "burn" -> {
                e.dotDamage = maxOf(e.dotDamage, 8)
                e.dotTurns = maxOf(e.dotTurns, 3)
                log += "🎆 ${e.name} catches fire! It burns for 8 a turn for 3 turns."
            }
            "spread" -> if (run.foes.isNotEmpty()) {
                val splash = maxOf(1, dmg * 6 / 10)
                run.foes = run.foes.map { it.copy(hp = maxOf(0, it.hp - splash)) }
                log += "💥 The spray hits the rest of the ambush for $splash each!"
            }
            "chain" -> run.fight.teslaShots?.let { if (it > 1) log += "⚡ The coil crackles hotter. Shot $it in a row." }
        }
        run.enemy = e
    }
}

/**
 * The gun's charge and reload, shared by every mode like the web version's
 * _gunState: charge (free), shoot until empty, then reload for its seconds.
 */
data class GunState(
    var charged: Boolean = false,
    var shotsLeft: Int = 0,
    /** When the reload ends (seconds since 1970), 0 when not reloading. */
    var reloadUntil: Double = 0.0,
) {
    fun reloading(now: Double = System.currentTimeMillis() / 1000.0) = maxOf(0, ceil(reloadUntil - now).toInt())

    sealed class Step {
        data object Charged : Step()
        data object Fire : Step()
        data class Reloading(val seconds: Int) : Step()
    }

    /** What the gun button does now: charge it, fire it, or wait. [now] is seconds since 1970. */
    fun pull(g: Gun, now: Double = System.currentTimeMillis() / 1000.0): Step {
        val wait = reloading(now)
        if (wait > 0) return Step.Reloading(wait)
        reloadUntil = 0.0
        if (!charged || shotsLeft <= 0) {
            charged = true
            shotsLeft = g.shots
            return Step.Charged
        }
        shotsLeft -= 1
        if (shotsLeft <= 0) {
            charged = false
            reloadUntil = now + g.cooldown
        }
        return Step.Fire
    }

    /** A kill drops the charge with no reload (as in the web version). */
    fun reset() { charged = false; shotsLeft = 0; reloadUntil = 0.0 }
}
