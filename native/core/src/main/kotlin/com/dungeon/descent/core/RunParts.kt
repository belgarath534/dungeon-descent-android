package com.dungeon.descent.core

import kotlinx.serialization.Serializable

// The state types a run carries. Each one's game logic is ported with its own
// Swift file; until then the type sits here with its fields.

/** A captured enemy fighting beside you (Home.swift). */
@Serializable
data class Minion(val id: String, val name: String, val icon: String, val atk: Int, val tier: String, val capturedOn: Double)

/** HUNTER MODE (Hunter.swift). */
object Hunter {
    @Serializable
    data class State(
        /** Rooms behind you. */
        var dist: Int = 10,
        /** 2 from floor 2: it found your trail and moves faster. */
        var phase: Int = 1,
        /** Turns taken, for phase 2's extra step every third turn. */
        var turns: Int = 0,
    )
}

/** THE MEDUSA ARC (Medusa.swift). */
object Medusa {
    @Serializable
    data class Arc(var met: Boolean = false, var joined: Boolean = false, var fatherFound: Boolean = false)
}

/** ALCHEMY (Alchemy.swift): potion effects that last beyond one fight. */
object Alchemy {
    @Serializable
    data class Brews(
        var burnNext: Boolean = false, var stunNext: Boolean = false,
        var dodge: Double = 0.0, var dodgeTurns: Int = 0, var mirror: Boolean = false,
        var phantomTurns: Int = 0, var gravityTurns: Int = 0,
        var leech: Double = 0.0, var leechTurns: Int = 0, var rageTurns: Int = 0, var fogTurns: Int = 0,
        var timeStop: Int = 0, var corrDamage: Int = 0, var corrTurns: Int = 0,
    )
}

/** 12.5 PLAYER GRAVES (Graves.swift). */
object Graves {
    /** One fallen hero from the Obituary. */
    @Serializable
    data class Grave(val id: String, val name: String, val cls: String, val dungeon: String, val killedBy: String, val floor: Int)
}

/** 12.5 THE ECHO CHAMBER (EchoChamber.swift). */
object EchoChamber {
    const val id = "echo-chamber"
    const val notes = 4
    const val rounds = 4
    const val maxMisses = 3
    const val listensPerRound = 2
    val noteNames = listOf("Low", "Middle low", "Middle high", "High")

    @Serializable
    data class Game(
        /** The whole song: each round plays the first `length` notes. */
        var pattern: List<Int>,
        var startLength: Int,
        var round: Int = 0,
        var entered: Int = 0,
        var misses: Int = 0,
        var listens: Int = 0,
    ) {
        val length get() = startLength + round
        val notes get() = pattern.take(length)
        val canListen get() = listens < listensPerRound
        val missesLeft get() = maxMisses - misses
    }
}

/** 12.1 COMMUNITY DUNGEONS (CommunityDungeons.swift). */
object CommunityDungeons {
    @Serializable
    data class Dungeon(
        val id: String, var name: String, var desc: String, var creator: String,
        /** The game dungeon it's built on. */
        var base: String,
        var enemies: List<String>,
        var boss: String? = null,
        var rule: String? = null,
        var music: String? = null,
        var likes: Int = 0, var plays: Int = 0, var clears: Int = 0,
        var createdAt: Double = 0.0, var approved: Boolean = true,
    ) {
        fun plural(n: Int, w: String) = "$n $w${if (n == 1) "" else "s"}"
        val summary get() = "$name, by $creator. Built on $base. ${plural(plays, "play")}, ${plural(clears, "clear")}, ${plural(likes, "like")}."
    }
}

/** THE SKY RUINS (SkyRuins.swift). */
object SkyRuins {
    const val name = "The Sky Ruins"
    fun inSky(run: Run) = run.dungeon == name

    @Serializable
    data class State(
        var poison: Int = 0, var poisonTurns: Int = 0, var gardenTurns: Int = 0, var gardenStage: Int = 0,
        /** "strangle", "sleep", "ivy" or "gust": your next action is lost. */
        var loseTurn: String? = null,
        var bleedTurns: Int = 0, var falls: Int = 0, var seedUsed: Boolean = false, var antidoteUsed: Boolean = false,
        var rootsBurnedEarly: Boolean = false, var stoneUsed: Boolean = false,
    )

    /** isSkyRuinsUnlocked: clearing The Shadow World shows the way up. */
    fun unlocked(store: GameStore): Boolean {
        if (store.getItem("dd_dev_mode") == "1" || store.getItem("dd_skyruins_unlocked") == "1") return true
        if (store.getItem("dd_cleared_dungeons")?.contains("The Shadow World") == true) {
            store.setItem("dd_skyruins_unlocked", "1"); return true
        }
        return false
    }
}

/** THE SHADOW WORLD (ShadowWorld.swift). */
object ShadowWorld {
    const val name = "The Shadow World"

    fun unlocked(store: GameStore): Boolean {
        if (store.getItem("dd_dev_mode") == "1" || store.getItem("dd_shadowworld_unlocked") == "1") return true
        if (store.getItem("dd_cleared_dungeons")?.contains("The Abyssal Deep") == true) {
            store.setItem("dd_shadowworld_unlocked", "1"); return true
        }
        return false
    }

    /** Void Cloth: defense equal to your Shadow Corruption. */
    fun armorDefense(run: Run) = if (run.equippedArmor?.name == "Void Cloth") run.shadowCorruption else 0
}

/** LEGACY MODE (Legacy.swift). */
object Legacy {
    const val maxLevel = 50
}

/** Rooms (Rooms.swift). */
object Rooms {
    @Serializable
    enum class Outcome { fight, loot, event }
}

/** CLASS TUNING (CharacterTuning.swift). */
object CharacterTuning {
    /** 12.4: the second class whose skills are mixed in. */
    fun secondClass(ch: PlayerCharacter): String? = ch.extra["secondClass"].asString()?.takeIf { it.isNotEmpty() && it != ch.cls }
}
