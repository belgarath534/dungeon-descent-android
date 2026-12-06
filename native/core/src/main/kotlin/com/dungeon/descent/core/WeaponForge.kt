package com.dungeon.descent.core

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * WEAPON FORGE SYSTEM (WeaponForge.swift; Home → Forge): enemies drop
 * materials, and recipes turn them into weapons with a random special effect.
 */
object WeaponForge {
    data class Material(val id: String, val name: String, val icon: String, val desc: String, val rarity: String)
    data class Effect(val id: String, val name: String, val desc: String)
    data class Recipe(
        val id: String, val name: String, val icon: String, val atk: IntRange,
        /** Material id and count, in the web version's order. */
        val materials: List<Pair<String, Int>>,
        val desc: String,
    )

    /** FORGE_MATERIALS */
    val materials = listOf(
        Material("iron-scrap", "Iron Scrap", "🔩", "Common metal. Found everywhere.", "common"),
        Material("bone-shard", "Bone Shard", "🦴", "Brittle but sharp. From undead foes.", "common"),
        Material("wolf-fang", "Wolf Fang", "🐺", "Sharp and durable.", "common"),
        Material("goblin-gem", "Goblin Gem", "💎", "Stolen goods. Valuable.", "uncommon"),
        Material("frost-crystal", "Frost Crystal", "❄️", "Icy shard from frozen foes.", "uncommon"),
        Material("fire-ember", "Fire Ember", "🔥", "Still burning somehow.", "uncommon"),
        Material("shadow-dust", "Shadow Dust", "🌑", "Left behind by shadow creatures.", "rare"),
        Material("void-fragment", "Void Fragment", "🌀", "Unstable essence of the void.", "rare"),
        Material("dragon-scale", "Dragon Scale", "🐉", "Nearly indestructible.", "rare"),
    )

    /** FORGE_SPECIAL_EFFECTS. Shattering cracks the enemy's guard: each hit landed adds 2 damage, up to 10. */
    val effects = listOf(
        Effect("burn", "Burning", "15% chance to burn enemy for 5 dmg/turn for 3 turns."),
        Effect("lifesteal", "Life Steal", "Heal 10% of damage dealt."),
        Effect("crit-boost", "Keen Edge", "+10% critical hit chance."),
        Effect("poison", "Venomous", "20% chance to poison enemy for 4 dmg/turn for 3 turns."),
        Effect("gold-find", "Lucky", "Enemies drop +5 gold on kill."),
        Effect("sp-regen", "Arcane", "Restore 2 SP each time you attack."),
        Effect("armor-break", "Shattering", "Each hit cracks the enemy's guard: +2 damage per hit landed, up to +10."),
        Effect("double-hit", "Swift", "10% chance to attack twice."),
        Effect("thorns", "Thorned", "Reflect 15% of damage taken back to enemy."),
        Effect("execute", "Executioner", "+50% damage to enemies below 25% HP."),
    )

    /** FORGE_RECIPES */
    val recipes = listOf(
        Recipe("iron-blade", "Iron Blade", "⚔️", 8..14, listOf("iron-scrap" to 3), "A reliable blade forged from scrap metal."),
        Recipe("bone-dagger", "Bone Dagger", "🦴", 6..16, listOf("bone-shard" to 3), "Light and vicious. Fast strikes."),
        Recipe("fang-sword", "Fang Sword", "🐺", 10..18, listOf("wolf-fang" to 2, "iron-scrap" to 2), "Serrated like a beast's jaw."),
        Recipe("frost-blade", "Frost Blade", "❄️", 12..20, listOf("frost-crystal" to 2, "iron-scrap" to 2), "Chills to the bone."),
        Recipe("ember-sword", "Ember Sword", "🔥", 14..22, listOf("fire-ember" to 2, "iron-scrap" to 2), "Burns with an inner fire."),
        Recipe("shadow-blade", "Shadow Blade", "🌑", 16..26, listOf("shadow-dust" to 2, "bone-shard" to 2), "Strikes from the darkness."),
        Recipe("void-cleaver", "Void Cleaver", "🌀", 18..30, listOf("void-fragment" to 2, "goblin-gem" to 1), "Tears through reality itself."),
        Recipe("dragon-blade", "Dragon Blade", "🐉", 22..36, listOf("dragon-scale" to 2, "fire-ember" to 1), "The pinnacle of forged weapons."),
    )

    fun material(id: String) = materials.firstOrNull { it.id == id }
    fun effect(id: String) = effects.firstOrNull { it.id == id }

    // Stash (dd_forge_stash)

    fun stash(store: GameStore): Map<String, Int> {
        val o = store.getItem("dd_forge_stash")?.let { runCatching { GameJson.parseToJsonElement(it) as JsonObject }.getOrNull() } ?: return emptyMap()
        return o.mapNotNull { (k, v) -> v.asNumber()?.toInt()?.let { k to it } }.toMap().filterValues { it > 0 }
    }

    private val intMap = MapSerializer(String.serializer(), Int.serializer())

    internal fun save(stash: Map<String, Int>, store: GameStore) =
        store.setItem("dd_forge_stash", GameJson.encodeToString(intMap, stash.filterValues { it > 0 }))

    fun add(id: String, count: Int = 1, store: GameStore) {
        val s = stash(store).toMutableMap()
        s[id] = (s[id] ?: 0) + count
        save(s, store)
    }

    /** tryDropMaterial: 15% on a kill. Only commons before floor 5, and no rares before floor 8. */
    fun drop(floor: Int, store: GameStore, dice: Dice): Material? {
        if (!dice.chance(0.15)) return null
        val pool = when {
            floor >= 8 -> materials
            floor >= 5 -> materials.filter { it.rarity != "rare" }
            else -> materials.filter { it.rarity == "common" }
        }
        val m = pool[dice.roll(0..pool.size - 1)]
        add(m.id, store = store)
        return m
    }

    fun canCraft(r: Recipe, stash: Map<String, Int>) = r.materials.all { (id, n) -> (stash[id] ?: 0) >= n }

    /** "🔩 Iron Scrap x3, 🦴 Bone Shard x2" */
    fun needs(r: Recipe) = r.materials.joinToString(", ") { (id, n) ->
        val mat = material(id)
        "${mat?.icon ?: ""} ${mat?.name ?: id} x$n"
    }

    // Crafting

    /** forgeCraft: spends the materials and forges the weapon with a random effect. */
    fun craft(id: String, store: GameStore, dice: Dice, now: Long = System.currentTimeMillis()): Item? {
        val r = recipes.firstOrNull { it.id == id } ?: return null
        val s = stash(store).toMutableMap()
        if (!canCraft(r, s)) return null
        for ((mid, n) in r.materials) s[mid] = (s[mid] ?: 0) - n
        save(s, store)
        val fx = effects[dice.roll(0..effects.size - 1)]
        val w = Item(id = "${r.id}_$now", name = r.name, icon = r.icon, type = "weapon", desc = r.desc,
            atkBonus = r.atk.first, atkBase = listOf(r.atk.first, r.atk.last), level = 1,
            extra = mapOf(
                "atkRange" to JsonArray(listOf(JsonPrimitive(r.atk.first.toDouble()), JsonPrimitive(r.atk.last.toDouble()))),
                "forgeRecipe" to JsonPrimitive(r.id),
            ))
        return apply(fx, w, r)
    }

    internal fun apply(fx: Effect, w: Item, recipe: Recipe): Item = w.copy(
        desc = "${recipe.desc} [${fx.name}: ${fx.desc}]",
        extra = w.extra + ("forgeEffect" to JsonPrimitive(fx.id)) + ("forgeEffectName" to JsonPrimitive(fx.name)),
    )

    /** forgeReroll: 2 Iron Scraps for a new effect. Null when you're short. */
    fun reroll(w: Item, store: GameStore, dice: Dice): Item? {
        val s = stash(store).toMutableMap()
        if ((s["iron-scrap"] ?: 0) < 2) return null
        val rid = w.extra["forgeRecipe"].asString() ?: return null
        val r = recipes.firstOrNull { it.id == rid } ?: return null
        s["iron-scrap"] = (s["iron-scrap"] ?: 0) - 2
        save(s, store)
        return apply(effects[dice.roll(0..effects.size - 1)], w, r)
    }

    /**
     * forgeKeep: into the global inventory, counted for The Forger achievements.
     * A second forged Iron Blade is named for its effect ("Iron Blade (Burning)").
     */
    fun keep(w: Item, store: GameStore): Item {
        val inv = GlobalInventory(store)
        val names = inv.items.filter { it.isWeapon }.map { it.name }.toSet()
        var item = w
        if (item.name in names) {
            val base = "${w.name} (${w.forgeEffectName ?: "Forged"})"
            item = item.copy(name = base)
            var n = 2
            while (item.name in names) { item = item.copy(name = "$base $n"); n++ }
        }
        inv.add(item)
        store.setItem("dd_forge_count", (count(store) + 1).toString())
        return item
    }

    fun count(store: GameStore) = store.getItem("dd_forge_count")?.toIntOrNull() ?: 0

    // In combat

    internal fun fx(run: Run) = run.equippedWeapon?.forgeEffect

    /** Keen Edge */
    internal fun critBonus(run: Run) = if (fx(run) == "crit-boost") 0.10 else 0.0

    /** Executioner and Shattering, on the damage of a hit. */
    internal fun damage(run: Run, dmg: Int, log: MutableList<String>): Int {
        val e = run.enemy ?: return dmg
        return when (fx(run)) {
            "execute" -> if (e.hp.toDouble() / maxOf(1, e.maxHp) < 0.25) {
                log.add("🔨 Executioner — +50% damage to the weakened foe!")
                jsRound(dmg * 1.5)
            } else dmg
            "armor-break" -> dmg + minOf(10, e.hitsTaken * 2)
            else -> dmg
        }
    }

    /** Effects after a landed hit: burn, poison, life steal, SP and a second strike. */
    internal fun afterHit(run: Run, dmg: Int, dice: Dice, log: MutableList<String>) {
        val f = fx(run) ?: return
        val e = run.enemy ?: return
        if (dmg <= 0) return
        when (f) {
            "burn" -> if (!e.isDead && dice.chance(0.15)) {
                e.dotDamage = 5; e.dotTurns = maxOf(e.dotTurns, 3)
                log.add("🔥 Your blade sets ${e.name} burning — 5 damage a turn for 3 turns!")
            }
            "poison" -> if (!e.isDead && dice.chance(0.20)) {
                e.dotDamage = maxOf(e.dotDamage, 4); e.dotTurns = maxOf(e.dotTurns, 3)
                log.add("🐍 Venom seeps in — ${e.name} is poisoned!")
            }
            "lifesteal" -> {
                val h = maxOf(1, jsRound(dmg * 0.10))
                if (run.hp < run.maxHp) {
                    run.hp = minOf(run.maxHp, run.hp + h)
                    log.add("🩸 Life Steal heals $h HP.")
                }
            }
            "sp-regen" -> run.sp = minOf(run.maxSp, run.sp + 2)
            "double-hit" -> if (!e.isDead && dice.chance(0.10)) {
                e.hp = maxOf(0, e.hp - dmg)
                log.add("⚡ Swift — you strike twice for another $dmg!")
            }
        }
    }

    /** Thorned: 15% of the damage you take goes back. */
    internal fun thorns(run: Run, taken: Int) = if (fx(run) == "thorns" && taken > 0) jsRound(taken * 0.15) else 0

    /** Lucky: 5 more gold a kill. */
    internal fun gold(run: Run) = if (fx(run) == "gold-find") 5 else 0
}

val Item.forgeEffect: String? get() = extra["forgeEffect"].asString()
val Item.forgeEffectName: String? get() = extra["forgeEffectName"].asString() ?: forgeEffect?.let { WeaponForge.effect(it)?.name }
