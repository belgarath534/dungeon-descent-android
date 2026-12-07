package com.dungeon.descent.core

import java.util.Locale

/**
 * CO-OP 2.0 (Coop.swift, 12.1): 2–5 players, on the web and the apps
 * together, through 10 floors of a dungeon: two fights a floor (now and then
 * an elite) and the boss on floor 10, who changes phase at two thirds and a
 * third of its HP. Every round each player picks an action; the round happens
 * all at once, then the enemy strikes. Each device writes its player into the
 * room as plain numbers (the maps below), so the host runs every fight with
 * the same rules. The room lives at "pvp_rooms/coop_CODE" with kind "coop2".
 */
object Coop {
    const val kind = "coop2"
    /** 12.2: rooms hold 5; one without "max" (made by 12.1 or the web) holds 4. */
    const val maxPlayers = 5
    const val legacyMax = 4

    fun roomMax(room: Map<String, Any?>): Int {
        val n = (room["max"] as? Number)?.toInt() ?: return legacyMax
        return maxOf(2, minOf(n, maxPlayers))
    }
    const val floors = 10
    const val fightsPerFloor = 2
    const val roundSeconds = 30.0
    const val startPotions = 2
    const val maxPotions = 6
    const val potionPrice = 40
    const val spPerRound = 3

    private fun int(d: Map<String, Any?>, k: String) = (d[k] as? Number)?.toInt() ?: 0
    private fun dbl(d: Map<String, Any?>, k: String, def: Double = 0.0) = (d[k] as? Number)?.toDouble() ?: def
    @Suppress("UNCHECKED_CAST")
    private fun obj(v: Any?): Map<String, Any?>? = (v as? Map<*, *>)?.let { m -> m.entries.associate { (k, x) -> k.toString() to x } }

    // MARK: Actions

    sealed class Action {
        data object Attack : Action()
        data object Heavy : Action()
        data object Defend : Action()
        data object Potion : Action()
        data object Gun : Action()
        data class Skill(val id: String) : Action()
        data class Revive(val id: String) : Action()
        data class Protect(val id: String) : Action()

        val raw: String get() = when (this) {
            Attack -> "attack"; Heavy -> "heavy"; Defend -> "defend"; Potion -> "potion"; Gun -> "gun"
            is Skill -> "skill:$id"; is Revive -> "revive:$id"; is Protect -> "protect:$id"
        }

        companion object {
            fun of(raw: String): Action? {
                val parts = raw.split(":", limit = 2)
                return when (parts[0]) {
                    "attack" -> Attack; "heavy" -> Heavy; "defend" -> Defend; "potion" -> Potion; "gun" -> Gun
                    "skill" -> parts.getOrNull(1)?.let { Skill(it) }
                    "revive" -> parts.getOrNull(1)?.let { Revive(it) }
                    "protect" -> parts.getOrNull(1)?.let { Protect(it) }
                    else -> null
                }
            }
        }
    }

    // MARK: Skills, as plain numbers

    /** A class skill in co-op: what it does, as numbers any device can use. */
    data class Skill(
        var id: String, var name: String, var icon: String, var sp: Int,
        /** × the attack roll (0: no hit). */
        var dmg: Double = 0.0,
        /** Share of the enemy's max HP, and flat damage, on top. */
        var pct: Double = 0.0, var flat: Int = 0,
        /** Healing: flat, and a share of max HP. Team skills heal everyone standing. */
        var heal: Int = 0, var healPct: Double = 0.0, var team: Boolean = false,
        /** A shield that soaks the next hits. */
        var shield: Int = 0,
        /** The enemy skips this many turns. */
        var stun: Int = 0,
        /** Damage each round, for some rounds. */
        var dot: Int = 0, var dotTurns: Int = 0,
        /** The enemy's attack × this for the rest of the fight (1: none). */
        var weaken: Double = 1.0,
    ) {
        val dict: Map<String, Any?> get() = mapOf("id" to id, "name" to name, "icon" to icon, "sp" to sp, "dmg" to dmg, "pct" to pct,
            "flat" to flat, "heal" to heal, "healPct" to healPct, "team" to team, "shield" to shield, "stun" to stun,
            "dot" to dot, "dotTurns" to dotTurns, "weaken" to weaken)

        /** What it does, for the button's description. */
        val summary: String get() {
            val parts = mutableListOf<String>()
            if (dmg > 0) parts += if (dmg == 1.0) "a hit" else "×${trim(dmg)} damage"
            if (pct > 0) parts += "${jsRound(pct * 100)}% of its max HP"
            if (flat > 0) parts += "+$flat damage"
            if (heal > 0 || healPct > 0) {
                val amt = if (healPct > 0) "${jsRound(healPct * 100)}% HP" else "$heal HP"
                parts += if (team) "heals the party $amt" else "heals you $amt"
            }
            if (shield > 0) parts += "$shield shield"
            if (stun > 0) parts += "stuns $stun turn${if (stun == 1) "" else "s"}"
            if (dot > 0) parts += "$dot a round for $dotTurns rounds"
            if (weaken < 1) parts += "enemy hits ${jsRound((1 - weaken) * 100)}% softer"
            return if (parts.isEmpty()) "a hit" else parts.joinToString(", ")
        }

        companion object {
            internal fun trim(x: Double) = if (x == Math.rint(x)) x.toInt().toString() else "%.1f".format(Locale.US, x)

            fun of(d: Map<String, Any?>): Skill? {
                val id = d["id"] as? String ?: return null
                val name = d["name"] as? String ?: return null
                return Skill(id, name, d["icon"] as? String ?: "✨", maxOf(0, int(d, "sp")),
                    dmg = dbl(d, "dmg"), pct = dbl(d, "pct"), flat = int(d, "flat"), heal = int(d, "heal"),
                    healPct = dbl(d, "healPct"), team = d["team"] as? Boolean ?: false, shield = int(d, "shield"),
                    stun = int(d, "stun"), dot = int(d, "dot"), dotTurns = int(d, "dotTurns"), weaken = dbl(d, "weaken", 1.0))
            }
        }
    }

    /** A class skill's co-op version, from its solo numbers. Skills with none of these become a 1.5× strike. */
    fun skill(s: com.dungeon.descent.core.Skill, cls: String): Skill {
        val spec = SkillTable.spec(cls, s.effect)
        val c = Skill(s.effect, s.name, s.icon, s.spCost)
        c.dmg = spec.dmg * maxOf(1, spec.hits)
        c.pct = spec.pctEnemyMax + spec.pctEnemyHp * 0.5
        c.flat = spec.flat
        c.heal = spec.heal
        c.healPct = spec.healMaxShare
        c.shield = spec.shield
        c.stun = spec.stun
        if (spec.dot > 0) { c.dot = spec.dot; c.dotTurns = maxOf(1, spec.dotTurns) }
        c.weaken = if (spec.weaken < 1) spec.weaken else if (spec.reduce > 0) maxOf(0.5, 1 - spec.reduce) else 1.0
        val does = c.dmg > 0 || c.pct > 0 || c.flat > 0 || c.heal > 0 || c.healPct > 0 ||
            c.shield > 0 || c.stun > 0 || c.dot > 0 || c.weaken < 1
        if (!does) c.dmg = 1.5
        // Healing words in the description make it a party heal.
        val d = s.desc.lowercase()
        if ((c.heal > 0 || c.healPct > 0) && (d.contains("party") || d.contains("allies") || d.contains("everyone"))) c.team = true
        return c
    }

    /**
     * Up to three skills for co-op: the ones this character knows, then the
     * class's by tier as the level allows: common from 1, rare from 5,
     * legendary from 10.
     */
    fun loadout(cls: String, level: Int, known: List<String>): List<Skill> {
        val all = Skills.all(cls)
        val picks = known.mapNotNull { k -> all.firstOrNull { it.effect == k } }.toMutableList()
        val tiers = listOf("common") + (if (level >= 5) listOf("rare") else emptyList()) + (if (level >= 10) listOf("legendary") else emptyList())
        GameContent.shared.startingSkills[cls]?.let { first -> all.firstOrNull { it.effect == first } }
            ?.let { if (it !in picks) picks.add(0, it) }
        for (tier in tiers.reversed()) {
            if (picks.size >= 3) break
            all.firstOrNull { it.tier == tier && it !in picks }?.let { picks += it }
        }
        return picks.take(3).map { skill(it, cls) }
    }

    // MARK: The party

    data class Player(
        var id: String, var name: String, var cls: String, var level: Int, var hp: Int, var maxHp: Int,
        var atkLo: Int, var atkHi: Int, var def: Int, var sp: Int = 20, var maxSp: Int = 20, var crit: Double = 0.1,
        var potions: Int, var platform: String, var ready: Boolean = false,
        var skills: List<Skill> = emptyList(),
        /** The equipped gun: name, damage and shots a fight. */
        var gunName: String = "", var gunLo: Int = 0, var gunHi: Int = 0, var gunShots: Int = 0, var shots: Int = 0,
        /** Soaks damage before HP; from skills. */
        var shield: Int = 0,
        /** Damage dealt last round (the enemy goes after big hitters). */
        var dealt: Int = 0,
    ) {
        val alive get() = hp > 0
        val hasGun get() = gunShots > 0 && gunHi > 0

        val dict: Map<String, Any?> get() = mapOf("id" to id, "name" to name, "cls" to cls, "level" to level, "hp" to hp, "maxHp" to maxHp,
            "atkLo" to atkLo, "atkHi" to atkHi, "def" to def, "sp" to sp, "maxSp" to maxSp, "crit" to crit,
            "potions" to potions, "platform" to platform, "ready" to ready, "skills" to skills.map { it.dict },
            "gunName" to gunName, "gunLo" to gunLo, "gunHi" to gunHi, "gunShots" to gunShots, "shots" to shots,
            "shield" to shield, "dealt" to dealt)

        companion object {
            fun of(d: Map<String, Any?>): Player? {
                val id = d["id"] as? String ?: return null
                val name = d["name"] as? String ?: return null
                fun n(k: String) = int(d, k)
                // Firebase hands back a list as an array, or as a keyed object when it has gaps.
                val raw: List<Any?> = (d["skills"] as? List<*>) ?: obj(d["skills"])?.entries
                    ?.sortedBy { it.key.toIntOrNull() ?: 0 }?.map { it.value } ?: emptyList()
                return Player(id, name, d["cls"] as? String ?: "", maxOf(1, n("level")), n("hp"), maxOf(1, n("maxHp")),
                    n("atkLo"), maxOf(n("atkLo"), n("atkHi")), n("def"), n("sp"), maxOf(1, n("maxSp")),
                    dbl(d, "crit", 0.1), n("potions"), d["platform"] as? String ?: "", d["ready"] as? Boolean ?: false,
                    skills = raw.mapNotNull { obj(it)?.let(Skill::of) },
                    gunName = d["gunName"] as? String ?: "", gunLo = n("gunLo"), gunHi = maxOf(n("gunLo"), n("gunHi")),
                    gunShots = n("gunShots"), shots = n("shots"), shield = n("shield"), dealt = n("dealt"))
            }
        }
    }

    /**
     * A character's co-op player, from a run set up the way a dungeon run
     * starts: +12 HP and +1 attack a level, the gear's attack and defense, up
     * to three skills and the equipped gun.
     */
    fun player(run: Run, ch: PlayerCharacter, id: String, platform: String, gun: Gun? = null, potions: Int = startPotions): Player {
        val level = maxOf(1, maxOf(run.level, ch.persistLevel ?: 1))
        val hp = run.maxHp + 12 * (level - 1)
        val bonus = run.totalAtkBonus + level - 1
        val lo = maxOf(1, run.atk.first + bonus); val hi = maxOf(lo, run.atk.last + bonus)
        val p = Player(id, Prestige.label(ch), ch.cls, level, hp, hp, lo, hi, maxOf(0, run.totalDef), run.maxSp, run.maxSp,
            minOf(0.5, 0.1 + run.critBonus), maxOf(0, minOf(maxPotions, potions)), platform)
        p.skills = loadout(ch.cls, level, run.unlockedSkills)
        if (gun != null) {
            p.gunName = gun.icon + " " + gun.name
            p.gunLo = gun.damage.first
            p.gunHi = gun.damage.last
            p.gunShots = maxOf(1, minOf(3, gun.shots))
            p.shots = p.gunShots
        }
        return p
    }

    // MARK: The enemy

    data class Foe(
        var name: String, var icon: String, var hp: Int, var maxHp: Int, var atkLo: Int, var atkHi: Int,
        var boss: Boolean, var elite: Boolean = false,
        /** The boss's phase: 1, then 2 under two thirds, 3 under a third. */
        var phase: Int = 1, var stun: Int = 0, var dot: Int = 0, var dotTurns: Int = 0, var weaken: Double = 1.0,
    ) {
        val dict: Map<String, Any?> get() = mapOf("name" to name, "icon" to icon, "hp" to hp, "maxHp" to maxHp, "atkLo" to atkLo,
            "atkHi" to atkHi, "boss" to boss, "elite" to elite, "phase" to phase, "stun" to stun, "dot" to dot,
            "dotTurns" to dotTurns, "weaken" to weaken)

        /** Its attack range now: weakened, and 20% stronger each boss phase. */
        val attack: IntRange get() {
            val m = weaken * (1 + 0.2 * (phase - 1))
            val lo = maxOf(1, jsRound(atkLo * m)); val hi = maxOf(lo, jsRound(atkHi * m))
            return lo..hi
        }

        companion object {
            fun of(d: Map<String, Any?>?): Foe? {
                if (d == null) return null
                val name = d["name"] as? String ?: return null
                fun n(k: String) = int(d, k)
                return Foe(name, d["icon"] as? String ?: "💀", n("hp"), maxOf(1, n("maxHp")), n("atkLo"), maxOf(n("atkLo"), n("atkHi")),
                    d["boss"] as? Boolean ?: false, d["elite"] as? Boolean ?: false,
                    maxOf(1, n("phase")), n("stun"), n("dot"), n("dotTurns"), dbl(d, "weaken", 1.0))
            }
        }
    }

    /**
     * The fight's enemy: the dungeon's own (its boss on floor 10), scaled by
     * floor, the party's average level and the dungeon's depth, with 70% more
     * HP for each extra player. One fight in seven is an elite (+50%).
     */
    fun foe(dungeon: String, floor: Int, party: List<Player>, dice: Dice): Foe {
        val table = Bestiary.enemies(dungeon)
        val boss = floor >= floors
        val pool = if (boss) table.bosses else table.pool(floor)
        val t = if (pool.isEmpty()) Bestiary.crypt.t1[0] else pool[dice.roll(0..pool.size - 1)]
        val n = maxOf(1, party.size)
        val level = maxOf(1, party.sumOf { it.level } / n)
        val e = Enemy.spawn(t, floor, level)
        val elite = !boss && floor >= 3 && dice.chance(1.0 / 7)
        val mult = Legacy.depthMult(dungeon) * (if (elite) 1.5 else 1.0)
        val hp = jsRound(e.hp * (1 + 0.7 * (n - 1)) * (if (boss) 1.6 else 1.0) * mult)
        val lo = jsRound(e.atk.first * mult); val hi = jsRound(e.atk.last * mult)
        return Foe((if (elite) "Elite " else "") + e.name, e.icon, hp, hp, lo, maxOf(lo, hi), boss, elite)
    }

    // MARK: A round

    data class Round(
        val party: MutableList<Player>, var foe: Foe, val lines: MutableList<String> = mutableListOf(),
        var foeDown: Boolean = false, var partyDown: Boolean = false,
    )

    /**
     * Everyone's actions at once, then the enemy's answer. Players without a
     * choice attack. An action that can't happen (no SP, no potion, no shots)
     * is an attack instead.
     */
    fun resolve(party: List<Player>, foe: Foe, actions: Map<String, String>, dice: Dice): Round {
        val r = Round(party.map { it.copy() }.toMutableList(), foe.copy())
        val defending = mutableSetOf<String>()
        val guardOf = mutableMapOf<String, String>()          // protected id → protector id
        for (p in r.party) p.dealt = 0

        // Only those standing when the round starts act.
        val acting = r.party.indices.filter { r.party[it].alive }
        for (i in acting) {
            val p = r.party[i].copy()
            var a = actions[p.id]?.let { Action.of(it) } ?: Action.Attack
            when (a) {
                Action.Potion -> if (p.potions <= 0) a = Action.Attack
                Action.Gun -> if (p.shots <= 0 || !p.hasGun) a = Action.Attack
                is Action.Skill -> { val s = p.skills.firstOrNull { it.id == a.id }; if (s == null || p.sp < s.sp) a = Action.Attack }
                is Action.Revive -> if (p.potions <= 0 || r.party.none { it.id == a.id && !it.alive }) a = Action.Attack
                is Action.Protect -> if (a.id == p.id || r.party.none { it.id == a.id && it.alive }) a = Action.Defend
                else -> {}
            }

            when (a) {
                Action.Potion -> {
                    val heal = jsRound(p.maxHp * 0.4)
                    r.party[i].hp = minOf(p.maxHp, p.hp + heal)
                    r.party[i].potions -= 1
                    r.lines += "🧪 ${p.name} drinks a potion: +$heal HP (${r.party[i].hp} of ${p.maxHp})."
                    continue
                }
                is Action.Revive -> {
                    val t = r.party.indexOfFirst { it.id == a.id }
                    if (t < 0) continue
                    r.party[i].potions -= 1
                    r.party[t].hp = maxOf(1, jsRound(r.party[t].maxHp * 0.35))
                    r.lines += "💫 ${p.name} pours a potion on ${r.party[t].name}, who gets back up with ${r.party[t].hp} HP!"
                    continue
                }
                is Action.Protect -> {
                    guardOf[a.id] = p.id
                    defending += p.id
                    val name = r.party.firstOrNull { it.id == a.id }?.name ?: "an ally"
                    r.lines += "🛡 ${p.name} stands in front of $name."
                    continue
                }
                Action.Defend -> defending += p.id
                else -> {}
            }
            if (r.foe.hp <= 0) continue

            var dmg = dice.roll(p.atkLo..p.atkHi)
            var line: String
            when (a) {
                Action.Heavy -> {
                    if (dice.chance(0.3)) {
                        r.lines += "💥 ${p.name}'s heavy strike misses!"
                        continue
                    }
                    dmg = jsRound(dmg * 1.8)
                    line = "💥 ${p.name} heavy strikes for $dmg"
                }
                Action.Defend -> {
                    dmg = maxOf(1, dmg / 2)
                    line = "🛡 ${p.name} defends and strikes for $dmg"
                }
                Action.Gun -> {
                    dmg = dice.roll(p.gunLo..p.gunHi) + p.atkLo / 2
                    r.party[i].shots -= 1
                    line = "🔫 ${p.name} fires ${p.gunName} for $dmg"
                }
                is Action.Skill -> {
                    val s = p.skills.first { it.id == a.id }
                    r.party[i].sp -= s.sp
                    dmg = jsRound(dmg * s.dmg) + jsRound(r.foe.maxHp * s.pct) + s.flat
                    val extra = mutableListOf<String>()
                    if (s.heal > 0 || s.healPct > 0) {
                        val targets = if (s.team) r.party.indices.filter { r.party[it].alive } else listOf(i)
                        for (t in targets) {
                            val amt = s.heal + jsRound(r.party[t].maxHp * s.healPct)
                            r.party[t].hp = minOf(r.party[t].maxHp, r.party[t].hp + amt)
                        }
                        val amt = s.heal + jsRound(p.maxHp * s.healPct)
                        extra += if (s.team) "the party heals $amt" else "heals $amt"
                    }
                    if (s.shield > 0) { r.party[i].shield += s.shield; extra += "a ${s.shield} shield" }
                    if (s.stun > 0) { r.foe.stun = maxOf(r.foe.stun, s.stun); extra += "${r.foe.name} is stunned" }
                    if (s.dot > 0) { r.foe.dot = maxOf(r.foe.dot, s.dot); r.foe.dotTurns = maxOf(r.foe.dotTurns, s.dotTurns); extra += "${s.dot} a round for ${s.dotTurns} rounds" }
                    if (s.weaken < 1) { r.foe.weaken = maxOf(0.4, r.foe.weaken * s.weaken); extra += "${r.foe.name} hits softer" }
                    line = "${s.icon} ${p.name} uses ${s.name}" + (if (dmg > 0) " for $dmg" else "") +
                        (if (extra.isEmpty()) "" else ": " + extra.joinToString(", "))
                    if (dmg <= 0) {
                        r.lines += "$line."
                        continue
                    }
                }
                else -> {
                    if (dice.chance(p.crit)) {
                        dmg *= 2
                        line = "⚔ ${p.name} lands a CRITICAL hit for $dmg"
                    } else {
                        line = "⚔ ${p.name} hits for $dmg"
                    }
                }
            }
            r.foe.hp = maxOf(0, r.foe.hp - dmg)
            r.party[i].dealt = dmg
            r.lines += line + (if (r.foe.hp > 0) "." else " — ${r.foe.name} falls!")
        }

        // Burning, bleeding, poison: the enemy's damage over time.
        if (r.foe.hp > 0 && r.foe.dotTurns > 0 && r.foe.dot > 0) {
            r.foe.hp = maxOf(0, r.foe.hp - r.foe.dot)
            r.foe.dotTurns -= 1
            r.lines += "🩸 ${r.foe.name} takes ${r.foe.dot} more damage" + (if (r.foe.hp > 0) "." else " and falls!")
        }
        if (r.foe.hp <= 0) {
            r.foeDown = true
            return r
        }

        // The boss changes phase: stronger, and it strikes everyone once.
        var sweep = false
        if (r.foe.boss) {
            val phase = if (r.foe.hp * 3 <= r.foe.maxHp) 3 else if (r.foe.hp * 3 <= r.foe.maxHp * 2) 2 else 1
            if (phase > r.foe.phase) {
                r.foe.phase = phase
                sweep = true
                r.lines += if (phase == 2) "⚡ ${r.foe.name} roars and changes! It hits harder now."
                    else "🔥 ${r.foe.name} is desperate. Its final phase begins!"
            }
        }

        if (r.foe.stun > 0) {
            r.foe.stun -= 1
            r.lines += "💫 ${r.foe.name} is stunned and can't attack."
        } else if (sweep) {
            for (t in r.party.indices) {
                if (r.party[t].alive) hurt(r, t, maxOf(1, dice.roll(r.foe.attack) * 2 / 3), defending, "${r.foe.icon} The blast hits")
            }
        } else {
            // The weakest player (by share of HP), or whoever hit it hardest.
            val standing = r.party.indices.filter { r.party[it].alive }
            if (standing.isNotEmpty()) {
                var t: Int
                val top = standing.maxByOrNull { r.party[it].dealt }
                t = if (dice.chance(0.5)) {
                    standing.minBy { r.party[it].hp.toDouble() / r.party[it].maxHp }
                } else if (top != null && r.party[top].dealt > 0) {
                    top
                } else {
                    standing[dice.roll(0..standing.size - 1)]
                }
                // A protector takes the hit instead.
                guardOf[r.party[t].id]?.let { pid ->
                    val g = r.party.indexOfFirst { it.id == pid }
                    if (g >= 0 && r.party[g].alive) {
                        r.lines += "🛡 ${r.party[g].name} takes the hit for ${r.party[t].name}!"
                        t = g
                    }
                }
                hurt(r, t, dice.roll(r.foe.attack), defending, "${r.foe.icon} ${r.foe.name} strikes")
            }
        }
        r.partyDown = r.party.none { it.alive }
        r.lines += "${r.foe.name}: ${r.foe.hp} of ${r.foe.maxHp} HP."
        for (p in r.party) if (p.alive) p.sp = minOf(p.maxSp, p.sp + spPerRound)
        return r
    }

    private fun hurt(r: Round, t: Int, raw: Int, defending: Set<String>, prefix: String) {
        val p = r.party[t]
        var dmg = maxOf(1, raw - p.def / 2)
        if (p.id in defending) dmg = maxOf(1, dmg / 2)
        if (p.shield > 0) {
            val soak = minOf(p.shield, dmg)
            p.shield -= soak
            dmg -= soak
        }
        p.hp = maxOf(0, p.hp - dmg)
        r.lines += "$prefix ${p.name} for $dmg" + (if (p.hp > 0) " (${p.hp} of ${p.maxHp} HP)." else " — ${p.name} is down!")
    }

    /**
     * Between fights: everyone heals 15% and the gun is reloaded. Between
     * floors (floor: true) the downed get back up with 30% HP and SP fills.
     */
    fun rest(party: List<Player>, floor: Boolean): List<Player> = party.map { p ->
        val q = p.copy(shots = p.gunShots, shield = 0, dealt = 0)
        if (p.alive) q.hp = minOf(p.maxHp, p.hp + jsRound(p.maxHp * (if (floor) 0.25 else 0.15)))
        else if (floor) q.hp = jsRound(p.maxHp * 0.3)
        if (floor) q.sp = p.maxSp
        q
    }

    // MARK: Rewards (each player, on their own device)

    /** 100 gold a floor cleared, and 1,000 more for beating the boss. */
    fun gold(floorsCleared: Int, won: Boolean) = 100 * maxOf(0, floorsCleared) + (if (won) 1000 else 0)

    /** XP for the character's real level: 60 a floor cleared, more deeper down, and 500 for the boss. */
    fun xp(floorsCleared: Int, won: Boolean) = (0 until maxOf(0, floorsCleared)).sumOf { 60 + it * 15 } + (if (won) 500 else 0)

    /** A room code: four letters and digits people can say out loud. */
    fun code(dice: Dice): String {
        val chars = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        return (0 until 4).map { chars[dice.roll(0..chars.length - 1)] }.joinToString("")
    }

    // MARK: Raid Boss (12.1)

    /**
     * A giant boss for the whole party in one long fight: three times a
     * dungeon boss's HP, changes phase twice, and enrages after 20 rounds.
     * Beating it pays gold, XP, and once a day diamonds and a piece of gear.
     */
    data class RaidBoss(val id: String, val name: String, val icon: String,
                        /** The dungeon its strength and its gear come from. */
                        val home: String, val lore: String)

    val raidBosses: List<RaidBoss> = listOf(
        RaidBoss("colossus", "The Hollow Colossus", "🗿", "Crypt of Malachar",
            "A giant of fused bone that walks the crypt's lowest halls. Every warrior it has crushed is part of it now."),
        RaidBoss("tyrant", "Vyrmathra, the Ember Tyrant", "🐉", "The Ashbound Wastes",
            "The dragon whose breath made the Wastes. It wakes when enough heroes gather to make waking worth it."),
        RaidBoss("drowned", "The Drowned King", "🌊", "The Sunken Archives",
            "He ruled the Archives before the water came, and he still holds court beneath it."),
        RaidBoss("frostmother", "The Frost Mother", "❄️", "Frosthold Abyss",
            "Older than the ice. Her children are the cold; her voice is the wind that freezes breath mid-word."),
    )

    fun raidBoss(id: String): RaidBoss = raidBosses.firstOrNull { it.id == id } ?: raidBosses[0]

    /** Rounds before it enrages (its attack doubles). */
    const val raidEnrageRound = 20

    /** Its home dungeon's floor 10 boss for this party, with three times the HP and 15% more attack. */
    fun raidFoe(b: RaidBoss, party: List<Player>, dice: Dice): Foe {
        val base = foe(b.home, floors, party, dice)
        val hp = base.maxHp * 3
        val lo = jsRound(base.atkLo * 1.15); val hi = jsRound(base.atkHi * 1.15)
        return Foe(b.name, b.icon, hp, hp, lo, maxOf(lo, hi), boss = true)
    }

    /** Enraged: twice the attack, once. */
    fun enrage(f: Foe): Foe = f.copy(atkLo = f.atkLo * 2, atkHi = f.atkHi * 2)

    /** Each player's rewards: gold and XP every time; diamonds and gear only on the first win of the day. */
    data class RaidReward(var gold: Int, var xp: Int, var diamonds: Int, var item: Item?)

    fun raidReward(b: RaidBoss, won: Boolean, daily: Boolean, dice: Dice): RaidReward {
        if (!won) return RaidReward(200, 150, 0, null)
        val r = RaidReward(2500, 1200, 0, null)
        if (daily) {
            r.diamonds = 5
            val gear = ItemTables.loot(b.home).filter { it.isWeapon || it.isArmor }
            if (gear.isNotEmpty()) {
                val item = gear[dice.roll(0..gear.size - 1)].copy()
                item.level = maxOf(item.level ?: 1, 3)
                item.name = "Raid " + item.name
                r.item = item
            }
        }
        return r
    }
}
