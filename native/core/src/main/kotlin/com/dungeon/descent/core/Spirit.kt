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

/** Forged spirits (CustomSpirits.swift). Only the loaded list so far; the forge comes with Home. */
object CustomSpirits {
    var loaded: List<Spirit> = emptyList()
}
