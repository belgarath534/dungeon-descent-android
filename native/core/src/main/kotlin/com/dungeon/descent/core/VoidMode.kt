package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/** A hero of Void Mode (VOID_HEROES). */
data class VoidHero(
    var name: String, var icon: String, var hp: Int, var maxHp: Int, var atk: IntRange, var desc: String,
    var isElite: Boolean = false, var isLegendary: Boolean = false,
    internal var healEvery: Int = 0, internal var healAmt: Int = 0, internal var enrageBelow: Int = 0,
    internal var canCrit: Boolean = false, internal var voidBane: Boolean = false,
) {
    val title get() = "$icon $name" + (if (isLegendary) " ⭐ LEGENDARY" else if (isElite) " ★ ELITE" else "")

    companion object {
        internal fun of(name: String, icon: String, hp: Int, atk: IntRange, desc: String, f: VoidHero.() -> Unit = {}) =
            VoidHero(name, icon, hp, hp, atk, desc).apply(f)
    }
}

/** VOID MODE (VoidMode.swift): you are the Void Commander (500 HP) against five waves of heroes. */
class VoidMode {
    var hp = maxHp
    var wave = 0
    var heroes: MutableList<VoidHero> = waves[0].map { it.copy() }.toMutableList()
    var index = 0
    var turn = 1
    var shieldTurns = 0
    var blastCooldown = 0
    var shieldCooldown = 0
    var drainCooldown = 0
    /** The wave is cleared and waits for Continue. */
    var waveCleared = false
    var won = false
    var lost = false

    val hero: VoidHero? get() = heroes.getOrNull(index)

    enum class Action { blast, shield, drain, strike }

    class Step {
        var log = mutableListOf<String>()
        var acted = true
        var heroFell: VoidHero? = null
    }

    /** voidAction, then the hero's answer (voidEnemyTurn). */
    fun act(a: Action, dice: Dice): Step {
        val s = Step()
        val e = hero
        if (e == null || won || lost || waveCleared) { s.acted = false; return s }
        var dmg = 0
        when (a) {
            Action.blast -> {
                if (blastCooldown != 0) { s.acted = false; s.log = mutableListOf("Void Blast on cooldown. $blastCooldown turns remaining."); return s }
                dmg = dice.roll(40..70)
                blastCooldown = 2
                s.log += "🌑 Void Blast tears through ${e.name} for $dmg damage!"
            }
            Action.shield -> {
                if (shieldCooldown != 0) { s.acted = false; s.log = mutableListOf("Shadow Shield on cooldown. $shieldCooldown turns remaining."); return s }
                shieldTurns = 2
                shieldCooldown = 3
                s.log += "🛡 Shadow Shield active. Damage reduced by 60% for 2 turns."
            }
            Action.drain -> {
                if (drainCooldown != 0) { s.acted = false; s.log = mutableListOf("Soul Drain on cooldown. $drainCooldown turns remaining."); return s }
                dmg = dice.roll(30..50)
                hp = minOf(maxHp, hp + dmg)
                drainCooldown = 3
                s.log += "💀 Soul Drain steals $dmg HP from ${e.name}!"
            }
            Action.strike -> {
                dmg = dice.roll(20..35)
                s.log += "⚔ Dark Strike hits ${e.name} for $dmg damage."
            }
        }
        e.hp = maxOf(0, e.hp - dmg)
        if (e.hp <= 0) {
            s.log += "${e.name} has fallen."
            s.heroFell = e.copy()
            heroDefeated(s)
            return s
        }
        heroTurn(s, dice)
        return s
    }

    internal fun heroTurn(s: Step, dice: Dice) {
        val e = hero ?: return
        var dmg = dice.roll(e.atk)
        if (e.canCrit && dice.chance(0.3)) {
            dmg = jsRound(dmg * 2.2)
            s.log += "CRITICAL HIT! ${e.name} lands a devastating blow for $dmg!"
        } else if (e.voidBane && dice.chance(0.35)) {
            dmg = jsRound(dmg * 1.7)
            s.log += "${e.name} exploits your void nature for $dmg damage!"
        } else if (e.enrageBelow > 0 && e.hp * 100 <= e.maxHp * e.enrageBelow) {
            dmg = jsRound(dmg * 1.5)
            s.log += "${e.name} is ENRAGED! Strikes for $dmg!"
        }
        if (e.healEvery > 0 && turn % e.healEvery == 0) {
            e.hp = minOf(e.maxHp, e.hp + e.healAmt)
            s.log += "${e.name} heals for ${e.healAmt} HP! (${e.hp}/${e.maxHp})"
        }
        val shielded = shieldTurns > 0
        if (shielded) {
            dmg = jsRound(dmg * 0.4)
            shieldTurns -= 1
        }
        hp = maxOf(0, hp - dmg)
        s.log += "${e.name} strikes for $dmg damage${if (shielded) " (shielded)" else ""}. Your HP: $hp."
        if (blastCooldown > 0) blastCooldown -= 1
        if (shieldCooldown > 0) shieldCooldown -= 1
        if (drainCooldown > 0) drainCooldown -= 1
        turn += 1
        if (hp <= 0) {
            lost = true
            s.log += "${e.name} ended your reign. The Void retreats — for now."
        }
    }

    /** voidEnemyDefeated: the next hero steps up, or the wave ends (50 HP back), or after wave 5 the Void prevails. */
    internal fun heroDefeated(s: Step) {
        index += 1
        hero?.let { s.log += "Next: ${it.name} steps forward. HP: ${it.hp}."; return }
        if (wave >= waves.size - 1) {
            won = true
            s.log += "THE VOID PREVAILS! All five waves defeated."
            return
        }
        hp = minOf(maxHp, hp + 50)
        waveCleared = true
        s.log += "Wave ${wave + 1} cleared! The void restores 50 HP. The next wave approaches."
    }

    /** voidNextWave */
    fun nextWave(): String {
        if (!waveCleared) return ""
        waveCleared = false
        wave += 1
        heroes = waves[wave].map { it.copy() }.toMutableList()
        index = 0
        return "Wave ${wave + 1} of 5. " + heroes.joinToString(", ") { it.name } + "."
    }

    // MARK: The victory prize

    enum class Prize(val label: String) {
        gold500("500 gold"), gold250("250 gold"), coins5("5 Mystery Coins"),
        discount10("10% Blacksmith discount for 1 hour"), xpBoost("2x XP for your next run"),
        gold750("750 gold"), coins10("10 Mystery Coins"),
    }

    companion object {
        const val maxHp = 500

        val waves: List<List<VoidHero>> = listOf(
            listOf(VoidHero.of("Wandering Warrior", "⚔️", 90, 12..18, "Overconfident. Undertrained. Still dangerous.")),
            listOf(VoidHero.of("Holy Paladin", "🛡", 110, 12..20, "Carries a shield of faith. Heals every 3 turns.") { healEvery = 3; healAmt = 15 },
                VoidHero.of("Shadow Archer", "🏹", 75, 15..24, "Fires from a distance. Precise. Deadly.")),
            listOf(VoidHero.of("Iron Warrior", "⚔️", 120, 14..20, "Veteran fighter. Has survived worse. Almost.") { enrageBelow = 50 },
                VoidHero.of("Battle Mage", "🔮", 90, 18..28, "Channels ancient fire. Burns bright."),
                VoidHero.of("War Scout", "🗡️", 80, 12..20, "Fast. Strikes before you can react.") { canCrit = true }),
            listOf(VoidHero.of("Elite Crusader", "✨", 160, 16..26, "The chosen of a forgotten god.") { isElite = true; enrageBelow = 50 },
                VoidHero.of("War Cleric", "⛪", 110, 13..20, "Heals allies. Destroy it first.") { healEvery = 3; healAmt = 18 },
                VoidHero.of("Rogue Assassin", "🗡️", 95, 18..30, "Crits for massive damage.") { canCrit = true }),
            listOf(VoidHero.of("The Last Hero", "👑", 250, 18..28, "They said one would come who could end the Void. This is that one.") {
                    isLegendary = true; enrageBelow = 33; healEvery = 5; healAmt = 25 },
                VoidHero.of("Ancient Paladin", "🌟", 160, 14..22, "Has fought darkness for forty years.") { isElite = true; healEvery = 4; healAmt = 20 },
                VoidHero.of("Void Hunter", "🎯", 130, 16..26, "Trained specifically to kill entities like you.") { isElite = true; canCrit = true; voidBane = true },
                VoidHero.of("Lorekeeper Mage", "📚", 120, 18..30, "Knows your weaknesses. Exploits them.") { isElite = true }),
        )

        /** The victory prize, given straight away (no codes, as on Apple devices). */
        fun victoryPrize(dice: Dice): Prize = Prize.entries[dice.roll(0..Prize.entries.size - 1)]
    }
}

/**
 * Rewards that the web version gave out as codes (Void Mode's VOID codes and
 * the yearly birthday codes), given directly instead.
 */
object RewardCodes {
    val goldenSword: Item get() = Item(id = "golden-sword", name = "The Golden Sword", icon = "🗡️", type = "weapon",
        desc = "Forged on the first birthday of Dungeon Descent. Exists in only one copy per player.",
        atkBase = listOf(15, 25), level = 5, weaponType = "sword", isEquippable = true,
        extra = mapOf("birthdayExclusive" to JsonPrimitive(true)))

    /** Gold and Mystery Coins for the caller to add; the golden sword to keep. */
    data class Outcome(val ok: Boolean, val message: String, var gold: Int = 0, var coins: Int = 0, var sword: Boolean = false)

    /**
     * The birthday package, once a year: 1,500 gold (the web version's 500 plus
     * its code's 1,000), The Golden Sword and 15% off at the Blacksmith.
     */
    fun birthday(year: Int, store: GameStore): Outcome {
        val key = "dd_birthday_claimed_$year"; val codeKey = "dd_redeemed_DDBD${year % 100}"
        if (store.getItem(codeKey) != null) return Outcome(false, "Already claimed this year. Come back next birthday.")
        // Claimed the 500 gold before codes were taken out: the rest is still owed.
        val gold = if (store.getItem(key) == null) 1500 else 1000
        store.setItem(key, "true")
        store.setItem(codeKey, "true")
        store.setItem("dd_blacksmith_discount", """{"pct":0.15,"source":"Birthday $year"}""")
        return Outcome(true, "🎂 Birthday reward claimed! +$gold gold · The Golden Sword · 15% Blacksmith discount!", gold = gold, sword = true)
    }

    /** Applies a prize to the store; returns gold and coins for the caller. */
    fun give(prize: VoidMode.Prize, store: GameStore, now: Long = System.currentTimeMillis()): Outcome {
        val out = Outcome(true, "You received: ${prize.label}.")
        when (prize) {
            VoidMode.Prize.gold500 -> out.gold = 500
            VoidMode.Prize.gold250 -> out.gold = 250
            VoidMode.Prize.gold750 -> out.gold = 750
            VoidMode.Prize.coins5 -> out.coins = 5
            VoidMode.Prize.coins10 -> out.coins = 10
            VoidMode.Prize.discount10 ->
                store.setItem("dd_blacksmith_discount", """{"pct":0.1,"expires":${now + 3_600_000},"source":"Void Mode"}""")
            VoidMode.Prize.xpBoost -> {
                // Doubles XP for the next run like the seasonal XP boosts.
                val n = Events.nextRun(store)
                n.xpMult = maxOf(n.xpMult, 2.0)
                n.xpFloors = maxOf(n.xpFloors, 10)
                Events.saveNextRun(n, store)
            }
        }
        return out
    }
}
