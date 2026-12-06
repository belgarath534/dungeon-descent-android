package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/** CORRUPTION MODE (Corruption.swift): every life you lose darkens your soul. */
object Corruption {
    val whispers = listOf(
        "Something in the dark knows your name.",
        "The walls remember everyone who has passed through them. They remember you.",
        "You have been here before. You do not remember it. The dungeon does.",
        "The enemies are not random. They were placed here specifically for you.",
        "You are not the first. The others did not leave.",
        "Your spirit companion has noticed something following you.",
        "The floor beneath you is colder than it should be.",
        "Something has been counting your steps since you entered.",
        "The dungeon is not trying to kill you. It is trying to keep you.",
        "You should turn back. You will not turn back.",
    )

    /** 5% for a life lost on floors 1–3, 7% on 4–6, 10% deeper. */
    fun gain(floor: Int) = if (floor >= 7) 10 else if (floor >= 4) 7 else 5

    /** A life was lost. Returns the new level and what crossing a threshold says. */
    fun lifeLost(run: Run): Pair<Int, List<String>>? {
        val prev = run.corruption ?: return null
        val now = minOf(100, prev + gain(run.floor))
        run.corruption = now
        return now to (listOf("☠ Corruption increases by ${now - prev}%. Total: $now%.") + thresholds(prev, now))
    }

    fun thresholds(prev: Int, now: Int): List<String> = buildList {
        if (prev < 25 && now >= 25) add("⚠ Your corruption reaches 25%. The dungeon begins to whisper.")
        if (prev < 50 && now >= 50) add("⚠ Corruption 50%. Something has noticed you. The Corrupted Hunter is coming.")
        if (prev < 75 && now >= 75) add("⚠ Corruption 75%. Your skills are turning against you.")
        if (prev < 100 && now >= 100) add("☠ Your soul is fully corrupted. You have become something the dungeon fears. From your next run, every run is a Corruption Run.")
    }

    /** What's in effect, said when a run starts. */
    fun status(run: Run): String? {
        val c = run.corruption?.takeIf { it > 0 } ?: return null
        if (c >= 100) {
            return "☠ YOU ARE THE DUNGEON NOW. Corruption Run: enemies fear you, gold drops doubled, a legendary reward awaits at the boss. Your skills may backfire, and the Corrupted Hunter stalks you."
        }
        var s = "☠ Corruption: $c%."
        if (c >= 25) s += " The dungeon whispers."
        if (c >= 50) s += " The Corrupted Hunter stalks you."
        if (c >= 75) s += " Your skills may backfire."
        return s
    }

    /** 25%: on some rooms, the dungeon whispers. */
    fun whisper(run: Run, dice: Dice): String? {
        val c = run.corruption ?: return null
        if (c < 25 || !dice.chance(0.15)) return null
        return "The dungeon whispers: " + whispers[dice.roll(0..whispers.size - 1)]
    }

    /** 50%: one fight in ten, the Corrupted Hunter comes instead. */
    fun hunter(run: Run, dice: Dice): Enemy? {
        val c = run.corruption ?: return null
        if (c < 50 || run.floor < 2 || !dice.chance(0.10)) return null
        val pool = Bestiary.enemies(run.dungeon, run.difficulty).t3
        if (pool.isEmpty()) return null
        val t = pool[dice.roll(0..pool.size - 1)]
        val e = Enemy.spawn(t, run.floor, run.level, Combat.ngCount(run), run.difficulty == Difficulty.ENDLESS)
        e.name = "Corrupted Hunter"
        e.icon = "🏹"
        e.hp = jsRound(e.hp * 1.3)
        e.maxHp = e.hp
        e.isElite = true
        e.desc = "Soul Pierce"
        e.setMechanic("corruptedHunter", JsonPrimitive(true))
        return e
    }

    /** 75%: a skill can backfire (15%) and costs you 10% of your max HP (never your last point). */
    fun backfire(run: Run, skill: String, dice: Dice): String? {
        val c = run.corruption ?: return null
        if (c < 75 || !dice.chance(0.15)) return null
        val hurt = maxOf(1, jsRound(run.maxHp * 0.10))
        run.hp = maxOf(1, run.hp - hurt)
        return "☠ The corruption twists $skill — it backfires! You take $hurt damage."
    }

    /** 100%: gold drops doubled. */
    fun goldMult(run: Run) = if ((run.corruption ?: 0) >= 100) 2 else 1

    // bossPrize comes with Inventory.equipment.

    /** 100%: the boss leaves a legendary weapon or armor. */
    fun bossPrize(run: Run, dice: Dice): Item? {
        if ((run.corruption ?: 0) < 100) return null
        val legendary = Rarity.tiers.firstOrNull { it.id == "legendary" } ?: return null
        val item = Inventory.equipment(maxOf(1, 1 + run.floor / 3), legendary, dice)
        run.inventory.add(item)
        return item
    }
}
