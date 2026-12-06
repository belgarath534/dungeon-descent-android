package com.dungeon.descent.core

/**
 * Class traits (ClassTraits.swift), on while Settings → Gameplay → Class
 * Traits is on. start, cooldown and voidSure come with Spells.
 */
object ClassTraits {
    data class Trait(val name: String, val desc: String)

    val all: Map<String, Trait> = mapOf(
        "Warrior" to Trait("Battle Hardened", "+1 attack every 3 floors. Hits harder the deeper you go."),
        "Monk" to Trait("Iron Body", "Defense doubles when HP drops below 30%. 10% chance to dodge an attack."),
        "Assassin" to Trait("First Blood", "First hit every combat is always a critical strike. 15% chance to kill a non-boss outright."),
        "Paladin" to Trait("Divine Presence", "Weeping Child always auto-soothed. Holy skills 20% stronger. Take 15% less damage."),
        "Naturalist" to Trait("One With The Wild", "Hollow weather bonuses doubled. +3 defense."),
        "Sorcerer" to Trait("Glass Cannon", "Skills cost 3 less SP. Attacks deal 20% more. Max HP capped at 80%."),
        "Necromancer" to Trait("Death Follows", "15% chance a killed enemy fights for you next room. Heal 5 HP per kill."),
        "Berserker" to Trait("No Retreat", "Cannot flee. +3 attack, -1 defense. Damage increases as HP drops."),
        "Bard" to Trait("Silver Tongue", "Enemies have a 10% chance to leave without fighting, and a 15% chance to be charmed out of an attack."),
        "Alchemist" to Trait("Master Brewer", "Potions heal double. Starts with 2 extra potions."),
        "BloodKnight" to Trait("Blood Harvest", "Gains 5 HP from every kill and 8% of your max HP from a boss. Loses 2 HP each floor."),
        "Druid" to Trait("Nature's Bond", "+3 HP per room in The Hollow. Heal 3% of your max HP every floor."),
        "Warlock" to Trait("Soul Drain", "Drains 5 HP from every kill to heal yourself. 25% chance an attack deals double."),
        "DeathKnight" to Trait("Undying Resolve", "Survive one killing blow per run at 1 HP. Take 20% less damage."),
        "Ranger" to Trait("Opening Shot", "First hit every combat deals 75% bonus damage. +15% flee chance."),
        "Sentinel" to Trait("Iron Bulwark", "Take 25% less damage from all sources. Deal 20% less damage. Built to outlast."),
        "Cleric" to Trait("Sacred Healer", "Potions heal triple. Every 5th floor restores 5% of your max HP."),
        "Wizard" to Trait("Arcane Study", "Reveals enemy HP and attack range at combat start. Starts each run with a Spell Scroll. 20% chance an attack deals triple. 20% less max HP."),
        "Elementalist" to Trait("Elemental Mastery", "Fire, ice and storm spells deal 40% more damage. Starts with one elemental scroll. 15% less max HP."),
        "VoidWalker" to Trait("Void Touched", "Void spells never miss. 15% chance to phase through enemy attacks completely. 20% less max HP."),
        "ShadowMage" to Trait("Shadow Affinity", "Shadow spells cost 0 cooldown turns. Attacks at night (8pm to 6am) deal +25% damage. 15% less max HP."),
        "TimeMage" to Trait("Time Mastery", "Time spells have a 1 turn cooldown instead of 3 (3 instead of 6 for Time Stop). 18% less max HP."),
        "Shaman" to Trait("Earth Bond", "Earthshake always stuns. Dungeon condition bonuses doubled. +4 DEF in the Ashbound Wastes, Frosthold and the Whispering Forest. 10% less max HP."),
        "Arcanist" to Trait("Pure Arcane", "All spells cast at full power regardless of class. Learns any scroll at 95% success rate. 22% less max HP."),
        "PlagueDoctor" to Trait("Bird Mask", "Poison does half damage to you and spore clouds can't reach you. Enemies you've poisoned deal 15% less damage."),
        "Artificer" to Trait("Tinkerer", "Strangling Ivy can't hold you. Your Flamethrower burns roots, bark and regrowth."),
        "Dragonborn" to Trait("Dragon's Fury", "+15% damage on every attack, growing 5% a floor from floor 4."),
    )

    fun trait(cls: String) = all[cls]

    /** The trait is on: the hero's class, or (12.5) the second class from its level 3. */
    fun on(run: Run, cls: String) = run.classTraits && (run.cls == cls ||
        (run.secondClass == cls && Multiclass.isMulticlass(run) && Multiclass.level(run, cls) >= Multiclass.traitAt))

    val outdoors = setOf("The Ashbound Wastes", "Frosthold Abyss", "The Whispering Forest")
    val elemental = setOf("soulfire", "agony", "fireball", "frost-lance", "the-tornado", "earthshake")
    val time = setOf("time-stop", "time-echo", "time-fracture")

    /** Turns the class trait on for a new run. Returns the announcement. */
    fun start(run: Run, classTraits: Boolean): String? {
        if (!classTraits) return null
        val t = trait(run.cls) ?: return null
        run.classTraits = true
        fun hp(m: Double) {
            run.maxHp = maxOf(1, jsRound(run.maxHp * m))
            run.hp = minOf(run.hp, run.maxHp)
        }
        fun potion() = run.inventory.add(Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "Restores 40 HP.", heal = 40))
        when (run.cls) {
            "Sorcerer" -> hp(0.80)
            "Wizard" -> {
                hp(0.80)
                run.inventory.add(Item(name = "Spell Scroll", icon = "📜", type = "sp-potion", desc = "Arcane scroll. Restores 40 SP.", sp = 40))
            }
            "Elementalist" -> { hp(0.85); Spells.entry("soulfire")?.let { run.inventory.add(Spells.scrollItem(it)) } }
            "VoidWalker" -> hp(0.80)
            "ShadowMage" -> hp(0.85)
            "TimeMage" -> hp(0.82)
            "Shaman" -> { hp(0.90); if (run.dungeon in outdoors) run.defBonus += 4 }
            "Arcanist" -> hp(0.78)
            "Alchemist" -> { run.potionMult *= 2; potion(); potion() }
            "Cleric" -> run.potionMult *= 3
            "Berserker" -> { run.atkBonus += 3; run.defBonus = maxOf(0, run.defBonus - 1) }
            "Ranger" -> run.fleeBonus += 0.15
            "Naturalist" -> run.defBonus += 3
            "DeathKnight" -> run.undyingResolve = true
        }
        return "✦ Class Trait: ${t.name} — ${t.desc}"
    }

    /** Shaman everywhere and the Naturalist in The Hollow get double the good side of tonight's conditions. */
    fun shapeWeather(run: Run) {
        val before = run.weather ?: return
        if (!(on(run, "Shaman") || (on(run, "Naturalist") && run.dungeon == "The Hollow"))) return
        fun up(m: Double) = if (m > 1) 1 + (m - 1) * 2 else m
        fun down(m: Double) = if (m < 1) maxOf(0.0, 1 - (1 - m) * 2) else m
        val w = before.copy(
            playerAtkMult = up(before.playerAtkMult), goldMult = up(before.goldMult),
            enemyAtkMult = down(before.enemyAtkMult), damageTaken = down(before.damageTaken),
            potionBoost = before.potionBoost * 2, spDiscount = before.spDiscount * 2, hpPerKill = before.hpPerKill * 2,
            hpBonus = before.hpBonus * 2, spBonus = before.spBonus * 2,
        )
        if (w == before) return
        run.maxHp += before.hpBonus; run.hp = minOf(run.maxHp, run.hp + before.hpBonus)
        run.maxSp += before.spBonus; run.sp = minOf(run.maxSp, run.sp + before.spBonus)
        run.weather = w.copy(effect = w.effect + " (Doubled by your class trait.)")
    }

    /** A new fight: opening shot and first blood are ready, the Wizard reads the enemy, a risen enemy joins you. */
    fun combatStart(run: Run, log: MutableList<String>) {
        if (!run.classTraits) return
        val e = run.enemy ?: return
        if (run.cls == "Ranger") run.fight.openingShot = true
        if (run.cls == "Assassin") run.fight.firstBlood = true
        if (run.cls == "Wizard") log += "🔮 Arcane Study: ${e.name} has ${e.hp} HP and hits for ${e.atk.first} to ${e.atk.last}."
        run.raised?.let { ally ->
            run.raised = null
            run.fight.ally = ally
            log += "💀 Death Follows — the risen ${ally.name} fights beside you."
        }
    }

    /** Bard: 10% of ordinary enemies leave without fighting. */
    fun talksDown(run: Run, e: Enemy, dice: Dice): String? {
        if (!on(run, "Bard") || e.isBoss || e.isElite || !dice.chance(0.10)) return null
        return "🎵 Silver Tongue — you talk your way past. The ${e.name} leaves without a fight."
    }

    /** The Assassin's First Blood. */
    fun firstBloodCrit(run: Run): Boolean {
        if (!run.fight.firstBlood) return false
        run.fight.firstBlood = false
        return true
    }

    /** Your hit after the class's own bonuses. */
    fun attack(run: Run, dmg: Int, dice: Dice, log: MutableList<String>): Int {
        if (!run.classTraits || dmg <= 0) return dmg
        val e = run.enemy ?: return dmg
        var d = dmg
        if (run.cls == "Berserker" && run.hp < run.maxHp / 2) d = jsRound(d * (1 + (1 - run.hp.toDouble() / run.maxHp) * 0.5))
        if (run.cls == "Dragonborn") d = jsRound(d * dragonbornMult(run))
        if (run.fight.openingShot) {
            run.fight.openingShot = false
            d = jsRound(d * 1.75)
            log += "🏹 Ranger's Opening Shot — +75% first hit damage!"
        }
        when {
            run.cls == "Sentinel" -> d = jsRound(d * 0.80)
            run.cls == "Assassin" && !e.isBoss && dice.chance(0.15) -> { d = maxOf(d, e.hp); log += "💀 Assassin's Mark — instant kill!" }
            run.cls == "Warlock" && dice.chance(0.25) -> { d *= 2; log += "🔥 Dark Pact — double damage!" }
            run.cls == "Sorcerer" -> d = jsRound(d * 1.20)
            run.cls == "Wizard" && dice.chance(0.20) -> { d *= 3; log += "⚡ Arcane Surge — triple damage!" }
            run.cls == "ShadowMage" && CoinShop.isNightNow() -> d = jsRound(d * 1.25)
        }
        return d
    }

    /** +15%, then 5% more a floor from floor 4. */
    fun dragonbornMult(run: Run) = maxOf(1.15, 1 + run.floor * 0.05)

    /** Iron Body: below 30% HP your defense counts twice. */
    fun defense(run: Run) = if (on(run, "Monk") && run.hp < run.maxHp * 0.30) run.totalDef else 0

    /** Bard charms (15%), Monks dodge (10%), Void Walkers phase (15%). */
    fun avoids(run: Run, e: Enemy, dice: Dice, log: MutableList<String>): Boolean {
        if (!run.classTraits) return false
        when {
            run.cls == "Bard" && dice.chance(0.15) -> log += "🎵 Bard's Charm — ${e.name} is enchanted and skips their attack!"
            run.cls == "Monk" && dice.chance(0.10) -> log += "🥷 Monk dodges the attack completely!"
            run.cls == "VoidWalker" && dice.chance(0.15) -> log += "🌀 Void Touched — you phase through ${e.name}'s attack!"
            else -> return false
        }
        return true
    }

    /** A risen enemy strikes beside you. */
    fun allyAttack(run: Run, dice: Dice, log: MutableList<String>) {
        val ally = run.fight.ally ?: return
        val e = run.enemy ?: return
        if (e.isDead) return
        val d = dice.roll(ally.atk)
        e.hp = maxOf(0, e.hp - d)
        run.enemy = e
        log += if (ally.flag("ghost")) "🌼 The ${ally.name} strikes ${e.name} for $d." else "💀 The risen ${ally.name} strikes ${e.name} for $d."
    }

    /** Kill heals, and the Necromancer's dead rising. Returns notes for the kill message. */
    fun onKill(run: Run, e: Enemy, dice: Dice): String {
        if (!run.classTraits || run.hp <= 0) return ""
        var notes = ""
        fun heal(n: Int, text: String) {
            val h = minOf(n, run.maxHp - run.hp)
            if (h <= 0) return
            run.hp += h
            notes += " $text +$h HP."
        }
        when (run.cls) {
            "Necromancer" -> {
                heal(5, "💀 Necromancer feeds:")
                if (!e.isBoss && dice.chance(0.15)) {
                    run.raised = e.copy(hp = e.maxHp)
                    notes += " 💀 Death Follows — ${e.name} will rise to serve you next fight."
                }
            }
            "Warlock" -> heal(5, "Soul Drain:")
            "BloodKnight" -> {
                heal(5, "Blood Harvest:")
                if (e.isBoss) heal(jsRound(run.maxHp * 0.08), "🩸 BloodKnight absorbs the boss power:")
            }
        }
        return notes
    }

    /** A new floor. */
    fun onFloor(run: Run): List<String> {
        if (!run.classTraits) return emptyList()
        val lines = mutableListOf<String>()
        when {
            run.cls == "Warrior" && run.floor % 3 == 0 -> { run.atkBonus += 1; lines += "⚔ Battle Hardened — +1 attack." }
            run.cls == "BloodKnight" -> { run.hp = maxOf(1, run.hp - 2); lines += "🩸 Blood Harvest — minus 2 HP this floor." }
            run.cls == "Druid" -> {
                val h = jsRound(run.maxHp * 0.03)
                run.hp = minOf(run.maxHp, run.hp + h)
                lines += "🌿 Nature's Bond — +$h HP."
            }
            run.cls == "Cleric" && run.floor > 1 && run.floor % 5 == 0 -> {
                val h = jsRound(run.maxHp * 0.05)
                run.hp = minOf(run.maxHp, run.hp + h)
                lines += "🙏 Cleric's Prayer — +$h HP restored."
            }
        }
        return lines
    }

    /** A new room: Druids heal 3 HP in The Hollow. */
    fun onRoom(run: Run): String? {
        if (!on(run, "Druid") || run.dungeon != "The Hollow" || run.hp >= run.maxHp) return null
        run.hp = minOf(run.maxHp, run.hp + 3)
        return "🌿 Nature's Bond — +3 HP."
    }

    /** Berserkers cannot flee. */
    fun canFlee(run: Run) = !on(run, "Berserker")

    /** Undying Resolve: once a run, the blow that would end it leaves you at 1 HP. */
    fun undying(run: Run, log: MutableList<String>): Boolean {
        if (!run.classTraits || !run.undyingResolve || run.hp > 0 || !(run.hardcore || run.lives <= 1)) return false
        run.undyingResolve = false
        run.hp = 1
        log += "💀 Undying Resolve — death refused. You stand at 1 HP. This will not happen again."
        return true
    }

    /** Sorcerers' skills cost 3 SP less. */
    fun skillCostCut(run: Run) = if (on(run, "Sorcerer")) 3 else 0
    /** Paladin's holy skills hit 20% harder. */
    fun skillDamageBonus(run: Run) = if (on(run, "Paladin")) 0.20 else 0.0
    /** Spells: the Elementalist's +40% on elemental spells. */
    fun spellPower(run: Run, id: String) = if (on(run, "Elementalist") && id in elemental) 1.4 else 1.0

    /** Shadow Mages' shadow spells and Time Mages' time spells come back sooner. */
    fun cooldown(run: Run, id: String, normal: Int): Int {
        if (on(run, "ShadowMage") && id in Spells.shadow) return 0
        if (on(run, "TimeMage") && id in time) return if (normal == Spells.cooldownPowerful) 3 else 1
        return normal
    }

    /** Void Walkers' void spells never fail. */
    fun voidSure(run: Run, id: String) = on(run, "VoidWalker") && id in Spells.void
}
