package com.dungeon.descent.core

/**
 * 12.4: two rare rooms where power costs something, for the rest of the run.
 *
 * - The Fairy's Bargain: trade strength for life, or life for strength.
 * - The Relic Altar: three relics, each giving one thing and taking another.
 */
object Bargains {
    const val fairyId = "fairy-bargain"
    const val altarId = "relic-altar"

    internal val events: List<Encounters.Event> = listOf(
        Encounters.Event(
            id = fairyId, title = "🧚 The Fairy's Bargain",
            text = "A fairy no bigger than a lantern hangs in the air, laughing at you. \"I can give you what you're missing,\" she says. \"I only take what you can spare.\"",
            choices = listOf("Trade strength for life: plus 25 max HP, minus 2 attack",
                "Trade life for strength: plus 3 attack, minus 15 max HP",
                "Trade armor for sharpness: plus 3 attack, minus 2 defense",
                "Send her away"), weight = 1, dungeons = null),
        Encounters.Event(
            id = altarId, title = "🗿 The Relic Altar",
            text = "Three relics rest on a stone altar, each worn smooth by the hands that took it. Each gives something, and each takes something back. They are yours for the rest of this run.",
            choices = listOf("Stoneheart Idol: plus 4 defense, minus 10 max HP",
                "Titan's Heart: plus 30 max HP, minus 1 attack",
                "Wolfclaw Charm: plus 3 attack, minus 2 defense",
                "Leave the relics"), weight = 1, dungeons = null),
    )

    /** Keeps a stat from dropping below what a character can live with. */
    internal fun adjust(run: Run, hp: Int = 0, atk: Int = 0, def: Int = 0) {
        if (hp != 0) {
            run.maxHp = maxOf(30, run.maxHp + hp)
            run.hp = if (hp > 0) minOf(run.maxHp, run.hp + hp) else minOf(run.hp, run.maxHp)
            run.hp = maxOf(1, run.hp)
        }
        if (atk != 0) run.atkBonus = maxOf(0, run.atkBonus + atk)
        if (def != 0) run.defBonus = maxOf(-3, run.defBonus + def)
    }

    internal fun choose(id: String, choice: Int, run: Run): Encounters.Outcome? {
        fun o(m: String) = Encounters.Outcome(m)
        return when (id) {
            fairyId -> when (choice) {
                0 -> { adjust(run, hp = 25, atk = -2); o("The fairy kisses the air and your arms feel lighter, your chest fuller. Plus 25 max HP, minus 2 attack, for the rest of this run.") }
                1 -> { adjust(run, hp = -15, atk = 3); o("She pinches something out of you, and your fists burn. Plus 3 attack, minus 15 max HP, for the rest of this run.") }
                2 -> { adjust(run, atk = 3, def = -2); o("She taps your armor and it goes thin, and your blade goes keen. Plus 3 attack, minus 2 defense, for the rest of this run.") }
                else -> o("You wave her away. She sticks out her tongue and is gone.")
            }
            altarId -> when (choice) {
                0 -> { adjust(run, hp = -10, def = 4); o("🗿 You take the Stoneheart Idol. It is heavy, and cold, and you feel harder to hurt. Plus 4 defense, minus 10 max HP, for the rest of this run.") }
                1 -> { adjust(run, hp = 30, atk = -1); o("❤️ You take the Titan's Heart. It beats once in your hand. Plus 30 max HP, minus 1 attack, for the rest of this run.") }
                2 -> { adjust(run, atk = 3, def = -2); o("🐺 You take the Wolfclaw Charm. You feel quick and careless. Plus 3 attack, minus 2 defense, for the rest of this run.") }
                else -> o("You leave the relics where they lie. The altar does not mind.")
            }
            else -> null
        }
    }
}
