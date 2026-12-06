package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.ZoneId

/**
 * ALCHEMY SYSTEM (Alchemy.swift; Home → Alchemy): buy ingredients or find them
 * on kills, brew potions. Alchemists brew stronger potions and two recipes of
 * their own; anyone else's brew goes wrong one time in five. Also the
 * tactical potions (Mirror Flask, Rage Tonic …) that the shops sell.
 */
object Alchemy {
    data class Ingredient(val id: String, val name: String, val icon: String, val cost: Int, val desc: String)

    class Recipe(
        val id: String, val name: String, val icon: String,
        val ingredients: List<Pair<String, Int>>,
        val desc: String,
        val alchemistOnly: Boolean = false,
        /** The potion, brewed by an Alchemist or not. */
        internal val craft: (Boolean) -> Item,
    )

    /** Potion effects that last beyond one fight, like the web version's DS._ fields. */
    @Serializable
    data class Brews(
        var burnNext: Boolean = false, var stunNext: Boolean = false,
        var dodge: Double = 0.0, var dodgeTurns: Int = 0, var mirror: Boolean = false,
        var phantomTurns: Int = 0, var gravityTurns: Int = 0,
        var leech: Double = 0.0, var leechTurns: Int = 0, var rageTurns: Int = 0, var fogTurns: Int = 0,
        var timeStop: Int = 0, var corrDamage: Int = 0, var corrTurns: Int = 0,
    )

    /** ALCHEMY_INGREDIENTS */
    val ingredients = listOf(
        Ingredient("bone-powder", "Bone Powder", "🦴", 8, "Ground from undead remains. Common drop from skeleton enemies."),
        Ingredient("glowing-shroom", "Glowing Mushroom", "🍄", 10, "Found in dark dungeon corners. Bioluminescent properties."),
        Ingredient("blood-vial", "Blood Vial", "🩸", 12, "Carefully collected from fallen enemies. Rare drop."),
        Ingredient("void-herb", "Void Herb", "🌿", 14, "Grows only in void-touched dungeons. Resonates with dark magic."),
        Ingredient("crystal-dust", "Crystal Dust", "💎", 10, "Ground from dungeon crystals. Magical conductor."),
        Ingredient("ember-shard", "Ember Shard", "🔥", 12, "Drops from fire enemies. Still warm to the touch."),
        Ingredient("frost-crystal", "Frost Crystal", "❄️", 12, "Drops from ice enemies. Never melts."),
        Ingredient("shadow-essence", "Shadow Essence", "🌑", 15, "Extracted from shadow creatures. Absorbs light."),
        Ingredient("venom-gland", "Venom Gland", "🐍", 10, "Removed from serpent enemies. Handle with care."),
        Ingredient("storm-spark", "Storm Spark", "⚡", 18, "Rare lightning fragment. Crackles with energy."),
        Ingredient("moon-petal", "Moon Petal", "🌸", 16, "Blooms only in the deepest floors. Calming properties."),
        Ingredient("iron-dust", "Iron Dust", "⚙️", 6, "Ground iron from forge scraps. Fortifying."),
        Ingredient("corrupted-core", "Corrupted Core", "💜", 20, "From corrupted enemies. Unstable but powerful."),
        Ingredient("golden-honey", "Golden Honey", "🍯", 14, "From the dungeon hives. Sweet and restorative."),
    )

    fun ingredient(id: String) = ingredients.firstOrNull { it.id == id }

    internal fun potion(name: String, icon: String, heal: Int, desc: String, extra: Map<String, JsonElement> = emptyMap()) =
        Item(name = name, icon = icon, type = "potion", desc = desc, heal = heal, extra = extra)

    internal fun tactical(name: String, icon: String, type: String, desc: String, extra: Map<String, JsonElement> = emptyMap()) =
        Item(name = name, icon = icon, type = type, desc = desc, extra = extra)

    private fun n(v: Double) = JsonPrimitive(v)
    private fun n(v: Int) = JsonPrimitive(v.toDouble())
    private fun s(v: String) = JsonPrimitive(v)

    /** ALCHEMY_RECIPES */
    val recipes: List<Recipe> = listOf(
        Recipe("basic-health", "Health Potion", "🧪", listOf("bone-powder" to 1, "golden-honey" to 1), "Restores 40 HP.") { a ->
            potion("Health Potion", "🧪", if (a) 60 else 40, "Restores ${if (a) 60 else 40} HP.") },
        Recipe("greater-health", "Greater Potion", "💊", listOf("glowing-shroom" to 1, "bone-powder" to 1, "golden-honey" to 1),
            "Restores 80 HP. Alchemists: 120 HP.") { a ->
            potion("Greater Potion", "💊", if (a) 120 else 80, "Restores ${if (a) 120 else 80} HP.") },
        Recipe("spirit-tonic", "Spirit Tonic", "🔵", listOf("crystal-dust" to 1, "void-herb" to 1), "Restores 20 SP. Alchemists: 35 SP.") { a ->
            Item(name = "Spirit Tonic", icon = "🔵", type = "sp-potion", desc = "Restores ${if (a) 35 else 20} SP.", sp = if (a) 35 else 20) },
        Recipe("bloodfire", "Bloodfire Potion", "🔥", listOf("blood-vial" to 1, "ember-shard" to 1),
            "Restores 50 HP. Burns the next enemy for 8 damage per turn for 3 turns.") { a ->
            potion("Bloodfire Potion", "🔥", if (a) 70 else 50, "Heals and burns next enemy.", mapOf("applyEffect" to s("burn-next"))) },
        Recipe("glacier-tonic", "Glacier Tonic", "❄️", listOf("frost-crystal" to 1, "crystal-dust" to 1),
            "Restores 50 HP. Stuns the next enemy for 1 turn.") { a ->
            potion("Glacier Tonic", "❄️", if (a) 65 else 50, "Heals and stuns next enemy.", mapOf("applyEffect" to s("stun-next"))) },
        Recipe("void-draught", "Void Draught", "🌑", listOf("void-herb" to 1, "shadow-essence" to 1), "Restores 40 HP. Grants +10 ATK for 4 turns.") { a ->
            potion("Void Draught", "🌑", if (a) 55 else 40, "Heals and boosts ATK.",
                mapOf("applyEffect" to s("atk-boost"), "atkBoost" to n(if (a) 15 else 10), "boostTurns" to n(4))) },
        Recipe("antidote", "Antidote", "💚", listOf("venom-gland" to 1, "moon-petal" to 1), "Cures poison and restores 30 HP.") { a ->
            potion("Antidote", "💚", if (a) 50 else 30, "Cures poison and heals.", mapOf("applyEffect" to s("cure-poison"))) },
        Recipe("berserker-brew", "Berserker Brew", "💢", listOf("blood-vial" to 1, "storm-spark" to 1),
            "No HP restore. +25 ATK for 5 turns. Pure rage in a bottle.") { a ->
            potion("Berserker Brew", "💢", 0, "Massive ATK boost. No healing.",
                mapOf("applyEffect" to s("atk-boost"), "atkBoost" to n(if (a) 35 else 25), "boostTurns" to n(5))) },
        Recipe("ironflesh", "Ironflesh Tonic", "⚙️", listOf("iron-dust" to 2, "crystal-dust" to 1), "Restores 30 HP. +10 DEF for 4 turns.") { a ->
            potion("Ironflesh Tonic", "⚙️", if (a) 45 else 30, "Heals and boosts DEF.",
                mapOf("applyEffect" to s("def-boost"), "defBoost" to n(if (a) 15 else 10), "boostTurns" to n(4))) },
        Recipe("shadow-cloak", "Shadow Cloak", "🌒", listOf("shadow-essence" to 2, "void-herb" to 1), "No heal. 40% chance to dodge the next 3 attacks.") { a ->
            potion("Shadow Cloak", "🌒", 0, "Grants dodge chance for several turns.",
                mapOf("applyEffect" to s("dodge-buff"), "dodgeChance" to n(if (a) 0.55 else 0.40), "dodgeTurns" to n(if (a) 4 else 3))) },
        Recipe("storm-draught", "Storm Draught", "⚡", listOf("storm-spark" to 1, "crystal-dust" to 1), "Restores 35 HP. Next attack crits guaranteed.") { a ->
            potion("Storm Draught", "⚡", if (a) 50 else 35, "Heals and guarantees next crit.", mapOf("applyEffect" to s("next-crit"))) },
        Recipe("corrupted-brew", "Corrupted Brew", "💜", listOf("corrupted-core" to 1, "blood-vial" to 1),
            "Deals 40 damage to enemy. Heals you for same amount. Dangerous.") { a ->
            potion("Corrupted Brew", "💜", 0, "Steals life from enemy.", mapOf("applyEffect" to s("life-steal"), "stealAmt" to n(if (a) 60 else 40))) },
        Recipe("mirror-flask-r", "Mirror Flask", "🪞", listOf("crystal-dust" to 1, "shadow-essence" to 1), "Reflects next enemy attack back at them.") {
            tactical("Mirror Flask", "🪞", "mirror-flask", "Reflects next enemy attack.") },
        Recipe("phantom-potion-r", "Phantom Potion", "👻", listOf("void-herb" to 1, "moon-petal" to 1), "Untargetable for 2 turns. Alchemists: 3 turns.") { a ->
            tactical("Phantom Potion", "👻", "phantom-potion", "Untargetable for ${if (a) 3 else 2} turns.", mapOf("phantomTurns" to n(if (a) 3 else 2))) },
        Recipe("gravity-tonic-r", "Gravity Tonic", "🌀", listOf("crystal-dust" to 2, "iron-dust" to 1), "Enemy ATK drops to 1 for 3 turns.") { a ->
            tactical("Gravity Tonic", "🌀", "gravity-tonic", "Crushes enemy ATK for ${if (a) 4 else 3} turns.", mapOf("gravityTurns" to n(if (a) 4 else 3))) },
        Recipe("leech-brew-r", "Leech Brew", "🩸", listOf("blood-vial" to 1, "void-herb" to 1), "30% life steal per hit for 4 turns.") { a ->
            tactical("Leech Brew", "🩸", "leech-brew", "Life steal per hit for ${if (a) 5 else 4} turns.",
                mapOf("leechPct" to n(if (a) 0.45 else 0.30), "leechTurns" to n(if (a) 5 else 4))) },
        Recipe("rage-tonic-r", "Rage Tonic", "💢", listOf("ember-shard" to 1, "storm-spark" to 1), "Triple ATK, double damage taken for 3 turns.") { a ->
            tactical("Rage Tonic", "💢", "rage-tonic", "Triple ATK for ${if (a) 4 else 3} turns.", mapOf("rageTurns" to n(if (a) 4 else 3))) },
        Recipe("fog-flask-r", "Fog Flask", "🌫️", listOf("shadow-essence" to 1, "glowing-shroom" to 1), "Enemy 70% miss chance for 3 turns.") { a ->
            tactical("Fog Flask", "🌫️", "fog-flask", "Enemy misses 70% for ${if (a) 4 else 3} turns.", mapOf("fogTurns" to n(if (a) 4 else 3))) },
        Recipe("time-potion-r", "Time Potion", "⌛", listOf("crystal-dust" to 2, "moon-petal" to 1), "2 free attacks this turn. Alchemists: 3.") { a ->
            tactical("Time Potion", "⌛", "time-potion", "${if (a) 3 else 2} free attacks this turn.", mapOf("freeAttacks" to n(if (a) 3 else 2))) },
        Recipe("corruption-flask-r", "Corruption Flask", "💜", listOf("corrupted-core" to 1, "void-herb" to 1),
            "20 corruption damage to enemy per turn for 4 turns.") { a ->
            tactical("Corruption Flask", "💜", "corruption-flask", "Corruption damage per turn.",
                mapOf("corrDmg" to n(if (a) 30 else 20), "corrTurns" to n(if (a) 5 else 4))) },
        Recipe("elixir-of-life", "Elixir of Life", "✨", listOf("glowing-shroom" to 2, "moon-petal" to 2, "golden-honey" to 2),
            "ALCHEMIST ONLY. Fully restores HP and SP.", alchemistOnly = true) {
            potion("Elixir of Life", "✨", 9999, "Fully restores HP and SP.", mapOf("restoreSP" to JsonPrimitive(true))) },
        Recipe("philosophers", "Philosopher's Brew", "⭐",
            listOf("corrupted-core" to 1, "storm-spark" to 1, "shadow-essence" to 1, "crystal-dust" to 1),
            "ALCHEMIST ONLY. +5 permanent ATK, DEF, and SP for this run.", alchemistOnly = true) {
            potion("Philosopher's Brew", "⭐", 0, "Permanent stat boost this run.", mapOf("applyEffect" to s("perm-buff"))) },
    )

    /** What a non-Alchemist sometimes gets instead. */
    internal val mishaps = listOf(
        potion("Unstable Brew", "🧪", 25, "Something went wrong. Heals 25 HP."),
        potion("Mystery Tonic", "❓", 50, "Tastes odd. Heals 50 HP."),
        potion("Lucky Accident", "🍀", 0, "Somehow gives next crit.", mapOf("applyEffect" to s("next-crit"))),
    )

    fun recipes(alchemist: Boolean) = recipes.filter { alchemist || !it.alchemistOnly }

    // Ingredients (dd_alchemy_ingredients)

    private val intMap = MapSerializer(String.serializer(), Int.serializer())

    fun stock(store: GameStore): Map<String, Int> {
        val o = store.getItem("dd_alchemy_ingredients")?.let { runCatching { GameJson.parseToJsonElement(it) as JsonObject }.getOrNull() } ?: return emptyMap()
        return o.mapNotNull { (k, v) -> v.asNumber()?.toInt()?.let { k to it } }.toMap().filterValues { it > 0 }
    }

    internal fun save(stock: Map<String, Int>, store: GameStore) =
        store.setItem("dd_alchemy_ingredients", GameJson.encodeToString(intMap, stock.filterValues { it > 0 }))

    fun add(id: String, count: Int = 1, store: GameStore) {
        val s = stock(store).toMutableMap()
        s[id] = (s[id] ?: 0) + count
        save(s, store)
    }

    /** buyAlchemyIngredient */
    fun buy(id: String, store: GameStore, wallet: Wallet): String {
        val i = ingredient(id) ?: return ""
        if (!wallet.spendGold(i.cost)) return "Not enough gold. Need ${i.cost}g."
        add(id, store = store)
        return "Bought ${i.name}."
    }

    fun canCraft(r: Recipe, stock: Map<String, Int>) = r.ingredients.all { (id, n) -> (stock[id] ?: 0) >= n }

    fun needs(r: Recipe, stock: Map<String, Int>) = r.ingredients.joinToString(", ") { (id, n) ->
        "${ingredient(id)?.name ?: id} ×$n (have ${stock[id] ?: 0})"
    }

    data class Brewed(val potion: Item, /** The brew went wrong (non-Alchemists, 20%). */ val mishap: Boolean)

    /** craftAlchemyPotion: spends the ingredients and brews. */
    fun craft(id: String, alchemist: Boolean, store: GameStore, dice: Dice): Brewed? {
        val r = recipes.firstOrNull { it.id == id } ?: return null
        if (!alchemist && r.alchemistOnly) return null
        val s = stock(store).toMutableMap()
        if (!canCraft(r, s)) return null
        for ((iid, n) in r.ingredients) s[iid] = (s[iid] ?: 0) - n
        save(s, store)
        if (!alchemist && dice.chance(0.20)) return Brewed(mishaps[dice.roll(0..mishaps.size - 1)], true)
        return Brewed(r.craft(alchemist), false)
    }

    // Potions brewed outside a run (dd_alchemy_stored)

    private val itemList = ListSerializer(Item.serializer())

    fun stored(store: GameStore): List<Item> =
        store.getItem("dd_alchemy_stored")?.let { runCatching { GameJson.decodeFromString(itemList, it) }.getOrNull() } ?: emptyList()

    fun store(item: Item, store: GameStore) = store.setItem("dd_alchemy_stored", GameJson.encodeToString(itemList, stored(store) + item))

    /** A new run picks up what was brewed at home. Returns how many. */
    fun collect(run: Run, store: GameStore): Int {
        val all = stored(store)
        if (all.isEmpty()) return 0
        run.inventory.addAll(all)
        store.removeItem("dd_alchemy_stored")
        return all.size
    }

    // Drops (alchemyDropOnKill)

    /** 10% on a kill: an ingredient that suits the enemy, or a common one. */
    fun drop(e: Enemy, store: GameStore, dice: Dice): Ingredient? {
        if (!dice.chance(0.10)) return null
        val n = e.name.lowercase()
        fun has(vararg words: String) = words.any { n.contains(it) }
        val pool = mutableListOf<String>()
        if (has("skeleton", "bone", "undead")) pool.add("bone-powder")
        if (has("void")) pool.add("void-herb")
        if (has("shadow", "shade")) pool.add("shadow-essence")
        if (has("fire", "flame", "ember")) pool.add("ember-shard")
        if (has("frost", "ice", "frozen")) pool.add("frost-crystal")
        if (has("serpent", "snake", "cobra", "venom")) pool.add("venom-gland")
        if (has("corrupt")) pool.add("corrupted-core")
        pool += listOf("bone-powder", "glowing-shroom", "golden-honey")
        val id = pool[dice.roll(0..pool.size - 1)]
        add(id, store = store)
        return ingredient(id)
    }

    // Drinking

    internal fun num(i: Item, k: String): Double? = i.extra[k].asNumber()
    internal fun effect(i: Item): String? = i.extra["applyEffect"].asString()

    /** Whether a healing potion is still worth drinking at full health. */
    internal fun hasEffect(i: Item) = effect(i) != null || (i.heal ?: 0) >= 9999

    /** applyPotionEffect: what an alchemy potion does beyond healing. */
    internal fun applyEffect(i: Item, run: Run): String? {
        if ((i.heal ?: 0) >= 9999) {
            run.hp = run.maxHp
            if (i.extra["restoreSP"] == JsonPrimitive(true)) run.sp = run.maxSp
            // The Golden Elixir: a full heal and an attack boost.
            if (effect(i) == "atk-boost") {
                val b = (num(i, "atkBoost") ?: 8.0).toInt(); val t = (num(i, "boostTurns") ?: 3.0).toInt()
                run.tempAtk += b
                run.tempAtkTurns = maxOf(run.tempAtkTurns, t)
                return "🏆 ${i.name}! HP fully restored and ATK +$b for $t turns."
            }
            return "✨ ${i.name}! HP and SP fully restored."
        }
        return when (effect(i)) {
            "burn-next" -> { run.brews.burnNext = true; "🔥 Bloodfire active — the next enemy will burn for 3 turns!" }
            "stun-next" -> { run.brews.stunNext = true; "❄️ Glacier Tonic active — the next enemy will be stunned for a turn!" }
            "atk-boost" -> {
                val b = (num(i, "atkBoost") ?: 10.0).toInt(); val t = (num(i, "boostTurns") ?: 4.0).toInt()
                run.tempAtk += b
                run.tempAtkTurns = maxOf(run.tempAtkTurns, t)
                "💢 ATK +$b for $t turns!"
            }
            "def-boost" -> {
                val b = (num(i, "defBoost") ?: 10.0).toInt(); val t = (num(i, "boostTurns") ?: 4.0).toInt()
                run.tempDef += b
                run.tempDefTurns = maxOf(run.tempDefTurns, t)
                "⚙️ DEF +$b for $t turns!"
            }
            "cure-poison" -> { run.poisonTurns = 0; "💚 Poison cured!" }
            "next-crit" -> { run.markedKill = true; "⚡ Your next attack is a guaranteed critical hit!" }
            "dodge-buff" -> {
                run.brews.dodge = num(i, "dodgeChance") ?: 0.40
                run.brews.dodgeTurns = (num(i, "dodgeTurns") ?: 3.0).toInt()
                "🌒 Shadow Cloak! ${jsRound(run.brews.dodge * 100)}% dodge for ${run.brews.dodgeTurns} turns!"
            }
            "life-steal" -> {
                val e = run.enemy
                if (e == null || !run.inCombat) null else {
                    val steal = minOf(e.hp, (num(i, "stealAmt") ?: 40.0).toInt())
                    e.hp -= steal
                    run.hp = minOf(run.maxHp, run.hp + steal)
                    "💜 Corrupted Brew! Stole $steal life from ${e.name}!"
                }
            }
            "perm-buff" -> {
                run.atkBonus += 5
                run.defBonus += 5
                run.maxSp += 5
                run.sp = minOf(run.maxSp, run.sp + 5)
                "⭐ Philosopher's Brew! +5 ATK, +5 DEF and +5 max SP for the rest of this run!"
            }
            else -> null
        }
    }

    val tacticalTypes = setOf("mirror-flask", "phantom-potion", "gravity-tonic", "leech-brew", "rage-tonic", "fog-flask", "time-potion", "corruption-flask")

    /** The tactical potions. Null when the type isn't one of them; otherwise the outcome ([Inventory.Outcome.used] false when it can't be used now). */
    internal fun useTactical(i: Item, run: Run): Inventory.Outcome? {
        val combatOnly = Inventory.Outcome("Use this in combat.", used = false)
        val noEnemy = Inventory.Outcome("No enemy to target.", used = false)
        return when (i.type) {
            "mirror-flask" -> {
                if (!run.inCombat) return combatOnly
                run.brews.mirror = true
                Inventory.Outcome("🪞 Mirror Flask! The next hit the enemy deals will be reflected back at them.")
            }
            "phantom-potion" -> {
                if (!run.inCombat) return combatOnly
                val t = (num(i, "phantomTurns") ?: 2.0).toInt()
                run.brews.phantomTurns = t
                Inventory.Outcome("👻 Phantom Potion! You become untargetable for $t turns. Enemy attacks pass through you.")
            }
            "gravity-tonic" -> {
                val e = run.enemy
                if (!run.inCombat || e == null) return noEnemy
                val t = (num(i, "gravityTurns") ?: 3.0).toInt()
                run.brews.gravityTurns = t
                Inventory.Outcome("🌀 Gravity Tonic! ${e.name}'s attack drops to 1 for $t turns.")
            }
            "leech-brew" -> {
                if (!run.inCombat) return combatOnly
                run.brews.leech = num(i, "leechPct") ?: 0.30
                run.brews.leechTurns = (num(i, "leechTurns") ?: 4.0).toInt()
                Inventory.Outcome("🩸 Leech Brew! Every hit heals you for ${jsRound(run.brews.leech * 100)}% of the damage for ${run.brews.leechTurns} turns.")
            }
            "rage-tonic" -> {
                if (!run.inCombat) return combatOnly
                val t = (num(i, "rageTurns") ?: 3.0).toInt()
                run.brews.rageTurns = t
                Inventory.Outcome("💢 Rage Tonic! Triple attack but double incoming damage for $t turns. Pure chaos.")
            }
            "fog-flask" -> {
                val e = run.enemy
                if (!run.inCombat || e == null) return noEnemy
                val t = (num(i, "fogTurns") ?: 3.0).toInt()
                run.brews.fogTurns = t
                Inventory.Outcome("🌫️ Fog Flask! ${e.name} has a 70% chance to miss for $t turns.")
            }
            "time-potion" -> {
                if (!run.inCombat) return combatOnly
                val t = (num(i, "freeAttacks") ?: 2.0).toInt()
                run.brews.timeStop += t
                Inventory.Outcome("⌛ Time Potion! Time slows. Your next $t attacks are free — the enemy cannot respond.")
            }
            "corruption-flask" -> {
                val e = run.enemy
                if (!run.inCombat || e == null) return noEnemy
                run.brews.corrDamage = (num(i, "corrDmg") ?: 20.0).toInt()
                run.brews.corrTurns = (num(i, "corrTurns") ?: 4.0).toInt()
                Inventory.Outcome("💜 Corruption Flask! ${e.name} takes ${run.brews.corrDamage} corruption damage each turn for ${run.brews.corrTurns} turns.")
            }
            else -> null
        }
    }

    // In combat

    /** A new fight: Bloodfire burns it, Glacier Tonic stuns it. */
    internal fun combatStart(run: Run, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (run.brews.burnNext) {
            run.brews.burnNext = false
            e.dotDamage = maxOf(e.dotDamage, 8)
            e.dotTurns = maxOf(e.dotTurns, 3)
            log.add("🔥 Bloodfire! ${e.name} burns for 8 damage a turn for 3 turns.")
        }
        if (run.brews.stunNext) {
            run.brews.stunNext = false
            e.stunTurns = maxOf(e.stunTurns, 1)
            log.add("❄️ Glacier Tonic! ${e.name} is frozen solid for a turn.")
        }
    }

    /** Rage Tonic triples your attack. */
    internal fun rage(run: Run, atk: Int, log: MutableList<String>): Int {
        if (run.brews.rageTurns <= 0) return atk
        run.brews.rageTurns -= 1
        if (run.brews.rageTurns == 0) log.add("💢 Rage fades. ATK returns to normal.")
        return atk * 3
    }

    /** Leech Brew, on a landed hit. */
    internal fun leech(run: Run, dmg: Int, log: MutableList<String>) {
        if (run.brews.leechTurns <= 0 || dmg <= 0) return
        run.brews.leechTurns -= 1
        val h = jsRound(dmg * run.brews.leech)
        run.hp = minOf(run.maxHp, run.hp + h)
        log.add("🩸 Leech! +$h HP from life steal." + if (run.brews.leechTurns == 0) " Leech fades." else " ${run.brews.leechTurns} turns left.")
    }

    /** Corruption Flask, once a turn on your target. */
    internal fun corrupt(run: Run, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (run.brews.corrTurns <= 0 || e.isDead) return
        run.brews.corrTurns -= 1
        e.hp = maxOf(0, e.hp - run.brews.corrDamage)
        log.add("💜 Corruption! ${e.name} takes ${run.brews.corrDamage} corruption damage." +
            if (run.brews.corrTurns == 0) " Corruption fades." else " ${run.brews.corrTurns} turns left.")
    }

    /** Time Potion: the enemies lose their turn. */
    internal fun timeStopped(run: Run, log: MutableList<String>): Boolean {
        if (run.brews.timeStop <= 0) return false
        run.brews.timeStop -= 1
        log.add("⌛ Time stands still. The enemy cannot respond." + if (run.brews.timeStop > 0) " ${run.brews.timeStop} free attacks left." else "")
        return true
    }

    /** Before an enemy's attack: Phantom, Shadow Cloak and Fog. True when it misses. */
    internal fun avoids(run: Run, e: Enemy, dice: Dice, log: MutableList<String>): Boolean {
        val b = run.brews
        if (b.phantomTurns > 0) {
            b.phantomTurns -= 1
            log.add("👻 Phantom — the attack passes through you! " + if (b.phantomTurns > 0) "${b.phantomTurns} turns left." else "Phantom fades.")
            return true
        }
        if (b.dodgeTurns > 0) {
            b.dodgeTurns -= 1
            val dodged = dice.chance(b.dodge)
            if (b.dodgeTurns == 0) b.dodge = 0.0
            if (dodged) {
                log.add("🌒 Shadow Cloak — you slip away from ${e.name}'s attack!" + if (b.dodgeTurns == 0) " Shadow Cloak fades." else "")
                return true
            }
            if (b.dodgeTurns == 0) log.add("Shadow Cloak faded.")
        }
        if (b.fogTurns > 0) {
            b.fogTurns -= 1
            if (dice.chance(0.70)) {
                log.add("🌫️ ${e.name} swings wildly through the fog — missed!" + if (b.fogTurns == 0) " The fog clears." else "")
                return true
            }
            if (b.fogTurns == 0) log.add("🌫️ The fog clears.")
        }
        return false
    }

    /** Gravity Tonic: the hit lands for 1. */
    internal fun gravity(run: Run, log: MutableList<String>): Boolean {
        if (run.brews.gravityTurns <= 0) return false
        run.brews.gravityTurns -= 1
        if (run.brews.gravityTurns == 0) log.add("🌀 Gravity fades. Enemy attack returns.")
        return true
    }

    /** Rage doubles what you take; the Mirror Flask sends 80% of it back and you take none. Returns the damage you take. */
    internal fun incoming(run: Run, taken: Int, log: MutableList<String>): Int {
        var t = taken
        if (run.brews.rageTurns > 0) t *= 2
        val e = run.enemy
        if (!run.brews.mirror || e == null || t <= 0) return t
        run.brews.mirror = false
        val back = jsRound(t * 0.8)
        e.hp = maxOf(0, e.hp - back)
        log.add("🪞 Mirror Flask reflects the hit! $back damage reflected back at ${e.name}!")
        return 0
    }
}

/** ELIXIR VENDOR (Home → Vendor): one elixir a day from a rotating list, and buys spare elixirs for 25 gold. */
object ElixirVendor {
    data class Elixir(val name: String, val icon: String, val healPct: Double, val desc: String) {
        val item get() = Item(name = name, icon = icon, type = "elixir", desc = desc, healPct = healPct)
    }

    /** VENDOR_ELIXIRS */
    val elixirs = listOf(
        Elixir("Volcanic Elixir", "🌋", 0.65, "Restores 65% of max HP. A rare find in the wastes."),
        Elixir("Void Elixir", "🌑", 0.65, "Restores 65% of max HP. Brewed from the abyss itself."),
        Elixir("Elixir of the Depths", "💧", 0.60, "Restores 60% of max HP. Drawn from an eternal spring below the Archives."),
        Elixir("Hollow Elixir", "🩶", 0.55, "Restores 55% of max HP. Left behind by someone who no longer needs it."),
        Elixir("Hellfire Elixir", "🔱", 0.65, "Restores 65% of max HP. Distilled from infernal flame — somehow healing."),
        Elixir("Sylvan Elixir", "🌿", 0.60, "Restores 60% of max HP. Pressed from the oldest flowers in the forest."),
        Elixir("Shadow Elixir", "🌑", 0.65, "Restores 65% of max HP. Brewed from the dark between worlds. Glows faintly wrong."),
        Elixir("Gravebound Elixir", "💀", 0.60, "Restores 60% of max HP. Bottled in the Crypt of Malachar."),
        Elixir("Frostbound Elixir", "🧊", 0.65, "Restores 65% of max HP. Brewed by the vendor from ice they swear came from the Frosthold Abyss. Vendor exclusive."),
        Elixir("Tidal Elixir", "🌊", 0.60, "Restores 60% of max HP. Drawn from the Abyssal Deep."),
    )
    const val SELL_PRICE = 25
    const val BUY_PRICE = 55

    internal fun todayKey(now: Long, zone: ZoneId) = DailyDescent.key(now, zone)

    /** getVendorDailyElixir: by day of the year. */
    fun daily(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Elixir =
        elixirs[Instant.ofEpochMilli(now).atZone(zone).dayOfYear % elixirs.size]

    fun boughtToday(store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) =
        store.getItem("dd_elixir_vendor_last_buy") == todayKey(now, zone)

    /** buyVendorDailyElixir: what to say. */
    fun buy(run: Run, store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
        if (boughtToday(store, now, zone)) return "Already bought the elixir vendor's special today. Come back tomorrow."
        if (!wallet.spendGold(BUY_PRICE)) return "Not enough gold. Need ${BUY_PRICE}g."
        store.setItem("dd_elixir_vendor_last_buy", todayKey(now, zone))
        val e = daily(now, zone)
        run.inventory.add(e.item)
        return "Bought ${e.name} from the vendor."
    }

    data class Spare(val name: String, val icon: String, val count: Int)

    /** Spare elixirs in the run's pack, by name. */
    fun spares(run: Run): List<Spare> =
        run.inventory.filter { it.type == "elixir" }.groupBy { it.name }.map { (name, list) -> Spare(name, list.first().icon, list.size) }

    /** sellVendorElixir */
    fun sell(name: String, run: Run, wallet: Wallet): String? {
        val i = run.inventory.indexOfFirst { it.type == "elixir" && it.name == name }
        if (i < 0) return null
        run.inventory.removeAt(i)
        wallet.addGold(SELL_PRICE)
        return "Sold $name for $SELL_PRICE gold."
    }
}
