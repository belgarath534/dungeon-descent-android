package com.dungeon.descent.core

/**
 * 12.1: The Magic Chamber, a rare room in any dungeon (asked for by a player
 * on the Discord). A unicorn waits inside. Approach it and the first time it
 * joins you for good as a minion: Starlight, who fights beside you and heals
 * you a little every round. After that it blesses you each time you find it.
 */
object MagicChamber {
    const val id = "magic-chamber"
    const val minionId = "unicorn"
    const val name = "Starlight the Unicorn"
    /** Starlight's horn heals you this much after each of its attacks. */
    const val heal = 3

    internal val event = Encounters.Event(
        id = id, title = "✨ The Magic Chamber",
        text = "A hidden chamber glows with soft, shifting light, like moonlight on water. In the middle stands a unicorn, white as starlight, its horn faintly humming. It looks at you as if it has been waiting.",
        choices = listOf("Approach the unicorn", "Leave it in peace"), weight = 1, dungeons = null)

    fun isUnicorn(m: Minion?) = m?.id == minionId

    internal fun choose(choice: Int, run: Run, store: GameStore?, now: Long = System.currentTimeMillis()): Encounters.Outcome {
        if (choice != 0) {
            run.hp = minOf(run.maxHp, run.hp + 10)
            return Encounters.Outcome("You leave the unicorn in peace. It bows its head as you go, and the light follows you a little way. Plus 10 HP.")
        }
        run.hp = run.maxHp
        run.sp = run.maxSp
        if (store == null) return Encounters.Outcome("The unicorn touches its horn to your shoulder. Warmth floods through you. HP and SP fully restored.")
        val list = Home.minions(store).toMutableList()
        if (list.any { it.id == minionId }) {
            return Encounters.Outcome("Starlight's light is in this room. It was here before you, waiting. It touches its horn to your shoulder. HP and SP fully restored.")
        }
        if (list.size >= Home.maxMinions) {
            return Encounters.Outcome("The unicorn touches its horn to your shoulder. HP and SP fully restored. It looks at your crowded Home and does not follow. Free a minion's place and it may come with you next time.")
        }
        list.add(Minion(minionId, name, "🦄", 10, "rare", now.toDouble()))
        Home.saveMinions(list, store)
        return Encounters.Outcome("You step closer. The unicorn lowers its head and touches its horn to your shoulder. Warmth floods through you. HP and SP fully restored. Then it follows you out. 🦄 Starlight the Unicorn has joined you as a minion! Choose it in your Home under Minions. It fights beside you, and its horn heals you every round.",
            stat = "unicornFound")
    }
}
