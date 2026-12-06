package com.dungeon.descent.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Character-creation tables (GameData.swift). Names are the exact strings the
// web and iPhone versions save, so saves load on every platform.

/** A race or profession: its saved name and its one-line description. */
data class Option(val id: String, val desc: String)

data class ClassInfo(val id: String, val tagline: String, val maxHp: Int, val atk: IntRange, val def: Int)

@Serializable
enum class Difficulty(val id: String) {
    @SerialName("Wanderer") WANDERER("Wanderer"),
    @SerialName("Ironblood") IRONBLOOD("Ironblood"),
    @SerialName("Condemned") CONDEMNED("Condemned"),
    @SerialName("Forsaken") FORSAKEN("Forsaken"),
    @SerialName("Nightmare") NIGHTMARE("Nightmare"),
    @SerialName("Insane") INSANE("Insane"),
    /** 12.3: one life, no revives, everything stronger, double gold and XP. */
    @SerialName("Impossible") IMPOSSIBLE("Impossible"),
    @SerialName("Endless") ENDLESS("Endless");

    val lives: Int get() = when (this) { WANDERER -> 3; ENDLESS -> 2; else -> 1 }

    /** How much harder enemies hit (doFight's diffMult). */
    val enemyDamageMultiplier: Double
        get() = when (this) {
            NIGHTMARE -> 1.75
            IMPOSSIBLE -> 2.2
            FORSAKEN -> 1.5
            CONDEMNED -> 1.25
            IRONBLOOD -> 1.1
            else -> 1.0
        }

    val summary: String
        get() = when (this) {
            WANDERER -> "3 lives · Normal damage"
            IRONBLOOD -> "1 life · +10% damage"
            CONDEMNED -> "1 life · +25% damage"
            FORSAKEN -> "1 life · +50% damage"
            NIGHTMARE -> "1 life · Nightmare enemies"
            INSANE -> "1 life · Sanity bar"
            IMPOSSIBLE -> "1 life · No revives · Everything stronger"
            ENDLESS -> "Infinite floors · No victory"
        }

    companion object {
        fun of(id: String?): Difficulty = entries.firstOrNull { it.id == id } ?: WANDERER
    }
}

object GameData {
    private fun c(id: String, tag: String, hp: Int, atk: IntRange, def: Int) = ClassInfo(id, tag, hp, atk, def)

    /** Every class in creation order. Classes without their own stats get 100 HP, 6–12 attack, 0 defense. */
    val classes: List<ClassInfo> = listOf(
        c("Warrior", "Frontline Fighter", 120, 8..16, 3),
        c("Monk", "Spiritual Striker", 90, 7..14, 1),
        c("Assassin", "Shadow Predator", 80, 10..18, 0),
        c("Paladin", "Divine Guardian", 130, 6..13, 5),
        c("Naturalist", "Wild Caller", 85, 6..12, 1),
        c("Sorcerer", "Glass Cannon", 70, 12..22, 0),
        c("Necromancer", "Death Wielder", 75, 7..14, 0),
        c("Berserker", "Rage Engine", 110, 9..17, 2),
        c("Bard", "Silver Tongue", 80, 6..12, 1),
        c("Alchemist", "Master Brewer", 85, 7..14, 1),
        c("BloodKnight", "Blood Harvester", 100, 10..20, 2),
        c("Druid", "Nature's Bond", 95, 7..14, 2),
        c("Warlock", "Soul Drainer", 75, 9..17, 0),
        c("DeathKnight", "Undying Resolve", 115, 8..16, 4),
        c("Ranger", "Swift Hunter", 90, 9..17, 1),
        c("Sentinel", "Unbreakable Wall", 145, 5..11, 7),
        c("Cleric", "Sacred Healer", 105, 6..12, 3),
        c("Wizard", "Arcane Scholar", 60, 14..24, 0),
        c("Elementalist", "", 100, 6..12, 0),
        c("VoidWalker", "", 100, 6..12, 0),
        c("ShadowMage", "", 100, 6..12, 0),
        c("TimeMage", "", 100, 6..12, 0),
        c("Shaman", "", 100, 6..12, 0),
        c("Arcanist", "", 100, 6..12, 0),
        c("PlagueDoctor", "The Cure Is Worse", 95, 7..14, 2),
        c("Artificer", "Built, Not Born", 100, 6..12, 3),
    )

    fun classInfo(id: String): ClassInfo = classes.firstOrNull { it.id == id } ?: c(id, "", 100, 6..12, 0)

    val races: List<Option> = listOf(
        Option("Human", "Adaptable · +All Stats"),
        Option("Elf", "+AGI +INT"),
        Option("Dwarf", "+STR +DEF"),
        Option("Orc", "+STR+STR -DEF"),
        Option("Tiefling", "+LCK +INT"),
        Option("Shade", "+AGI +LCK"),
        Option("Vampire", "Drain 5 HP per kill"),
        Option("Goblin", "+25% gold"),
        Option("Angel", "+1 extra life"),
        Option("Demon", "+15% damage dealt and taken"),
        Option("Golem", "+5 defense · Immune to status"),
        Option("Halfling", "+LCK+LCK -STR"),
        Option("Dragonborn", "10% burn damage · Scales with floor"),
        Option("Gnome", "+INT +LCK · Skills cost less SP"),
        Option("Merfolk", "+AGI · Bonus in Sunken Archives · Potions +heal"),
        Option("Aarakocra", "Glide · +8% dodge · −10% HP"),
        Option("Goliath", "+15% HP · Stone's Endurance"),
        Option("Jinn", "+INT · Fire and wind +20% · Turns to smoke"),
    )

    val professions: List<Option> = listOf(
        Option("Blacksmith", "Armor and Weapon Durability"),
        Option("Herbalist", "Potions twice as effective"),
        Option("Scholar", "Trap and Curse Detection"),
        Option("Mercenary", "Starting Gold +1 Weapon"),
        Option("Gravedigger", "Undead Resistance"),
        Option("Thief", "Hidden Loot Discovery"),
        Option("Pilgrim", "Holy Relic · +15% XP"),
        Option("Grave Robber", "Start with 50g · Bonus loot"),
    )

    /** Dungeons in unlock order. Finishing one unlocks the next. */
    val dungeons = listOf(
        "Crypt of Malachar", "The Ashbound Wastes", "Frosthold Abyss", "The Sunken Archives", "The Hollow",
        "The Whispering Forest", "The Infernal Descent", "The Abyssal Deep", "The Shadow World", "The Sky Ruins",
    )

    const val maxCharacters = Int.MAX_VALUE
}
