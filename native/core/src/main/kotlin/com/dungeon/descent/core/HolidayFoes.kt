package com.dungeon.descent.core

/** 12.1: the holiday enemies' own moves (HolidayFoes.swift). */
object HolidayFoes {
    /** Before the attack. A move that replaces the hit sets skipAttack. */
    fun beforeAttack(run: Run, m: EnemyAbilities.Move, dice: Dice, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (e.flag("stealsGold")) {
            val n = minOf(run.gold, 10)
            run.gold -= n
            run.fight.stolenGold += n
            log.add("🧝 The Leprechaun steals $n gold! Kill it fast!")
            m.skipAttack = true
            return
        }
        if (e.flag("footballKick")) {
            var dmg = (e.atk.first + e.atk.last) / 2 + dice.roll(0..7)
            if (run.defending) dmg /= 2
            run.hp = maxOf(0, run.hp - dmg)
            log.add("⚽ O Craque kicks the ball! It hits you square in the face for $dmg damage!")
            m.skipAttack = true
            return
        }
        if (e.flag("charmsPlayer") && !run.debuffImmune && dice.chance(0.35)) {
            run.frozen = true
            log.add("💘 The Heartbreaker fires a charm arrow! You are charmed — you will skip your next turn.")
        }
        if (e.name == "The Clurichaun") {
            m.multiplier *= 1 + e.turnsTaken * 0.1
            if (e.turnsTaken > 1) log.add("🍺 The Clurichaun rages! +${e.turnsTaken * 10}% damage!")
        }
        if (e.flag("mirrorAtk")) {
            m.minimum = run.atk.last + run.atkBonus
            log.add("${e.name} copies your own strength back at you!")
        }
    }

    /** The Gold Goblin: 30% each turn to run off with its gold. */
    fun goldFlees(run: Run, dice: Dice, log: MutableList<String>): Boolean {
        val e = run.enemy ?: return false
        if (!e.flag("goldFlee") || !dice.chance(0.30)) return false
        log.add("💰 The Gold Goblin flees with its gold! It escaped.")
        return true
    }

    /** The Cupid always drops a Love Potion. */
    fun onKill(run: Run, e: Enemy, log: MutableList<String>) {
        if (!e.flag("dropsLovePotion")) return
        val p = SeasonalItems.all["val-love-potion"] ?: return
        run.inventory.add(p.copy())
        log.add("💘 The Cupid drops a Love Potion!")
    }
}
