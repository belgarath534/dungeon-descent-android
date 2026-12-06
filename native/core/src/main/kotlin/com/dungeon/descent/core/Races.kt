package com.dungeon.descent.core

/**
 * What each race does in a run (Races.swift). Each "+STAT" on a race card is
 * one level point on that stat. Race abilities follow the Class Traits setting;
 * the stat lines always apply.
 */
object Races {
    /** Turns the race on for a new run. Returns lines for the run log. */
    fun start(run: Run, classTraits: Boolean, wallet: Wallet): List<String> {
        val notes = mutableListOf<String>()
        when (run.race) {
            "Human" -> {
                run.atkBonus += 1; run.maxHp += 5; run.hp += 5; run.defBonus += 1
                run.maxSp += 3; run.sp += 3; run.critBonus += 0.015; run.fleeBonus += 0.025; run.luckBonus += 0.05
            }
            "Elf" -> { agility(run); intelligence(run) }
            "Dwarf" -> { strength(run); run.defBonus += 2 }
            "Orc" -> {
                strength(run); strength(run)
                // Never below zero defense.
                run.defBonus -= minOf(2, maxOf(0, run.totalDef))
            }
            "Tiefling" -> { luck(run); intelligence(run) }
            "Shade" -> { agility(run); luck(run) }
            "Gnome" -> luck(run)
            "Merfolk" -> agility(run)
            "Golem" -> run.defBonus += 5
            "Aarakocra" -> { run.maxHp = maxOf(1, jsRound(run.maxHp * 0.90)); run.hp = run.maxHp }
            "Goliath" -> { run.maxHp = jsRound(run.maxHp * 1.15); run.hp = run.maxHp }
            "Jinn" -> intelligence(run)
            "Goblin" -> { run.gold += 30; wallet.addGold(30); notes.add("👺 Goblin's purse: +30 gold.") }
        }
        if (!classTraits) return notes
        run.raceTraits = true
        when (run.race) {
            "Vampire" -> { run.maxHp = maxOf(1, jsRound(run.maxHp * 0.80)); run.hp = minOf(run.hp, run.maxHp) }
            "Angel" -> { run.lives += 1; run.maxLives += 1 }
            "Demon" -> run.atkBonus += 2
            "Gnome" -> { run.maxSp += 10; run.sp += 10 }
            "Merfolk" -> if (run.dungeon == "The Sunken Archives") {
                run.maxHp = jsRound(run.maxHp * 1.10); run.hp = run.maxHp; run.atkBonus += 3
                notes.add("🌊 Merfolk in their element — +10% HP and +3 attack in the Sunken Archives!")
            }
        }
        return notes
    }

    fun strength(run: Run) { run.atkBonus += 2 }
    fun intelligence(run: Run) { run.maxSp += 5; run.sp += 5 }
    fun agility(run: Run) { run.fleeBonus += 0.05; run.critBonus += 0.03 }
    fun luck(run: Run) { run.luckBonus += 0.10 }

    /** The race's ability is on for this run. */
    fun trait(run: Run, race: String) = run.raceTraits && run.race == race

    /** Dragonborn's burn (10%: +30% of the hit) and Demon's +15%. */
    fun attack(run: Run, dmg: Int, dice: Dice, log: MutableList<String>): Int {
        if (dmg <= 0) return dmg
        var d = dmg
        if (trait(run, "Dragonborn") && dice.chance(0.10)) {
            val burn = jsRound(d * 0.30)
            d += burn
            log.add("🔥 Dragon Blood ignites — +$burn burn damage!")
        }
        if (trait(run, "Demon")) d = jsRound(d * 1.15)
        return d
    }

    /** Demons take 15% more. */
    fun incoming(run: Run, taken: Int) = if (trait(run, "Demon")) jsRound(taken * 1.15) else taken

    /** Halflings slip 15% of attacks; a Jinn turns to smoke for 10% (15% in the Sky Ruins). */
    fun dodges(run: Run, enemy: Enemy, dice: Dice, log: MutableList<String>): Boolean {
        if (trait(run, "Jinn")) {
            if (!dice.chance(if (run.dungeon == "The Sky Ruins") 0.15 else 0.10)) return false
            log.add("💨 You turn to smoke, and ${enemy.name}'s attack passes through you!")
            return true
        }
        if (!trait(run, "Halfling") || !dice.chance(0.15)) return false
        log.add("🧑‍🌾 Too quick to catch — you duck under ${enemy.name}'s attack!")
        return true
    }

    val waterWords = listOf("eel", "siren", "kraken", "shark", "tide", "wave", "drown", "sea", "water", "coral",
        "angler", "leviathan", "merrow", "jelly", "squid", "octo", "crab", "deep one", "naga", "hydra", "abyssal")

    fun isWater(e: Enemy): Boolean { val n = e.name.lowercase(); return waterWords.any { n.contains(it) } }

    /** 12.5 Jinn: fire and storm +20%, and +20% against frost enemies. */
    fun jinnDealt(run: Run, dmg: Int, type: DamageType, against: Enemy): Int {
        if (!trait(run, "Jinn") || dmg <= 0) return dmg
        var m = 1.0
        if (type == DamageType.fire || type == DamageType.storm) m *= 1.2
        if (EnemyMoves.kind(against.name) == EnemyMoves.Kind.frost) m *= 1.2
        return if (m == 1.0) dmg else jsRound(dmg * m)
    }

    /** Hits on a Jinn: 30% less from fire enemies, 15% more from water creatures and spirits. */
    fun jinnTaken(run: Run, taken: Int, from: Enemy): Int {
        if (!trait(run, "Jinn")) return taken
        val k = EnemyMoves.kind(from.name)
        if (k == EnemyMoves.Kind.fire) return maxOf(1, jsRound(taken * 0.70))
        if (isWater(from) || k == EnemyMoves.Kind.dead) return jsRound(taken * 1.15)
        return taken
    }

    /** Golems can't be poisoned or frozen. */
    fun immune(run: Run) = trait(run, "Golem")

    /** Merfolk potions heal 20% more; on Impossible potions heal half. */
    fun potionHeal(run: Run, heal: Int): Int {
        val h = if (trait(run, "Merfolk")) jsRound(heal * 1.20) else heal
        return if (run.difficulty == Difficulty.IMPOSSIBLE) jsRound(h / 2.0) else h
    }

    /** Gnome skills cost 2 SP less. */
    fun skillCostCut(run: Run) = if (trait(run, "Gnome")) 2 else 0

    /** Vampires drain 5 HP from every kill. Returns a note for the kill message. */
    fun onKill(run: Run): String {
        if (!trait(run, "Vampire") || run.hp <= 0 || run.hp >= run.maxHp) return ""
        val healed = minOf(5, run.maxHp - run.hp)
        run.hp += healed
        return " 🧛 You drain $healed HP."
    }

    /** Angels heal 15 HP for every level gained. */
    fun onLevelUp(run: Run, levels: Int) {
        if (!trait(run, "Angel") || levels <= 0) return
        run.hp = minOf(run.maxHp, run.hp + 15 * levels)
    }

    /** Dwarves pay 10% less in the shop. */
    fun shopPrice(price: Int, run: Run) = if (run.race == "Dwarf") maxOf(1, jsRound(price * 0.90)) else price
}
