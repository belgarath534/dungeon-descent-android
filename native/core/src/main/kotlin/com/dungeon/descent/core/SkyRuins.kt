package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * The Sky Ruins (SkyRuins.swift; dungeon 10, 12.3): stacking poison, killer
 * plants, wind, The Garden Grows, and Queen Verdana. Enemies come from
 * gamedata.json; their abilities are flags there (poisonChance, thorns, gargoyle, bark, regrow …).
 */
object SkyRuins {
    const val name = "The Sky Ruins"
    fun inSky(run: Run) = run.dungeon == name

    /** The run's Sky Ruins state (optional, so older saves load). */
    @Serializable
    data class State(
        var poison: Int = 0, var poisonTurns: Int = 0, var gardenTurns: Int = 0, var gardenStage: Int = 0,
        /** "strangle", "sleep", "ivy" or "gust": your next action is lost. */
        var loseTurn: String? = null,
        var bleedTurns: Int = 0, var falls: Int = 0, var seedUsed: Boolean = false, var antidoteUsed: Boolean = false,
        var rootsBurnedEarly: Boolean = false, var stoneUsed: Boolean = false,
    )

    val gardenLines = listOf("",
        "The vines are thicker now. The garden is growing.",
        "Roots crack the floor behind you. The garden is growing.",
        "The garden has noticed you.")

    val floorLines = listOf("",
        "Broken stairs, open sky, and a garden that hasn't been tended in a thousand years. It tends itself now.",
        "Planters hang from chains over nothing. Some of them are breathing.",
        "Empty cages, every door bent outward.",
        "Corridors carved by roots, not hands. They're still carving.",
        "Tools on every wall. One hook is missing. You hear it scraping somewhere ahead.",
        "The water is green and sweet-smelling. Don't.",
        "The bell is wrapped in vines. Every so often, they ring it.",
        "The floor ends. The wind doesn't.",
        "Every plant here leans the same way: toward the throne.",
        "She has been waiting. She has been growing.")

    private fun skyItem(name: String, icon: String, type: String, desc: String, key: String) =
        Item(name = name, icon = icon, type = type, desc = desc, extra = mapOf("skyItem" to JsonPrimitive(key)))

    val rootTorch = skyItem("Root Torch", "🔥", "consumable",
        "Burns roots. Use it in a fight to stop a plant (or Queen Verdana) from regrowing.", "rootTorch")
    val seed = skyItem("Seed of the Undying", "🌰", "relic",
        "Queen Verdana's trophy. Once per run, it saves you from a killing blow at 1 HP.", "seed")
    val antidote = skyItem("Antidote", "🧴", "consumable", "Clears all poison. Health potions don't.", "antidote")

    /** isSkyRuinsUnlocked: clearing The Shadow World shows the way up. */
    fun unlocked(store: GameStore): Boolean {
        if (store.getItem("dd_dev_mode") == "1" || store.getItem("dd_skyruins_unlocked") == "1") return true
        if (store.getItem("dd_cleared_dungeons")?.contains("The Shadow World") == true) {
            store.setItem("dd_skyruins_unlocked", "1"); return true
        }
        return false
    }

    internal fun isVerdana(e: Enemy) = e.isBoss && e.name.endsWith("Queen Verdana")
    internal fun has(run: Run, sky: String) = run.inventory.any { it.extra["skyItem"].asString() == sky }
    internal fun burned(e: Enemy) = e.flag("skyBurned")
    internal fun roots(e: Enemy) = e.number("regrow") != null || e.number("bark") != null || e.number("rootHeal") != null || isVerdana(e)

    private fun sky(run: Run): State = run.sky ?: State().also { run.sky = it }

    // Poison

    fun poisonPerTurn(run: Run): Int {
        val s = run.sky ?: return 0
        if (s.poison <= 0) return 0
        val d = s.poison * 2
        return if (run.cls == "PlagueDoctor") (d + 1) / 2 else d
    }

    internal fun immune(run: Run) = run.equippedArmor?.extra?.get("skyItem").asString() == "barkMail" && run.hp * 2 > run.maxHp

    internal fun addPoison(run: Run, stacks: Int, source: String, log: MutableList<String>) {
        if (stacks <= 0) return
        if (immune(run)) { log.add("🛡️ Your Bark Mail keeps the poison out."); return }
        val s = sky(run)
        s.poison = minOf(5, s.poison + stacks)
        s.poisonTurns = 4
        val per = poisonPerTurn(run)
        log.add("☠️ Poisoned by $source: ${s.poison} stack${if (s.poison > 1) "s" else ""}, $per damage a turn.")
    }

    /** One poison turn: in a fight (bosses can finish you) or a room walked into (never below 1 HP). */
    fun tickPoison(run: Run, boss: Boolean, log: MutableList<String>) {
        val s = run.sky ?: return
        if (s.poison <= 0) return
        var dmg = poisonPerTurn(run)
        if (!boss) dmg = minOf(dmg, maxOf(0, run.hp - 1))
        run.hp = maxOf(0, run.hp - dmg)
        s.poisonTurns -= 1
        if (s.poisonTurns <= 0) { s.poison = 0; s.poisonTurns = 0 }
        log.add("☠️ Poison: $dmg damage." + if (s.poison == 0) " The poison wears off." else "")
    }

    /** A short status line for the dungeon screen ("" when there's nothing). */
    fun status(run: Run): String {
        if (!inSky(run)) return ""
        val s = run.sky ?: return ""
        val parts = mutableListOf<String>()
        if (s.poison > 0) parts.add("☠️ Poison ${s.poison} (${poisonPerTurn(run)} a turn, ${s.poisonTurns} left)")
        if (s.gardenStage > 0) parts.add("🌱 Garden ${s.gardenStage} of 3")
        if (s.bleedTurns > 0) parts.add("🩸 Bleeding")
        return parts.joinToString(" · ")
    }

    // The Garden Grows

    internal fun applyStage(e: Enemy, run: Run) {
        val stage = run.sky?.gardenStage ?: 0
        var have = (e.number("skyStage") ?: 0.0).toInt()
        while (have < stage) {
            have += 1
            e.maxHp = jsRound(e.maxHp * 1.1)
            e.hp = jsRound(e.hp * 1.1)
            e.atk = jsRound(e.atk.first * 1.1)..jsRound(e.atk.last * 1.1)
            e.phase1Hp = jsRound(e.phase1Hp * 1.1)
            e.phase2Hp = jsRound(e.phase2Hp * 1.1)
        }
        e.setMechanic("skyStage", JsonPrimitive(have.toDouble()))
    }

    /** A new floor: the garden starts over. */
    fun newFloor(run: Run): List<String> {
        if (!inSky(run)) return emptyList()
        var s = run.sky ?: State()
        s.gardenTurns = 0; s.gardenStage = 0; s.loseTurn = null
        if (run.floor <= 1) s = State()
        run.sky = s
        val lines = mutableListOf<String>()
        floorLines.getOrNull(run.floor)?.let { lines.add("☁️ $it") }
        // Nobody reaches Verdana without a way to burn her roots.
        if (run.floor == 9 && !has(run, "rootTorch")) {
            run.inventory.add(rootTorch)
            lines.add("🔥 A dead gardener by the stairs still clutches a Root Torch. You take it. You'll need it.")
        }
        return lines
    }

    // Fights

    const val IMPOSSIBLE_HP = 2.2

    /** combatStart: Impossible's extra health, the garden's growth, Verdana's welcome. */
    internal fun combatStart(run: Run, log: MutableList<String>) {
        // Impossible: enemies have 120% more HP (12.4.1; was 80%).
        val first = run.enemy
        if (run.difficulty == Difficulty.IMPOSSIBLE && first != null && !first.flag("impScaled")) {
            val e = first
            e.setMechanic("impScaled", JsonPrimitive(true))
            e.maxHp = jsRound(e.maxHp * IMPOSSIBLE_HP); e.hp = jsRound(e.hp * IMPOSSIBLE_HP)
            e.phase1Hp = jsRound(e.phase1Hp * IMPOSSIBLE_HP); e.phase2Hp = jsRound(e.phase2Hp * IMPOSSIBLE_HP)
            if (e.isBoss) log.add("💀 Impossible — this boss has never lost.")
        }
        if (!inSky(run)) return
        val e = run.enemy ?: return
        sky(run).stoneUsed = false
        applyStage(e, run)
        if (isVerdana(e)) log.add("🌹 \"Welcome to my garden.\" Queen Verdana rises from a throne of thorns.")
    }

    /** Fire burns roots and bark. */
    internal fun burn(run: Run, how: String, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (!roots(e) || burned(e)) return
        e.setMechanic("skyBurned", JsonPrimitive(true))
        if (isVerdana(e) && !e.flag("skyPhase3")) sky(run).rootsBurnedEarly = true
        log.add(if (e.number("bark") != null) "🔥 $how — ${e.name}'s bark armor burns away!"
                else "🔥 $how — ${e.name}'s roots are burned. It can't regrow.")
    }

    private val fireWords = listOf("fire", "flame", "burn", "blaze", "inferno", "ember", "immolat", "meteor", "pyro",
        "scorch", "magma", "lava", "incinerat", "torch", "phoenix")
    internal fun fiery(s: String): Boolean { val l = s.lowercase(); return fireWords.any { l.contains(it) } }

    /** A skill used: fire skills burn roots. */
    fun skillUsed(run: Run, name: String, effect: String = "", log: MutableList<String>) {
        // The Plague Doctor's Remedy also clears Sky Ruins poison.
        val s = run.sky
        if (effect == "pd-remedy" && s != null && s.poison > 0) {
            s.poison = 0; s.poisonTurns = 0
            log.add("💊 Remedy — the poison is gone.")
        }
        if (!inSky(run) || !(fiery(name) || fiery(effect))) return
        burn(run, name, log)
    }

    /** The start of your turn. Returns true when the turn is lost (the enemy still attacks). */
    internal fun turnStart(run: Run, attacking: Boolean, log: MutableList<String>): Boolean {
        if (!inSky(run) || run.foes.isNotEmpty()) return false
        val e = run.enemy ?: return false
        val s = sky(run)
        // The garden grows every 8 turns on a floor (not during a boss fight).
        if (!e.isBoss) s.gardenTurns += 1
        if (!e.isBoss && s.gardenTurns % 8 == 0 && s.gardenStage < 3) {
            s.gardenStage += 1
            log.add("🌱 ${gardenLines[s.gardenStage]} (Enemies on this floor: +${s.gardenStage * 10}% HP and attack.)")
        }
        applyStage(e, run)
        val turn = (e.number("skyTurns") ?: 0.0).toInt() + 1
        e.setMechanic("skyTurns", JsonPrimitive(turn.toDouble()))
        tickPoison(run, e.isBoss, log)
        if (e.flag("corpseBloom") && s.poison > 0) {
            val heal = poisonPerTurn(run)
            e.hp = minOf(e.maxHp, e.hp + heal)
            log.add("🌺 The Corpse Bloom drinks your poison and heals $heal HP.")
        }
        if (s.bleedTurns > 0) {
            val d = minOf(4, maxOf(0, run.hp - if (e.isBoss) 0 else 1))
            run.hp -= d; s.bleedTurns -= 1
            log.add("🩸 You bleed for $d.")
        }
        // A fire weapon burns roots.
        val w = run.equippedWeapon
        if (attacking && w != null && (fiery(w.name) || w.extra["element"].asString() == "fire")) burn(run, "Your ${w.name}", log)
        // Regrowth.
        val regrow = e.number("rootHeal")?.toInt()
            ?: e.number("regrow")?.takeIf { !burned(e) }?.toInt()
            ?: if (isVerdana(e) && e.flag("skyPhase3") && !burned(e)) 20 else 0
        if (regrow > 0 && e.hp < e.maxHp) {
            e.hp = minOf(e.maxHp, e.hp + regrow)
            log.add(if (isVerdana(e)) "🌹 Verdana's roots drink from the stone. She regrows $regrow HP." else "🌿 ${e.name} regrows $regrow HP.")
        }
        if (isVerdana(e) && !e.flag("skyWarned") && !burned(e) && e.hp.toDouble() <= e.maxHp * 0.45) {
            e.setMechanic("skyWarned", JsonPrimitive(true))
            log.add("🌹 Her roots are reaching into the stone. Burn them (a fire skill, a fire weapon or a Root Torch) before she drops below a third of her health, or she will regrow 20 HP every turn.")
        }
        if (e.flag("gardener") && turn % 3 == 0) {
            if (run.cls == "PlagueDoctor") log.add("🍄 The Gardener plants a Spore Pod. Your bird mask filters the spores.")
            else { log.add("🍄 The Gardener plants a Spore Pod. It bursts in your face."); addPoison(run, 1, "a Spore Pod", log) }
        }
        if (e.flag("sweep") && turn % 3 == 0) {
            sky(run).bleedTurns = 3
            log.add("🪓 The Groundskeeper sweeps the pruning hook low. You're bleeding: 4 a turn for 3 turns.")
        }
        val why = run.sky?.loseTurn
        if (why != null) {
            sky(run).loseTurn = null
            log.add(when (why) {
                "sleep" -> "💤 You shake off the sleep. Your turn is gone."
                "gust" -> "🌪️ The gust knocks you off your feet. Your turn is gone."
                "ivy" -> "🌿 You tear yourself free of the ivy. Your turn is gone."
                else -> "🌳 You break free of the grip. Your turn is gone."
            })
            return true
        }
        if (e.flag("kingGust") && turn % 3 == 0) {
            when (run.race) {
                "Goliath" -> log.add("🌪️ The King calls a gust. You don't move. Mountain Born.")
                "Jinn" -> log.add("🌪️ The King calls a gust. You scatter into smoke and gather again, untouched.")
                else -> { sky(run).loseTurn = "gust"; log.add("🌪️ The Windbroken King calls a gust! You'll lose your next action.") }
            }
        }
        return false
    }

    /** Your damage landing (dealDamage): thorn walls, stone moss, bark, thorns. */
    internal fun onDamage(run: Run, dmg: Int, log: MutableList<String>): Int {
        if (!inSky(run) || dmg <= 0) return dmg
        val e = run.enemy ?: return dmg
        var d = dmg
        if (isVerdana(e) && e.flag("skyThornwall")) {
            e.setMechanic("skyThornwall", JsonPrimitive(false))
            log.add("🌹 You cut through the wall of thorns. Her attacks are back to full strength, but she's exposed.")
            return 0
        }
        val g = e.number("gargoyle")
        val bark = e.number("bark")
        if (g != null && (e.number("skyGargoyleHits") ?: 0.0).toInt() < g.toInt()) {
            e.setMechanic("skyGargoyleHits", JsonPrimitive((e.number("skyGargoyleHits") ?: 0.0) + 1))
            d -= d / 2
            log.add("🗿 The moss is hard as stone. Half damage ($d).")
        } else if (bark != null && !burned(e)) {
            if (d >= 20) { e.setMechanic("skyBurned", JsonPrimitive(true)); log.add("🛡️ Your blow splits the Verdant Knight's bark armor!") }
            else { val b = minOf(bark.toInt(), d - 1); d -= b; if (b > 0) log.add("🛡️ The bark armor blocks $b damage.") }
        }
        val th = e.number("thorns")
        if (th != null && run.hp > 1) {
            val t = minOf(th.toInt(), run.hp - 1)
            run.hp -= t
            log.add("🌱 The thorns cut you for $t.")
        }
        if (run.equippedWeapon?.extra?.get("skyItem").asString() == "verdantBlade") {
            e.dotDamage = maxOf(e.dotDamage, 3); e.dotTurns = maxOf(e.dotTurns, 3)
        }
        // Verdana's phases (two thirds and one third).
        if (isVerdana(e)) {
            val left = e.hp - d
            if (!e.flag("skyPhase2") && left.toDouble() <= e.maxHp * 0.66) {
                e.setMechanic("skyPhase2", JsonPrimitive(true)); e.setMechanic("skyThornwall", JsonPrimitive(true))
            }
            if (!e.flag("skyPhase3") && left.toDouble() <= e.maxHp * 0.33) e.setMechanic("skyPhase3", JsonPrimitive(true))
        }
        return d
    }

    /** Before the enemy's hit: the thorn wall halves Verdana's attacks. */
    internal fun attackMultiplier(run: Run): Double {
        val e = run.enemy
        return if (inSky(run) && e != null && isVerdana(e) && e.flag("skyThornwall")) 0.5 else 1.0
    }

    /** The hit about to land: Aarakocra dodges, the Plague Doctor's trait, the Goliath's Stone's Endurance. */
    internal fun incoming(run: Run, taken: Int, dice: Dice, log: MutableList<String>): Int {
        if (taken <= 0) return taken
        var t = taken
        // 12.3 Aarakocra: Hollow Bones, +8% dodge.
        if (run.race == "Aarakocra" && dice.chance(0.08)) {
            log.add("🪶 You flap out of the way — dodged!")
            return 0
        }
        // 12.3 Plague Doctor's trait: enemies it has poisoned hit 15% softer.
        val e = run.enemy
        if (run.cls == "PlagueDoctor" && run.raceTraits && e != null && e.dotTurns > 0) t = jsRound(t * 0.85)
        if (run.race == "Goliath" && run.sky?.stoneUsed != true && t.toDouble() >= run.maxHp * 0.15) {
            sky(run).stoneUsed = true
            log.add("🗿 Stone's Endurance — you take the blow like a mountain. Damage halved.")
            return jsRound(t / 2.0)
        }
        return t
    }

    /** After the enemy's hit: poison, strangling, sleep. */
    internal fun afterAttack(run: Run, taken: Int, dice: Dice, log: MutableList<String>) {
        if (!inSky(run) || taken <= 0 || run.hp <= 0) return
        val e = run.enemy ?: return
        val p = e.number("poisonChance")
        if (isVerdana(e)) addPoison(run, 1, "her vines", log)
        else if (p != null && dice.chance(p)) addPoison(run, (e.number("poisonStacks") ?: 1.0).toInt(), e.name, log)
        if (e.flag("strangle") && !e.flag("skyStrangled") && dice.chance(0.35)) {
            e.setMechanic("skyStrangled", JsonPrimitive(true))
            sky(run).loseTurn = "strangle"
            log.add("🌳 The Strangler Fig wraps around you! You'll spend your next turn breaking free.")
        }
        val sl = e.number("sleepChance")
        if (sl != null && run.sky?.loseTurn == null && dice.chance(sl)) {
            sky(run).loseTurn = "sleep"
            log.add("💤 The pollen gets in your eyes. You fall asleep for a moment.")
        }
    }

    /** A kill: spore bursts, harpy gusts, Root Torches, Verdana's seed. Returns achievement stats to count. */
    internal fun onKill(run: Run, e: Enemy, dice: Dice, log: MutableList<String>): List<String> {
        if (!inSky(run)) return emptyList()
        val earned = mutableListOf<String>()
        e.number("burstPoison")?.let { b ->
            if (run.cls == "PlagueDoctor") log.add("🍄 The Spore Drifter bursts. Your bird mask filters the cloud.")
            else { log.add("🍄 The Spore Drifter bursts into a poison cloud!"); addPoison(run, b.toInt(), "the spore cloud", log) }
        }
        val g = e.number("harpyGust")
        if (g != null && run.race != "Goliath" && run.race != "Jinn" && dice.chance(g)) {
            val d = minOf(6, maxOf(0, run.hp - 1)); run.hp -= d
            log.add("🦅 The harpy's last gust slams you into a wall. You take $d damage.")
        }
        if (e.flag("gardener") && dice.chance(0.35)) {
            run.inventory.add(rootTorch); log.add("🔥 The Hollow Gardener drops a Root Torch.")
        }
        if (isVerdana(e)) {
            run.inventory.add(seed)
            log.add("🌰 A single seed falls from Verdana's last root: the Seed of the Undying.")
            earned.add("skyVerdanaKills")
            if (run.sky?.rootsBurnedEarly == true) earned.add("skyRootsBurnedEarly")
            if (run.sky?.antidoteUsed != true) earned.add("skyNoAntidoteWins")
            val s = sky(run); s.poison = 0; s.poisonTurns = 0
        } else if (dice.chance(0.08)) {
            run.inventory.add(antidote); log.add("🧴 You find an Antidote.")
        }
        return earned
    }

    /** Seed of the Undying: once a run, a killing blow leaves you at 1 HP. */
    internal fun seedSaves(run: Run, log: MutableList<String>): Boolean {
        // No revives on Impossible.
        if (run.hp > 0 || run.difficulty == Difficulty.IMPOSSIBLE || run.sky?.seedUsed == true || !has(run, "seed")) return false
        sky(run).seedUsed = true
        run.hp = 1
        log.add("🌰 The Seed of the Undying cracks open. Roots hold you together. You stand at 1 HP.")
        return true
    }

    // Items

    internal fun use(run: Run, i: Int): Inventory.Outcome? {
        return when (run.inventory[i].extra["skyItem"].asString() ?: return null) {
            "antidote" -> {
                val s = run.sky
                if (s == null || s.poison <= 0) return Inventory.Outcome("You aren't poisoned. Keep the Antidote for later.", used = false)
                run.inventory.removeAt(i)
                s.poison = 0; s.poisonTurns = 0; s.antidoteUsed = true
                Inventory.Outcome("🧴 You drink the Antidote. The poison is gone.")
            }
            "rootTorch" -> {
                val e = run.enemy
                if (!run.inCombat || e == null) return Inventory.Outcome("Use the Root Torch in a fight, against something with roots.", used = false)
                if (!roots(e)) return Inventory.Outcome("This enemy has no roots to burn.", used = false)
                if (burned(e)) return Inventory.Outcome("Its roots are already burned.", used = false)
                run.inventory.removeAt(i)
                val log = mutableListOf<String>()
                burn(run, "The Root Torch", log)
                Inventory.Outcome(log.joinToString(" "))
            }
            else -> null
        }
    }

    // Rooms: plants and wind

    /** A plant or a gust instead of the room (1 in 6 wind, 15% plants, more as the garden grows). */
    fun hazard(run: Run, dice: Dice): String? {
        if (!inSky(run) || run.floor >= 10) return null
        val stage = (run.sky?.gardenStage ?: 0).toDouble()
        val x = dice.roll(0..9999) / 10000.0
        if (x < 1.0 / 6) {
            if (run.floor <= 8 && dice.chance(0.18)) return "sky-edge"
            return "sky-gust"
        }
        if (x < 1.0 / 6 + 0.15 + stage * 0.05) {
            val p = dice.roll(0..99)
            return if (p < 30) "sky-ivy" else if (p < 60) "sky-spore" else if (p < 88) "sky-thornwall" else "sky-siren"
        }
        return null
    }

    internal fun safeFall(run: Run) = run.race == "Aarakocra" || has(run, "featherfall")

    fun event(id: String, run: Run? = null): Encounters.Event? {
        val goliath = run?.race == "Goliath"
        fun ev(title: String, text: String, choices: List<String>) = Encounters.Event(id, title, text, choices, 0, null)
        return when (id) {
            "sky-gust" -> if (goliath) ev("🌪️ A Gust", "The wind tears at you, but you don't move. Mountain Born.", listOf("Walk on"))
                else ev("🌪️ A Gust", "The wind tears at you! Brace yourself, or let it carry you ahead?", listOf("Brace (lose 5 HP)", "Let it carry you"))
            "sky-edge" -> {
                val safe = run?.let(::safeFall) ?: false
                ev("🌪️ The Edge", "The floor crumbles under you and the wind pulls you over the edge. You fall to the floor below." +
                    if (safe) " You won't be hurt." else "", listOf(if (safe) "Glide down" else "Fall"))
            }
            "sky-ivy" -> ev("🌿 Strangling Ivy", "Ivy wraps around your legs. You'll spend your next action in a fight tearing free.", listOf("Pull free"))
            "sky-spore" -> ev("🍄 Spore Pod", "A fat spore pod swells on the wall. It's about to burst.", listOf("Hold your breath and move on", "Search anyway"))
            "sky-thornwall" -> ev("🌹 Thornwall", "A wall of thorns blocks the room. Cut through it, or go around and leave the room unsearched?",
                listOf("Cut through (take 8 damage)", "Go around"))
            "sky-siren" -> ev("🌸 Siren Bloom", "A huge flower with a sweet, heavy smell. Breathing it in would heal you… probably.",
                listOf("Breathe it in (+15 HP, 2 poison)", "Ignore it"))
            else -> null
        }
    }

    internal fun hurt(run: Run, n: Int): Int { val d = minOf(n, maxOf(0, run.hp - 1)); run.hp -= d; return d }

    /** The choice for a plant or a gust: the outcome, whether you fall to the next floor, and whether the wind carried you past. */
    fun choose(id: String, choice: Int, run: Run): Triple<Encounters.Outcome, Boolean, Boolean> {
        val log = mutableListOf<String>()
        var fall = false; var carried = false
        when (id) {
            "sky-gust" -> when {
                choice == 0 && run.race == "Goliath" -> log.add("🌪️ You walk on through the wind.")
                choice == 0 -> log.add("🌪️ You brace against the wind. You take ${hurt(run, 5)} damage.")
                else -> { log.add("🌪️ The wind carries you past this room."); carried = true }
            }
            "sky-edge" -> {
                sky(run).falls += 1
                if (safeFall(run)) log.add("🪶 You land softly on the floor below.")
                else log.add("💥 You hit the ground hard. You take ${hurt(run, jsRound(run.maxHp * 0.10))} damage.")
                fall = true
            }
            "sky-ivy" -> if (run.race == "Goliath" || run.cls == "Artificer") log.add("🌿 You rip the ivy off without breaking stride.")
                else { sky(run).loseTurn = "ivy"; log.add("🌿 The ivy holds on. Your next action in a fight goes to tearing free.") }
            "sky-spore" -> if (choice == 0) { log.add("🍄 You hold your breath and slip past."); run.searched = true }
                else if (run.cls == "PlagueDoctor") log.add("🍄 The pod bursts. Your bird mask filters every spore.")
                else addPoison(run, 1, "the spores", log)
            "sky-thornwall" -> if (choice == 0) log.add("🌹 You hack through the thorns. You take ${hurt(run, 8)} damage.")
                else { log.add("🌹 You go the long way around."); run.searched = true }
            "sky-siren" -> if (choice == 0) {
                run.hp = minOf(run.maxHp, run.hp + 15)
                log.add("🌸 Warmth floods through you. +15 HP.")
                addPoison(run, 2, "the Siren Bloom", log)
            } else log.add("🌸 You leave the flower alone. It turns to watch you go.")
            else -> log.add("🌸 You leave the flower alone. It turns to watch you go.")
        }
        val out = Encounters.Outcome(log.joinToString(" "))
        if ((run.sky?.falls ?: 0) >= 3 && fall) out.stat = "skyFeatherweight"
        return Triple(out, fall, carried)
    }
}
