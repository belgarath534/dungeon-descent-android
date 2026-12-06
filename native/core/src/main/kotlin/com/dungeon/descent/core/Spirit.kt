package com.dungeon.descent.core

/**
 * SPIRIT COMPANION SYSTEM (Spirit.swift): the spirit you pick when you create a
 * character fights, guards or loots beside you. The fight hooks are ported
 * with the combat code.
 */
data class Spirit(
    val id: String, val name: String, val icon: String, val rarity: String, val desc: String,
    val ability: String, val passive: String,
    /** The level it wakes at: 5 for rare spirits, 7 for the Void Herald. */
    val minLevel: Int,
    /** Share of your attack roll it strikes for after your attack (0 = none). */
    val strike: Double,
    /** A spirit you forged: its ability (CustomSpirits.abilities). */
    val customAbility: String? = null,
)

object Spirits {
    private fun s(id: String, name: String, icon: String, rarity: String, desc: String, ability: String,
                  passive: String, minLevel: Int = 0, strike: Double = 0.0) =
        Spirit(id, name, icon, rarity, desc, ability, passive, if (minLevel > 0) minLevel else if (rarity == "rare") 5 else 1, strike)

    /** STARTER_SPIRITS, RARE_SPIRITS and ELITE_SPIRITS. */
    val all: List<Spirit> = listOf(
            s("ember-fox", "Ember Fox", "🦊", "starter", "A fox wreathed in embers. Attacks with you every turn.", "Attacks each turn for 15% of your base attack as fire damage.", "Fire Strike", strike = 0.15),
            s("bone-hound", "Bone Hound", "🦴", "starter", "An undead hound bound to your will. Stronger against undead.", "Attacks for 20% base damage. +10% bonus vs undead enemies.", "Undead Hunter", strike = 0.20),
            s("frost-sprite", "Frost Sprite", "❄️", "starter", "A tiny ice spirit. Slows enemies and detects traps.", "At combat start reduces enemy attack 10% for 3 turns. Detects traps.", "Frost Aura"),
            s("shadow-crow", "Shadow Crow", "🐦", "starter", "A shadowy crow that steals gold from fallen enemies.", "Each kill grants +3 bonus gold stolen by the crow.", "Gold Thief"),
            s("stone-turtle", "Stone Turtle", "🐢", "starter", "Ancient and unbreakable. Absorbs the first hit of every combat.", "At combat start creates a shell absorbing up to 15 damage.", "Shell Guard"),
            s("thunder-moth", "Thunder Moth", "🦋", "starter", "A moth charged with static. Has a chance to stun on attack.", "Each attack has a 20% chance to stun the enemy for 1 turn.", "Static Shock", strike = 0.12),
            s("market-sprite", "Market Sprite", "🪙", "starter", "A spirit bound to commerce. Negotiates on your behalf at every shop.", "All shop items cost 20% less this run. Costs 50 gold to reactivate next run.", "Merchant Aura"),
            s("bone-hound-prime", "Bone Hound Prime", "💀", "rare", "The alpha undead hound. Drains SP from fallen enemies.", "Attacks for 25% damage each turn. On kill steals 5 SP.", "Soul Drain", strike = 0.25),
            s("inferno-hawk", "Inferno Hawk", "🦅", "rare", "A hawk born from Vel Ashara's eternal fire.", "Attacks every turn for 30% fire damage. Burns enemy on combat start.", "Eternal Flame", strike = 0.30),
            s("glacial-wolf", "Glacial Wolf", "🐺", "rare", "A wolf of ancient ice. Freezes enemies and grants defense.", "At combat start grants +4 defense. Attacks for 20% damage, may freeze.", "Arctic Guard", strike = 0.20),
            s("void-wraith", "Void Wraith", "👁️", "rare", "A wraith from beyond reality. Drains life to heal you.", "Attacks for 35% damage each turn. Steals 8 HP from enemy on each hit.", "Life Drain Aura", strike = 0.35),
            s("crystal-serpent", "Crystal Serpent", "🐍", "rare", "A serpent of living ice. Poisons enemies with frost venom.", "At combat start applies 4-turn frost poison. Attacks for 18% damage.", "Frost Venom", strike = 0.18),
            s("ash-phoenix", "Ash Phoenix", "🔥", "rare", "Reborn from Vel Ashara's fire. Restores HP when you kill.", "Each kill restores 12 HP. Attacks for 22% fire damage.", "Phoenix Fire", strike = 0.22),
            s("shadow-stalker", "Shadow Stalker", "🕷️", "rare", "A spider of pure shadow. Weakens enemies on combat start.", "At combat start reduces enemy attack by 20%. Attacks for 15% damage.", "Web of Weakness", strike = 0.15),
            s("grave-hound", "Grave Hound", "🐕", "rare", "A spirit hound from the Hollow. Guards you and strikes hard.", "Attacks for 25% damage. At combat start reduces enemy attack by 15%.", "Guardian Growl", strike = 0.25),
            s("the-lantern", "The Lantern", "🏮", "starter", "A warm light that guides and protects. Reveals traps and rewards exploration.", "Detects traps like Frost Sprite. Each kill grants +5 gold.", "Guiding Light"),
            // 12.1: the birthday reward's spirit (BIRTHDAY_SPIRIT on the web).
            s("birthday-spirit", "The Founder", "🎂", "elite", "Born on the day Dungeon Descent launched. It remembers the beginning.", "Once per floor — deals damage equal to 10% of the enemy's max HP.", "The First Day", minLevel = 1),
            s("medusa-spirit", "Medusa", "🐍", "elite", "Found at last. She guards those who showed her mercy.", "Serpent Guard — absorbs one enemy attack per combat.", "Serpent Guard"),
            s("easter-bunny", "Easter Bunny", "🐰", "starter", "A spirit companion found only during Easter. Hops alongside you and finds hidden treats.", "Each kill has a 20% chance to find an Easter Egg that restores 10 HP.", "Egg Hunt"),
            s("void-moth", "Void Moth", "🦋", "rare", "A moth of pure void. Attacks relentlessly and sometimes negates damage.", "Attacks for 35% damage. 15% chance to negate incoming damage each hit.", "Void Wings", strike = 0.35),
            s("death-knight-spirit", "Knight Shade", "⚔️", "elite", "The spirit of a fallen Death Knight. Powerful and relentless.", "Attacks for 30% damage every turn. On kill restores 5 HP.", "Undying Fury", strike = 0.30),
            s("ash-titan-spirit", "Titan Ember", "🔥", "elite", "The essence of an Ash Titan. Burns with eternal fury.", "At combat start applies 3-turn burn. Attacks for 25% fire damage.", "Titan Flame", strike = 0.25),
            s("frost-sovereign-spirit", "Frost Crown", "❄️", "elite", "A crown of living ice from the Frost Sovereign.", "Grants +5 defense at combat start. Attacks for 20% ice damage.", "Ice Dominion", strike = 0.20),
            s("archivist-spirit", "Archive Phantom", "📜", "elite", "The ghost of a drowned archivist. Knows every weakness.", "Attacks for 28% damage. Each hit reduces enemy defense by 1.", "Exposed Knowledge", strike = 0.28),
            s("void-champion-spirit", "Void Herald", "🌑", "elite", "A fragment of the Void Champion. Terrifyingly powerful.", "Attacks for 40% damage every turn. Requires level 7.", "Void Strike", minLevel = 7, strike = 0.40),
    )

    val eliteIds = listOf("death-knight-spirit", "ash-titan-spirit", "frost-sovereign-spirit", "archivist-spirit", "void-champion-spirit")

    fun spirit(id: String?): Spirit? = id?.let { i -> all.firstOrNull { it.id == i } ?: CustomSpirits.loaded.firstOrNull { it.id == i } }

    fun current(run: Run) = spirit(run.spirit)

    /** The spirit is awake at your level (rare spirits sleep until level 5). */
    fun awake(run: Run): Spirit? = current(run)?.takeIf { run.level >= it.minLevel }

    /** The spirits a character can pick: every starter plus those earned. */
    fun available(earned: Set<String>) = all.filter { it.id in starterIds || it.id in earned } + CustomSpirits.loaded

    /** The seven spirits every character can pick from the start. */
    val starterIds = setOf("ember-fox", "bone-hound", "frost-sprite", "shadow-crow", "stone-turtle", "thunder-moth", "market-sprite")

    // Combat hooks

    /** applySpiritOnCombatStart */
    internal fun combatStart(run: Run, log: MutableList<String>) {
        val sp = awake(run) ?: return
        val e = run.enemy ?: return
        if (sp.customAbility != null) { CustomSpirits.combatStart(run, e, log); return }
        fun weaken(m: Double) {
            val lo = jsRound(e.atk.first * m); val hi = jsRound(e.atk.last * m)
            e.atk = lo..maxOf(lo, hi)
        }
        fun burn(turns: Int) { e.dotDamage = maxOf(e.dotDamage, 8); e.dotTurns = maxOf(e.dotTurns, turns) }
        when (sp.id) {
            "frost-sprite" -> {
                run.fight.soften = minOf(run.fight.soften, 0.90)
                run.fight.softenHits = maxOf(run.fight.softenHits, 3)
                log.add("Frost Sprite chills the air — enemy attack reduced for 3 turns.")
            }
            "stone-turtle" -> { run.fight.shield = maxOf(run.fight.shield, 15); log.add("Stone Turtle raises its shell — absorbs up to 15 damage!") }
            "inferno-hawk" -> { burn(2); log.add("Inferno Hawk ignites the enemy — burning for 2 turns!") }
            "crystal-serpent" -> { burn(4); log.add("Crystal Serpent injects frost venom — 4 turn poison!") }
            "ash-titan-spirit" -> { burn(3); log.add("Titan Ember ignites the enemy — burning!") }
            "glacial-wolf" -> { run.fight.def += 4; log.add("Glacial Wolf surrounds you in ice armor. +4 defense!") }
            "frost-sovereign-spirit" -> { run.fight.def += 5; log.add("Frost Crown hardens your defenses. +5 defense!") }
            "shadow-stalker" -> { weaken(0.80); log.add("Shadow Stalker webs the enemy — attack reduced 20%!") }
            "birthday-spirit" -> if (run.founderFloor != run.floor) {
                val dmg = maxOf(1, jsRound(e.maxHp * 0.10))
                e.hp = maxOf(1, e.hp - dmg)
                run.founderFloor = run.floor
                log.add("🎂 The Founder remembers the first day — $dmg damage to ${e.name}!")
            }
            "grave-hound" -> { weaken(0.85); log.add("Grave Hound growls — enemy attack reduced 15%!") }
            "medusa-spirit" -> { run.fight.medusaGuard = true; log.add("🐍 Medusa: Serpent Guard active.") }
        }
    }

    /** applySpiritOnAttack: after your attack, if the enemy is still up. */
    internal fun attack(run: Run, base: Int, dice: Dice, log: MutableList<String>) {
        val e = run.enemy ?: return
        val woke = awake(run)
        if (woke?.customAbility != null && !e.isDead) { CustomSpirits.attack(run, e, base, dice, log); return }
        val sp = current(run) ?: return
        if (sp.strike <= 0 || e.isDead) return
        if (run.level < sp.minLevel) { log.add("${sp.name} dormant — reach level ${sp.minLevel} to awaken."); return }
        var share = sp.strike
        if (sp.id == "bone-hound" && e.name in Bestiary.undeadNames) share += 0.10
        val dmg = jsRound(base * share) * (if (run.spiritBoost) 2 else 1)
        when (sp.id) {
            "thunder-moth" -> if (dice.chance(0.20)) { e.stunTurns = maxOf(e.stunTurns, 1); log.add("Thunder Moth shocks the enemy — stunned!") }
            "glacial-wolf" -> if (dice.chance(0.25)) { e.stunTurns = maxOf(e.stunTurns, 1); log.add("Glacial Wolf freezes the enemy!") }
            "void-wraith" -> { run.hp = minOf(run.maxHp, run.hp + 8); log.add("Void Wraith drains 8 HP!") }
            "archivist-spirit" -> e.atk = maxOf(1, e.atk.first - 1)..maxOf(1, e.atk.last - 1)
        }
        if (dmg > 0) {
            e.hp = maxOf(0, e.hp - dmg)
            log.add("${sp.icon} ${sp.name} strikes for $dmg!")
        }
    }

    /** Medusa's Serpent Guard and the Void Moth's wings, against a hit. */
    internal fun guards(run: Run, dice: Dice, log: MutableList<String>): Boolean {
        // Medusa walking with you this run (the Medusa arc) guards like her spirit.
        if (Medusa.walksWithYou(run) && run.fight.medusaGuard) {
            run.fight.medusaGuard = false
            log.add("🐍 Medusa intercepts the attack! Serpent Guard blocks the hit.")
            return true
        }
        val sp = awake(run) ?: return false
        if (CustomSpirits.blocks(run, dice, log)) return true
        if (sp.id == "medusa-spirit" && run.fight.medusaGuard) {
            run.fight.medusaGuard = false
            log.add("🐍 Medusa's Serpent Guard absorbs the attack!")
            return true
        }
        if (sp.id == "void-moth" && dice.chance(0.15)) {
            log.add("🦋 Void Wings — the Void Moth negates the hit!")
            return true
        }
        return false
    }

    /** applySpiritOnKill. Returns gold the spirit found (for the wallet). */
    fun kill(run: Run, dice: Dice, log: MutableList<String>): Int {
        val sp = awake(run) ?: return 0
        CustomSpirits.kill(run, log)
        when (sp.id) {
            "shadow-crow" -> { run.gold += 3; log.add("Shadow Crow steals 3 gold!"); return 3 }
            "the-lantern" -> { run.gold += 5; log.add("The Lantern glows — +5 gold!"); return 5 }
            "bone-hound-prime" -> { run.sp = minOf(run.maxSp, run.sp + 5); log.add("Bone Hound Prime drains 5 SP!") }
            "ash-phoenix" -> { run.hp = minOf(run.maxHp, run.hp + 12); log.add("Ash Phoenix blazes — +12 HP!") }
            "death-knight-spirit" -> { run.hp = minOf(run.maxHp, run.hp + 5); log.add("Knight Shade channels the fallen — +5 HP!") }
            "easter-bunny" -> if (dice.chance(0.20)) { run.hp = minOf(run.maxHp, run.hp + 10); log.add("Easter Bunny found an egg! Restored 10 HP.") }
        }
        return 0
    }

    /** Market Sprite: shop prices 20% lower. */
    fun shopPrice(price: Int, run: Run) = if (run.spirit == "market-sprite") maxOf(1, jsRound(price * 0.80)) else price

    /** 30% of elite kills give a random elite spirit not yet earned. */
    fun eliteReward(earned: Set<String>, dice: Dice): Spirit? {
        val left = eliteIds.filter { it !in earned }
        if (left.isEmpty() || !dice.chance(0.30)) return null
        return spirit(left[dice.roll(0..left.size - 1)])
    }

    /** awardRareSpirit: beating a dungeon gives its rare spirit (Nightmare gives the Void Wraith or Void Moth). */
    fun victoryReward(run: Run, earned: Set<String>, dice: Dice): Spirit? {
        val map = mapOf("Crypt of Malachar" to "bone-hound-prime", "The Ashbound Wastes" to "inferno-hawk", "Frosthold Abyss" to "glacial-wolf",
            "The Sunken Archives" to "crystal-serpent", "The Hollow" to "grave-hound")
        val id = (if (run.difficulty == Difficulty.NIGHTMARE) (if (dice.chance(0.5)) "void-wraith" else "void-moth") else map[run.dungeon]) ?: return null
        if (id in earned) return null
        return spirit(id)
    }
}

