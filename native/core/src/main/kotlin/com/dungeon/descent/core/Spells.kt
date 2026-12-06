package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.floor

/** A spell scroll (or the Spell Book) in the Arcane Shop (ARCANE_SHOP_ITEMS). */
data class SpellEntry(
    val id: String, val name: String, val icon: String, val cost: Int, val rarity: String,
    /** null for the Spell Book. */
    val spellId: String?,
    val desc: String,
) {
    val isBook get() = spellId == null
}

/**
 * SPELLS (Spells.swift): the Arcane Shop, the Spell Book, learning, and the
 * spells' hooks in a fight. Casting (cast, read, effect) comes with Combat.
 */
object Spells {
    const val cooldownNormal = 3
    const val cooldownPowerful = 6
    val powerful = setOf("time-stop", "redeemed-souls", "final-boss", "legend-of-echoes", "shadow-blast", "lose-reality", "grave-pact", "void-collapse")

    private fun e(id: String, name: String, icon: String, cost: Int, rarity: String, spell: String?, desc: String) =
        SpellEntry(id, name, icon, cost, rarity, spell, desc)

    /** The shop, in the web version's order. */
    val shop: List<SpellEntry> = listOf(
        e("spell-book", "Spell Book", "📖", 200, "common", null, "Allows magic classes to learn spells permanently. Required to build a spellbook."),
        e("scroll-soulfire", "Scroll of Soulfire", "🔥", 80, "common", "soulfire", "Common. Burns the enemy soul — ignores defense. 1.6x damage."),
        e("scroll-void-bolt", "Scroll of Void Bolt", "💜", 80, "common", "void-bolt", "Common. Darkness energy — 1.5x damage, 25% stun chance."),
        e("scroll-frost-lance", "Scroll of Frost Lance", "❄️", 80, "common", "frost-lance", "Common. Freeze the enemy — they skip their next attack."),
        e("scroll-blood-shield", "Scroll of Blood Shield", "🛡️", 90, "common", "blood-shield", "Common. Absorb the next hit completely."),
        e("scroll-agony", "Scroll of Agony", "🔥", 100, "common", "agony", "Common. Curse with fire — 15 damage per turn for 3 turns. Fail: YOU burn for 25 per turn."),
        e("scroll-fireball", "Scroll of Fireball", "🔥", 90, "common", "fireball", "Common. 70% hits enemy for big damage. 30% miss — fireball returns. Defend fast."),
        e("scroll-earthshake", "Scroll of Earthshake", "🌍", 85, "common", "earthshake", "Common. Shake the earth — damage + random buff or debuff."),
        e("scroll-mirror-soul", "Scroll of Mirror Soul", "🪞", 95, "common", "mirror-soul", "Common. Reflect the last hit back at full damage."),
        e("scroll-soul-bound", "Scroll of Soul Bound", "🔗", 350, "rare", "soul-bound", "Rare. Control the enemy for 1-3 turns. Death Knight controls undead permanently."),
        e("scroll-soul-echo", "Scroll of Soul Echo", "👁️", 300, "rare", "soul-echo", "Rare. Predict enemy attack — roll % to block it fully or partially."),
        e("scroll-void-echo", "Scroll of Void Echo", "🌑", 320, "rare", "void-echo", "Rare. +50% ATK and Fury. Fail: enemy also gets +25% ATK and Fury."),
        e("scroll-extraction", "Scroll of Extraction", "⚗️", 380, "rare", "extraction", "Rare. 20% control enemy attack. Fail: Void Curse weakens all your attacks."),
        e("scroll-blood-price", "Scroll of Blood Price", "🩸", 350, "rare", "blood-price", "Rare. Spend your HP to deal massive damage. You choose the sacrifice."),
        e("scroll-grave-pact", "Scroll of Grave Pact", "⚰️", 400, "rare", "grave-pact", "Rare. Drop to 1 HP. Become unkillable and deal 2x damage for 3 turns."),
        e("scroll-time-stop", "Scroll of Time Stop", "⌛", 1200, "legendary", "time-stop", "Legendary. 50/50 — attack 3 times uninterrupted OR instant defeat."),
        e("scroll-legend-echoes", "Scroll of Legend of Echoes", "🌀", 1500, "legendary", "legend-of-echoes", "Legendary. Fight an Echo of yourself in 5 minutes. Win: -30% damage all run. Lose: everything."),
        e("scroll-redeemed-souls", "Scroll of Redeemed Souls", "☀️", 2000, "legendary", "redeemed-souls", "Legendary. 50% steal enemy HP. 30% they steal yours. 20% mutual drain. Either wins."),
        e("scroll-final-boss", "Scroll of The Final Boss", "👑", 1800, "legendary", "final-boss", "Legendary. Boss only. Success: one massive free attack. Fail: lose ALL buffs and items."),
        e("scroll-lose-reality", "Scroll of Lose Reality", "🌀", 1600, "legendary", "lose-reality", "Legendary. 5 minute timer. Kill the enemy or cease to exist. Win: massive reward + another scroll."),
        e("scroll-shadow-step", "Scroll of Shadow Step", "🌑", 80, "common", "shadow-step", "Common. Guaranteed escape from any combat."),
        e("scroll-time-echo", "Scroll of Time Echo", "⏰", 90, "common", "time-echo", "Common. Repeat your last attack instantly for free."),
        e("scroll-chain-curse", "Scroll of Chain Curse", "⛓️", 95, "common", "chain-curse", "Common. Every enemy hit reflects 50% damage back for 3 turns."),
        e("scroll-dungeon-echo", "Scroll of Dungeon Echo", "🏰", 100, "common", "dungeon-echo", "Common. Ask the dungeon one question. 50% answer. Fail: Tornado deals 60 damage to you."),
        e("scroll-the-tornado", "Scroll of The Tornado", "🌪️", 110, "common", "the-tornado", "Common. 80 damage to enemy but 40 damage to you. Pure chaos."),
        e("scroll-time-fracture", "Scroll of Time Fracture", "⏰", 340, "rare", "time-fracture", "Rare. Auto-dodge next enemy attack. 40% chance your next attack also slows."),
        e("scroll-the-hunger", "Scroll of The Hunger", "🖤", 360, "rare", "the-hunger", "Rare. Heal 15 HP per kill for 3 kills. After 3: hunger drains 15 HP per turn."),
        e("scroll-void-anchor", "Scroll of Void Anchor", "⚓", 320, "rare", "void-anchor", "Rare. Enemy cannot attack for 2 turns. You also cannot use items those turns."),
        e("scroll-phantom-step", "Scroll of Phantom Step", "👻", 300, "rare", "phantom-step", "Rare. Become intangible — next 2 hits pass through you. Cannot attack while intangible."),
        e("scroll-curse-ruin", "Scroll of Curse of Ruin", "💔", 380, "rare", "curse-of-ruin", "Rare. Enemy ATK permanently reduced 40% for fight. Costs massive SP."),
        e("scroll-the-last-word", "Scroll of The Last Word", "🗡️", 350, "rare", "the-last-word", "Rare. Only at below 20 HP. Deals damage equal to your MISSING HP."),
        e("scroll-nightmare", "Scroll of Nightmare Weave", "😱", 360, "rare", "nightmare-weave", "Rare. Enemy frozen in fear for 1 turn. Fail: fear reflects — you freeze and they get a free hit."),
        e("scroll-blood-oath", "Scroll of Blood Oath", "🩸", 400, "rare", "blood-oath", "Rare. Next 3 attacks cannot miss, deal 150% damage. After: take 20 HP damage per oath attack."),
        e("scroll-soul-fracture", "Scroll of Soul Fracture", "💥", 350, "rare", "soul-fracture", "Rare. Split enemy into 2 at 40% stats for 1 turn. Kill both: massive gold. Kill one: other reforms stronger."),
        e("scroll-dungeon-wrath", "Scroll of Dungeon's Wrath", "🏰", 280, "rare", "dungeon-wrath", "Rare. Deals 10 damage per floor you are on. Weak early. Devastating on floor 10."),
        e("scroll-soul-leash", "Scroll of Soul Leash", "🔗", 380, "rare", "soul-leash", "Rare. Tether your soul to the enemy. They die: you heal 50% of their max HP. You die: they also die."),
        e("scroll-the-reckoning", "Scroll of The Reckoning", "⚖️", 360, "rare", "the-reckoning", "Rare. Deals damage equal to total damage enemy dealt to you this fight."),
        e("scroll-curse-echoes", "Scroll of Curse of Echoes", "👁️", 340, "rare", "curse-echoes", "Rare. Every enemy attack also damages themselves at 30% for 3 turns."),
        e("scroll-the-sacrifice", "Scroll of The Sacrifice", "💔", 320, "rare", "the-sacrifice", "Rare. Instantly kill any non-boss enemy. You lose 40% current HP."),
        e("scroll-shadow-blast", "Scroll of Shadow Blast", "👤", 1000, "legendary", "shadow-blast", "Legendary. Summon a void spirit. 30-40% you control it — massive damage. 60-70% it defeats YOU instantly."),
        e("scroll-void-mirror", "Scroll of Void Mirror", "🖤", 1400, "legendary", "void-mirror", "Legendary. For 2 turns — your weaknesses become strengths and strengths become weaknesses."),
        e("scroll-abyss-stares", "Scroll of The Abyss Stares Back", "👁️", 1300, "legendary", "abyss-stares", "Legendary. 40% enemy loses 50% ATK forever. 60% YOU lose 50% ATK forever. Cannot be undone."),
        e("scroll-phantom-army", "Scroll of Phantom Army", "👻", 1100, "legendary", "phantom-army", "Legendary. 3 ghosts each deal 15 damage. 30% chance each misses. Could deal 45 or 0."),
        e("scroll-the-last-laugh", "Scroll of The Last Laugh", "😈", 1200, "legendary", "last-laugh", "Legendary. Only at enemy below 10% HP. Instant kill. Miscalculate: enemy heals to 50% HP."),
        e("scroll-shattered-reality", "Scroll of Shattered Reality", "🔮", 1500, "legendary", "shattered-reality", "Legendary. Enemy ATK becomes their DEF and DEF becomes ATK for 1 turn."),
        e("scroll-the-forgotten", "Scroll of The Forgotten", "🌫️", 1000, "legendary", "the-forgotten", "Legendary. Enemy forgets you exist for 2 turns — no attacks. Break it by attacking."),
        e("scroll-soul-drain", "Scroll of Soul Drain", "💀", 900, "legendary", "soul-drain", "Legendary. Steal HP directly from the enemy for 2 turns."),
        e("scroll-the-unwritten", "Scroll of The Unwritten", "❓", 500, "legendary", "the-unwritten", "Legendary. Random effect. Could be incredible. Could be catastrophic. Find out."),
        e("scroll-void-collapse", "Scroll of Void Collapse", "🌑", 1100, "legendary", "void-collapse", "Legendary. Massive damage. 20% hits back on you too."),    )

    val scrolls get() = shop.filter { !it.isBook }

    fun entry(spellId: String) = shop.firstOrNull { it.spellId == spellId }

    // Spell schools, for the subclasses that shape them.
    val fire = setOf("soulfire", "agony", "fireball")
    val void = setOf("void-bolt", "void-echo", "void-anchor", "void-mirror", "void-collapse", "extraction")
    val shadow = setOf("shadow-step", "shadow-blast", "nightmare-weave", "phantom-step", "the-forgotten", "soul-drain")

    /** 12.5: spell types, the Spell Book's tabs. */
    enum class SpellType(val id: String, val title: String, val icon: String) {
        ELEMENTAL("elemental", "Elemental", "🔥"), VOID("void", "Void", "💜"), SHADOW("shadow", "Shadow", "🌑"),
        TIME("time", "Time", "⏳"), BLOOD_SOUL("bloodSoul", "Blood and Soul", "🩸"), CURSE("curse", "Curses", "💀"),
        WILD("wild", "Wild", "🎲"),
    }

    val types: Map<SpellType, Set<String>> = mapOf(
        SpellType.ELEMENTAL to setOf("soulfire", "fireball", "agony", "frost-lance", "earthshake", "the-tornado"),
        SpellType.VOID to setOf("void-bolt", "void-echo", "void-anchor", "void-mirror", "void-collapse", "extraction", "abyss-stares"),
        SpellType.SHADOW to setOf("shadow-step", "shadow-blast", "nightmare-weave", "phantom-step", "the-forgotten", "phantom-army"),
        SpellType.TIME to setOf("time-stop", "time-echo", "time-fracture", "legend-of-echoes", "soul-echo", "lose-reality"),
        SpellType.BLOOD_SOUL to setOf("blood-shield", "blood-price", "blood-oath", "grave-pact", "mirror-soul", "soul-bound", "redeemed-souls",
            "the-hunger", "soul-fracture", "soul-leash", "soul-drain", "the-sacrifice"),
        SpellType.CURSE to setOf("chain-curse", "curse-of-ruin", "curse-echoes", "the-reckoning", "the-last-word", "last-laugh", "final-boss"),
        SpellType.WILD to setOf("dungeon-echo", "dungeon-wrath", "shattered-reality", "the-unwritten"),
    )

    /** A spell's type (Wild for one that isn't listed). */
    fun type(spellId: String) = SpellType.entries.firstOrNull { types[it]?.contains(spellId) == true } ?: SpellType.WILD

    /** The types among these spells, in tab order. */
    fun typesPresent(ids: List<String>): List<SpellType> { val have = ids.map { type(it) }.toSet(); return SpellType.entries.filter { it in have } }

    /** 12.5: rearranging the Spell Book. Moves a spell up (-1) or down (+1); returns the new list and position. */
    fun move(ids: List<String>, spellId: String, by: Int): Pair<List<String>, Int>? {
        val i = ids.indexOf(spellId).takeIf { it >= 0 } ?: return null
        val j = i + by
        if (j !in ids.indices) return null
        val out = ids.toMutableList()
        out[i] = out[j].also { out[j] = out[i] }
        return out to j
    }

    val magic = setOf("Wizard", "Sorcerer", "Arcanist", "Elementalist", "VoidWalker", "ShadowMage", "TimeMage",
        "Warlock", "Necromancer", "Druid", "Cleric", "Shaman")

    /** isMagicClass: only these can learn spells into the book. */
    fun isMagic(cls: String) = cls in magic

    /** getSpellLearnChance */
    fun learnChance(cls: String): Double = when {
        cls == "Arcanist" -> 0.95
        cls in setOf("Wizard", "Sorcerer", "Mage", "Elementalist", "VoidWalker", "ShadowMage", "TimeMage") -> 0.75
        cls in setOf("Warlock", "Necromancer", "Druid", "Cleric", "Shaman") -> 0.45
        else -> 0.18
    }

    /** A character's learned spells (learnedSpells on the character). */
    fun learned(ch: PlayerCharacter): List<String> = (ch.extra["learnedSpells"] as? JsonArray)?.mapNotNull { it.asString() } ?: emptyList()

    fun hasBook(ch: PlayerCharacter) = ch.extra["spellBook"] == JsonPrimitive(true)

    fun setLearned(ids: List<String>, ch: PlayerCharacter) { ch.extra["learnedSpells"] = JsonArray(ids.map { JsonPrimitive(it) }) }

    fun scrollItem(s: SpellEntry) = Item(id = s.id, name = s.name, icon = s.icon, type = "spell-scroll", desc = s.desc,
        extra = mapOf("spellId" to JsonPrimitive(s.spellId ?: ""), "rarity" to JsonPrimitive(s.rarity)))

    enum class Purchase { BOOK, ALREADY_HAVE_BOOK, LEARNED, FAILED_TO_LEARN, SCROLL, ALREADY_KNOWN, TOO_POOR }

    /** Buying from the Arcane Shop. Magic classes with the book try to learn a scroll; everyone else carries it. */
    fun buy(s: SpellEntry, ch: PlayerCharacter, gold: Int, subclass: String?, dice: Dice): Pair<Purchase, Item?> {
        if (s.isBook) {
            if (hasBook(ch)) return Purchase.ALREADY_HAVE_BOOK to null
            if (gold < s.cost) return Purchase.TOO_POOR to null
            ch.extra["spellBook"] = JsonPrimitive(true)
            return Purchase.BOOK to null
        }
        val id = s.spellId ?: return Purchase.TOO_POOR to null
        if (id in learned(ch)) return Purchase.ALREADY_KNOWN to null
        if (gold < s.cost) return Purchase.TOO_POOR to null
        if (hasBook(ch) && (isMagic(ch.cls) || subclass == "pure-magic")) {
            // Spell Weaver: scrolls never fail to learn.
            if (subclass == "spell-weaver" || dice.chance(learnChance(ch.cls))) {
                setLearned(learned(ch) + id, ch)
                return Purchase.LEARNED to null
            }
            return Purchase.FAILED_TO_LEARN to null
        }
        return Purchase.SCROLL to scrollItem(s)
    }

    /** checkSpellScrollDrop: 5% of kills (10% for Arcanists and Wizards) drop a scroll. */
    fun drop(run: Run, dice: Dice): Item? {
        val chance = if (run.cls == "Arcanist" || run.cls == "Wizard") 0.10 else 0.05
        if (!dice.chance(chance)) return null
        val pool = scrolls.filter { if (run.floor >= 7) it.rarity != "legendary" else it.rarity == "common" }
        if (pool.isEmpty()) return null
        val item = scrollItem(pool[dice.roll(0..pool.size - 1)])
        run.inventory.add(item)
        return item
    }

    /** Void Born starts each run with 3 void scrolls. */
    fun startingScrolls(run: Run, dice: Dice): String? {
        if (!Subclasses.has(run, "void-born")) return null
        val pool = listOf("void-bolt", "void-anchor", "void-echo").mapNotNull { entry(it) }
        repeat(3) { run.inventory.add(scrollItem(pool[dice.roll(0..pool.size - 1)])) }
        return "🌑 Void Born: 3 void scrolls are in your bag."
    }

    fun cooldownFor(id: String, run: Run): Int {
        // Phase Walker: void spells cost no cooldown on floors 8–10.
        if (Subclasses.has(run, "shadow-step") && id in void && run.floor in 8..10) return 0
        // Night Shroud: shadow spells cost no cooldown at night.
        if (Subclasses.has(run, "night-shroud") && id in shadow && CoinShop.isNightNow()) return 0
        return ClassTraits.cooldown(run, id, if (id in powerful) cooldownPowerful else cooldownNormal)
    }

    /** Spell damage multiplier from your subclass and class. */
    fun power(run: Run, id: String, e: Enemy): Double {
        var m = 1.0
        if (Subclasses.has(run, "pure-magic")) m *= 1.5
        m *= ClassTraits.spellPower(run, id)
        if (Subclasses.has(run, "firelord") && id in fire) m *= 1.6
        if (Subclasses.has(run, "earthbound") && id == "earthshake") m *= 1.8
        if (Subclasses.has(run, "void-born") && id in void && isSpirit(e)) m *= 1.5
        return m
    }

    fun isSpirit(e: Enemy) = e.flag("spiritOnly") ||
        listOf("Ghost", "Spirit", "Wraith", "Specter", "Spectre", "Phantom", "Shade", "Wisp", "Banshee").any { e.name.contains(it) }

    // Casting

    /** castSpell from the Spell Book: checks the cooldown, then casts. [nowSeconds] is seconds since 1970. */
    fun cast(run: Run, id: String, dice: Dice, wallet: Wallet? = null,
             nowSeconds: Double = System.currentTimeMillis() / 1000.0, options: Combat.Options = Combat.Options()): TurnResult {
        val r = TurnResult()
        if (!run.inCombat || run.enemy == null) { r.acted = false; r.announcement = "No enemy to target."; return r }
        if (id !in run.learnedSpells) { r.acted = false; r.announcement = "You don't know that spell."; return r }
        // 12.2: frozen means frozen: no spells either (attack to thaw).
        if (run.frozen) {
            r.acted = false
            r.announcement = "You are frozen. You can't cast until you thaw. Attack or defend to pass the turn."
            return r
        }
        if (run.spellCooldown > 0) {
            r.acted = false; r.announcement = "Spells on cooldown. ${run.spellCooldown} turns remaining."; return r
        }
        val res = effect(run, id, dice, wallet, nowSeconds, options)
        if (!res.acted) return res
        // Spell Weaver casts two spells before the cooldown starts.
        run.spellsThisCooldown += 1
        if (!Subclasses.has(run, "spell-weaver") || run.spellsThisCooldown >= 2) {
            run.spellCooldown = cooldownFor(id, run)
            run.spellsThisCooldown = 0
        }
        return res
    }

    /** Reading a scroll from the bag: one cast, no cooldown. */
    fun read(run: Run, index: Int, dice: Dice, wallet: Wallet? = null,
             nowSeconds: Double = System.currentTimeMillis() / 1000.0, options: Combat.Options = Combat.Options()): TurnResult {
        val r = TurnResult()
        val id = run.inventory.getOrNull(index)?.extra?.get("spellId")?.let { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        if (id == null) { r.acted = false; r.announcement = "That scroll is gone."; return r }
        if (!run.inCombat || run.enemy == null) { r.acted = false; r.announcement = "Spell scrolls can only be read in combat."; return r }
        val item = run.inventory[index]
        val res = effect(run, id, dice, wallet, nowSeconds, options)
        if (res.acted) { val i = run.inventory.indexOf(item); if (i >= 0) run.inventory.removeAt(i) }
        return res
    }

    /**
     * applySpellEffect. Most spells hit and move on; a few change the fight
     * for some turns (the hooks below make those work).
     */
    internal fun effect(run: Run, id: String, dice: Dice, wallet: Wallet?, nowSeconds: Double, options: Combat.Options): TurnResult {
        var r = TurnResult()
        val e = run.enemy?.copy() ?: run { r.acted = false; return r }
        val name = entry(id)?.name ?: id
        val p = power(run, id, e)
        val base = (run.atk.last + run.totalAtkBonus) * 1.6
        fun dmg(m: Double) = maxOf(1, floor(base * m * p).toInt())
        fun hit(d: Int) { e.hp = maxOf(0, e.hp - d); r.playerDamage += d }
        val log = mutableListOf<String>()
        var died = false
        // Dark Arts: shadow spells lay a stacking curse, -5 enemy ATK each, up to 5.
        fun darkCurse() {
            if (!Subclasses.has(run, "dark-arts") || id !in shadow || run.fight.darkCurse >= 5) return
            run.fight.darkCurse += 1
            val lo = maxOf(1, e.atk.first - 5); val hi = maxOf(1, e.atk.last - 5)
            e.atk = lo..maxOf(lo, hi)
            log += "🖤 Dark Arts curse — ${e.name}'s attack falls by 5. (${run.fight.darkCurse} of 5)"
        }
        fun refuse(msg: String): TurnResult { r.acted = false; r.announcement = msg; return r }

        when (id) {
            "soulfire" -> { val d = dmg(1.6); hit(d); log += "🔥 Soulfire! $d damage ignoring defense!" }
            "void-bolt" -> {
                val d = dmg(1.5); hit(d)
                if (dice.chance(0.25)) {
                    e.stunTurns = maxOf(e.stunTurns, 1)
                    log += "💜 Void Bolt! $d damage. Enemy stunned!"
                } else log += "💜 Void Bolt! $d damage."
            }
            "frost-lance" -> {
                val d = dmg(1.3); hit(d)
                // Stormcaller: ice freezes a turn longer.
                val turns = if (Subclasses.has(run, "stormcaller")) 2 else 1
                e.stunTurns = maxOf(e.stunTurns, turns)
                log += "❄️ Frost Lance! $d damage. Enemy frozen — it skips its next ${if (turns == 1) "attack" else "2 attacks"}!"
            }
            "blood-shield" -> { run.fight.dodges += 1; log += "🛡️ Blood Shield! The next hit will be absorbed completely." }
            "agony" -> {
                if (dice.chance(0.55)) {
                    val burn = if (Subclasses.has(run, "firelord")) 24 else 15
                    e.dotDamage = burn
                    e.dotTurns = 3
                    log += "🔥 Agony! Enemy burns for $burn damage per turn for 3 turns!"
                } else {
                    run.fight.playerBurn = 25
                    run.fight.playerBurnTurns = 3
                    log += "🔥 Agony backfired! YOU burn for 25 damage per turn for 3 turns!"
                }
            }
            "fireball" -> {
                if (dice.chance(0.70)) {
                    val d = dmg(1.8); hit(d); log += "🔥 Fireball! $d fire damage!"
                } else {
                    run.fight.fireballReturn = dmg(1.8)
                    log += "🔥 Fireball missed! It's coming back — DEFEND on your next turn to halve it!"
                }
            }
            "mirror-soul" -> {
                val last = run.fight.recentHits.lastOrNull()
                if (last != null && last > 0) { hit(last); log += "🪞 Mirror Soul! Reflected $last damage back!" }
                else log += "🪞 Mirror Soul fizzled — no hit to reflect."
            }
            "soul-bound" -> {
                if (dice.chance(0.50)) {
                    val undead = e.name in Bestiary.undeadNames
                    run.fight.controlled = if (run.cls == "DeathKnight" && undead) 99 else dice.roll(1..2)
                    val c = run.fight.controlled
                    log += "🔗 Soul Bound! ${e.name} is under your control for ${if (c == 99) "the rest of the fight" else "$c turn${if (c == 1) "" else "s"}"} — it strikes itself."
                } else log += "🔗 Soul Bound failed! The soul resisted."
            }
            "grave-pact" -> {
                run.fight.gravePactHp = run.hp
                run.fight.gravePact = 3
                run.hp = 1
                log += "⚰️ Grave Pact! HP dropped to 1. Unkillable for 3 turns, double damage. Your HP returns when it ends."
            }
            "blood-price" -> {
                val sacrifice = minOf(run.hp - 1, floor(run.maxHp * 0.3).toInt())
                if (sacrifice <= 0) return refuse("You have no HP to spare for Blood Price.")
                run.hp = maxOf(1, run.hp - sacrifice)
                val d = jsRound(sacrifice * 3 * p); hit(d)
                log += "🩸 Blood Price! Spent $sacrifice HP for $d damage!"
            }
            "time-stop" -> {
                if (Subclasses.has(run, "time-lord") || dice.chance(0.50)) {
                    e.stunTurns = maxOf(e.stunTurns, 3)
                    log += "⌛ Time Stop! Time freezes — 3 free turns, the enemy cannot respond!"
                } else {
                    run.hp = 0
                    log += "⌛ Time Stop failed. Time rejected you. Instant defeat."
                    died = true
                }
            }
            "redeemed-souls" -> {
                val roll = dice.roll(0..999) / 1000.0
                if (roll < 0.50) {
                    val stolen = e.hp
                    run.hp = minOf(run.maxHp, run.hp + stolen)
                    r.playerDamage = e.hp
                    e.hp = 0
                    log += "☀️ Redeemed Souls! Stole $stolen HP from the enemy!"
                } else if (roll < 0.80) {
                    e.hp = minOf(e.maxHp, e.hp + run.hp)
                    run.hp = 1
                    log += "☀️ Redeemed Souls backfired! The enemy stole your HP!"
                } else {
                    val m = floor(minOf(run.hp, e.hp) * 0.5).toInt()
                    run.hp = maxOf(0, run.hp - m)
                    hit(m)
                    log += "☀️ Redeemed Souls — mutual drain! Both lost $m HP!"
                    died = run.hp <= 0
                }
            }
            "final-boss" -> {
                if (!e.isBoss) return refuse("The Final Boss can only be cast on bosses.")
                val pct = e.hp.toDouble() / maxOf(1, e.maxHp)
                val chance = if (pct > 0.5) 0.10 else if (pct > 0.25) 0.35 else if (pct > 0.10) 0.60 else 0.85
                if (dice.chance(chance)) {
                    val d = dmg(3.5); hit(d)
                    log += "👑 THE FINAL BOSS! $d unstoppable damage!"
                } else {
                    // Every buff you had is stripped.
                    val k = run.fight
                    run.fight = FightEffects(damageTaken = k.damageTaken, recentHits = k.recentHits,
                        paradoxUsed = k.paradoxUsed, firstHitDone = k.firstHitDone)
                    run.tempAtk = 0; run.tempAtkTurns = 0; run.tempDef = 0; run.tempDefTurns = 0
                    log += "👑 The Final Boss laughed. All your buffs are stripped. Fight with raw power alone."
                }
            }
            "void-collapse" -> {
                val d = dmg(3.5); hit(d)
                val back = if (ClassTraits.voidSure(run, id)) 0 else floor(d * 0.20).toInt()
                run.hp = maxOf(1, run.hp - back)
                log += if (back > 0) "🌑 Void Collapse! $d damage! You take $back back." else "🌑 Void Collapse! $d damage!"
            }
            "soul-drain" -> { run.fight.soulDrain = 2; log += "💀 Soul Drain! You steal life from the enemy for 2 turns." }
            "shadow-step" -> {
                darkCurse()
                r.fled = true
                run.inCombat = false
                run.enemy = null
                run.foes = emptyList()
                r.log = (log + "🌑 Shadow Step! You vanish from combat.").toMutableList()
                r.announcement = "Shadow Step! You vanished from combat."
                return r
            }
            "time-echo" -> {
                if (run.fight.lastAttack > 0) {
                    val d = run.fight.lastAttack; hit(d)
                    log += "⏰ Time Echo! Your last attack repeats for $d damage!"
                } else log += "⏰ Time Echo fizzled — no attack to echo yet."
            }
            "chain-curse" -> {
                run.fight.thorns = maxOf(run.fight.thorns, 0.5)
                run.fight.thornsTurns = maxOf(run.fight.thornsTurns, 3)
                log += "⛓️ Chain Curse! Every enemy hit reflects 50% back for 3 turns."
            }
            "dungeon-echo" -> {
                if (dice.chance(0.50)) {
                    run.fight.vulnerable = maxOf(run.fight.vulnerable, 0.30)
                    run.fight.vulnerableTurns = maxOf(run.fight.vulnerableTurns, 3)
                    log += "🏰 Dungeon Echo! The dungeon answers — ${e.name}'s guard cracks. It takes 30% more damage for 3 turns."
                } else {
                    run.hp = maxOf(0, run.hp - 60)
                    log += "🌪️ The dungeon went rogue! A tornado deals 60 damage to you!"
                    died = run.hp <= 0
                }
            }
            "the-tornado" -> {
                val d = jsRound(80 * p); hit(d)
                run.hp = maxOf(0, run.hp - 40)
                log += "🌪️ The Tornado! $d to the enemy, 40 to you!"
                died = run.hp <= 0
            }
            "time-fracture" -> {
                run.fight.dodges += 1
                var line = "⏰ Time Fracture! The next enemy attack will be dodged."
                if (Subclasses.has(run, "time-lord") || dice.chance(0.40)) {
                    run.fight.soften = minOf(run.fight.soften, 0.7)
                    run.fight.softenHits = maxOf(run.fight.softenHits, 2)
                    line += " Time slows around ${e.name} — its next hits are weaker."
                }
                log += line
            }
            "the-hunger" -> { run.hungerKills = 3; log += "🖤 The Hunger! Heal 15 HP per kill for 3 kills. Then it feeds on you." }
            "void-anchor" -> {
                e.stunTurns = maxOf(e.stunTurns, 2)
                run.fight.noItems = 2
                log += "⚓ Void Anchor! ${e.name} cannot attack for 2 turns. You can't use items for 2 turns."
            }
            "phantom-step" -> { run.fight.phantom = 2; log += "👻 Phantom Step! The next 2 hits pass through you. You can't attack while intangible." }
            "curse-of-ruin" -> {
                val lo = maxOf(1, jsRound(e.atk.first * 0.6)); val hi = maxOf(1, jsRound(e.atk.last * 0.6))
                e.atk = lo..maxOf(lo, hi)
                val sp = minOf(run.sp, 10)
                run.sp -= sp
                log += "💔 Curse of Ruin! ${e.name}'s attack is cut 40% for the fight." + (if (sp > 0) " It drains $sp SP." else "")
            }
            "the-last-word" -> {
                if (run.hp > floor(run.maxHp * 0.20).toInt()) return refuse("The Last Word only works below 20% HP.")
                val d = jsRound((run.maxHp - run.hp) * p); hit(d)
                log += "🗡️ The Last Word! $d damage from your missing HP!"
            }
            "nightmare-weave" -> {
                if (dice.chance(0.50)) {
                    e.stunTurns = maxOf(e.stunTurns, 1)
                    log += "😱 Nightmare Weave! ${e.name} is frozen in terror for a turn."
                } else {
                    run.frozen = true
                    log += "😱 Nightmare reflected! You are frozen — you lose your next turn."
                }
            }
            "blood-oath" -> { run.fight.bloodOath = 3; log += "🩸 Blood Oath! Your next 3 attacks can't miss and deal 150%. Each one costs 20 HP." }
            "soul-fracture" -> { val d = dmg(2.5); hit(d); log += "💥 Soul Fracture! $d damage." }
            "dungeon-wrath" -> {
                val d = jsRound(run.floor * 10 * p); hit(d)
                log += "🏰 Dungeon's Wrath! Floor ${run.floor} × 10 — $d damage!"
            }
            "soul-leash" -> {
                run.fight.soulLeash = true
                log += "🔗 Soul Leash! Your soul is tethered to ${e.name}. When it dies you heal half its max HP."
            }
            "the-reckoning" -> {
                if (run.fight.damageTaken > 0) {
                    val d = jsRound(run.fight.damageTaken * p); hit(d)
                    log += "⚖️ The Reckoning! $d damage returned!"
                } else log += "⚖️ The Reckoning fizzled — it hasn't hurt you yet."
            }
            "curse-echoes" -> { run.fight.curseEchoes = 3; log += "👁️ Curse of Echoes! For 3 turns, every attack ${e.name} makes hurts it too." }
            "the-sacrifice" -> {
                if (e.isBoss) return refuse("The Sacrifice cannot kill bosses.")
                val cost = floor(run.hp * 0.40).toInt()
                run.hp = maxOf(1, run.hp - cost)
                r.playerDamage = e.hp
                e.hp = 0
                log += "💔 The Sacrifice! ${e.name} is slain. You paid $cost HP."
            }
            "shadow-blast" -> {
                val chance = if (run.cls == "ShadowMage" || run.cls == "VoidWalker") 0.65 else if (run.cls == "DeathKnight") 0.50 else 0.35
                if (dice.chance(chance)) {
                    val d = dmg(3.0); hit(d)
                    log += "👤 Shadow Blast! You control the spirit — $d massive damage!"
                } else {
                    run.hp = 0
                    log += "👤 Shadow Blast failed! The spirit turns on you. Instant defeat."
                    died = true
                }
            }
            "void-mirror" -> { run.fight.voidMirror = 2; log += "🖤 Void Mirror! For 2 turns, the enemy's blows heal you instead of hurting you." }
            "abyss-stares" -> {
                if (dice.chance(0.40)) {
                    val lo = maxOf(1, e.atk.first / 2); val hi = maxOf(1, e.atk.last / 2)
                    e.atk = lo..maxOf(lo, hi)
                    log += "👁️ The Abyss stares back at ${e.name}! Its attack is halved forever."
                } else {
                    run.abyssCursed = true
                    log += "👁️ The Abyss stares back at YOU. Your attack is halved for the rest of this run."
                }
            }
            "phantom-army" -> {
                var total = 0
                repeat(3) { if (dice.chance(0.70)) total += jsRound(15 * p) }
                hit(total)
                log += "👻 Phantom Army! $total total ghost damage!"
            }
            "last-laugh" -> {
                if (e.hp.toDouble() / maxOf(1, e.maxHp) <= 0.10) {
                    r.playerDamage = e.hp
                    e.hp = 0
                    log += "😈 The Last Laugh! ${e.name} is instantly defeated!"
                } else {
                    e.hp = maxOf(e.hp, e.maxHp / 2)
                    log += "😈 The Last Laugh failed — ${e.name} heals to half HP!"
                }
            }
            "shattered-reality" -> {
                run.fight.soften = minOf(run.fight.soften, 0.25)
                run.fight.softenHits = maxOf(run.fight.softenHits, 1)
                run.fight.vulnerable = maxOf(run.fight.vulnerable, 0.5)
                run.fight.vulnerableTurns = maxOf(run.fight.vulnerableTurns, 2)
                log += "🔮 Shattered Reality! ${e.name}'s strength becomes weakness — its next hit is feeble and it takes 50% more damage."
            }
            "the-forgotten" -> { run.fight.forgotten = 2; log += "🌫️ The Forgotten. ${e.name} forgets you for 2 turns. Attacking breaks it." }
            "the-unwritten" -> when (dice.roll(0..4)) {
                0 -> { run.hp = minOf(run.maxHp, run.hp + 40); log += "❓ The Unwritten: healed 40 HP!" }
                1 -> { val d = dmg(2.5); hit(d); log += "❓ The Unwritten: $d damage!" }
                2 -> { run.fight.atk += 8; log += "❓ The Unwritten: +8 ATK for this fight!" }
                3 -> { e.stunTurns = maxOf(e.stunTurns, 2); log += "❓ The Unwritten: ${e.name} is stunned for 2 turns!" }
                else -> { run.gold += 100; wallet?.addGold(100); log += "❓ The Unwritten: 100 gold!" }
            }
            "lose-reality" -> {
                run.fight.loseRealityUntil = nowSeconds + 300
                log += "🌀 Lose Reality! You have 5 minutes to defeat ${e.name} or you cease to exist."
            }
            "soul-echo" -> {
                val chance = if (isMagic(run.cls)) 0.55 else 0.30
                val roll = dice.roll(0..999) / 1000.0
                if (roll < chance * 0.33) {
                    run.fight.dodges += 1
                    log += "👁️ Soul Echo — a perfect prediction! The next hit is blocked."
                } else if (roll < chance) {
                    run.fight.reduce = maxOf(run.fight.reduce, 0.60)
                    run.fight.reduceTurns = maxOf(run.fight.reduceTurns, 1)
                    log += "👁️ Soul Echo — partial. The next hit is reduced by 60%."
                } else log += "👁️ Soul Echo failed. The future is unclear."
            }
            "void-echo" -> {
                run.fight.atk += floor(run.atk.last * 0.5).toInt()
                if (dice.chance(0.50)) {
                    log += "🌑 Void Echo! +50% ATK for this fight!"
                } else {
                    val lo = jsRound(e.atk.first * 1.25); val hi = jsRound(e.atk.last * 1.25)
                    e.atk = lo..maxOf(lo, hi)
                    log += "🌑 Void Echo! +50% ATK — but ${e.name} grows 25% stronger too!"
                }
            }
            "extraction" -> {
                if (ClassTraits.voidSure(run, id) || dice.chance(0.20)) {
                    run.fight.controlled = maxOf(run.fight.controlled, 1)
                    log += "⚗️ Extraction! You control ${e.name}'s next attack — it strikes itself."
                } else {
                    run.voidCurse = true
                    log += "⚗️ Extraction failed! Void Curse — your attacks are weakened until the next floor."
                }
            }
            "earthshake" -> {
                val d = dmg(1.6); hit(d)
                val roll = dice.roll(0..999) / 1000.0
                if (run.cls == "Shaman" || Subclasses.has(run, "earthbound") || roll < 0.40) {
                    e.stunTurns = maxOf(e.stunTurns, 1)
                    log += "🌍 Earthshake! $d damage. The ground trembles — ${e.name} is stunned!"
                } else if (roll < 0.65) {
                    run.fight.def += 5
                    log += "🌍 Earthshake! $d damage. Stone rises to protect you — +5 DEF!"
                } else if (roll < 0.80) {
                    log += "🌍 Earthshake! $d damage. The earth cracks beneath ${e.name}."
                } else {
                    val back = floor(d * 0.3).toInt()
                    run.hp = maxOf(1, run.hp - back)
                    log += "🌍 Earthshake backfired! $d to the enemy but $back to you from the shockwave!"
                }
            }
            "legend-of-echoes" -> {
                if (dice.chance(0.55)) {
                    run.legendShield = true
                    log += "🌀 Legend of Echoes! You faced your Echo and won. You take 30% less damage for the rest of this run!"
                } else {
                    run.hp = 0
                    log += "🌀 Legend of Echoes! Your Echo was stronger. You have been consumed."
                    died = true
                }
            }
            else -> return refuse("$name has no effect.")
        }
        darkCurse()
        // The Infernal Brand: fire spells hit 25% harder.
        if (id in fire && r.playerDamage > 0 && !e.isDead && BossRelics.fireAmp(run) > 0) {
            val extra = maxOf(1, jsRound(r.playerDamage * BossRelics.fireAmp(run)))
            hit(extra)
            log += "🔱 The Infernal Brand flares — $extra more fire damage!"
        }
        // The Echo Staff (Shadow World loot): every damaging spell echoes for half.
        if (run.equippedWeapon?.name == "Echo Staff" && r.playerDamage > 0 && !e.isDead) {
            val echo = maxOf(1, r.playerDamage / 2)
            hit(echo)
            log += "🔮 The Echo Staff repeats the spell — $echo more damage!"
        }
        if (id in fire && e.isDead && Subclasses.has(run, "firelord")) {
            run.burningGround = true
            log += "🔥 The ground burns where ${e.name} fell."
        }
        run.enemy = e
        // Stormcaller: damaging spells chain 40% into the rest of an ambush.
        if (Subclasses.has(run, "stormcaller") && r.playerDamage > 0 && run.foes.isNotEmpty()) {
            val chain = maxOf(1, jsRound(r.playerDamage * 0.4))
            run.foes = run.foes.map { it.copy(hp = maxOf(1, it.hp - chain)) }
            log += "⚡ The spell chains through the others for $chain each!"
        }
        r.log = (listOf("✨ You cast $name!") + log).toMutableList()
        if (died || run.hp <= 0) {
            r.playerDied = true
            run.inCombat = false
            r.announcement = log.joinToString(" ")
            return r
        }
        // A free action: the enemy only acts if the fight goes on elsewhere.
        r = Combat.finishTurn(run, r, skipEnemy = true, dice = dice, options = options)
        if (r.announcement == null || r.announcement == r.log.lastOrNull()) r.announcement = log.joinToString(" ")
        return r
    }

    // Hooks in the fight

    /** tickSpellCooldown, at the start of each of your turns. */
    fun tick(run: Run, log: MutableList<String>) {
        if (run.spellCooldown > 0) {
            run.spellCooldown -= 1
            if (run.spellCooldown == 0) log += "✨ Spells ready."
        }
        if (run.fight.noItems > 0) run.fight.noItems -= 1
    }

    /** Lose Reality's clock ran out with the enemy still standing. [now] is seconds since 1970. */
    fun realityLost(run: Run, now: Double) = run.fight.loseRealityUntil > 0 && now >= run.fight.loseRealityUntil

    /** Your attack this turn: Phantom Step stops it, The Forgotten breaks, Blood Oath empowers it, curses weaken it. */
    fun shapeAttack(run: Run, dmg: Int, heavy: Boolean, log: MutableList<String>): Int {
        var d = dmg.toDouble()
        if (run.fight.phantom > 0) {
            log += "👻 You're intangible — your strike passes straight through."
            return 0
        }
        if (run.fight.forgotten > 0) {
            run.fight.forgotten = 0
            log += "🌫️ You strike — and ${run.enemy?.name ?: "the enemy"} remembers you."
        }
        if (run.fight.bloodOath > 0) {
            run.fight.bloodOath -= 1
            d *= 1.5
            run.hp = maxOf(1, run.hp - 20)
            log += "🩸 Blood Oath strike! 150% damage — the oath takes 20 HP."
        }
        if (run.fight.gravePact > 0) d *= 2
        if (run.abyssCursed) d *= 0.5
        if (run.voidCurse) d *= 0.75
        return jsRound(d)
    }

    /** Before the enemy attacks: Soul Drain, control, and forgetting. Returns true when it doesn't attack you. */
    fun beforeEnemy(run: Run, log: MutableList<String>): Boolean {
        val e = run.enemy ?: return false
        if (run.fight.soulDrain > 0) {
            run.fight.soulDrain -= 1
            val steal = minOf(e.hp, maxOf(8, jsRound(e.maxHp * 0.12)))
            e.hp -= steal
            run.hp = minOf(run.maxHp, run.hp + steal)
            run.enemy = e
            log += "💀 Soul Drain steals $steal HP from ${e.name}!"
            if (e.isDead) return true
        }
        if (run.fight.forgotten > 0) {
            run.fight.forgotten -= 1
            log += "🌫️ ${e.name} has forgotten you. It does nothing."
            return true
        }
        if (run.fight.controlled > 0) {
            if (run.fight.controlled < 99) run.fight.controlled -= 1
            val selfHit = e.atk.last
            e.hp = maxOf(0, e.hp - selfHit)
            run.enemy = e
            log += "🔗 Under your control, ${e.name} strikes itself for $selfHit!"
            return true
        }
        return false
    }

    /** Spells that change a hit landing on you. Returns the damage you take. */
    fun incoming(run: Run, taken: Int, log: MutableList<String>): Int {
        var t = taken
        if (run.fight.phantom > 0 && t > 0) {
            run.fight.phantom -= 1
            log += "👻 The hit passes straight through you!"
            return 0
        }
        if (run.fight.fireballReturn > 0) {
            val back = if (run.defending) run.fight.fireballReturn / 2 else run.fight.fireballReturn
            log += if (run.defending) "🛡️ You brace — the returning fireball hits for $back." else "🔥 Your fireball comes back and hits you for $back!"
            t += back
            run.fight.fireballReturn = 0
        }
        if (run.legendShield) t = maxOf(1, jsRound(t * 0.70))
        if (run.fight.voidMirror > 0 && t > 0) {
            val heal = t / 2
            run.hp = minOf(run.maxHp, run.hp + heal)
            log += "🖤 Void Mirror turns the blow — you heal $heal instead."
            return 0
        }
        val e = run.enemy
        if (run.fight.curseEchoes > 0 && t > 0 && e != null) {
            val back = maxOf(1, jsRound(t * 0.3))
            e.hp = maxOf(0, e.hp - back)
            run.enemy = e
            log += "👁️ The Curse of Echoes rebounds — ${e.name} takes $back!"
        }
        return t
    }

    /** Each turn: burning, the Grave Pact running out, the Hunger's drain. */
    fun tickFight(run: Run, log: MutableList<String>) {
        if (run.fight.playerBurnTurns > 0 && run.hp > 0) {
            run.fight.playerBurnTurns -= 1
            run.hp = maxOf(0, run.hp - run.fight.playerBurn)
            log += "🔥 Agony burns you for ${run.fight.playerBurn} damage!"
        }
        if (run.fight.gravePact > 0) {
            run.fight.gravePact -= 1
            if (run.hp <= 0) { run.hp = 1; log += "⚰️ The Grave Pact refuses your death." }
            if (run.fight.gravePact == 0) {
                run.hp = maxOf(run.hp, run.fight.gravePactHp)
                log += "⚰️ The Grave Pact ends. HP restored to ${run.hp}."
            }
        }
        if (run.fight.phantom > 0) run.fight.phantom -= 1
        if (run.fight.voidMirror > 0) run.fight.voidMirror -= 1
        if (run.fight.curseEchoes > 0) run.fight.curseEchoes -= 1
        if (run.hungerDrain > 0 && run.hp > 0) {
            run.hungerDrain -= 1
            run.hp = maxOf(1, run.hp - 15)
            log += "🖤 The Hunger feeds on you — 15 HP."
        }
    }

    /** On a kill: the Hunger, the Soul Leash, Lose Reality's reward. */
    fun onKill(run: Run, e: Enemy, dice: Dice, log: MutableList<String>) {
        if (run.hungerKills > 0) {
            run.hungerKills -= 1
            run.hp = minOf(run.maxHp, run.hp + 15)
            log += "🖤 The Hunger feeds — you heal 15 HP." + (if (run.hungerKills == 0) " It is not satisfied. It turns on you." else "")
            if (run.hungerKills == 0) run.hungerDrain = 3
        }
        if (run.fight.soulLeash) {
            val heal = e.maxHp / 2
            run.hp = minOf(run.maxHp, run.hp + heal)
            log += "🔗 The Soul Leash pulls $heal HP from ${e.name}'s soul into yours."
        }
        if (run.fight.loseRealityUntil > 0) {
            run.fight.loseRealityUntil = 0.0
            run.gold += 300
            val pool = scrolls.filter { it.rarity != "legendary" }
            val s = pool[dice.roll(0..pool.size - 1)]
            run.inventory.add(scrollItem(s))
            log += "🌀 Reality holds. You won the race against your own unmaking: 300 gold and ${s.name}!"
        }
    }

    /** Firelord: the next enemy walks into the burning ground. */
    fun combatStart(run: Run, log: MutableList<String>) {
        if (!run.burningGround) return
        val e = run.enemy ?: return
        run.burningGround = false
        e.hp = maxOf(1, e.hp - 25)
        run.enemy = e
        log += "🔥 ${e.name} steps onto burning ground and takes 25 damage!"
    }
}
