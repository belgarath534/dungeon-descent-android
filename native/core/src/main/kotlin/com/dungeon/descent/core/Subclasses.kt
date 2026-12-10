package com.dungeon.descent.core

import com.dungeon.descent.core.Progression.Stat.AGILITY
import com.dungeon.descent.core.Progression.Stat.DEFENSE
import com.dungeon.descent.core.Progression.Stat.INTELLIGENCE
import com.dungeon.descent.core.Progression.Stat.LUCK
import com.dungeon.descent.core.Progression.Stat.STAMINA
import com.dungeon.descent.core.Progression.Stat.STRENGTH

/**
 * SUBCLASS SYSTEM (Subclass.swift): at level 5 every class picks one of two
 * paths for the rest of the run. Each gives level points' worth of stats and a passive.
 */
data class Subclass(
    val id: String, val name: String, val icon: String, val desc: String, val passive: String,
    val stats: List<Pair<Progression.Stat, Int>>,
    /** The web version's apply() log line. */
    val chosenLine: String,
)

object Subclasses {
    private fun s(id: String, name: String, icon: String, desc: String, passive: String,
                  stats: List<Pair<Progression.Stat, Int>>, line: String) = Subclass(id, name, icon, desc, passive, stats, line)

    /** SUBCLASSES. The web's "spirit" and "vitality" count as Intelligence and Stamina. */
    val all: Map<String, List<Subclass>> = mapOf(
        "Warrior" to listOf(
            s("warlord", "Warlord", "👑", "Every kill gives +2 ATK for the rest of the floor. Commander energy. Built for momentum.",
              "Kill Streak — +2 ATK per kill, resets each floor.", listOf(STRENGTH to 2, STAMINA to 1), "👑 Warlord path chosen. Every kill fuels your strength."),
            s("gladiator", "Gladiator", "⚔️", "+20% crit chance. Critical hits deal 2.5x damage instead of 1.8x. Built for the arena.",
              "Arena Fighter — crits hit harder.", listOf(STRENGTH to 2, AGILITY to 1), "⚔️ Gladiator path chosen. Your crits are devastating."),
        ),
        "Monk" to listOf(
            s("iron-fist", "Iron Fist", "👊", "+20% damage when no weapon equipped. Pure discipline and bare knuckle mastery.",
              "Unarmed Mastery — hits harder without weapons.", listOf(STRENGTH to 2, AGILITY to 1), "👊 Iron Fist path chosen. Your fists are your weapons."),
            s("wind-walker", "Wind Walker", "💨", "Dodge chance +15%. First attack every combat always crits. Speed is your armor.",
              "Swift Step — dodge hits, strike first.", listOf(AGILITY to 3), "💨 Wind Walker path chosen. You move before they see you."),
        ),
        "Assassin" to listOf(
            s("shadow", "Shadow", "🌑", "Guaranteed first strike every combat. First hit always crits. Strike before they know you are there.",
              "Ambush — always strike first for a guaranteed crit.", listOf(AGILITY to 2, STRENGTH to 1), "🌑 Shadow path chosen. They will never see you coming."),
            s("poisoner", "Poisoner", "🐍", "Every attack applies poison for 4 damage per turn for 3 turns. Stacks with each hit.",
              "Venom — every strike poisons.", listOf(AGILITY to 1, LUCK to 2), "🐍 Poisoner path chosen. Your blade carries death."),
        ),
        "Paladin" to listOf(
            s("crusader", "Crusader", "✝️", "+4 DEF permanently. Undead enemies take 50% more damage from all your attacks.",
              "Holy Armor — divine protection against undead.", listOf(DEFENSE to 2, STAMINA to 1), "✝️ Crusader path chosen. Your faith is your shield."),
            s("avenger", "Avenger", "🔥", "The lower your HP the harder you hit. At 25% HP you deal double damage.",
              "Last Stand — desperation fuels fury.", listOf(STRENGTH to 2, STAMINA to 1), "🔥 Avenger path chosen. Pain makes you stronger."),
        ),
        "Naturalist" to listOf(
            s("druid", "Druid", "🌿", "Heal 6 HP every room entered. Nature sustains and restores you constantly.",
              "Natural Healing — the dungeon heals you.", listOf(STAMINA to 2, DEFENSE to 1), "🌿 Druid path chosen. Nature heals as you walk."),
            s("beast-caller", "Beast Caller", "🐺", "A random beast companion fights with you every floor. Attacks for 8-14 damage per round.",
              "Beast Bond — an ally joins your fight.", listOf(STRENGTH to 1, STAMINA to 2), "🐺 Beast Caller path chosen. The wild answers your call."),
        ),
        "Wizard" to listOf(
            s("archmage", "Archmage", "🔮", "+15 max SP. All skills cost 2 less SP. Spell damage +20%. Pure arcane mastery.",
              "Arcane Focus — more SP, cheaper skills, stronger magic.", listOf(INTELLIGENCE to 3), "🔮 Archmage path chosen. Your arcane power is immense."),
            s("spellblade", "Spellblade", "⚡", "Melee attacks deal bonus arcane damage equal to your current SP divided by 10.",
              "Arcane Strike — your weapon channels magic.", listOf(STRENGTH to 1, INTELLIGENCE to 2), "⚡ Spellblade path chosen. Steel and sorcery combined."),
        ),
        "Ranger" to listOf(
            s("hawkeye", "Hawkeye", "🎯", "Heavy Strike never misses. Precision training eliminates the miss chance entirely.",
              "Perfect Aim — Heavy Strike is now reliable.", listOf(AGILITY to 2, STRENGTH to 1), "🎯 Hawkeye path chosen. Every shot finds its mark."),
            s("trapper", "Trapper", "🪤", "30% chance to stun any enemy on the first hit every combat for 1 turn.",
              "Set the Trap — first hit may stun.", listOf(AGILITY to 2, LUCK to 1), "🪤 Trapper path chosen. Control the fight from the start."),
        ),
        "Necromancer" to listOf(
            s("death-knight-sub", "Death Knight", "💀", "Become undead. Immune to poison. Heal 10 HP per kill. Death feeds your power.",
              "Undead Form — heal from death.", listOf(STAMINA to 2, DEFENSE to 1), "💀 Death Knight path chosen. You have become death."),
            s("soul-reaper", "Soul Reaper", "🌀", "Steal 1 random skill from every elite or boss you defeat. Collect their power.",
              "Soul Harvest — take what they have.", listOf(INTELLIGENCE to 2, LUCK to 1), "🌀 Soul Reaper path chosen. Their power becomes yours."),
        ),
        "Sorcerer" to listOf(
            s("wildfire", "Wildfire", "🔥", "Every attack has 25% chance to explode for double damage. Chaos fuels your magic.",
              "Wild Surge — magic has a mind of its own.", listOf(STRENGTH to 1, INTELLIGENCE to 2), "🔥 Wildfire path chosen. Your magic is gloriously unpredictable."),
            s("elementalist", "Elementalist", "🌊", "+15% damage to all skills. Enemies weak to your element take an extra 25% damage.",
              "Elemental Mastery — elements obey you.", listOf(INTELLIGENCE to 3), "🌊 Elementalist path chosen. The elements are yours to command."),
        ),
        "Warlock" to listOf(
            s("pact-keeper", "Pact Keeper", "📜", "Your patron strengthens you. +5 ATK and +5 DEF as flat permanent bonuses.",
              "Dark Pact — power at a price already paid.", listOf(STRENGTH to 2, DEFENSE to 1), "📜 Pact Keeper path chosen. Your patron is pleased."),
            s("hex-blade", "Hex Blade", "🖤", "Curse enemies on hit. Cursed enemies take +35% damage from all sources for 3 turns.",
              "Hex — every hit curses.", listOf(AGILITY to 1, INTELLIGENCE to 2), "🖤 Hex Blade path chosen. Your strikes carry a curse."),
        ),
        "Sentinel" to listOf(
            s("ironclad", "Ironclad", "🛡️", "Maximum 12 damage per hit no matter what. Nothing breaks through your armor.",
              "Iron Defense — damage is capped.", listOf(DEFENSE to 3), "🛡️ Ironclad path chosen. Nothing can break you."),
            s("bulwark", "Bulwark", "⚔️", "Defending reflects 30% of damage back to the attacker. Your shield is a weapon.",
              "Shield Bash — defense is offense.", listOf(DEFENSE to 2, STRENGTH to 1), "⚔️ Bulwark path chosen. Your shield strikes back."),
        ),
        "Dragonborn" to listOf(
            s("dragon-ascendant", "Dragon Ascendant", "🐉", "Flame breath triggers on every attack. 20% chance to burn for 8 damage per turn.",
              "Ancient Fire — flames follow every strike.", listOf(STRENGTH to 2, STAMINA to 1), "🐉 Dragon Ascendant path chosen. Your blood burns."),
            s("ancient-blood", "Ancient Blood", "🌟", "+25 max HP. Completely immune to fire damage. Your heritage protects you.",
              "Dragon Blood — fire cannot touch you.", listOf(STAMINA to 3), "🌟 Ancient Blood path chosen. Your heritage awakens."),
        ),
        "Alchemist" to listOf(
            s("brewmaster", "Brewmaster", "⚗️", "Potions heal double. You start every dungeon with 2 extra potions. Never run dry.",
              "Master Brewer — potions are your specialty.", listOf(STAMINA to 2, LUCK to 1), "⚗️ Brewmaster path chosen. Your potions are twice as potent."),
            s("bomb-thrower", "Bomb Thrower", "💣", "Once per floor throw a bomb dealing 60 unblockable damage. Recharges each floor.",
              "Explosive Expert — one bomb per floor.", listOf(STRENGTH to 1, INTELLIGENCE to 2), "💣 Bomb Thrower path chosen. Handle with care."),
        ),
        "DeathKnight" to listOf(
            s("plague-bearer", "Plague Bearer", "☠️", "Your attacks have 25% chance to spread disease. Diseased enemies take 5 damage per turn.",
              "Pestilence — disease spreads from your touch.", listOf(INTELLIGENCE to 1, LUCK to 2), "☠️ Plague Bearer path chosen. Disease is your weapon."),
            s("undying", "Undying", "💜", "When you would die, survive at 1 HP once per dungeon. Death refuses you.",
              "Deathless — one free revival per run.", listOf(STAMINA to 2, DEFENSE to 1), "💜 Undying path chosen. You cannot be killed easily."),
        ),
        "Bard" to listOf(
            s("battle-hymn", "Battle Hymn", "🎵", "Your songs empower your attacks. +5 ATK for 3 turns after every skill use.",
              "War Song — skills fuel combat power.", listOf(STRENGTH to 2, INTELLIGENCE to 1), "🎵 Battle Hymn path chosen. Your song is a weapon."),
            s("trickster-bard", "Trickster", "🎭", "25% chance any enemy attack misses due to distraction. You are impossible to pin down.",
              "Distraction — they cannot focus on you.", listOf(AGILITY to 2, LUCK to 1), "🎭 Trickster path chosen. Confusion is your armor."),
        ),
        "Cleric" to listOf(
            s("high-priest", "High Priest", "✨", "Divine protection. Take 20% less damage from all sources. Faith shields you.",
              "Divine Shield — faith reduces all damage.", listOf(DEFENSE to 2, STAMINA to 1), "✨ High Priest path chosen. Your faith is your armor."),
            s("smiter", "Smiter", "⚡", "Every 3rd attack deals bonus holy damage equal to your level times 3.",
              "Holy Smite — divine power surges every third strike.", listOf(STRENGTH to 2, INTELLIGENCE to 1), "⚡ Smiter path chosen. Holy power flows through your strikes."),
        ),
        "BloodKnight" to listOf(
            s("vampire-lord", "Vampire Lord", "🩸", "Heal 20% of all damage dealt. The more you hit the more you heal.",
              "Life Drain — combat heals you.", listOf(STAMINA to 2, STRENGTH to 1), "🩸 Vampire Lord path chosen. Every strike heals you."),
            s("berserker-sub", "Berserker", "💢", "The more HP you lose the more damage you deal. No cap. Pure rage.",
              "Berserk Rage — pain is power.", listOf(STRENGTH to 3), "💢 Berserker path chosen. Pain makes you stronger."),
        ),
        "Elementalist" to listOf(
            s("firelord", "Firelord", "🔥", "Fire spells deal +60% damage. Enemies you kill with fire leave burning ground that damages the next enemy.",
              "Flame Mastery — fire spells devastate.", listOf(INTELLIGENCE to 3, STRENGTH to 1), "🔥 Firelord path chosen. Everything burns."),
            s("stormcaller", "Stormcaller", "⚡", "Lightning spells chain to nearby enemies for 40% damage. Ice spells freeze enemies for 1 extra turn.",
              "Storm Command — spells chain and freeze.", listOf(INTELLIGENCE to 2, AGILITY to 2), "⚡ Stormcaller path chosen. You command the storm."),
        ),
        "VoidWalker" to listOf(
            s("void-born", "Void Born", "🌑", "Start each run with 3 Void spell scrolls. Void spells deal +50% damage to spirit enemies.",
              "Born of Nothing — void is your home.", listOf(INTELLIGENCE to 3, AGILITY to 1), "🌑 Void Born path chosen. You came from nothing."),
            s("shadow-step", "Phase Walker", "👁️", "20% chance to phase through any attack completely. Void spells have no cooldown on floors 8-10.",
              "Phase Step — reality bends for you.", listOf(AGILITY to 2, INTELLIGENCE to 2), "👁️ Phase Walker path chosen. You exist between moments."),
        ),
        "ShadowMage" to listOf(
            s("dark-arts", "Dark Arts", "🖤", "Shadow spells apply a stacking curse. Each curse reduces enemy ATK by 5. Max 5 stacks.",
              "Cursed Touch — shadows weaken all they touch.", listOf(INTELLIGENCE to 2, AGILITY to 2), "🖤 Dark Arts path chosen. Shadows obey you."),
            s("night-shroud", "Night Shroud", "🌒", "During Night Mode all your attacks deal +35% damage. Shadow spells cost 0 turns to cooldown at night.",
              "Child of Night — darkness is your power.", listOf(AGILITY to 3, INTELLIGENCE to 1), "🌒 Night Shroud path chosen. You thrive in darkness."),
        ),
        "TimeMage" to listOf(
            s("time-lord", "Time Lord", "⏰", "Time Stop and Time Fracture always succeed — no percentage roll. You have mastered time completely.",
              "Temporal Mastery — time obeys you.", listOf(INTELLIGENCE to 3, STAMINA to 1), "⏰ Time Lord path chosen. Time bends to your will."),
            s("paradox", "Paradox", "🔄", "When you die you rewind 1 turn. Once per combat. The paradox saves you from death itself.",
              "Temporal Paradox — death is not the end.", listOf(INTELLIGENCE to 2, STAMINA to 2), "🔄 Paradox path chosen. Death is merely a suggestion."),
        ),
        "Shaman" to listOf(
            s("earthbound", "Earthbound", "🌍", "Earthshake deals +80% damage and always buffs you. Stone enemies take double damage from all your attacks.",
              "Earth Mastery — the ground answers your call.", listOf(STRENGTH to 2, DEFENSE to 2), "🌍 Earthbound path chosen. The earth is your weapon."),
            s("spirit-caller", "Spirit Caller", "🌀", "Summon a spirit companion at the start of each dungeon. It heals you for 8 HP per turn passively.",
              "Spirit Bond — a healer walks beside you.", listOf(INTELLIGENCE to 2, STAMINA to 2), "🌀 Spirit Caller path chosen. Spirits answer your call."),
        ),
        "Arcanist" to listOf(
            s("pure-magic", "Pure Magic", "✨", "All spells cast at 150% effectiveness. No class penalty ever. The purest magic user alive.",
              "Arcane Perfection — magic flows through you perfectly.", listOf(INTELLIGENCE to 4), "✨ Pure Magic path chosen. You are magic incarnate."),
            s("spell-weaver", "Spell Weaver", "🔮", "Can cast 2 spells before cooldown triggers instead of 1. Spell scrolls never fail to learn.",
              "Weave the Arcane — two spells, one breath.", listOf(INTELLIGENCE to 3, AGILITY to 1), "🔮 Spell Weaver path chosen. Two spells flow as one."),
        ),
        // 12.3
        "PlagueDoctor" to listOf(
            s("carrier", "Carrier", "🦠", "Your attacks have a 25% chance to infect. Infected enemies take 5 damage per turn.",
              "Patient Zero — the sickness spreads from your touch.", listOf(INTELLIGENCE to 2, LUCK to 1), "🦠 Carrier path chosen. The sickness spreads."),
            s("apothecary", "Apothecary", "⚗️", "Potions heal 50% more. A doctor knows the right dose.",
              "Right Dose — every potion works harder.", listOf(INTELLIGENCE to 1, STAMINA to 2), "⚗️ Apothecary path chosen. Every potion works harder."),
        ),
        "Artificer" to listOf(
            s("engineer", "Engineer", "🔧", "+4 defense from reinforced plating. Built to last.",
              "Reinforced — your gear takes the hits.", listOf(STAMINA to 2, STRENGTH to 1), "🔧 Engineer path chosen. Built to last."),
            s("demolitionist", "Demolitionist", "💣", "+4 attack. Everything you build explodes eventually.",
              "Blast Radius — your gadgets hit harder.", listOf(STRENGTH to 2, AGILITY to 1), "💣 Demolitionist path chosen. Things go boom."),
        ),
    )

    /** Passives that work through spells (see Spells). */
    val spellPassives = setOf("firelord", "stormcaller", "void-born", "dark-arts", "time-lord", "pure-magic", "spell-weaver")

    val beasts = listOf("🐺" to "wolf", "🐻" to "bear", "🦅" to "hawk", "🐗" to "boar", "🐆" to "panther")

    fun options(cls: String): List<Subclass> = all[cls] ?: emptyList()

    fun current(run: Run): Subclass? { val id = run.subclass ?: return null; return options(run.cls).firstOrNull { it.id == id } }

    /** 12.5: the second class's path. */
    fun current2(run: Run): Subclass? {
        val id = run.subclass2 ?: return null
        val second = run.secondClass ?: return null
        return options(second).firstOrNull { it.id == id }
    }

    /** The class whose level 5 path choice is waiting. */
    fun pendingClass(run: Run): String? {
        if (run.subclass == null && Multiclass.level(run, run.cls) >= Multiclass.pathAt && options(run.cls).isNotEmpty()) return run.cls
        val second = run.secondClass
        if (second != null && Multiclass.isMulticlass(run) && run.subclass2 == null &&
            Multiclass.level(run, second) >= Multiclass.pathAt && options(second).isNotEmpty()) return second
        return null
    }

    fun pending(run: Run) = pendingClass(run) != null

    /** One of the hero's paths (12.5: either class's). */
    fun has(run: Run, id: String) = run.subclass == id || run.subclass2 == id

    fun anyPath(run: Run) = run.subclass != null || run.subclass2 != null

    /** chooseSubclass: stat points, then the path's own bonus. */
    fun choose(run: Run, id: String): List<String> {
        val cls = pendingClass(run) ?: return emptyList()
        val sub = options(cls).firstOrNull { it.id == id } ?: return emptyList()
        if (cls == run.cls) run.subclass = sub.id else run.subclass2 = sub.id
        for ((stat, pts) in sub.stats) repeat(pts) {
            run.levelPoints += 1
            Progression.spend(run, stat)
        }
        when (sub.id) {
            "gladiator" -> run.critBonus += 0.20
            "wind-walker" -> run.critBonus += 0.10
            "crusader", "engineer" -> run.defBonus += 4
            "demolitionist" -> run.atkBonus += 4
            "apothecary" -> run.potionMult *= 1.5
            "archmage" -> { run.maxSp += 15; run.sp = minOf(run.maxSp, run.sp + 15) }
            "pact-keeper" -> { run.atkBonus += 5; run.defBonus += 5 }
            "ancient-blood" -> { run.maxHp += 25; run.hp = minOf(run.maxHp, run.hp + 25) }
            "brewmaster" -> {
                run.potionMult *= 2
                repeat(2) { run.inventory.add(Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "Restores 40 HP.", heal = 40)) }
            }
            "bomb-thrower" -> run.bombReady = true
            "beast-caller" -> run.beast = 0
        }
        return listOf(sub.chosenLine, "${sub.icon} Subclass chosen: ${sub.name}. ${sub.passive}")
    }

    // Combat hooks

    /** Subclass passives on your attack roll. */
    fun attackBonus(run: Run, base: Int, dice: Dice, log: MutableList<String>): Int {
        if (!anyPath(run)) return base
        var a = base
        if (has(run, "iron-fist") && run.equippedWeapon == null) a = jsRound(a * 1.20)
        if (has(run, "avenger") && run.hp <= run.maxHp * 0.25) a = jsRound(a * 2.0)
        if (has(run, "wildfire") && dice.chance(0.25)) { a = jsRound(a * 2.0); log += "🔥 Wild Surge! Double damage!" }
        if (has(run, "berserker-sub")) a += (run.maxHp - run.hp) / 10
        if (has(run, "spellblade")) a += run.sp / 10
        if (has(run, "battle-hymn") && run.battleHymnTurns > 0) { a += 5; run.battleHymnTurns -= 1 }
        if (has(run, "night-shroud") && CoinShop.isNightNow()) a = jsRound(a * 1.35)
        if (has(run, "warlord")) a += run.warlordAtk
        return a
    }

    /** Wind Walker and Shadow: the first attack of every fight is a crit. */
    fun firstStrikeCrit(run: Run): Boolean {
        if (!(has(run, "wind-walker") || has(run, "shadow")) || run.fight.subFirstStrike) return false
        run.fight.subFirstStrike = true
        return true
    }

    fun critMultiplier(run: Run) = if (has(run, "gladiator")) 2.5 else 1.8

    /** Smiter's every-third-attack smite and Crusader's +50% against the undead. */
    fun afterRoll(run: Run, dmg: Int, log: MutableList<String>): Int {
        var d = dmg
        if (has(run, "smiter")) {
            run.smiterCount += 1
            if (run.smiterCount >= 3) {
                run.smiterCount = 0
                d += run.level * 3
                log += "⚡ Holy Smite! +${run.level * 3} holy damage!"
            }
        }
        val e = run.enemy
        if (has(run, "crusader") && e != null && e.name in Bestiary.undeadNames) d = jsRound(d * 1.5)
        return d
    }

    /** On-hit passives once your attack lands. */
    fun onHit(run: Run, dmg: Int, dice: Dice, log: MutableList<String>) {
        if (dmg <= 0 || !anyPath(run)) return
        val e = run.enemy ?: return
        if (e.isDead) return
        fun dot(d: Int, stack: Boolean) {
            e.dotDamage = if (stack && e.dotTurns > 0) minOf(20, e.dotDamage + d) else maxOf(d, if (e.dotTurns > 0) e.dotDamage else 0)
            e.dotTurns = 3
        }
        for (path in run.paths) when {
            path == "poisoner" -> { dot(4, true); log += "🐍 ${e.name} is poisoned!" }
            path == "dragon-ascendant" && dice.chance(0.20) -> { dot(8, false); log += "🐉 Flame breath! ${e.name} is burning!" }
            path == "plague-bearer" && dice.chance(0.25) -> { dot(5, false); log += "☠️ ${e.name} is diseased!" }
            path == "carrier" && dice.chance(0.25) -> { dot(5, false); log += "🦠 ${e.name} is infected!" }
            path == "hex-blade" -> {
                run.fight.vulnerable = maxOf(run.fight.vulnerable, 0.35)
                run.fight.vulnerableTurns = 3
            }
            path == "trapper" && !run.fight.subFirstStrike -> {
                run.fight.subFirstStrike = true
                if (dice.chance(0.30)) { e.stunTurns = maxOf(e.stunTurns, 1); log += "🪤 Trap sprung! ${e.name} is stunned!" }
            }
            path == "vampire-lord" -> run.hp = minOf(run.maxHp, run.hp + maxOf(1, dmg / 5))
        }
        run.enemy = e
    }

    /** Beast Caller's beast joins every round. */
    fun companionAttack(run: Run, dice: Dice, log: MutableList<String>) {
        if (!has(run, "beast-caller")) return
        val e = run.enemy ?: return
        if (e.isDead) return
        val b = beasts[run.beast % beasts.size]
        val dmg = dice.roll(8..14)
        e.hp = maxOf(0, e.hp - dmg)
        run.enemy = e
        log += "${b.first} Your ${b.second} attacks for $dmg damage!"
    }

    /** Damage you take: High Priest, Ironclad, the dodges, and Bulwark's reflection while defending. */
    fun incoming(run: Run, taken: Int, dice: Dice, log: MutableList<String>): Int {
        if (taken <= 0 || !anyPath(run)) return taken
        var t = taken
        if (has(run, "high-priest")) t = jsRound(t * 0.80)
        if (has(run, "ironclad")) t = minOf(t, 12)
        if (has(run, "trickster-bard") && dice.chance(0.25)) { log += "🎭 Distracted! Enemy misses!"; return 0 }
        if (has(run, "wind-walker") && dice.chance(0.15)) { log += "💨 You dodge the attack!"; return 0 }
        if (has(run, "shadow-step") && dice.chance(0.20)) { log += "👁️ You phase through the attack!"; return 0 }
        val e = run.enemy
        if (has(run, "bulwark") && run.defending && e != null) {
            val back = jsRound(t * 0.30)
            if (back > 0) {
                e.hp = maxOf(0, e.hp - back)
                run.enemy = e
                log += "⚔️ Bulwark reflects $back damage!"
            }
        }
        return t
    }

    /** Kills: Warlord's streak, Soul Reaper's stolen skill, Death Knight's heal. */
    fun onKill(run: Run, enemy: Enemy, log: MutableList<String>) {
        for (path in run.paths) when {
            path == "warlord" -> { run.warlordAtk += 2; log += "👑 Warlord: +2 ATK from kill streak!" }
            path == "soul-reaper" && (enemy.isElite || enemy.isBoss) -> {
                val i = run.skillPool.indexOfFirst { it !in run.unlockedSkills && it !in run.skillChoices }
                if (i >= 0) {
                    val stolen = run.skillPool[i]
                    run.skillPool = run.skillPool.toMutableList().also { it.removeAt(i) }
                    run.unlockedSkills = run.unlockedSkills + stolen
                    log += "🌀 Soul Reaper: Stole ${Skills.skill(stolen, run.cls)?.name ?: stolen}!"
                }
            }
            path == "death-knight-sub" -> { run.hp = minOf(run.maxHp, run.hp + 10); log += "💀 Death feeds you — +10 HP." }
        }
    }

    /** Undying (once per run) and Paradox (once per fight). */
    fun cheatDeath(run: Run, hpBefore: Int, log: MutableList<String>): Boolean {
        if (has(run, "undying") && !run.undyingUsed) {
            run.undyingUsed = true
            run.hp = 1
            log += "💜 Undying! Death refused you — you survive at 1 HP!"
            return true
        }
        if (has(run, "paradox") && !run.fight.paradoxUsed) {
            run.fight.paradoxUsed = true
            run.hp = maxOf(1, hpBefore)
            log += "🔄 Paradox! Time rewinds one turn — death never happened."
            return true
        }
        return false
    }

    /** Spirit Caller's spirit heals 8 HP each turn of a fight. */
    fun turnHeal(run: Run, log: MutableList<String>) {
        if (!has(run, "spirit-caller") || !run.inCombat || run.hp <= 0 || run.hp >= run.maxHp) return
        run.hp = minOf(run.maxHp, run.hp + 8)
        log += "🌀 Your spirit heals you for 8 HP."
    }

    /** enterRoom: the Druid heals 6 HP. */
    fun onRoom(run: Run): String? {
        if (!has(run, "druid") || run.hp >= run.maxHp) return null
        run.hp = minOf(run.maxHp, run.hp + 6)
        return "🌿 Nature heals you for 6 HP."
    }

    /** A new floor: the Warlord's streak resets, the bomb recharges and a new beast answers the call. */
    fun onFloor(run: Run, dice: Dice): String? {
        val lines = mutableListOf<String>()
        for (path in run.paths) when (path) {
            "warlord" -> run.warlordAtk = 0
            "bomb-thrower" -> { run.bombReady = true; lines += "💣 Your bomb is ready." }
            "beast-caller" -> {
                run.beast = dice.roll(0..beasts.size - 1)
                val b = beasts[run.beast]
                lines += "${b.first} A ${b.second} answers your call and joins you on this floor."
            }
        }
        return if (lines.isEmpty()) null else lines.joinToString(" ")
    }

    /** Archmage skills cost 2 less. */
    fun skillCostCut(run: Run) = if (has(run, "archmage")) 2 else 0

    /** Archmage +20% and Elementalist +15% skill damage. */
    fun skillDamageBonus(run: Run) = if (has(run, "archmage")) 0.20 else if (has(run, "elementalist")) 0.15 else 0.0

    fun canBomb(run: Run) = has(run, "bomb-thrower") && run.bombReady && run.inCombat && run.enemy != null
}
