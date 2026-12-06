package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

enum class PlayerAction { attack, heavy, defend, flee }

/**
 * What happened in one combat turn. [log] lines are worded like the web
 * version's combat log; [announcement] is the short line for TalkBack.
 */
data class TurnResult(
    var playerDamage: Int = 0,
    var crit: Boolean = false,
    var missed: Boolean = false,
    var fled: Boolean = false,
    /** null when the enemy didn't get to attack. */
    var enemyDamage: Int? = null,
    var enemyDied: Boolean = false,
    var playerDied: Boolean = false,
    /** Set when a boss moved to a new phase this turn (it skips its counter). */
    var bossPhaseMessage: String? = null,
    /** False when a skill couldn't be used (not enough SP …); nothing happened. */
    var acted: Boolean = true,
    /** A cowardly enemy ran away, dropping this much gold. */
    var enemyFled: Boolean = false,
    var goldGained: Int = 0,
    /** 12.4: Rubies from this turn's kill (the app adds them to the wallet). */
    var rubiesGained: Int = 0,
    /** The enemy this turn killed (the target), and any ambusher that fell to reflected damage on its own turn. */
    var defeated: Enemy? = null,
    var alsoDefeated: MutableList<Enemy> = mutableListOf(),
    /** The target fell but the rest of the ambush fights on. */
    var ambushContinues: Boolean = false,
    var log: MutableList<String> = mutableListOf(),
    var announcement: String? = null,
    /** 12.3: achievements earned this turn (Sky Ruins), by id. */
    var achievements: MutableList<String> = mutableListOf(),
)

/** The fight loop from doFight() and useSkill(): your action, then the enemy's turn (Combat.swift). */
object Combat {
    /**
     * The most of your max HP one enemy hit can take (12.4.1), by difficulty:
     * 35% on Wanderer up to 60% on Impossible.
     */
    const val maxHitShare = 0.35
    const val impossibleHitShare = 0.60
    fun maxHitShare(difficulty: Difficulty): Double = when (difficulty) {
        Difficulty.IRONBLOOD -> 0.40
        Difficulty.CONDEMNED -> 0.45
        Difficulty.FORSAKEN -> 0.50
        Difficulty.NIGHTMARE, Difficulty.INSANE -> 0.55
        Difficulty.IMPOSSIBLE -> impossibleHitShare
        else -> maxHitShare
    }
    fun maxHitShare(run: Run) = maxHitShare(run.difficulty)

    data class Options(
        /** Accessibility setting "class traits" (on by default in the web version). */
        val classTraits: Boolean = true,
    )

    /** Starts a fight. Returns log lines from combat-start effects. */
    fun begin(run: Run, enemy: Enemy): List<String> {
        // 12.2: enemies grow with a weapon upgraded past level 10.
        val e = BossPower.scaled(WeaponGrowth.scaled(enemy, run), run).copy()
        run.enemy = e
        run.foes = emptyList()
        run.inCombat = true
        run.defending = false
        run.fight = FightEffects()
        run.fight.huntersMarkReady = run.has("cu-hunters-mark")
        run.fight.phantomCrit = RunModifiers.firstStrikeCrit(run)
        if (e.isBoss) run.bossPhase = 1
        val log = mutableListOf<String>()
        if (TimeDescender.isDescender(e) && !TimeDescender.isClock(e)) {
            run.timeDescenderMet = true
            log.add("⏳ Time fractures. The Time Descender emerges, unbound by the dungeon's usual rules.")
        }
        if (Medusa.isMedusa(e)) {
            run.medusa.met = true
            run.devMedusa = false
            log.add("A rare figure steps from the shadows of the Hollow. Medusa. Her eyes are closed. For now. Her gaze can petrify you.")
        }
        if (Medusa.walksWithYou(run)) {
            run.fight.medusaGuard = true
            log.add("🐍 Medusa stands beside you. Serpent Guard — she will absorb one attack this fight.")
        }
        Sanity.begin(run, e, log)
        NewFoes.begin(run, log)
        Alchemy.combatStart(run, log)
        Spirits.combatStart(run, log)
        ShadowWorld.combatStart(run, log)
        SkyRuins.combatStart(run, log)
        HollowAbyssal.combatStart(run, log)
        Spells.combatStart(run, log)
        ClassTraits.combatStart(run, log)
        Festival.combatStart(run, log)
        return log
    }

    /** The New Game+ count for enemy scaling, or null outside New Game+. */
    fun ngCount(run: Run): Int? {
        if (!run.ngPlus) return null
        val n = run.ngPlusCount ?: 1
        return if (n == 0) 1 else n
    }

    private fun scale(e: Enemy, m: Double) {
        e.hp = jsRound(e.hp * m)
        e.maxHp = e.hp
        val lo = jsRound(e.atk.first * m); val hi = jsRound(e.atk.last * m)
        e.atk = lo..maxOf(lo, hi)
    }

    /** The Void Curse (a Void Reaper left standing): 50% more HP and attack. */
    internal fun cursed(e: Enemy) = scale(e, 1.5)

    /** A special enemy that takes the room: the Void Curse and the run's challenges shape it. */
    private fun special(e: Enemy, run: Run): Enemy {
        if (run.worldCurse) cursed(e)
        Challenges.shape(e, run)
        return e
    }

    /** Picks and scales the next normal enemy for the current floor. */
    fun nextEnemy(run: Run, dice: Dice): Enemy {
        val tables = Bestiary.enemies(run.dungeon, run.difficulty)
        // 15% elite chance from floor 4 (enterRoom).
        val elite = run.floor >= 4 && tables.elites.isNotEmpty() &&
            dice.chance(if (run.difficulty == Difficulty.IMPOSSIBLE) 0.30 else 0.15)
        val pool = if (elite) tables.elites else tables.pool(run.floor)
        if (!elite) {
            // 12.1: Insane Mode's own enemies.
            Sanity.encounter(run, dice)?.let { return it }
            EndlessExclusive.encounter(run, dice)?.let { return it }
            NewFoes.encounter(run, dice)?.let { return it }
            TimeDescender.encounter(run, dice)?.let { return special(it, run) }
            Medusa.encounter(run, dice)?.let { return special(it, run) }
            WhisperingForest.shade(run, dice)?.let { return special(it, run) }
            Corruption.hunter(run, dice)?.let { return special(it, run) }
            DailyChallenge.nightmareEnemy(run, dice)?.let { return special(it, run) }
            if (run.communityDungeon == null) {
                CommunityEnemies.spawn(run, dice)?.let { Legacy.shape(it, run); Prestige.shape(it, run); return it }
            }
            Events.seasonalEnemy(run, dice)?.let { Challenges.shape(it, run); return it }
        }
        val t = pool[dice.roll(0..pool.size - 1)]
        val e = Enemy.spawn(t, run.floor, run.level, ngCount(run), run.difficulty == Difficulty.ENDLESS)
        // The event's enemy strength scales normal enemies too.
        if (!elite) Events.bonuses(run.event)?.enemyMult?.let { if (it != 1.0) scale(e, it) }
        // The Hollow's Full Moon: 20% stronger.
        run.weather?.enemyMult?.let { if (it != 1.0) scale(e, it) }
        if (!elite) DailyChallenge.shape(e, run)
        if (!elite) CommunityDungeons.dress(e, run, dice)
        // 12.1: The Nameless hides its name until you land a hit.
        if (e.flag("hiddenName") && e.mechanics["trueName"] == null) {
            e.setMechanic("trueName", JsonPrimitive(e.name))
            e.name = "Something Without a Name"
        }
        SecretCodes.shape(e, dice)
        if (run.worldCurse) cursed(e)
        Challenges.shape(e, run)
        Legacy.shape(e, run); Prestige.shape(e, run)
        return HollowAbyssal.prepare(e, run)
    }

    /**
     * Floor 10's Elite Guardian before the boss (startEliteGauntlet): a tier 3
     * enemy of the dungeon with 50% more HP and 30% more attack.
     */
    fun eliteGuardian(run: Run, dice: Dice): Enemy {
        val pool = Bestiary.enemies(run.dungeon, run.difficulty).t3
        val t = pool[dice.roll(0..pool.size - 1)]
        val ng = if (run.ngPlus) 1.20 else 1.0
        val diff = when (run.difficulty) {
            Difficulty.NIGHTMARE -> 1.5
            Difficulty.FORSAKEN -> 1.3
            Difficulty.CONDEMNED -> 1.15
            else -> 1.0
        }
        val hp = jsRound(t.hp * 1.5 * ng * diff)
        val lo = jsRound(t.atk.first * 1.3 * ng); val hi = jsRound(t.atk.last * 1.3 * ng)
        val e = Enemy(name = t.name, icon = t.icon, hp = hp, maxHp = hp, atk = lo..maxOf(lo, hi), gold = t.gold)
        e.isElite = true
        e.setMechanic("guardian", JsonPrimitive(true))
        Challenges.shape(e, run)
        Legacy.shape(e, run); Prestige.shape(e, run)
        return e
    }

    /** Picks and scales the boss for the run's dungeon. */
    fun nextBoss(run: Run, dice: Dice): Enemy {
        var pool = Bestiary.enemies(run.dungeon, run.difficulty).bosses
        // The Shadow World's floor 10 is The Echo; The Shapeshifter comes after it.
        if (run.dungeon == ShadowWorld.name) {
            val echoes = pool.filter { it.mechanics["isEcho"] == JsonPrimitive(true) }
            if (echoes.isNotEmpty()) pool = echoes
        }
        val t = pool[dice.roll(0..pool.size - 1)]
        val b = Enemy.spawnBoss(t, run.level, run.atk.last, ngCount(run))
        CommunityDungeons.dressBoss(b, run)
        // The web version's secret boss: 2% of the time the Grand Overseer comes for the audit instead.
        if (run.dddiDefeated != true && run.communityDungeon == null && run.dungeon != ShadowWorld.name &&
            run.dungeon != SkyRuins.name && dice.chance(0.02)) DDDI.dress(b)
        if (run.worldCurse) cursed(b)
        Challenges.shape(b, run)
        Legacy.shape(b, run)
        return b
    }

    /** Your attack roll for this turn: class range plus every bonus. */
    internal fun attackRoll(run: Run, dice: Dice): Int {
        var a = dice.roll(run.atk) + run.totalAtkBonus
        run.weather?.let { w -> if (w.playerAtkMult != 1.0) a = jsRound(a * w.playerAtkMult) }
        val am = RunModifiers.attackMult(run)
        if (am != 1.0) a = jsRound(a * am)
        // Blood Moon and the Liberty Shop's Sparkler.
        Events.bonuses(run.event)?.let { if (it.atkBoost > 0) a = jsRound(a * (1 + it.atkBoost)) }
        if (run.sparkler) a = jsRound(a * 1.30)
        val dc = DailyChallenge.attackMult(run)
        if (dc != 1.0) a = jsRound(a * dc)
        // 12.2: prestige stars on the whole hit, weapon and all.
        return Prestige.hit(run, a)
    }

    /** Bonuses that apply to every hit you land: vulnerability and masteries. */
    internal fun scaleDamage(run: Run, dmg: Int, skill: Boolean = false): Int {
        if (dmg <= 0) return 0
        var m = 1 + run.allDamageBonus
        if (skill) m += run.skillDamageBonus + Subclasses.skillDamageBonus(run) + ClassTraits.skillDamageBonus(run)
        if (run.fight.vulnerableTurns > 0) m += run.fight.vulnerable
        return jsRound(dmg * m)
    }

    private fun died(run: Run, r: TurnResult): TurnResult {
        r.playerDied = true
        run.inCombat = false
        r.announcement = r.log.lastOrNull()
        return r
    }

    /** One full turn: the player's action, then the enemy's turn if it survived. */
    fun takeTurn(run: Run, action: PlayerAction, dice: Dice, options: Options = Options(),
                 nowSeconds: Double = System.currentTimeMillis() / 1000.0): TurnResult {
        if (!run.inCombat || run.enemy == null) return TurnResult()
        val r = TurnResult()
        Spells.tick(run, r.log)
        if (Spells.realityLost(run, nowSeconds)) {
            run.hp = 0
            run.inCombat = false
            r.log.add("🌀 Time is up. You cease to exist.")
            r.playerDied = true
            r.announcement = r.log.last()
            return r
        }

        // The Sky Ruins: poison, the garden, regrowth, and turns lost to vines and wind.
        if (SkyRuins.turnStart(run, action == PlayerAction.attack || action == PlayerAction.heavy, r.log)) {
            if (run.isDead) return died(run, r)
            return finishTurn(run, r, false, dice, options)
        }
        if (run.isDead) return died(run, r)

        var baseAtk = attackRoll(run, dice)
        run.defending = false
        HollowAbyssal.playerTurnStart(run)
        // Coin Shop upgrades (doFight)
        if (run.has("cu-berserker-mark") && run.hp <= run.maxHp * 0.5) baseAtk += 3
        if (run.fight.huntersMarkReady) {
            baseAtk = jsRound(baseAtk * 1.5)
            run.fight.huntersMarkReady = false
            r.log.add("🏹 Hunter's Mark — critical first strike!")
        } else if (run.shadowNotes) {
            baseAtk = jsRound(baseAtk * 1.5)
            run.shadowNotes = false
            r.log.add("📝 Your notes were right. Critical hit!")
        }
        if (run.has("cu-night-blessing") && CoinShop.isNightNow()) baseAtk += 5
        baseAtk = Subclasses.attackBonus(run, baseAtk, dice, r.log)
        baseAtk = ShadowWorld.attackRoll(run, baseAtk, r.log)
        baseAtk = ShapeshifterMask.attackRoll(run, baseAtk, r.log)
        baseAtk = BossRelics.attackRoll(run, baseAtk)
        // The Shadow World's Echo Bone: +25% against the Echoes and the Shapeshifter.
        run.enemy?.let { e ->
            if ((e.name.contains("Echo") || e.name.contains("Shapeshifter")) &&
                run.inventory.any { it.name == "Echo Bone" || it.extra["shadowItem"] == JsonPrimitive("echoBone") }) {
                baseAtk = jsRound(baseAtk * 1.25)
                r.log.add("🦴 Echo Bone — +25% damage vs ${e.name}!")
            }
        }
        val attacking = action == PlayerAction.attack || action == PlayerAction.heavy
        if (attacking) baseAtk = Alchemy.rage(run, baseAtk, r.log)
        if (action != PlayerAction.flee && !run.frozen) {
            val a = HollowAbyssal.attackRoll(run, baseAtk, dice, r.log)
            if (a == null) {
                if (action == PlayerAction.defend) run.defending = true
                return finishTurn(run, r, false, dice, options)
            }
            baseAtk = a
        }

        if (run.frozen) {
            run.frozen = false
            r.log.add("You are frozen and cannot act this turn!")
        } else when (action) {
            PlayerAction.attack -> {
                // Rolled first, like `Math.random() < p || markedKill` in the web version.
                // The Unlucky One: your luck is zero.
                val unlucky = run.enemy?.flag("unlucky") == true
                val rolledCrit = dice.chance(0.10 + run.critBonus + CustomSpirits.crit(run) + (if (run.weaponEffect == "keen") 0.05 else 0.0) + WeaponForge.critBonus(run)) && !unlucky
                val firstBlood = ClassTraits.firstBloodCrit(run)
                val firstStrike = Subclasses.firstStrikeCrit(run) || firstBlood
                val phantom = run.fight.phantomCrit
                run.fight.phantomCrit = false
                r.crit = rolledCrit || run.markedKill || firstStrike || phantom
                if (run.markedKill) {
                    run.markedKill = false
                    r.log.add("Marked Kill activates — guaranteed critical!")
                }
                var dmg = if (r.crit) jsRound(baseAtk * Subclasses.critMultiplier(run)) else baseAtk
                dmg = Subclasses.afterRoll(run, dmg, r.log)
                dmg = empowered(run, dmg)
                dmg = gearDamage(run, dmg, r.log)
                r.playerDamage = ClassTraits.attack(run, Races.attack(run, scaleDamage(run, dmg), dice, r.log), dice, r.log)
                r.playerDamage = Mountainbreaker.onHit(run, r.playerDamage, r.log)
                r.playerDamage = typed(run, r.playerDamage, dice, r.log)
                r.log.add(if (r.crit) "CRITICAL HIT! You strike for ${r.playerDamage}${attackWord(run)} damage!"
                    else "You attack for ${r.playerDamage}${attackWord(run)} damage.")
            }
            PlayerAction.heavy -> {
                if (run.weaponEffect != "weighted" && !Subclasses.has(run, "hawkeye") && run.fight.bloodOath == 0 && dice.chance(0.30)) {
                    r.missed = true
                    r.log.add("Your heavy strike misses! The enemy sidesteps.")
                } else {
                    var dmg = empowered(run, jsRound(baseAtk * 1.7))
                    val e = run.enemy
                    if (e != null && Subclasses.has(run, "crusader") && e.name in Bestiary.undeadNames) dmg = jsRound(dmg * 1.5)
                    dmg = gearDamage(run, dmg, r.log)
                    r.playerDamage = ClassTraits.attack(run, Races.attack(run, scaleDamage(run, dmg), dice, r.log), dice, r.log)
                    r.playerDamage = Mountainbreaker.onHit(run, r.playerDamage, r.log)
                    r.playerDamage = typed(run, r.playerDamage, dice, r.log)
                    r.log.add("Heavy strike lands for ${r.playerDamage}${attackWord(run)} damage!")
                }
            }
            PlayerAction.defend -> {
                run.defending = true
                r.playerDamage = scaleDamage(run, jsRound(baseAtk * 0.5))
                r.log.add("You defend, dealing ${r.playerDamage} and bracing for the counter.")
            }
            PlayerAction.flee -> {
                val blocked = HollowAbyssal.blocksFlee(run)
                if (!ClassTraits.canFlee(run)) {
                    r.log.add("No Retreat — Berserkers cannot flee.")
                    r.announcement = "No Retreat. Berserkers do not run."
                    r.acted = false
                    return r
                } else if (blocked != null) {
                    r.log.add(blocked)
                } else {
                    val guaranteed = run.swiftTurns > 0 || run.runeSpeed
                    if (run.swiftTurns > 0) run.swiftTurns -= 1
                    val chance = if (guaranteed) 1.0 else (if (run.hasFleeRing) 0.75 else 0.45) + run.fleeBonus + CustomSpirits.flee(run) +
                        (if (run.armorEffect == "light-step") 0.10 else 0.0)
                    if (dice.chance(chance)) {
                        r.fled = true
                        run.inCombat = false
                        run.enemy = null
                        run.foes = emptyList()
                        r.log.add(if (guaranteed) "💨 Swift as a ghost — you vanish before they can react."
                            else "You slip into the shadows. The enemy's howl fades behind you.")
                        r.announcement = "You successfully fled!"
                        return r
                    }
                    r.log.add("You attempt to flee — but there is nowhere to go.")
                }
            }
        }

        if (attacking && r.playerDamage > 0) {
            r.playerDamage = Spells.shapeAttack(run, r.playerDamage, action == PlayerAction.heavy, r.log)
            if (r.playerDamage > 0) run.fight.lastAttack = r.playerDamage
        }
        // Weapon wear (degradeWeapon): worn-out blades hit softer.
        if (attacking && r.playerDamage > 0) {
            val m = Blacksmith.damageMultiplier(run)
            if (m != 1.0) r.playerDamage = jsRound(r.playerDamage * m)
            Blacksmith.degrade(run, if (action == PlayerAction.heavy) 2 else 1, r.log)
        }
        // Thunderfist
        if (action == PlayerAction.attack && r.playerDamage > 0) {
            val p = run.equippedWeapon?.extra?.get("stunChance").asNumber()
            val e = run.enemy
            if (p != null && e != null && dice.chance(p)) {
                e.stunTurns = maxOf(e.stunTurns, 1)
                r.log.add("⚡ Thunderfist stuns ${e.name}! They skip their next attack.")
            }
        }
        r.playerDamage = EnemyAbilities.onPlayerHit(run, r.playerDamage, true, dice, r.log)
        r.playerDamage = ShadowWorld.onHit(run, r.playerDamage, true, action == PlayerAction.heavy, r.log)
        if (attacking) r.playerDamage = Enchantments.beforeHit(run, r.playerDamage, dice, r.log)
        dealDamage(run, r.playerDamage, r.log)
        Alchemy.corrupt(run, r.log)
        if (attacking) {
            Alchemy.leech(run, r.playerDamage, r.log)
            Enchantments.afterHit(run, r.playerDamage, dice, r.log)
            afterGearHit(run, r.playerDamage, dice, r.log)
            Subclasses.onHit(run, r.playerDamage, dice, r.log)
        }
        if (action == PlayerAction.attack) Spirits.attack(run, baseAtk, dice, r.log)
        if (attacking) BossRelics.afterAttack(run, dice, r.log)
        minionAttack(run, dice, r.log)
        ClassTraits.allyAttack(run, dice, r.log)
        Subclasses.companionAttack(run, dice, r.log)
        return finishTurn(run, r, false, dice, options)
    }

    /** Weapon and armor rarity effects on your attacks. */
    internal fun gearDamage(run: Run, dmg: Int, log: MutableList<String>): Int {
        val e = run.enemy ?: return dmg
        var d = dmg.toDouble()
        val firstHit = !run.fight.firstHitDone
        run.fight.firstHitDone = true
        when (run.weaponEffect) {
            "swift" -> if (firstHit) { d *= 1.20; log.add("⚔ Swift blade strikes first — +20% opening damage!") }
            "cursed" -> d *= 1.40
            "apocalypse" -> d *= 1.60
            "godslayer" -> if (e.isBoss) d *= 2
            "executioner" -> if (e.hp.toDouble() / maxOf(1, e.maxHp) < 0.25) {
                d *= 1.50
                log.add("💀 Executioner strikes the weakened foe — +50% damage!")
            }
        }
        if (run.armorEffect == "aegis") d *= 0.80
        return WeaponForge.damage(run, jsRound(d), log)
    }

    /** Effects that follow a landed hit: second strikes, stuns and healing. */
    internal fun afterGearHit(run: Run, dmg: Int, dice: Dice, log: MutableList<String>) {
        WeaponForge.afterHit(run, dmg, dice, log)
        val e = run.enemy ?: return
        if (dmg <= 0 || e.isDead) return
        // 12.1 (the web version's hiddenName and splitsAt50):
        val real = e.mechanics["trueName"].asString()
        if (real != null && e.name != real) {
            e.name = real
            log.add("❓ Its true name is revealed: $real!")
        }
        if (e.flag("splitsAt50") && !e.flag("hasSplit") && e.hp <= e.maxHp / 2) {
            e.setMechanic("hasSplit", JsonPrimitive(true))
            val half = maxOf(1, e.hp / 2)
            e.hp = half
            e.maxHp = half
            val frag = Enemy(name = e.name + " (Fragment)", icon = e.icon, hp = half, maxHp = half, atk = e.atk, gold = 0..0)
            frag.setMechanic("hasSplit", JsonPrimitive(true))
            run.foes = run.foes + frag
            log.add("⚡ ${e.name} SPLITS at half HP! A fragment emerges with $half HP.")
        }
        when (run.weaponEffect) {
            "serrated" -> if (dice.chance(0.15)) {
                e.hp = maxOf(0, e.hp - dmg)
                log.add("🗡 Serrated edge — you strike twice for another $dmg!")
            }
            "thundering" -> if (dice.chance(0.25)) {
                e.stunTurns = maxOf(e.stunTurns, 1)
                log.add("⚡ Thunder rolls — ${e.name} is stunned!")
            }
            "vampiric" -> run.hp = minOf(run.maxHp, run.hp + 3)
            "lifesteal" -> {
                val h = jsRound(dmg * 0.15)
                run.hp = minOf(run.maxHp, run.hp + h)
                if (h > 0) log.add("Lifesteal heals $h HP.")
            }
        }
    }

    /** Applies empowered-attack bonuses (Sacred Blade, War Ballad …) to a basic attack. */
    internal fun empowered(run: Run, dmg: Int): Int {
        if (run.fight.empowerCount <= 0) return dmg
        run.fight.empowerCount -= 1
        return jsRound(dmg * run.fight.empower)
    }

    /**
     * minionCombatAttack: your minion strikes after you each round, for
     * its attack plus 0–3; an elite one has a 10% chance to hit double.
     */
    internal fun minionAttack(run: Run, dice: Dice, log: MutableList<String>) {
        val m = run.minion ?: return
        val e = run.enemy ?: return
        if (e.isDead) return
        var dmg = m.atk + dice.roll(0..3)
        if (m.tier == "elite" && dice.chance(0.10)) {
            dmg *= 2
            log.add("⭐ ${m.name} lands a devastating critical for $dmg damage!")
        } else {
            log.add("👾 ${m.name} attacks for $dmg damage!")
        }
        e.hp = maxOf(0, e.hp - dmg)
        // 12.1: Starlight the Unicorn's horn heals you as it fights.
        if (MagicChamber.isUnicorn(m) && run.hp > 0 && run.hp < run.maxHp) {
            run.hp = minOf(run.maxHp, run.hp + MagicChamber.heal)
            log.add("🦄 Starlight's horn glows. You heal ${MagicChamber.heal} HP.")
        }
    }

    /** 12.4: the type of your basic and heavy attacks (Physical, unless the weapon's enchantment changes it). */
    fun attackType(run: Run): DamageType = Enchantments.attackType(run)
    internal fun attackWord(run: Run): String {
        val t = attackType(run)
        return if (t == DamageType.physical) "" else " ${t.name}"
    }
    /** Your attack after the enemy's weakness or resistance. */
    internal fun typed(run: Run, dmg: Int, dice: Dice, log: MutableList<String>): Int {
        val e = run.enemy ?: return dmg
        if (dmg <= 0) return dmg
        return DamageTypes.apply(dmg, attackType(run), e, run, dice = dice, log = log)
    }

    /** Damage to the enemy, plus healing from Holy Crusade. */
    internal fun dealDamage(run: Run, dmg0: Int, log: MutableList<String>) {
        val dmg = SkyRuins.onDamage(run, dmg0, log)
        val e = run.enemy ?: return
        if (dmg <= 0) return
        e.hp = maxOf(0, e.hp - dmg)
        if (run.fight.crusadeTurns > 0 && run.fight.crusadeHeal > 0) {
            run.hp = minOf(run.maxHp, run.hp + run.fight.crusadeHeal)
            log.add("Holy Crusade heals ${run.fight.crusadeHeal} HP.")
        }
    }

    /** The target fell, unless it refuses to stay dead. */
    private fun onDeath(run: Run, r: TurnResult, dice: Dice, options: Options): TurnResult {
        ShadowWorld.refusesDeath(run)?.let { lines ->
            r.log += lines
            r.announcement = lines.joinToString(" ")
            return r
        }
        (resurrects(run) ?: HollowAbyssal.rises(run))?.let { line ->
            r.log.add(line)
            r.announcement = line
            return r
        }
        return afterKill(run, skyKill(run, killed(run, r), dice), dice, options)
    }

    /** After your action: check for a kill, a boss phase change, then the enemy's turn. */
    internal fun finishTurn(run: Run, r: TurnResult, skipEnemy: Boolean, dice: Dice, options: Options): TurnResult {
        val e = run.enemy ?: return r
        if (e.isDead) return onDeath(run, r, dice, options)
        checkBossPhase(run)?.let { msg ->
            r.bossPhaseMessage = msg
            r.log.add(msg)
            r.announcement = msg
            return r
        }
        if (skipEnemy) {
            r.announcement = r.log.lastOrNull()
            return r
        }
        if (run.foes.isEmpty()) {
            val g = EnemyAbilities.cowardFlees(run, dice, r.log)
            if (g != null) {
                r.enemyFled = true
                r.goldGained = g
                run.kills += 1
                run.inCombat = false
                run.enemy = null
                r.announcement = r.log.lastOrNull()
                return r
            }
        }
        if (Alchemy.timeStopped(run, r.log)) {
            tickEffects(run, r.log)
            r.announcement = r.log.lastOrNull()
            return r
        }
        val taken = enemiesTurn(run, r, dice, options)
        r.log += Sanity.hit(run, taken)
        if (run.enemy?.isDead == true) return onDeath(run, r, dice, options)
        r.enemyDamage = taken
        tickEffects(run, r.log)
        r.announcement = if (taken > 0) "${e.name} dealt $taken damage. Your HP: ${run.hp} of ${run.maxHp}."
            else "Your HP: ${run.hp} of ${run.maxHp}."
        // 12.1: The Liar and The Silent One change what you hear (never your HP).
        NewFoes.announcement(e, run, taken, r.playerDamage, r.log, dice)?.let { r.announcement = it }
        if (run.isDead) {
            r.playerDied = true
            run.inCombat = false
        }
        return r
    }

    /** Bomb Thrower: once per floor, 60 damage that ignores everything. It takes your turn. */
    fun throwBomb(run: Run, dice: Dice, options: Options = Options()): TurnResult {
        val r = TurnResult()
        val e = run.enemy
        if (!Subclasses.canBomb(run) || e == null) { r.acted = false; return r }
        run.bombReady = false
        e.hp = maxOf(0, e.hp - 60)
        r.playerDamage = 60
        r.log.add("💣 You throw a bomb! It explodes for 60 damage!")
        return finishTurn(run, r, false, dice, options)
    }

    // Ambushes (MULTI-ENEMY COMBAT SYSTEM)

    /**
     * spawnAmbush: two enemies from floor 3, three from floor 7, from the
     * floor's pool. (The Shadow World raises echoes instead.)
     */
    fun ambushers(run: Run, dice: Dice): List<Enemy> {
        if (run.dungeon == ShadowWorld.name && run.shadowKilled.size >= 2) {
            val count = minOf(run.shadowKilled.size, if (run.floor >= 7) 3 else 2)
            val pool = run.shadowKilled.toMutableList()
            val out = mutableListOf<Enemy>()
            while (out.size < count && pool.isNotEmpty()) {
                val e = pool.removeAt(dice.roll(0..pool.size - 1)).copy()
                e.name = "Echo of " + e.name
                e.maxHp = maxOf(1, jsRound(e.maxHp * 0.75))
                e.hp = e.maxHp
                e.turnsTaken = 0
                e.hitsTaken = 0
                e.setMechanic("corruptOnHit", JsonPrimitive(1.0))
                out.add(e)
            }
            return out
        }
        val count = if (run.floor >= 7) 3 else 2
        val pool = Bestiary.enemies(run.dungeon, run.difficulty).pool(run.floor)
        if (pool.isEmpty()) return emptyList()
        // Ambushers come at their base strength (no floor or level scaling), as in the web version.
        return List(count) { Enemy.spawn(pool[dice.roll(0..pool.size - 1)], 1, 1) }
    }

    /** startMultiCombat: the first enemy is your target; the rest wait their turn. */
    fun beginAmbush(run: Run, enemies: List<Enemy>): List<String> {
        val first = enemies.firstOrNull() ?: return emptyList()
        val log = begin(run, first).toMutableList()
        run.foes = enemies.drop(1).map { WeaponGrowth.scaled(it, run).copy() }
        log.add(0, "⚡ AMBUSH! ${enemies.size} enemies attack at once: " + enemies.joinToString(", ") { it.name } + "!")
        return log
    }

    /** Points your next action at another enemy of the ambush. */
    fun retarget(run: Run, index: Int) {
        val current = run.enemy ?: return
        if (index !in run.foes.indices) return
        val foes = run.foes.toMutableList()
        run.enemy = foes[index]
        foes[index] = current
        run.foes = foes
    }

    /**
     * Every enemy still standing takes its turn: your target, then the rest.
     * An ambusher that dies on its own turn (thorns, reflection) falls.
     */
    internal fun enemiesTurn(run: Run, r: TurnResult, dice: Dice, options: Options): Int {
        var total = enemyTurn(run, dice, options, r.log)
        var i = 0
        while (i < run.foes.size && !run.isDead) {
            val target = run.enemy
            run.enemy = run.foes[i]
            total += enemyTurn(run, dice, options, r.log)
            val foe = run.enemy
            run.enemy = target
            val foes = run.foes.toMutableList()
            if (foe != null && !foe.isDead) {
                foes[i] = foe
                i += 1
            } else {
                foes.removeAt(i)
                if (foe != null) {
                    run.kills += 1
                    r.alsoDefeated.add(foe)
                    r.log.add("☠ ${foe.name} falls!")
                }
            }
            run.foes = foes
        }
        return total
    }

    /** After the target dies in an ambush, the next enemy steps up and the rest take their turns. */
    internal fun afterKill(run: Run, r: TurnResult, dice: Dice, options: Options): TurnResult {
        if (run.foes.isEmpty() || run.isDead) return r
        r.ambushContinues = true
        run.enemy = run.foes.first()
        run.foes = run.foes.drop(1)
        run.inCombat = true
        val taken = enemiesTurn(run, r, dice, options)
        r.log += Sanity.hit(run, taken)
        r.enemyDamage = taken
        tickEffects(run, r.log)
        val left = 1 + run.foes.size
        r.announcement = "${r.defeated?.name ?: "The enemy"} defeated! $left ${if (left == 1) "enemy remains" else "enemies remain"}. " +
            (if (taken > 0) "You take $taken damage. " else "") + "Your HP: ${run.hp} of ${run.maxHp}."
        if (run.isDead) {
            r.playerDied = true
            run.inCombat = false
        }
        return r
    }

    /** checkAbyssalResurrect: the Drowned King rises once at 1 HP. */
    internal fun resurrects(run: Run): String? {
        val e = run.enemy ?: return null
        if (!e.isDead || !e.flag("resurrect") || e.flag("resurrected")) return null
        e.hp = 1
        e.setMechanic("resurrected", JsonPrimitive(true))
        return "👑 ${e.name} RESURRECTS at 1 HP! The undead do not yield easily!"
    }

    /** The Sky Ruins' kill effects (spore bursts, Verdana's seed …). */
    internal fun skyKill(run: Run, r: TurnResult, dice: Dice): TurnResult {
        val e = r.defeated ?: return r
        r.achievements += SkyRuins.onKill(run, e, dice, r.log)
        return r
    }

    internal fun killed(run: Run, r: TurnResult): TurnResult {
        r.enemyDied = true
        if (run.enemy?.isBoss == true && run.foes.any { it.flag("bossMinion") }) {
            run.foes = run.foes.filter { !it.flag("bossMinion") }
            r.log.add("With its master gone, the boss's minion fades into the dark.")
        }
        r.defeated = run.enemy?.copy()
        val e = run.enemy
        if (e != null && run.dungeon == ShadowWorld.name && !e.isBoss && !e.name.startsWith("Echo of")) {
            run.shadowKilled = (run.shadowKilled + e.copy()).takeLast(10)
        }
        run.inCombat = false
        run.kills += 1
        if (run.fight.warlord) {
            run.hp = minOf(run.maxHp, run.hp + 10)
            run.sp = minOf(run.maxSp, run.sp + 3)
            r.log.add("Warlord: +10 HP and +3 SP.")
        }
        if (run.has("cu-blood-pact")) run.hp = minOf(run.maxHp, run.hp + 2)
        if (run.equippedWeapon?.extra?.get("soulDrinker") == JsonPrimitive(true)) {
            run.hp = minOf(run.maxHp, run.hp + 5)
            r.log.add("🩸 Soul Drinker feeds — you heal 5 HP!")
        }
        if (e != null) {
            Subclasses.onKill(run, e, r.log)
            Sanity.onKill(run, e, r.log)
            HolidayFoes.onKill(run, e, r.log)
        }
        Mountainbreaker.onKill(run, r.log)
        if (e != null) {
            Spells.onKill(run, e, SystemDice(), r.log)
            r.rubiesGained += Enchantments.onKill(run, e, SystemDice(), r.log)
        }
        r.announcement = "${run.enemy?.name ?: "The enemy"} defeated."
        return r
    }

    /**
     * Standard three-phase bosses: phase 2 at 66% HP hits 25% harder, the
     * final phase at 33% hits 35% harder. The boss skips its counter on the
     * turn it changes phase (checkBossPhase).
     */
    internal fun checkBossPhase(run: Run): String? {
        ShadowWorld.shapeshifterPhase(run)?.let { return it }
        val e = run.enemy ?: return null
        if (!e.isBoss || e.isDead || e.flag("isShapeshifter")) return null
        fun scale(m: Double) {
            val lo = jsRound(e.atk.first * m); val hi = jsRound(e.atk.last * m)
            e.atk = lo..maxOf(lo, hi)
        }
        var msg: String? = null
        if (run.bossPhase == 1 && e.hp <= e.phase1Hp) {
            run.bossPhase = 2
            scale(1.25)
            msg = "⚡ PHASE TRANSITION — " + (e.phaseMsg2 ?: "The boss enters phase 2 — it grows more powerful!")
        } else if (run.bossPhase == 2 && e.hp <= e.phase2Hp && e.flag("fourPhase")) {
            // The Abyssal Deep's four-phase bosses: phase 4 at 15%.
            run.bossPhase = 3
            scale(1.3)
            msg = "⚡ PHASE 3 — " + (e.phaseMsg3 ?: "Phase 3 — the boss grows desperate!")
        } else if (run.bossPhase == 2 && e.hp <= e.phase2Hp) {
            run.bossPhase = 3
            scale(1.35)
            msg = "⚡ FINAL PHASE — " + (e.phaseMsg3 ?: "Final phase — the boss unleashes everything!")
        } else if (run.bossPhase == 3 && e.flag("fourPhase") && e.hp <= jsRound(e.maxHp * 0.15)) {
            run.bossPhase = 4
            scale(1.5)
            val m4 = e.mechanics["phaseMsg4"].asString() ?: "The abyss awakens. This is the final phase."
            msg = "💀 THE ABYSS AWAKENS — $m4"
            run.fight.rhythmDue = true
        }
        return msg
    }

    /**
     * The enemy's turn: damage over time, then its attack unless it's stunned,
     * dodged or misses. Defense blocks at most 60% of a hit, and every hit
     * does at least 1 damage. Returns the damage you took.
     */
    internal fun enemyTurn(run: Run, dice: Dice, options: Options, log: MutableList<String>): Int {
        run.fight.freeThisTurn = null   // 12.5: free skills work again next turn
        var e = run.enemy ?: return 0

        if (e.dotTurns > 0) {
            e.dotTurns -= 1
            e.hp = maxOf(0, e.hp - e.dotDamage)
            log.add("${e.name} takes ${e.dotDamage} damage over time. (${e.dotTurns} turns left)")
            if (e.isDead) return 0
        }
        if (run.fight.stickyBomb > 0) {
            val boom = run.fight.stickyBomb
            run.fight.stickyBomb = 0
            e.hp = maxOf(0, e.hp - boom)
            log.add("💥 The sticky bomb explodes for $boom damage!")
            if (e.isDead) return 0
        }
        if (run.fight.decayTurns > 0) {
            run.fight.decayTurns -= 1
            val lo = maxOf(1, e.atk.first - run.fight.decay); val hi = maxOf(1, e.atk.last - run.fight.decay)
            e.atk = lo..maxOf(lo, hi)
            log.add("Death and Decay saps ${e.name}'s strength.")
        }
        ShapeshifterMask.enemyTurn(run, log)
        if (run.enemy?.isDead == true) return 0

        if (Spells.beforeEnemy(run, log)) return 0
        e = run.enemy ?: return 0
        if (e.isDead) return 0
        if (e.stunTurns > 0) {
            e.stunTurns -= 1
            log.add("${e.name} cannot act this turn!")
            return 0
        }
        // 12.1: The Distorted drains sanity, not HP.
        if (e.flag("distorted")) {
            Sanity.distortedTurn(run, dice, log)
            return 0
        }
        if (run.fight.dodges > 0) {
            run.fight.dodges -= 1
            log.add("You avoid ${e.name}'s attack completely!")
            return 0
        }
        if (Alchemy.avoids(run, e, dice, log)) return 0
        if (Races.dodges(run, e, dice, log)) return 0
        if (BossRelics.dodges(run, dice, log)) return 0
        if (ClassTraits.avoids(run, e, dice, log)) return 0
        if (run.fight.enemyMiss > 0) {
            val p = run.fight.enemyMiss
            run.fight.enemyMiss = 0.0
            if (dice.chance(p)) {
                log.add("${e.name} misses you!")
                return 0
            }
        }
        if (run.fight.confuseTurns > 0 && dice.chance(run.fight.confuse)) {
            val selfHit = dice.roll(e.currentAtk)
            e.hp = maxOf(0, e.hp - selfHit)
            log.add("${e.name} is lost in a nightmare and strikes itself for $selfHit!")
            return 0
        }
        // 12.4: Unsettled and Maddened enemies.
        // 12.4.1: community enemies made to regenerate heal at the start of their turn.
        CommunityEnemies.regenerate(run)?.let { log.add(it) }
        if (CorruptionDamage.enemyActs(run, dice, log)) return 0

        if (run.armorEffect == "regenerating" && run.hp > 0) {
            run.hp = minOf(run.maxHp, run.hp + 3)
            log.add("💚 Regenerating armor heals 3 HP.")
        }
        val move = EnemyAbilities.beforeAttack(run, dice, log)
        if (move.skipAttack) return 0
        val shadow = ShadowWorld.beforeAttack(run, log)
        if (shadow.skip || run.hp <= 0) return 0
        val deep = HollowAbyssal.beforeAttack(run, dice, log)
        if (deep.skip) return 0
        if (run.armorEffect == "sturdy" && dice.chance(0.05)) {
            log.add("🛡️ Sturdy armor fully blocks the attack!")
            return 0
        }
        val swing = run.enemy?.currentAtk ?: e.currentAtk
        var raw = (if (deep.maxRoll) swing.last else dice.roll(swing)) + EnemyAbilities.secondStrike(e, dice, log)
        raw = jsRound(raw * move.multiplier * shadow.multiplier * deep.multiplier * SkyRuins.attackMultiplier(run)) + move.extra
        raw = maxOf(raw, move.minimum)
        if (Alchemy.gravity(run, log)) raw = 1
        if (run.fight.softenHits > 0) {
            run.fight.softenHits -= 1
            raw = jsRound(raw * run.fight.soften)
        }
        raw = jsRound(raw * run.difficulty.enemyDamageMultiplier)
        run.weather?.let { w -> raw = jsRound(raw * w.enemyAtkMult * w.damageTaken) }
        val rm = RunModifiers.enemyMult(run)
        if (rm != 1.0) raw = jsRound(raw * rm)
        val dcm = DailyChallenge.enemyMult(run)
        if (dcm != 1.0) raw = jsRound(raw * dcm)
        if (run.undeadRes && e.name in Bestiary.undeadNames) raw = jsRound(raw * 0.65)
        val maxBlock = if (move.ignoreDefense || deep.ignoreDefense) 0 else kotlin.math.floor(raw * 0.60).toInt()
        val defVal = run.totalDef + ClassTraits.defense(run) + (if (run.defending) 4 else 0)
        val blocked = minOf(defVal, maxBlock)
        var taken = maxOf(1, raw - blocked)
        if (run.has("cu-ember-ward")) taken = maxOf(1, taken - 2)
        // Ancient Curse: one more, whatever your defense.
        if (run.weather?.cursedArmor == true) taken += 1
        // Burning Dungeon: every hit burns.
        taken += RunModifiers.fire(run)
        if (options.classTraits) {
            when (run.cls) {
                "Paladin" -> taken = maxOf(1, jsRound(taken * 0.85))
                "DeathKnight" -> taken = maxOf(1, jsRound(taken * 0.80))
                "Sentinel" -> taken = maxOf(1, jsRound(taken * 0.75))
            }
        }
        taken = Races.incoming(run, taken)
        taken = Races.jinnTaken(run, taken, e)
        if (run.fight.reduceTurns > 0) {
            run.fight.reduceTurns -= 1
            taken = maxOf(1, jsRound(taken * (1 - run.fight.reduce)))
        }
        if (run.fight.capTurns > 0) {
            run.fight.capTurns -= 1
            taken = minOf(taken, run.fight.cap)
        }
        when (run.armorEffect) {
            "fortified" -> taken = maxOf(1, jsRound(taken * 0.85))
            "aegis" -> taken = maxOf(1, jsRound(taken * 0.60))
            "unbreakable" -> taken = minOf(taken, maxOf(1, run.maxHp / 4))
        }
        // Blood Moon: you take 25% more (the web version never applied it).
        Events.bonuses(run.event)?.let { if (it.takesMore > 0) taken = jsRound(taken * (1 + it.takesMore)) }
        val hpBefore = run.hp
        taken = Alchemy.incoming(run, taken, log)
        taken = Subclasses.incoming(run, taken, dice, log)
        taken = Spells.incoming(run, taken, log)
        taken = ShapeshifterMask.incoming(run, taken, log)
        taken = CustomSpirits.incoming(run, taken)
        taken = BossRelics.incoming(run, taken)
        taken = SkyRuins.incoming(run, taken, dice, log)
        taken = Enchantments.incoming(run, taken, log)
        // 12.4.1: no one-shots. One hit takes at most 35% of your max HP.
        taken = minOf(taken, maxOf(1, jsRound(run.maxHp * maxHitShare(run))))
        if (taken == 0 || Spirits.guards(run, dice, log) || ShadowWorld.armorAvoids(run, dice, log)) return 0
        if (run.fight.shield > 0) {
            val absorbed = minOf(run.fight.shield, taken)
            run.fight.shield -= absorbed
            taken -= absorbed
            log.add(if (taken > 0) "Your shield absorbs $absorbed. You take $taken damage." else "Your shield absorbs all $absorbed damage!")
        } else if (blocked > 0) {
            log.add("${e.name} strikes for $raw — you absorb $blocked. You take $taken damage.")
        } else {
            log.add("${e.name} attacks for $taken damage.")
        }
        run.hp = maxOf(0, run.hp - taken)
        Enchantments.afterHurt(run, taken, log)
        if (run.hp <= 0 && run.fight.gravePact > 0) {
            run.hp = 1
            log.add("⚰️ The Grave Pact holds. You cannot die.")
        }
        if (run.hp <= 0 && run.fight.unstoppableTurns > 0) {
            run.hp = 1
            log.add("Unstoppable! Death refused.")
        }
        // Impossible: no revives, not even a class's own.
        if (run.hp <= 0 && run.difficulty != Difficulty.IMPOSSIBLE) Subclasses.cheatDeath(run, hpBefore, log)
        if (run.hp <= 0 && run.difficulty != Difficulty.IMPOSSIBLE) ClassTraits.undying(run, log)
        if (run.hp <= 0) SkyRuins.seedSaves(run, log)
        run.fight.damageTaken += taken
        run.fight.recentHits = (run.fight.recentHits + taken).takeLast(3)

        // Thornmail reflects 20%; the Ghost Shroud sometimes phases you out.
        val thornP = run.equippedArmor?.extra?.get("thornReflect").asNumber()
        val now = run.enemy
        if (taken > 0 && thornP != null && now != null && !now.isDead) {
            val back = kotlin.math.floor(taken * thornP).toInt()
            if (back > 0) {
                now.hp = maxOf(0, now.hp - back)
                log.add("🌵 Thornmail reflects $back back at ${now.name}!")
            }
        }
        val ghostP = run.equippedArmor?.extra?.get("ghostDodge").asNumber()
        if (taken > 0 && ghostP != null && dice.chance(ghostP)) {
            run.hp = minOf(run.maxHp, run.hp + taken)
            log.add("👻 Ghost Shroud — you phase out! You take no damage!")
        }
        val thorned = run.armorEffect == "thorned"
        val vengeful = run.armorEffect == "vengeful" && taken > 0 && dice.chance(0.20)
        val hurt = run.enemy
        if (taken > 0 && (run.fight.thornsTurns > 0 || run.fight.retaliate > 0 || thorned || vengeful || WeaponForge.thorns(run, taken) > 0) && hurt != null) {
            var back = run.fight.retaliate
            if (run.fight.thornsTurns > 0) back += jsRound(taken * run.fight.thorns)
            if (thorned) back += jsRound(taken * 0.15)
            back += WeaponForge.thorns(run, taken)
            if (vengeful) {
                val counter = attackRoll(run, dice)
                back += counter
                log.add("⚔️ Vengeful armor counters for $counter damage!")
            }
            hurt.hp = maxOf(0, hurt.hp - back)
            if (back > 0) log.add("$back damage is reflected back at ${hurt.name}!")
        }
        EnemyAbilities.afterAttack(run, taken, dice, log)
        ShadowWorld.afterAttack(run, log)
        SkyRuins.afterAttack(run, taken, dice, log)
        HollowAbyssal.afterAttack(run, taken, log)
        WhisperingForest.afterAttack(run, log)
        run.enemy?.let { c ->
            if (c.cursedTurns > 0) {
                c.cursedTurns -= 1
                if (c.cursedTurns == 0) log.add("The curse on ${c.name} fades.")
            }
        }
        return taken
    }

    /** Counts down timed effects once per turn and applies regeneration and poison. */
    fun tickEffects(run: Run, log: MutableList<String>) {
        Medusa.tick(run, log)
        if (run.freedomTurns > 0) {
            run.freedomTurns -= 1
            if (run.freedomTurns == 0) { run.debuffImmune = false; log.add("The Freedom Potion's protection fades.") }
        }
        if (run.tempAtkTurns > 0) {
            run.tempAtkTurns -= 1
            if (run.tempAtkTurns == 0) { run.tempAtk = 0; log.add("Your attack boost fades.") }
        }
        if (run.tempDefTurns > 0) {
            run.tempDefTurns -= 1
            if (run.tempDefTurns == 0) { run.tempDef = 0; log.add("Your defense boost fades.") }
        }
        if (run.inCombat && run.weaponEffect == "cursed" && run.hp > 1) {
            run.hp = maxOf(1, run.hp - 3)
            log.add("Your cursed weapon drains 3 HP.")
        }
        if (Subclasses.has(run, "death-knight-sub")) run.poisonTurns = 0
        if (run.inCombat) Spells.tickFight(run, log)
        Subclasses.turnHeal(run, log)
        if (run.poisonTurns > 0 && run.hp > 0) {
            run.poisonTurns -= 1
            run.hp = maxOf(0, run.hp - run.poisonDamage)
            log.add("Poison deals ${run.poisonDamage} damage. (${run.poisonTurns} turns left)")
        }
        val f = run.fight
        if (f.regenTurns > 0 && run.hp > 0) {
            f.regenTurns -= 1
            run.hp = minOf(run.maxHp, run.hp + f.regen)
            log.add("You regenerate ${f.regen} HP.")
        }
        if (f.buffTurns > 0) {
            f.buffTurns -= 1
            if (f.buffTurns == 0) log.add("Your skill's boost fades.")
        }
        if (f.vulnerableTurns > 0) f.vulnerableTurns -= 1
        if (f.unstoppableTurns > 0) f.unstoppableTurns -= 1
        if (f.thornsTurns > 0) f.thornsTurns -= 1
        if (f.crusadeTurns > 0) f.crusadeTurns -= 1
        if (f.confuseTurns > 0) f.confuseTurns -= 1
    }
}
