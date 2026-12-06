package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/** 12.1 (Sanity.swift): Insane Mode's sanity bar. At zero the dungeon takes your mind and the run ends. */
object Sanity {
    const val tickSeconds = 10.0
    const val distortedName = "The Distorted"
    const val drainerName = "The Sanity Drainer"

    fun active(run: Run) = run.difficulty == Difficulty.INSANE

    /** Current sanity, 0–100 (a run saved before 12.1 starts full). */
    fun value(run: Run) = run.sanity ?: 100

    const val startLine = "Insane Mode active. Sanity bar at 100 percent. Keep it above zero or the dungeon claims your mind."
    const val lostLine = "The sanity bar reached zero. The dungeon did not kill you. It absorbed you. You woke up at the entrance with no memory of what happened below. The dungeon kept what it took."
    const val killedBy = "the void (sanity 0%)"

    val distortedMessages = listOf(
        "Someone is watching you.", "Be careful.", "You have been defeated.", "Run.", "Watch.",
        "The sanity engulfs you.", "You cannot escape.", "We are all you can see.",
        "Be careful. Be careful. Be careful.", "It knows you are here.", "Do not look at it.",
        "You were warned.", "The walls remember everything.", "Turn back.", "It is behind you.",
        "You cannot win this.", "The dungeon is inside you now.",
    )

    /** Lowers sanity; returns the warnings to read. At zero the player's HP drops to 0 too. */
    fun drain(run: Run, amount: Int): List<String> {
        if (!active(run) || amount <= 0 || run.hp <= 0) return emptyList()
        val prev = value(run)
        val now = maxOf(0, prev - amount)
        run.sanity = now
        val out = mutableListOf<String>()
        if (now <= 0) {
            run.hp = 0
            out += "🕳️ Sanity zero. $lostLine"
            return out
        }
        for ((m, line) in listOf(50 to "Something is watching you.", 25 to "The room feels wrong.", 10 to "Critical. The dungeon is becoming unstable.")) {
            if (prev > m && now <= m) out += "⚠ Warning. Sanity at $m percent. $line"
        }
        if (prev > 5 && now <= 5) out += "⚠ CRITICAL. Sanity at 5 percent. You are almost gone."
        if (out.isEmpty() && amount > 8) out += "Sanity dropping. $now percent remaining."
        return out
    }

    fun restore(run: Run, amount: Int) { if (active(run)) run.sanity = minOf(100, value(run) + amount) }

    /** Every hit you take: 2, 4 or 8 sanity depending on how hard. */
    fun hit(run: Run, taken: Int): List<String> =
        if (taken <= 0) emptyList() else drain(run, if (taken > 15) 8 else if (taken > 8) 4 else 2)

    /** enterRoom: 8% The Distorted, else 6% The Sanity Drainer. */
    fun encounter(run: Run, dice: Dice): Enemy? {
        if (!active(run)) return null
        if (dice.chance(0.08)) {
            val hp = 35 + run.floor * 2
            val e = Enemy(name = distortedName, icon = "▓", hp = hp, maxHp = hp, atk = 0..0, gold = 10..20)
            e.desc = "A psychological enemy. It does not deal HP damage. It drains your sanity."
            e.setMechanic("distorted", JsonPrimitive(true))
            return e
        }
        if (dice.chance(0.06)) {
            val hp = 45 + run.floor * 3
            val e = Enemy(name = drainerName, icon = "🕳️", hp = hp, maxHp = hp, atk = 8..15, gold = 15..30)
            e.desc = "A special Insane Mode enemy. It drains your sanity with every hit. Defeat it to earn an Insanity Potion."
            e.setMechanic("sanityDrainer", JsonPrimitive(true))
            return e
        }
        return null
    }

    /** The fight's opening lines (and the Drainer's first 10 sanity). */
    fun begin(run: Run, e: Enemy, log: MutableList<String>) {
        if (e.flag("distorted")) {
            log += "Something is in the room. It has been here longer than the room has."
            log += "The Distorted. It does not deal HP damage. It drains your sanity. Every time it acts, messages will interrupt. Stay focused and defeat it."
        } else if (e.flag("sanityDrainer")) {
            log += "The air in the room changes. Something is here that should not be here. It looks at you and you feel something leave."
            log += drain(run, 10)
            log += "The Sanity Drainer. Defeat it to earn an Insanity Potion. It drains your sanity with every hit."
        }
    }

    /** distortedTurn: 3 to 6 messages, each draining 3 sanity, and no HP damage. */
    fun distortedTurn(run: Run, dice: Dice, log: MutableList<String>) {
        val count = dice.roll(3..6)
        repeat(count) {
            log += distortedMessages[dice.roll(0..distortedMessages.size - 1)]
            log += drain(run, 3)
            if (run.hp <= 0) return
        }
        log += "The messages stop. Your turn returns."
    }

    /** The Sanity Drainer's drop. */
    fun onKill(run: Run, e: Enemy, log: MutableList<String>) {
        if (!e.flag("sanityDrainer")) return
        run.inventory.add(potion)
        log += "🔴 The Sanity Drainer dropped an Insanity Potion! It is now in your inventory. Its effect is unknown."
    }

    val potion get() = Item(id = "insanity-potion", name = "Insanity Potion", icon = "🔴", type = "insanity",
        desc = "A potion of unknown effect. It could restore your sanity completely. Or drain it.")

    /** useInsanityPotion: 50% clarity (sanity to 100), else 30–49 drained. */
    fun drink(run: Run, dice: Dice): String {
        if (!active(run)) return "The Insanity Potion does nothing. Your mind is already your own."
        if (dice.chance(0.5)) {
            run.sanity = 100
            return "Insanity Potion — Clarity! Complete clarity. Sanity fully restored to 100 percent."
        }
        val d = dice.roll(30..49)
        val warn = drain(run, d)
        return "Insanity Potion — Wrong effect! The dungeon is louder now. Sanity drained by $d percent. " + warn.joinToString(" ")
    }
}
