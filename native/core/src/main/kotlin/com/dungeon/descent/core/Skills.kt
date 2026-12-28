package com.dungeon.descent.core

import kotlin.math.ceil

/**
 * What a skill does (SkillSpec in Skills.swift). Skills the web version handles
 * use its numbers; the ones it never wired up follow their descriptions.
 */
data class SkillSpec(
    // Damage
    var dmg: Double = 0.0,
    var hits: Int = 1,
    var pctEnemyMax: Double = 0.0,
    var pctEnemyHp: Double = 0.0,
    var pctEnemyMissing: Double = 0.0,
    var flat: Int = 0,
    var playerMiss: Double = 0.0,
    var lowHp: Double = 0.0, var lowHpDmg: Double = 0.0,
    var execute: Double = 0.0, var executeDmg: Double = 0.0,
    var killBelow: Double = 0.0,
    var aboveHp: Double = 0.0, var aboveHpDmg: Double = 0.0,
    var special: String? = null,

    // Costs and healing
    var selfDamage: Int = 0,
    var selfDamageShare: Double = 0.0,
    var heal: Int = 0,
    var healShare: Double = 0.0,
    var healMaxShare: Double = 0.0,
    var sp: Int = 0,
    var fillsSP: Boolean = false,
    var drainsSP: Boolean = false,

    // Lasting changes
    var permAtk: Int = 0, var permDef: Int = 0, var permMaxHp: Int = 0, var permMaxSp: Int = 0,
    var fightAtk: Int = 0, var fightDef: Int = 0,
    var buffAtk: Int = 0, var buffDef: Int = 0, var buffTurns: Int = 0,

    // Control and defense
    var isFree: Boolean = false,
    var stun: Int = 0, var stunChance: Double = 1.0,
    var shield: Int = 0,
    var dodges: Int = 0,
    var enemyMiss: Double = 0.0,
    var reduce: Double = 0.0, var reduceTurns: Int = 0,
    var cap: Int = 0, var capTurns: Int = 0,
    var soften: Double = 1.0, var softenHits: Int = 0,
    var weaken: Double = 1.0,
    var weakenFlat: Int = 0,
    var dot: Int = 0, var dotTurns: Int = 0, var dotChance: Double = 1.0,
    var vulnerable: Double = 0.0, var vulnerableTurns: Int = 0, var vulnerableChance: Double = 1.0,
    var empower: Double = 1.0, var empowerCount: Int = 0,
    var marksCrit: Boolean = false,
    var unstoppable: Int = 0,
    var grantsResurrection: Boolean = false,
    var regen: Int = 0, var regenTurns: Int = 0,
    var thorns: Double = 0.0, var thornsTurns: Int = 0,
    var retaliate: Int = 0,
    var crusade: Int = 0, var crusadeTurns: Int = 0,
    var confuse: Double = 0.0, var confuseTurns: Int = 0,
    var decay: Int = 0, var decayTurns: Int = 0,
    var escapes: Boolean = false,
    var freeSkills: Int = 0,
    var reveals: Boolean = false,
    var grantsWarlord: Boolean = false,
    var skillBonus: Double = 0.0, var allBonus: Double = 0.0,
    var halfCost: Boolean = false,
    var grantsDebuffImmunity: Boolean = false,
    var oncePerRun: Boolean = false,
    var shrinkEnemy: Int = 0,
) {
    val hasPermanentStats get() = permAtk != 0 || permDef != 0 || permMaxHp != 0 || permMaxSp != 0

    /**
     * Skills whose bonus adds up each time they're used work once per fight
     * (see Skills.swift): permanent stats, masteries, and this-fight
     * attack/defense on a free action.
     */
    val oncePerFight get() = hasPermanentStats || skillBonus > 0 || allBonus > 0 || halfCost || (isFree && (fightAtk != 0 || fightDef != 0))

    private inline fun with(f: SkillSpec.() -> Unit) = copy().apply(f)

    // Builder: `hit(1.5).heal(10)` reads like the skill's description. Numbers
    // that are shares or multipliers take any Number, so `hit(2)` works as in Swift.
    fun free() = with { isFree = true }
    fun miss(p: Number) = with { playerMiss = p.toDouble() }
    fun lowHp(below: Number, m: Number) = with { lowHp = below.toDouble(); lowHpDmg = m.toDouble() }
    fun execute(below: Number, m: Number) = with { execute = below.toDouble(); executeDmg = m.toDouble() }
    fun killBelow(p: Number) = with { killBelow = p.toDouble() }
    fun ambush(above: Number, m: Number) = with { aboveHp = above.toDouble(); aboveHpDmg = m.toDouble() }
    fun missing(p: Number) = with { pctEnemyMissing = p.toDouble() }
    fun plus(n: Int) = with { flat += n }
    fun selfDmg(n: Int) = with { selfDamage = n }
    fun recoil(p: Number) = with { selfDamageShare = p.toDouble() }
    fun heal(n: Int) = with { heal = n }
    fun lifesteal(p: Number) = with { healShare = p.toDouble() }
    fun healPct(p: Number) = with { healMaxShare = p.toDouble() }
    fun healFull() = with { healMaxShare = 1.0 }
    fun sp(n: Int) = with { sp = n }
    fun spFull() = with { fillsSP = true }
    fun drainSP() = with { drainsSP = true }
    fun perm(atk: Int = 0, def: Int = 0, hp: Int = 0, sp: Int = 0) = with { permAtk = atk; permDef = def; permMaxHp = hp; permMaxSp = sp }
    fun fight(atk: Int = 0, def: Int = 0) = with { fightAtk = atk; fightDef = def }
    fun buff(atk: Int = 0, def: Int = 0, turns: Int) = with { buffAtk = atk; buffDef = def; buffTurns = turns }
    fun stun(n: Int = 1, chance: Number = 1.0) = with { stun = n; stunChance = chance.toDouble() }
    fun shield(n: Int) = with { shield = n }
    fun dodge(n: Int = 1) = with { dodges = n }
    fun enemyMiss(p: Number) = with { enemyMiss = p.toDouble() }
    fun reduce(p: Number, turns: Int) = with { reduce = p.toDouble(); reduceTurns = turns }
    fun cap(n: Int, turns: Int) = with { cap = n; capTurns = turns }
    fun soften(m: Number, hits: Int) = with { soften = m.toDouble(); softenHits = hits }
    fun weaken(m: Number) = with { weaken = m.toDouble() }
    fun weakenBy(n: Int) = with { weakenFlat = n }
    fun dot(n: Int, turns: Int, chance: Number = 1.0) = with { dot = n; dotTurns = turns; dotChance = chance.toDouble() }
    fun vulnerable(p: Number, turns: Int, chance: Number = 1.0) = with { vulnerable = p.toDouble(); vulnerableTurns = turns; vulnerableChance = chance.toDouble() }
    fun empower(m: Number, count: Int) = with { empower = m.toDouble(); empowerCount = count }
    fun markCrit() = with { marksCrit = true }
    fun unstoppable(turns: Int) = with { unstoppable = turns }
    fun resurrect() = with { grantsResurrection = true }
    fun regen(n: Int, turns: Int) = with { regen = n; regenTurns = turns }
    fun thorns(p: Number, turns: Int = 99) = with { thorns = p.toDouble(); thornsTurns = turns }
    fun retaliate(n: Int) = with { retaliate = n }
    fun crusade(n: Int, turns: Int = 99) = with { crusade = n; crusadeTurns = turns }
    fun confuse(p: Number, turns: Int) = with { confuse = p.toDouble(); confuseTurns = turns }
    fun decay(n: Int, turns: Int) = with { decay = n; decayTurns = turns }
    fun escape() = with { escapes = true }
    fun freeSkills(n: Int) = with { freeSkills = n }
    fun reveal() = with { reveals = true }
    fun warlord() = with { grantsWarlord = true }
    fun mastery(skills: Number = 0.0, all: Number = 0.0, halfCost: Boolean = false) =
        with { skillBonus = skills.toDouble(); allBonus = all.toDouble(); this.halfCost = halfCost }
    fun debuffImmune() = with { grantsDebuffImmunity = true }
    fun once() = with { oncePerRun = true }
    fun shrink(n: Int) = with { shrinkEnemy = n }
}

internal fun hit(m: Number, hits: Int = 1) = SkillSpec(dmg = m.toDouble(), hits = hits)
internal fun util() = SkillSpec(isFree = true)
internal fun act() = SkillSpec()
internal fun pctMax(p: Number) = SkillSpec(pctEnemyMax = p.toDouble())
internal fun pctHp(p: Number) = SkillSpec(pctEnemyHp = p.toDouble())
internal fun flat(n: Int) = SkillSpec(flat = n)
internal fun special(id: String) = SkillSpec(special = id)

/** Every skill's behavior, keyed "Class/effect" (the table is in SkillSpecs.kt). */
object SkillTable {
    val specs: Map<String, SkillSpec> by lazy { allSkillSpecs() }

    /** A copy of the skill's spec, safe to change. */
    fun spec(cls: String, effect: String): SkillSpec =
        (specs["$cls/$effect"] ?: (if (effect == "smoke-bomb") specs["Assassin/smoke-bomb"] else null)
            // 12.4: a second class's skill works as it does for its own class.
            ?: specs["${Skills.owner(effect, cls)}/$effect"] ?: hit(1.0)).copy()
}

/** 12.5: tabs for the Skill Book and the fight's skill buttons (SkillTabs.swift). */
object SkillTabs {
    enum class Tab(val id: String, val title: String, val icon: String) {
        ATTACK("attack", "Attack", "⚔️"), HEALING("healing", "Healing", "💚"),
        DEFENSE("defense", "Defense", "🛡️"), BUFFS("buffs", "Buffs", "✨"),
    }

    /** Skills whose rule is written by hand, by what they mostly do. */
    val specialTabs: Map<String, Tab> = mapOf(
        "battlecry" to Tab.BUFFS, "lethal-tempo" to Tab.BUFFS, "archangel" to Tab.BUFFS, "lich-form" to Tab.BUFFS,
        "blood-frenzy" to Tab.BUFFS, "berserker-god" to Tab.BUFFS, "epic-tale" to Tab.BUFFS, "transmute" to Tab.BUFFS,
        "philosopher-stone" to Tab.BUFFS, "avatar-nature" to Tab.BUFFS, "colossus" to Tab.BUFFS, "rewind" to Tab.HEALING,
        "rewrite" to Tab.BUFFS, "spell-echo" to Tab.BUFFS, "spell-steal" to Tab.BUFFS, "life-tap" to Tab.HEALING, "vein-tap" to Tab.HEALING,
    )

    /** Which tab a skill belongs on: damage, then healing, then defense, and the rest are buffs. */
    fun tab(effect: String, cls: String): Tab {
        val s = SkillTable.spec(Skills.owner(effect, cls), effect)
        s.special?.let { return specialTabs[it] ?: Tab.ATTACK }
        if (s.dmg > 0 || s.pctEnemyMax > 0 || s.pctEnemyHp > 0 || s.pctEnemyMissing > 0 || s.flat > 0 ||
            s.dot > 0 || s.killBelow > 0 || s.decay > 0) return Tab.ATTACK
        if (s.heal > 0 || s.healMaxShare > 0 || s.regen > 0 || s.sp > 0 || s.fillsSP) return Tab.HEALING
        if (s.shield > 0 || s.dodges > 0 || s.reduce > 0 || s.cap > 0 || s.softenHits > 0 || s.weaken < 1 ||
            s.weakenFlat > 0 || s.thorns > 0 || s.retaliate > 0 || s.stun > 0 || s.confuse > 0 ||
            s.enemyMiss > 0 || s.unstoppable > 0 || s.grantsResurrection || s.escapes ||
            s.grantsDebuffImmunity || s.shrinkEnemy > 0) return Tab.DEFENSE
        return Tab.BUFFS
    }

    /** The tabs these skills fill, in order. */
    fun present(effects: List<String>, cls: String): List<Tab> {
        val have = effects.map { tab(it, cls) }.toSet()
        return Tab.entries.filter { it in have }
    }
}

/** Learning and using class skills (the Skills enum in SkillEngine.swift). */
object Skills {
    /** The class's whole skill list. */
    fun all(cls: String): List<Skill> = GameContent.shared.classSkills[cls] ?: emptyList()

    /** The class a skill belongs to: the character's own, or its second class's. */
    fun owner(effect: String, cls: String): String {
        if (all(cls).any { it.effect == effect }) return cls
        return GameContent.shared.classSkills.entries.firstOrNull { e -> e.value.any { it.effect == effect } }?.key ?: cls
    }

    fun skill(effect: String, cls: String): Skill? =
        all(cls).firstOrNull { it.effect == effect }
            // Street Rat's Smoke Bomb works for any class.
            ?: (if (effect == "smoke-bomb") all("Assassin").firstOrNull { it.effect == effect } else null)
            // 12.4: a second class's skills.
            ?: GameContent.shared.classSkills.values.firstNotNullOfOrNull { l -> l.firstOrNull { it.effect == effect } }

    /** The skills this run has unlocked, in the order they were learned. */
    /** 12.6: each skill once. A skill listed twice gave two combat buttons with the same key. */
    fun unlocked(run: Run): List<Skill> = run.unlockedSkills.distinct().mapNotNull { skill(it, run.cls) }

    /** Skill Book: moves a learned skill up (-1) or down (+1). Returns its new position, or null. */
    fun move(run: Run, effect: String, by: Int): Int? {
        val shown = run.unlockedSkills.filter { skill(it, run.cls) != null }
        val i = shown.indexOf(effect).takeIf { it >= 0 } ?: return null
        val j = i + by
        if (j < 0 || j >= shown.size) return null
        val list = run.unlockedSkills.toMutableList()
        val a = list.indexOf(shown[i]); val b = list.indexOf(shown[j])
        if (a < 0 || b < 0) return null
        list[a] = list[b].also { list[b] = list[a] }
        run.unlockedSkills = list
        return j
    }

    /** Sets up the run's skill pool and grants the starting skill. */
    fun start(run: Run, dice: Dice) {
        val kept = run.unlockedSkills.distinct()
        val pool = all(run.cls).map { it.effect }.toMutableList()
        run.secondClass?.let { second -> pool += all(second).map { it.effect }.filter { it !in pool } }
        for (i in pool.size - 1 downTo 1) {
            val j = dice.roll(0..i)
            pool[i] = pool[j].also { pool[j] = pool[i] }
        }
        val mapped = GameContent.shared.startingSkills[run.cls]
        val first = mapped?.takeIf { it in pool } ?: all(run.cls).firstOrNull()?.effect
        if (first != null) {
            val i = pool.indexOf(first)
            if (i >= 0) {
                pool.removeAt(i)
                run.unlockedSkills = listOf(first) + kept.filter { it != first }
            }
        }
        pool.removeAll { it in kept }
        run.skillPool = pool
    }

    /** Up to 3 new skills to choose from at a level-up: one of each tier when possible, then random ones. */
    fun offer(run: Run, dice: Dice) {
        if (Multiclass.autoAssign(run)) return
        val pool = run.skillPool.filter { Multiclass.offerable(run, it, skill(it, run.cls)?.tier) }.toMutableList()
        val picks = mutableListOf<String>()
        for (tier in listOf("common", "rare", "legendary")) {
            if (picks.size >= 3) break
            val inTier = pool.filter { skill(it, run.cls)?.tier == tier }
            if (inTier.isEmpty()) continue
            val p = inTier[dice.roll(0..inTier.size - 1)]
            picks += p
            pool.removeAll { it == p }
        }
        while (picks.size < 3 && pool.isNotEmpty()) picks += pool.removeAt(dice.roll(0..pool.size - 1))
        run.skillChoices = picks
    }

    /** Learns one of the offered skills. The others are gone for this run. */
    fun pick(run: Run, effect: String, dice: Dice = SystemDice()): Skill? {
        if (effect !in run.skillChoices) return null
        if (effect !in run.unlockedSkills) run.unlockedSkills = run.unlockedSkills + effect
        val offered = run.skillChoices
        run.skillPool = run.skillPool.filter { it !in offered }
        run.skillChoices = emptyList()
        // 12.5: choosing forgotten skills again, the next one comes right away.
        val n = run.skillRepicks
        if (n != null && n > 0) {
            run.skillRepicks = n - 1
            offerRepick(run, dice)
        }
        return skill(effect, run.cls)
    }

    /** 12.5: skills forgotten in the Character menu are chosen again, a level-up's worth at a time. */
    fun offerRepick(run: Run, dice: Dice) {
        val n = run.skillRepicks
        if (n == null || n <= 0) { run.skillRepicks = null; return }
        if (run.skillChoices.isNotEmpty()) return
        offer(run, dice)
        if (run.skillChoices.isEmpty()) run.skillRepicks = null
    }

    /**
     * 12.8 (The Big Guy): levels gained in Endless Descent never offered
     * skills. A hero gets about one skill per level; the missing ones are
     * chosen at the start of the next run, like forgotten skills.
     */
    fun catchUp(run: Run): Int {
        if (run.level <= 1) return 0
        val offerable = run.skillPool.count { Multiclass.offerable(run, it, skill(it, run.cls)?.tier) }
        val have = run.unlockedSkills.size + (if (run.skillChoices.isEmpty()) 0 else 1) + (run.skillRepicks ?: 0)
        val expected = minOf(run.level, run.unlockedSkills.size + offerable)
        val owed = maxOf(0, expected - have)
        if (owed <= 0) return 0
        run.skillRepicks = (run.skillRepicks ?: 0) + owed
        return owed
    }

    /** SP a skill costs right now, after discounts. */
    fun cost(s: Skill, run: Run): Int {
        if (run.freeSkills > 0 || run.weaponEffect == "apocalypse") return 0
        var c = s.spCost
        c -= Races.skillCostCut(run)
        c -= ClassTraits.skillCostCut(run)
        c -= Professions.skillCostCut(run)
        c -= BossRelics.skillCostCut(run)
        if (run.has("cu-soul-surge")) c -= 1
        c -= Subclasses.skillCostCut(run)
        c -= run.weather?.spDiscount ?: 0
        if (run.halfCostSkills) c /= 2
        return maxOf(0, c)
    }

    /**
     * Uses an unlocked skill in combat, then gives the enemy its turn unless
     * the skill is a free action or stuns it.
     */
    fun use(run: Run, effect: String, dice: Dice, options: Combat.Options = Combat.Options()): TurnResult {
        val r = TurnResult()
        if (!run.inCombat || run.enemy == null) {
            r.acted = false; r.announcement = "Skills can only be used in combat."; return r
        }
        val skill = if (effect in run.unlockedSkills) skill(effect, run.cls) else null
        if (skill == null) {
            r.acted = false; r.announcement = "You don't know that skill."; return r
        }
        var spec = SkillTable.spec(run.cls, effect)
        // Home skill upgrades: +10% a level above 1 for what the skill does besides damage too.
        val upgrade = run.skillLevels[Home.skillKey(owner(effect, run.cls), skill.name)] ?: 1
        if (upgrade > 1) {
            val m = 1 + 0.10 * (upgrade - 1)
            fun up(v: Int) = if (v > 0) ceil(v * m).toInt() else v
            spec.heal = up(spec.heal); spec.sp = up(spec.sp); spec.shield = up(spec.shield)
            spec.buffAtk = up(spec.buffAtk); spec.buffDef = up(spec.buffDef)
            spec.fightAtk = up(spec.fightAtk); spec.fightDef = up(spec.fightDef)
            spec.healMaxShare *= m
        }
        if (spec.oncePerRun && effect in run.usedOncePerRun) {
            r.acted = false; r.announcement = "${skill.name} can only be used once per run."; return r
        }
        if (spec.isFree && run.inCombat && effect in (run.fight.freeThisTurn ?: emptyList())) {
            r.acted = false; r.announcement = "${skill.name} was already used this turn. Attack or use another skill."; return r
        }
        if (HollowAbyssal.silenced(run)) {
            r.acted = false; r.announcement = "Your skills are silenced!"; return r
        }
        if (spec.oncePerFight && effect in run.fight.permanentSkillsUsed) {
            r.acted = false; r.announcement = "${skill.name} can only be used once per fight."; return r
        }
        val price = cost(skill, run)
        if (run.sp < price) {
            r.acted = false; r.announcement = "Not enough SP. You need $price SP but have ${run.sp}."; return r
        }
        // Battle Hymn: every skill sings +5 ATK into your next 3 attacks.
        if (Subclasses.has(run, "battle-hymn")) run.battleHymnTurns = 3
        run.sp -= price
        if (run.freeSkills > 0) run.freeSkills -= 1
        if (spec.oncePerRun) run.usedOncePerRun = run.usedOncePerRun + effect
        if (effect !in run.skillsUsed) run.skillsUsed = run.skillsUsed + effect
        run.defending = false
        // The Sky Ruins: a fire skill burns roots; then the turn's poison and vines.
        SkyRuins.skillUsed(run, skill.name, effect, r.log)
        if (SkyRuins.turnStart(run, attacking = false, log = r.log)) {
            if (run.isDead) { r.playerDied = true; run.inCombat = false; r.announcement = r.log.lastOrNull(); return r }
            return Combat.finishTurn(run, r, skipEnemy = false, dice = dice, options = options)
        }
        Corruption.backfire(run, skill.name, dice)?.let { line ->
            r.log.add(line)
            return Combat.finishTurn(run, r, skipEnemy = false, dice = dice, options = options)
        }

        // Spell Echo repeats the last skill for free.
        if (spec.special == "spell-echo") {
            val last = run.lastSkill
            if (last == null || last == effect) {
                r.log.add("Spell Echo has nothing to repeat yet.")
                return Combat.finishTurn(run, r, skipEnemy = true, dice = dice, options = options)
            }
            spec = SkillTable.spec(run.cls, last)
            r.log.add("Spell Echo repeats ${skill(last, run.cls)?.name ?: "your last skill"}!")
        } else {
            run.lastSkill = effect
        }

        val base = Combat.attackRoll(run, dice)
        val e = run.enemy!!.copy()
        var dmg = 0
        var skipEnemy = spec.isFree
        if (spec.isFree && run.inCombat) run.fight.freeThisTurn = (run.fight.freeThisTurn ?: emptyList()) + effect
        var msg = "${skill.icon} ${skill.name}!"

        // Damage
        if (spec.playerMiss > 0 && dice.chance(spec.playerMiss)) {
            msg += " It misses!"
        } else {
            var mult = spec.dmg
            if (spec.lowHp > 0) mult = if (run.hp.toDouble() <= run.maxHp * spec.lowHp) spec.lowHpDmg else spec.dmg
            if (spec.execute > 0 && e.hp.toDouble() <= e.maxHp * spec.execute) mult = spec.executeDmg
            if (spec.aboveHp > 0 && e.hp.toDouble() >= e.maxHp * spec.aboveHp) mult = spec.aboveHpDmg
            if (mult > 0) dmg = if (spec.hits > 1) jsRound(base * mult) * spec.hits else jsRound(base * mult)
            dmg += jsRound(e.maxHp * spec.pctEnemyMax)
            dmg += jsRound(e.hp * spec.pctEnemyHp)
            dmg += jsRound((e.maxHp - e.hp) * spec.pctEnemyMissing)
            dmg += spec.flat
            if (spec.killBelow > 0 && e.hp.toDouble() <= e.maxHp * spec.killBelow) {
                dmg = maxOf(dmg, e.hp)
                msg += " Instant kill!"
            }
            spec.special?.let { sp ->
                val out = Special(msg, skipEnemy)
                dmg += specialDamage(sp, run, base, e, dice, out)
                msg = out.msg; skipEnemy = out.skip
            }
            if (spec.marksCrit) run.markedKill = true
            if (spec.empowerCount > 0) {
                run.fight.empower = spec.empower
                run.fight.empowerCount = spec.empowerCount
            }
            dmg = Combat.scaleDamage(run, dmg, skill = true)
            // Home skill upgrades: +10% damage per level above 1.
            if (upgrade > 1 && dmg > 0) dmg = jsRound(dmg * (1 + 0.10 * (upgrade - 1)))
            // 12.4: the skill's damage type, and the enemy's weakness to it.
            val type = DamageTypes.of(skill)
            dmg = DamageTypes.apply(dmg, type, e, run, skill.spCost, dice, r.log)
            if (dmg > 0) {
                val w = if (type == DamageType.physical) "" else " ${type.name}"
                msg += if (spec.hits > 1) " ${spec.hits} hits for $dmg$w damage." else " $dmg$w damage."
            }
        }
        run.enemy = e

        // Your side
        if (spec.selfDamage != 0) { run.hp = maxOf(1, run.hp - spec.selfDamage); msg += " Costs ${spec.selfDamage} HP." }
        if (spec.selfDamageShare > 0 && dmg > 0) {
            val back = jsRound(dmg * spec.selfDamageShare)
            run.hp = maxOf(1, run.hp - back)
            msg += " $back damage rebounds on you."
        }
        var healed = spec.heal + jsRound(dmg * spec.healShare) + jsRound(run.maxHp * spec.healMaxShare)
        healed = minOf(healed, run.maxHp - run.hp)
        if (healed > 0) { run.hp += healed; msg += " +$healed HP." }
        if (spec.sp > 0 || spec.fillsSP) {
            val before = run.sp
            run.sp = if (spec.fillsSP) run.maxSp else minOf(run.maxSp, run.sp + spec.sp)
            if (run.sp > before) msg += " +${run.sp - before} SP."
        }
        if (spec.drainsSP) { run.sp = 0; msg += " All SP consumed." }
        // Bonuses that add up work once per fight; this covers Spell Echo repeating one.
        val onceKey = run.lastSkill ?: effect
        val alreadyGained = spec.oncePerFight && onceKey in run.fight.permanentSkillsUsed
        if (alreadyGained) {
            msg += " Its bonus was already gained this fight."
        } else if (spec.oncePerFight) {
            run.fight.permanentSkillsUsed = run.fight.permanentSkillsUsed + onceKey
        }
        if (spec.hasPermanentStats && !alreadyGained) {
            run.atkBonus += spec.permAtk
            run.defBonus += spec.permDef
            run.maxHp = maxOf(1, run.maxHp + spec.permMaxHp)
            run.hp = minOf(run.maxHp, if (spec.permMaxHp > 0) run.hp + spec.permMaxHp else run.hp)
            run.maxSp += spec.permMaxSp
            run.sp = minOf(run.maxSp, run.sp + maxOf(0, spec.permMaxSp))
            msg += " Permanent: " + listOfNotNull(
                if (spec.permAtk != 0) "${if (spec.permAtk > 0) "+" else ""}${spec.permAtk} attack" else null,
                if (spec.permDef != 0) "+${spec.permDef} defense" else null,
                if (spec.permMaxHp != 0) "${if (spec.permMaxHp > 0) "+" else ""}${spec.permMaxHp} max HP" else null,
                if (spec.permMaxSp != 0) "+${spec.permMaxSp} max SP" else null,
            ).joinToString(", ") + "."
        }
        if ((spec.fightAtk != 0 || spec.fightDef != 0) && !alreadyGained) {
            run.fight.atk += spec.fightAtk
            run.fight.def += spec.fightDef
            msg += " " + listOfNotNull(if (spec.fightAtk != 0) "+${spec.fightAtk} attack" else null,
                if (spec.fightDef != 0) "+${spec.fightDef} defense" else null).joinToString(" and ") + " this fight."
        }
        if (spec.buffTurns > 0) {
            run.fight.buffAtk = spec.buffAtk
            run.fight.buffDef = spec.buffDef
            run.fight.buffTurns = spec.buffTurns
            msg += " " + listOfNotNull(if (spec.buffAtk != 0) "+${spec.buffAtk} attack" else null,
                if (spec.buffDef != 0) "+${spec.buffDef} defense" else null).joinToString(" and ") + " for ${spec.buffTurns} turns."
        }
        // Shields, dodges and free skills top up instead of stacking.
        if (spec.shield > 0) { run.fight.shield = maxOf(run.fight.shield, spec.shield); msg += " Shield absorbs up to ${run.fight.shield} damage." }
        if (spec.dodges > 0) { run.fight.dodges = maxOf(run.fight.dodges, spec.dodges); msg += if (spec.dodges == 1) " The next attack will miss you." else " The next ${spec.dodges} attacks will miss you." }
        if (spec.enemyMiss > 0) { run.fight.enemyMiss = spec.enemyMiss; msg += " ${(spec.enemyMiss * 100).toInt()}% chance the enemy misses." }
        if (spec.reduceTurns > 0) { run.fight.reduce = spec.reduce; run.fight.reduceTurns = spec.reduceTurns; msg += " Damage taken -${(spec.reduce * 100).toInt()}% for ${spec.reduceTurns} turns." }
        if (spec.capTurns > 0) { run.fight.cap = spec.cap; run.fight.capTurns = spec.capTurns; msg += " No hit can do more than ${spec.cap} for ${spec.capTurns} turns." }
        if (spec.unstoppable > 0) { run.fight.unstoppableTurns = spec.unstoppable; msg += " You cannot die for ${spec.unstoppable} turn${if (spec.unstoppable == 1) "" else "s"}." }
        if (spec.grantsResurrection) { run.resurrection = true; msg += " You will rise once at 50% HP." }
        if (spec.regenTurns > 0) { run.fight.regen = spec.regen; run.fight.regenTurns = spec.regenTurns; msg += " Regenerating ${spec.regen} HP per turn." }
        if (spec.thorns > 0) { run.fight.thorns = spec.thorns; run.fight.thornsTurns = spec.thornsTurns; msg += " ${(spec.thorns * 100).toInt()}% of damage reflected." }
        if (spec.retaliate > 0) { run.fight.retaliate = spec.retaliate; msg += " Attackers take ${spec.retaliate} damage." }
        if (spec.crusade > 0) { run.fight.crusadeHeal = spec.crusade; run.fight.crusadeTurns = spec.crusadeTurns; msg += " Each hit heals ${spec.crusade} HP." }
        if (spec.freeSkills > 0) { run.freeSkills = maxOf(run.freeSkills, spec.freeSkills); msg += " Next ${if (spec.freeSkills == 1) "skill costs" else "${spec.freeSkills} skills cost"} 0 SP." }
        if (spec.grantsWarlord) { run.fight.warlord = true; msg += " Kills this fight restore 10 HP and 3 SP." }
        if ((spec.skillBonus > 0 || spec.allBonus > 0 || spec.halfCost) && !alreadyGained) {
            run.skillDamageBonus += spec.skillBonus
            run.allDamageBonus += spec.allBonus
            if (spec.halfCost) run.halfCostSkills = true
            msg += " Empowered for the rest of the run."
        }
        if (spec.grantsDebuffImmunity) { run.debuffImmune = true; run.poisonTurns = 0; run.frozen = false; msg += " Immune to debuffs." }
        if (spec.escapes) {
            run.inCombat = false
            run.enemy = null
            r.fled = true
            r.log.add("$msg You escape!")
            r.announcement = r.log.last()
            return r
        }

        // The enemy's side
        run.enemy?.copy()?.let { en ->
            if (spec.stun > 0 && dice.chance(spec.stunChance)) {
                en.stunTurns = maxOf(en.stunTurns, spec.stun)
                msg += if (spec.stun == 1) " ${en.name} is stunned!" else " ${en.name} loses ${spec.stun} turns!"
            }
            if (spec.dotTurns > 0 && dice.chance(spec.dotChance)) {
                en.dotDamage = spec.dot
                en.dotTurns = spec.dotTurns
                msg += " ${spec.dot} damage per turn for ${spec.dotTurns} turns."
            }
            if (spec.weaken < 1 || spec.weakenFlat > 0) {
                val lo = maxOf(1, jsRound(en.atk.first * spec.weaken) - spec.weakenFlat)
                val hi = maxOf(1, jsRound(en.atk.last * spec.weaken) - spec.weakenFlat)
                en.atk = lo..maxOf(lo, hi)
                msg += " ${en.name}'s attack is weakened."
            }
            if (spec.shrinkEnemy > 0) {
                en.maxHp = maxOf(1, en.maxHp - spec.shrinkEnemy)
                en.hp = minOf(en.hp, en.maxHp)
            }
            run.enemy = en
            if (spec.softenHits > 0) {
                run.fight.soften = spec.soften
                run.fight.softenHits = spec.softenHits
                msg += " Its next ${if (spec.softenHits == 1) "hit is" else "${spec.softenHits} hits are"} weakened."
            }
            if (spec.vulnerableTurns > 0 && dice.chance(spec.vulnerableChance)) {
                run.fight.vulnerable = spec.vulnerable
                run.fight.vulnerableTurns = spec.vulnerableTurns
                msg += " It takes ${(spec.vulnerable * 100).toInt()}% more damage" + (if (spec.vulnerableTurns >= 99) "." else " for ${spec.vulnerableTurns} turns.")
            }
            if (spec.confuseTurns > 0) { run.fight.confuse = spec.confuse; run.fight.confuseTurns = spec.confuseTurns; msg += " Its mind is clouded." }
            if (spec.decayTurns > 0) { run.fight.decay = spec.decay; run.fight.decayTurns = spec.decayTurns; msg += " It weakens every turn." }
            if (spec.reveals) {
                msg += " ${en.name}: ${en.hp} of ${en.maxHp} HP, hits for ${en.currentAtk.first} to ${en.currentAtk.last}."
            }
        }

        r.log.add(msg)
        r.playerDamage = EnemyAbilities.onPlayerHit(run, dmg, basic = false, dice = dice, log = r.log)
        r.playerDamage = ShadowWorld.onHit(run, r.playerDamage, basic = false, heavy = false, log = r.log)
        Combat.dealDamage(run, r.playerDamage, r.log)
        // A stun that lands this turn also stops this turn's counter-attack.
        val en = run.enemy
        if (en != null && en.stunTurns > 0 && !skipEnemy) {
            run.enemy = en.copy(stunTurns = en.stunTurns - 1)
            skipEnemy = true
        }
        return Combat.finishTurn(run, r, skipEnemy = skipEnemy, dice = dice, options = options)
    }

    /** What a special skill adds (specialDamage). [skip] is set when the enemy loses its turn. */
    class Special(var msg: String, var skip: Boolean)

    /** Skills whose damage or effect needs its own rule. */
    fun specialDamage(id: String, run: Run, base: Int, e: Enemy, dice: Dice, out: Special): Int {
        when (id) {
            "pressure-point" -> return base + run.totalDef
            "judgment" -> return run.totalDef * 5
            "obliterate" -> {
                val d = jsRound((run.sp * 4 + base).toDouble())
                run.sp = 0
                out.msg += " All remaining SP channeled."
                return d
            }
            "blood-frenzy" -> {
                val missing = 1 - run.hp.toDouble() / maxOf(1, run.maxHp)
                return jsRound(base * (1 + missing))
            }
            "death-wish" -> return (run.maxHp - run.hp) * 3
            "transmute" -> {
                if (run.gold >= 10) {
                    run.gold -= 10
                    out.msg += " 10 gold transmuted."
                    return jsRound(base * 1.5)
                }
                out.msg += " Not enough gold — a normal strike."
                return base
            }
            "unstable-formula" -> {
                val m = dice.roll(1..6)
                out.msg += " ${m}x multiplier!"
                return base * m
            }
            "discord" -> return jsRound(e.atk.last * 1.8)
            "lethal-tempo" -> {
                run.fight.lethalTempo += 0.15
                return jsRound(base * (1 + run.fight.lethalTempo))
            }
            "philosopher-stone" -> {
                val convert = minOf(20, run.hp - 1)
                run.hp -= convert
                run.sp = minOf(run.maxSp, run.sp + jsRound(convert / 2.0))
                out.msg += " Converted $convert HP to ${jsRound(convert / 2.0)} SP."
                out.skip = true
                return 0
            }
            "life-tap" -> {
                val t = minOf(15, run.hp - 1)
                run.hp -= t
                run.sp = minOf(run.maxSp, run.sp + t)
                out.msg += " $t HP converted to SP."
                out.skip = true
                return 0
            }
            "vein-tap" -> {
                run.hp = minOf(run.maxHp, run.hp + 15)
                out.msg += " Stole 15 HP."
                out.skip = true
                return 15
            }
            "final-pact" -> {
                val d = (run.hp - 1) * 3
                run.hp = 1
                out.msg += " All HP sacrificed."
                return d
            }
            "sticky-bomb" -> {
                run.fight.stickyBomb = jsRound(base * 1.8)
                out.msg += " A bomb is planted. It explodes next turn for ${run.fight.stickyBomb}."
                out.skip = true
                return 0
            }
            "battlecry" -> {
                run.fight.atk += jsRound(run.atk.last * 0.5)
                out.msg += " Attack doubled for the rest of the fight."
                return 0
            }
            "archangel", "lich-form", "elder-invocation", "avatar-nature" -> {
                val extra = if (id == "avatar-nature" || id == "elder-invocation") base * 2 else base
                run.fight.buffAtk = extra
                run.fight.buffDef = if (id == "avatar-nature") 8 else 5
                run.fight.buffTurns = if (id == "lich-form") 3 else 2
                out.msg += " Power surges for ${run.fight.buffTurns} turns."
                return 0
            }
            "berserker-god" -> {
                run.fight.unstoppableTurns = maxOf(run.fight.unstoppableTurns, 1)
                run.fight.atk += jsRound(base * 1.5)
                out.msg += " Immune to death next turn and massively empowered."
                return 0
            }
            "wrath-incarnate" -> {
                run.fight.def -= run.totalDef - run.def
                out.msg += " All bonus defense sacrificed."
                return jsRound(base * 4.0)
            }
            "epic-tale" -> {
                run.fight.atk += minOf(20, run.kills)
                out.msg += " Your legend grows: +${minOf(20, run.kills)} attack this fight."
                return base
            }
            "soul-storm" -> return base + run.kills * 2
            "killshot" -> return jsRound(base * 4 * (1 + run.floor * 0.05))
            "retribution" -> {
                out.msg += " Payback for ${run.fight.damageTaken} damage taken."
                return run.fight.damageTaken
            }
            "rewind" -> {
                val back = minOf(15, run.fight.damageTaken)
                run.hp = minOf(run.maxHp, run.hp + back)
                out.msg += " $back damage undone."
                out.skip = true
                return 0
            }
            "rewrite" -> {
                val back = run.fight.recentHits.sum()
                run.hp = minOf(run.maxHp, run.hp + back)
                run.fight.recentHits = emptyList()
                out.msg += " The last 3 hits are rewritten: +$back HP."
                out.skip = true
                return 0
            }
            "colossus" -> {
                run.fight.buffDef = run.totalDef * 2
                run.fight.buffTurns = 2
                val h = minOf(run.maxHp - run.hp, jsRound(run.maxHp * 0.25))
                run.hp += h
                out.msg += " Defense tripled for 2 turns, +$h HP."
                out.skip = true
                return 0
            }
            "elemental-burst" -> {
                when (dice.roll(0..2)) {
                    0 -> { e.stunTurns = maxOf(e.stunTurns, 1); out.msg += " Frost: the enemy is frozen!" }
                    1 -> { e.dotDamage = 10; e.dotTurns = 3; out.msg += " Fire: burning for 3 turns!" }
                    else -> { run.fight.vulnerable = 0.3; run.fight.vulnerableTurns = 2; out.msg += " Lightning: the enemy is shocked!" }
                }
                return jsRound(base * 3.0)
            }
            "spell-steal" -> {
                run.fight.buffAtk = e.atk.last / 2
                run.fight.buffTurns = 1
                out.msg += " You steal ${e.name}'s power."
                return jsRound(base * 1.2)
            }
            "mana-burn" -> return jsRound(e.maxHp * 0.2)
            "omnimancy" -> {
                when (dice.roll(0..3)) {
                    0 -> { out.msg += " Destruction!"; return base * 3 }
                    1 -> { val h = minOf(30, run.maxHp - run.hp); run.hp += h; out.msg += " Restoration: +$h HP." }
                    2 -> { run.fight.shield = maxOf(run.fight.shield, 30); out.msg += " Protection: a 30-point shield." }
                    else -> { e.stunTurns = maxOf(e.stunTurns, 1); out.msg += " Control: the enemy is frozen in place." }
                }
                return 0
            }
            else -> return base
        }
    }
}
