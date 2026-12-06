package com.dungeon.descent.core

/**
 * 12.5: stronger bosses and enemies (EnemyMoves.swift). Bosses fight with a
 * rotation of three moves (four on Nightmare and up) and a big hit they warn
 * about a turn ahead; normal enemies with no move of their own get one that
 * fits them, a quarter of the time.
 */
object EnemyMoves {
    enum class BossMove(val title: String) {
        crushingBlow("Crushing Blow"), rendingClaws("Toxic Claws"), darkRally("Dark Rally"), mindSpike("Mind Spike"),
        flurry("Flurry"), warCry("War Cry"), stoneShield("Stone Shield"), summon("Summon"), silence("Silence"), plunder("Plunder"),
    }

    val bigHitNames = listOf("Cataclysm", "Doom Strike", "Annihilation", "Final Verdict")
    /** The big hit: this many times a normal hit, or 1 times when you defend. */
    const val bigHitMultiplier = 2.2
    const val normalMoveChance = 0.25

    /** A stable number from a name (the same as the iPhone's). */
    fun seed(name: String): Int {
        var h = 0L
        name.codePoints().forEach { h = (h * 31 + it) and 0x7fffffff }
        return h.toInt()
    }

    /** Nightmare, Insane and Impossible bosses have a fourth move. */
    fun moveCount(d: Difficulty) = if (d in setOf(Difficulty.NIGHTMARE, Difficulty.INSANE, Difficulty.IMPOSSIBLE)) 4 else 3

    /** The boss's moves, always the same for the same boss. */
    fun bossMoves(name: String, count: Int = 3): List<BossMove> {
        val pool = BossMove.entries.toMutableList()
        var s = seed(name)
        val out = mutableListOf<BossMove>()
        repeat(count) {
            out.add(pool.removeAt(s % pool.size))
            s = s / 7 + 13
        }
        return out
    }

    fun bigHitName(name: String) = bigHitNames[seed(name) % bigHitNames.size]

    /** Runs the boss's turn in its rotation. True when it used a move this turn. */
    fun boss(run: Run, m: EnemyAbilities.Move, dice: Dice, log: MutableList<String>): Boolean {
        val e = run.enemy ?: return false
        if (!e.isBoss) return false
        val big = bigHitName(e.name)
        if (e.windup == true) {
            e.windup = null
            if (run.defending) {
                log.add("🛡️ ${e.name} unleashes $big! You braced in time and weather most of it.")
            } else {
                m.multiplier *= bigHitMultiplier
                m.ignoreDefense = true
                log.add("💥 ${e.name} unleashes $big! It smashes through your guard.")
            }
            return true
        }
        e.minionTurns?.let { t ->
            if (t > 0) {
                e.minionTurns = t - 1
                m.extra += maxOf(2, e.currentAtk.last / 3)
                log.add("Its minion attacks too.")
            }
        }
        if (e.enraged == null && e.hp * 10 < e.maxHp * 3) {
            e.enraged = true
            val lo = jsRound(e.atk.first * 1.25); val hi = jsRound(e.atk.last * 1.25)
            e.atk = lo..maxOf(lo, hi)
            log.add("😡 ${e.name} is enraged! Its attacks hit 25% harder for the rest of the fight.")
        }
        val desperate = e.hp * 2 < e.maxHp
        if (!desperate && e.turnsTaken % 2 != 0) return false
        val step = e.moveTurn ?: 0
        e.moveTurn = step + 1
        val moves = bossMoves(e.name, moveCount(run.difficulty))
        val cycle = moves.size + 1
        if (step % cycle == moves.size) {
            e.windup = true
            m.skipAttack = true
            log.add("⚠️ ${e.name} gathers its power for $big. Defend next turn to brace against it!")
            return true
        }
        when (moves[step % cycle]) {
            BossMove.crushingBlow -> {
                m.ignoreDefense = true; m.multiplier *= 1.2
                log.add("⚡ ${e.name} uses Crushing Blow! It ignores your defense.")
            }
            BossMove.rendingClaws -> {
                val bleed = maxOf(4, jsRound(run.maxHp * 0.04))
                if (run.debuffImmune || Races.immune(run)) {
                    log.add("⚡ ${e.name} uses Toxic Claws, but the poison can't touch you.")
                } else {
                    run.poisonDamage = maxOf(run.poisonDamage, bleed)
                    run.poisonTurns = maxOf(run.poisonTurns, 3)
                    log.add("⚡ ${e.name} uses Toxic Claws! You are poisoned for $bleed a turn for 3 turns.")
                }
            }
            BossMove.darkRally -> {
                val heal = maxOf(1, jsRound(e.maxHp * 0.06))
                e.hp = minOf(e.maxHp, e.hp + heal)
                log.add("⚡ ${e.name} uses Dark Rally and recovers $heal HP.")
            }
            BossMove.mindSpike -> {
                val drain = minOf(run.sp, 12)
                run.sp -= drain
                log.add("⚡ ${e.name} uses Mind Spike! You lose $drain SP.")
            }
            BossMove.flurry -> {
                m.extra += dice.roll(e.currentAtk)
                log.add("⚡ ${e.name} uses Flurry and strikes twice!")
            }
            BossMove.warCry -> {
                if ((e.warCries ?: 0) < 2) {
                    e.warCries = (e.warCries ?: 0) + 1
                    val lo = jsRound(e.atk.first * 1.1); val hi = jsRound(e.atk.last * 1.1)
                    e.atk = lo..maxOf(lo, hi)
                    log.add("⚡ ${e.name} lets out a War Cry! Its attacks grow stronger for the rest of the fight.")
                } else {
                    m.multiplier *= 1.3
                    log.add("⚡ ${e.name} roars and strikes harder!")
                }
            }
            BossMove.stoneShield -> { e.guardUp = true; log.add("⚡ ${e.name} uses Stone Shield! It will block your next hit.") }
            BossMove.summon -> { e.minionTurns = 3; log.add("⚡ ${e.name} uses Summon and calls a minion! It will attack alongside it for 3 turns.") }
            BossMove.silence -> { HollowAbyssal.set(e, "silenced", 2); log.add("⚡ ${e.name} uses Silence! You can't use skills on your next turn.") }
            BossMove.plunder -> {
                val n = minOf(run.gold, maxOf(10, run.gold / 20))
                run.gold -= n
                e.plundered = (e.plundered ?: 0) + n
                log.add(if (n > 0) "⚡ ${e.name} uses Plunder and steals $n gold! Defeat it to get it back."
                else "⚡ ${e.name} tries to Plunder you, but your purse is empty.")
            }
        }
        return true
    }

    enum class Kind(val moveName: String) {
        fire("Searing Strike"), frost("Frostbite"), poison("Venom Bite"), dead("Soul Siphon"), beast("Savage Blow"), fighter("Guard Break"),
    }

    val words: List<Pair<Kind, List<String>>> = listOf(
        Kind.fire to listOf("fire", "flame", "ember", "infernal", "lava", "magma", "ash", "burn", "imp", "hell", "inferno", "cinder", "scorch", "blaze", "pyre", "smoke", "salamander", "phoenix", "brimstone", "molten", "demon", "sun"),
        Kind.frost to listOf("frost", "ice", "snow", "blizzard", "cold", "frozen", "glacier", "rime", "yeti", "winter", "hail", "chill", "tundra"),
        Kind.poison to listOf("spider", "rat", "snake", "serpent", "toxic", "venom", "spore", "slime", "plague", "rot", "bog", "swamp", "scorpion", "fung", "mold", "moss", "leech", "eel", "jelly", "ooze", "blight", "thorn", "vine", "root", "beetle", "wasp", "centipede", "worm", "toad"),
        Kind.dead to listOf("skeleton", "ghost", "wraith", "shade", "ghoul", "zombie", "lich", "specter", "spectre", "bone", "banshee", "phantom", "revenant", "soul", "spirit", "mummy", "crypt", "grave", "corpse", "undead", "shadow", "void", "echo", "hollow", "doll", "wisp", "haunt", "drowned"),
        Kind.beast to listOf("wolf", "bear", "hound", "beast", "boar", "cat", "bat", "harpy", "griffin", "gryphon", "drake", "wyrm", "dragon", "troll", "ogre", "golem", "giant", "brute", "colossus", "crab", "shark", "kraken", "stalker", "lurker", "hydra", "horror", "behemoth", "gargoyle", "raven", "crow", "owl", "hawk", "eagle"),
    )

    fun kind(name: String): Kind {
        val n = name.lowercase()
        for ((k, ws) in words) if (ws.any { n.contains(it) }) return k
        return Kind.fighter
    }

    /** Fields in the enemy tables that are only words, not moves the game plays. */
    val descriptive = setOf(
        "isElite", "ability", "eliteAbility", "phaseMsg1", "phaseMsg4", "phase1Desc", "phase2Desc", "phase3Desc",
        "phase1Hp", "phase2Hp", "phase3Hp", "isMultiPhase", "fourPhase", "bossPower", "hiddenName",
    )

    /** True for an enemy that has no move of its own. */
    fun needsMove(e: Enemy): Boolean {
        if (e.isBoss || GameContent.shared.enemySpecials[e.name] != null) return false
        return e.mechanics.keys.all { it in descriptive }
    }

    /** A normal enemy's move, a quarter of the time. */
    fun normal(run: Run, m: EnemyAbilities.Move, dice: Dice, log: MutableList<String>): Boolean {
        val e = run.enemy ?: return false
        if (!needsMove(e) || !dice.chance(normalMoveChance)) return false
        val dot = maxOf(3, e.currentAtk.last / 4)
        val immune = run.debuffImmune || Races.immune(run)
        when (kind(e.name)) {
            Kind.fire -> if (immune) log.add("⚡ ${e.name} uses Searing Strike!") else {
                run.poisonDamage = maxOf(run.poisonDamage, dot)
                run.poisonTurns = maxOf(run.poisonTurns, 2)
                log.add("⚡ ${e.name} uses Searing Strike! You burn for $dot a turn for 2 turns.")
            }
            Kind.frost -> {
                val drain = minOf(run.sp, 6)
                run.sp -= drain
                log.add("⚡ ${e.name} uses Frostbite! The cold steals $drain SP.")
            }
            Kind.poison -> if (immune) log.add("⚡ ${e.name} uses Venom Bite!") else {
                run.poisonDamage = maxOf(run.poisonDamage, dot)
                run.poisonTurns = maxOf(run.poisonTurns, 3)
                log.add("⚡ ${e.name} uses Venom Bite! You are poisoned for $dot a turn for 3 turns.")
            }
            Kind.dead -> {
                val heal = maxOf(2, jsRound(e.maxHp * 0.08))
                e.hp = minOf(e.maxHp, e.hp + heal)
                log.add("⚡ ${e.name} uses Soul Siphon and heals $heal HP.")
            }
            Kind.beast -> { m.multiplier *= 1.5; log.add("⚡ ${e.name} uses Savage Blow!") }
            Kind.fighter -> { m.ignoreDefense = true; log.add("⚡ ${e.name} uses Guard Break! It ignores your defense.") }
        }
        return true
    }
}
