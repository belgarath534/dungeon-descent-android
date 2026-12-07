package com.dungeon.descent.core

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** 12.4: damage types (DamageTypes.swift). The game never says "super effective": the number shows it. */
enum class DamageType {
    physical, fire, ice, storm, poison, holy, arcane, corruption;

    val icon get() = when (this) {
        physical -> "⚔️"; fire -> "🔥"; ice -> "❄️"; storm -> "⚡"; poison -> "☠️"; holy -> "✨"; arcane -> "🔮"; corruption -> "🌑"
    }

    /** "fire damage", read by TalkBack with the number. */
    val word get() = if (this == physical) "" else name
}

typealias Affinities = Map<DamageType, Double>

object DamageTypes {
    const val veryWeak = 2.5
    const val weak = 1.75
    const val resists = 0.5
    /** Ghosts and spirits: blades pass partly through them. */
    const val slightly = 0.75
    const val immune = 0.0
    /** Absorbs: heals by half the hit (only void things, against Corruption). */
    const val absorbs = -0.5

    /** First match wins, in this order (a fire curse is Corruption). */
    val skillWords: List<Pair<DamageType, List<String>>> = listOf(
        DamageType.corruption to listOf("corrupt", "void", "shadow", "curse", "cursed", "hex", "abyss", "abyssal", "soul", "souls", "dark", "darkness", "doom", "necrotic", "necro", "unholy", "lich", "lichform", "corpse", "death", "decay", "nightmare", "apocalypse"),
        DamageType.holy to listOf("holy", "divine", "smite", "radiant", "sacred", "light", "prayer", "judgment", "judgement", "blessed", "blessing", "consecrat", "heaven", "celestial", "sanctified"),
        DamageType.fire to listOf("fire", "flame", "flames", "burn", "burning", "burns", "ember", "embers", "inferno", "blaze", "blazing", "ash", "magma", "pyre", "scorch", "immolat", "molten", "fireball", "soulfire"),
        DamageType.ice to listOf("ice", "icy", "frost", "freeze", "frozen", "freezing", "cold", "glacier", "glacial", "snow", "rime", "blizzard", "chill"),
        DamageType.storm to listOf("storm", "lightning", "thunder", "shock", "tempest", "wind", "winds", "tornado", "gale", "static", "zap", "cyclone", "tesla", "electric", "thunderstrike"),
        DamageType.poison to listOf("poison", "poisoned", "venom", "venomous", "toxic", "toxin", "plague", "blight", "acid", "spore", "spores", "rot", "flask", "miasma"),
        DamageType.arcane to listOf("arcane", "mana", "spell", "rune", "runes", "time", "astral", "mystic", "ether", "aether", "chrono", "temporal", "magic", "missile"),
    )

    /** Skills whose words say the wrong thing. */
    val skillOverrides: Map<String, DamageType> = mapOf(
        "soulfire" to DamageType.fire,
        "blood rage" to DamageType.physical,
        "shadow step" to DamageType.physical,
        "shadow strike" to DamageType.physical,
        "light step" to DamageType.physical,
        "time out" to DamageType.arcane,
        "deadly poison" to DamageType.poison,
        "backstab" to DamageType.physical,
        "soul surge" to DamageType.arcane,
        "explosive flask" to DamageType.fire,
        "crimson storm" to DamageType.physical,
        "crimson nova" to DamageType.physical,
        "rapid fire" to DamageType.physical,
        "rain of arrows" to DamageType.physical,
        "mana burn" to DamageType.arcane,
        "fever dream" to DamageType.poison,
        "moonfire" to DamageType.holy,
        "sunfire" to DamageType.holy,
        "steam vent" to DamageType.fire,
        "death from afar" to DamageType.physical,
        "hunter's end" to DamageType.physical,
        "remedy" to DamageType.physical,
        "black death" to DamageType.poison,
    )

    /** Words that must match whole ("light" is not "lightning"). Others match a word's start. */
    val wholeWords = setOf("light", "ash", "time", "rot", "hex", "cold", "dark", "soul", "spell", "rune", "wind", "ice", "static", "doom", "death", "decay", "lich")

    fun words(text: String): List<String> = text.lowercase().split(Regex("[^\\p{L}-]+")).filter { it.isNotEmpty() }

    fun matches(words: List<String>, keys: List<String>) =
        keys.any { k -> if (k in wholeWords) k in words else words.any { it.startsWith(k) } }

    /** The type of a skill, from its name, then its description. */
    fun of(skillName: String, desc: String): DamageType {
        skillOverrides[skillName.lowercase()]?.let { return it }
        val n = words(skillName)
        for ((t, keys) in skillWords) if (matches(n, keys)) return t
        val d = words(desc)
        for ((t, keys) in skillWords) if (matches(d, keys)) return t
        return DamageType.physical
    }

    fun of(skill: Skill) = of(skill.name, skill.desc)

    /** Bosses written by hand (the rules below fill in the rest). */
    val bosses: Map<String, Affinities> = mapOf(
        "Malachar the Undying" to mapOf(DamageType.holy to veryWeak, DamageType.corruption to resists, DamageType.poison to resists),
        "Malchar Reborn" to mapOf(DamageType.holy to veryWeak, DamageType.corruption to resists, DamageType.fire to resists),
        "Queen Verdana" to mapOf(DamageType.fire to weak, DamageType.poison to resists),
        "The Root Mother" to mapOf(DamageType.fire to weak, DamageType.poison to resists),
        "The Witch Who Remains" to mapOf(DamageType.holy to weak, DamageType.corruption to resists),
        "The Howling Alpha" to mapOf(DamageType.fire to weak, DamageType.poison to weak),
        "The Time Eater" to mapOf(DamageType.arcane to weak, DamageType.physical to 0.75, DamageType.fire to 0.75, DamageType.ice to 0.75, DamageType.storm to 0.75, DamageType.poison to 0.75, DamageType.holy to 0.75, DamageType.corruption to 0.75),
        "The Void Reaper" to mapOf(DamageType.holy to weak, DamageType.corruption to absorbs),
        "The Shapeshifter" to emptyMap(),
        "The Echo" to mapOf(DamageType.holy to weak, DamageType.physical to slightly),
        "The House Itself" to mapOf(DamageType.fire to weak, DamageType.holy to weak, DamageType.physical to resists),
        "Leviathan of the Deep" to mapOf(DamageType.storm to weak, DamageType.fire to resists),
        "The Leviathan" to mapOf(DamageType.storm to weak, DamageType.fire to resists, DamageType.ice to resists),
        "The Leviathan Eye" to mapOf(DamageType.storm to veryWeak, DamageType.fire to resists),
        "The Drowned God" to mapOf(DamageType.storm to weak, DamageType.holy to weak, DamageType.fire to resists),
    )

    /** Name words, first match per type wins. */
    val nameRules: List<Pair<List<String>, Affinities>> = listOf(
        listOf("void", "shadow", "abyss", "umbral", "null", "rift", "hollow-born") to mapOf(DamageType.holy to weak, DamageType.corruption to absorbs),
        listOf("angel", "saint", "priest", "seraph", "holy", "paladin", "abbot", "choir", "templar", "cleric", "nun") to mapOf(DamageType.corruption to veryWeak, DamageType.holy to resists),
        listOf("frost", "ice", "icy", "snow", "glacier", "glacial", "rime", "frozen", "winter", "khyros", "yeti", "blizzard") to mapOf(DamageType.fire to weak, DamageType.ice to immune),
        listOf("flame", "fire", "ember", "ash", "ashen", "magma", "infernal", "cinder", "pyre", "pyrax", "scorching", "burning", "molten", "lava", "salamander", "imp") to mapOf(DamageType.ice to weak, DamageType.fire to immune),
        listOf("storm", "thunder", "lightning", "sky", "wind", "gale", "tempest", "harpy") to mapOf(DamageType.ice to weak, DamageType.storm to resists),
        listOf("drowned", "tide", "deep", "leviathan", "kraken", "eel", "siren", "water", "sunken", "abyssal") to mapOf(DamageType.storm to weak, DamageType.fire to resists),
        listOf("plant", "vine", "thorn", "bloom", "root", "fig", "moss", "spore", "fungal", "mushroom", "briar", "bramble", "flower", "blossom", "treant", "pollen", "verdant") to mapOf(DamageType.fire to weak, DamageType.poison to resists),
        listOf("golem", "construct", "armored", "armoured", "stone", "iron", "colossus", "statue", "gargoyle", "sentinel", "engine", "siege") to mapOf(DamageType.physical to resists, DamageType.storm to weak),
        listOf("skeleton", "bone", "bones", "skull", "lich", "zombie", "ghoul", "corpse", "revenant", "wight", "mummy", "undying", "deathless", "grave") to mapOf(DamageType.holy to weak, DamageType.poison to immune, DamageType.ice to resists),
        listOf("ghost", "wraith", "spirit", "phantom", "specter", "spectre", "banshee", "shade", "wisp", "haunt", "poltergeist", "apparition") to mapOf(DamageType.holy to weak, DamageType.physical to slightly),
        listOf("demon", "devil", "fiend", "hellhound", "succubus") to mapOf(DamageType.holy to weak, DamageType.fire to resists),
        listOf("wolf", "spider", "rat", "bat", "boar", "bear", "beast", "hound", "serpent", "snake", "swarm", "crawler", "scorpion", "beetle", "worm") to mapOf(DamageType.fire to weak, DamageType.poison to weak),
    )

    val typeRules: Map<String, Affinities> = mapOf(
        "undead" to mapOf(DamageType.holy to weak, DamageType.poison to immune, DamageType.ice to resists),
        "spirit" to mapOf(DamageType.holy to weak, DamageType.physical to slightly),
        "beast" to mapOf(DamageType.fire to weak, DamageType.poison to weak),
        "demon" to mapOf(DamageType.holy to weak, DamageType.fire to resists),
        "elemental" to mapOf(DamageType.storm to weak),
    )

    val dungeonRules: Map<String, Affinities> = mapOf(
        "The Ashbound Wastes" to mapOf(DamageType.fire to resists, DamageType.ice to weak),
        "The Infernal Descent" to mapOf(DamageType.fire to resists, DamageType.ice to weak),
        "Frosthold Abyss" to mapOf(DamageType.ice to resists, DamageType.fire to weak),
        "The Sunken Archives" to mapOf(DamageType.storm to weak),
        "The Abyssal Deep" to mapOf(DamageType.storm to weak, DamageType.holy to weak),
        "The Shadow World" to mapOf(DamageType.holy to weak),
        "The Hollow" to mapOf(DamageType.holy to weak),
        "The Whispering Forest" to mapOf(DamageType.fire to weak),
        "The Sky Ruins" to mapOf(DamageType.fire to weak, DamageType.poison to resists),
        "Crypt of Malachar" to mapOf(DamageType.holy to weak),
    )

    /** Creature types from the Bestiary (by enemy name), from bestiary.json. */
    var creatureTypes: Map<String, String> = BestiaryData.creatureTypes

    /** Everything one enemy is weak or strong to. */
    fun affinities(enemy: Enemy, dungeon: String): Affinities {
        val name = baseName(enemy.name)
        bosses[name]?.let { return guarded(it) }
        val out = linkedMapOf<DamageType, Double>()
        fun fill(a: Affinities) { for ((t, v) in a) if (t !in out) out[t] = v }
        val w = words(name)
        for ((keys, a) in nameRules) if (matches(w, keys)) fill(a)
        (creatureTypes[name] ?: if (name in Bestiary.undeadNames) "undead" else null)?.let { t -> typeRules[t]?.let(::fill) }
        dungeonRules[dungeon]?.let(::fill)
        return guarded(out)
    }

    /** No enemy is immune to more than one type, and Physical is never worse than ×0.5. */
    fun guarded(a: Affinities): Affinities {
        val m = a.toMutableMap()
        m[DamageType.physical]?.let { if (it < resists) m[DamageType.physical] = resists }
        val immunities = DamageType.entries.filter { m[it] == immune }
        for (t in immunities.drop(1)) m[t] = resists
        return m
    }

    /** "Cursed Frost Wraith" and other prefixed names are the same enemy. */
    fun baseName(n: String): String {
        for (p in listOf("Cursed ", "Elite ", "Ancient ", "Enraged ", "Corrupted ")) if (n.startsWith(p)) return n.drop(p.length)
        return n
    }

    fun multiplier(type: DamageType, against: Enemy, dungeon: String) = affinities(against, dungeon)[type] ?: 1.0

    /**
     * The damage after the enemy's weakness or resistance. Absorbing heals the
     * enemy (returns 0). Immune still takes 1. Records what the player learned.
     */
    fun apply(dmg: Int, type: DamageType, e: Enemy, run: Run, sp: Int? = null, dice: Dice, log: MutableList<String>): Int {
        if (dmg <= 0) return dmg
        val m = multiplier(type, e, run.dungeon)
        learn(run, e.name, type, m)
        if (m < 0) {
            val heal = Math.round(dmg * -m).toInt()
            e.hp = minOf(e.maxHp, e.hp + heal)
            log.add("${type.icon} ${e.name} drinks in the ${type.name}. It heals $heal HP.")
            return 0
        }
        var d = dmg
        val bonus = CorruptionDamage.damageBonus(run)
        if (bonus != 1.0) d = jsRound(d * bonus)
        if (m != 1.0) d = maxOf(1, jsRound(d * m))
        d = Races.jinnDealt(run, d, type, e)
        if (type == DamageType.corruption) CorruptionDamage.onHit(run, e, d, sp, m >= veryWeak, log)
        CorruptionDamage.loseControl(run, dice, log)
        return d
    }

    /** The Bestiary remembers each type you've hit an enemy with, and how it took it. */
    fun learn(run: Run, enemy: String, type: DamageType, m: Double) {
        val key = baseName(enemy)
        val all = (run.learnedAffinities ?: emptyMap()).toMutableMap()
        val one = (all[key] ?: emptyMap()).toMutableMap()
        if (type.name in one) return
        one[type.name] = m
        all[key] = one
        run.learnedAffinities = all
    }

    /** How the Bestiary says it: "Weak to 🔥 Fire · Resists ❄️ Ice". */
    fun describe(learned: Map<String, Double>): String {
        fun names(f: (Double) -> Boolean) = DamageType.entries.filter { t -> learned[t.name]?.let(f) ?: false }
            .map { "${it.icon} ${it.name.replaceFirstChar(Char::uppercase)}" }
        val parts = mutableListOf<String>()
        val vw = names { it >= veryWeak }; val w = names { it > 1 && it < veryWeak }
        val r = names { it > 0 && it < 1 }; val i = names { it == 0.0 }; val a = names { it < 0 }
        if (vw.isNotEmpty()) parts.add("Very weak to " + vw.joinToString(", "))
        if (w.isNotEmpty()) parts.add("Weak to " + w.joinToString(", "))
        if (r.isNotEmpty()) parts.add("Resists " + r.joinToString(", "))
        if (i.isNotEmpty()) parts.add("Immune to " + i.joinToString(", "))
        if (a.isNotEmpty()) parts.add("Absorbs " + a.joinToString(", "))
        return parts.joinToString(" · ")
    }

    const val learnedKey = "dd_learned_affinities"
    private val learnedSerializer = MapSerializer(String.serializer(), MapSerializer(String.serializer(), Double.serializer()))

    fun learned(store: GameStore): Map<String, Map<String, Double>> =
        store.getItem(learnedKey)?.let { runCatching { GameJson.decodeFromString(learnedSerializer, it) }.getOrNull() } ?: emptyMap()

    /** Adds what this run learned to the saved Bestiary memory. */
    fun remember(run: Run, store: GameStore) {
        val new = run.learnedAffinities?.takeIf { it.isNotEmpty() } ?: return
        val all = learned(store).mapValues { it.value.toMutableMap() }.toMutableMap()
        for ((name, types) in new) {
            val one = all.getOrPut(name) { mutableMapOf() }
            for ((t, v) in types) one.putIfAbsent(t, v)
        }
        store.setItem(learnedKey, GameJson.encodeToString(learnedSerializer, all))
    }

    fun bestiaryLine(name: String, store: GameStore): String? =
        describe(learned(store)[baseName(name)] ?: emptyMap()).ifEmpty { null }
}
