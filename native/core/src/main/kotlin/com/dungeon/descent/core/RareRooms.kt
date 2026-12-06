package com.dungeon.descent.core

/**
 * 12.2: two more rare rooms, in any dungeon (like the Magic Chamber), and
 * the two items they give.
 *
 * - The Wishing Well: toss in 25 gold for a wish (+3 attack this run, +15
 *   max HP, or a Wishing Coin), or drink from it (SP restored, +15 HP).
 * - The Forgotten Music Room: play the piano (a healing song, a battle
 *   song for 5 turns, or something hears you and comes), or take the
 *   Sheet Music, a lullaby that puts an enemy to sleep for 2 turns.
 */
object RareRooms {
    const val wellId = "wishing-well"
    const val musicId = "music-room"
    const val wishCost = 25

    internal val events: List<Encounters.Event> = listOf(
        Encounters.Event(
            id = wellId, title = "🪙 The Wishing Well",
            text = "An old stone well sits in the middle of the room. Coins glint far below, and when you lean close you can hear the water whispering wishes back.",
            choices = listOf("Toss in $wishCost gold and make a wish", "Drink from the well", "Walk away"), weight = 1, dungeons = null),
        Encounters.Event(
            id = musicId, title = "🎼 The Forgotten Music Room",
            text = "Dust covers an old piano. A single sheet of music sits on its stand. The keys look like they still remember a song.",
            choices = listOf("Play the piano", "Take the sheet music", "Leave quietly"), weight = 1, dungeons = null),
    )

    val wishingCoin = Item(id = "wishing-coin", name = "Wishing Coin", icon = "🪙", type = "wishing-coin",
        desc = "A coin the well gave back. Make a wish: full HP and 20 SP.")
    val sheetMusic = Item(id = "sheet-music", name = "Sheet Music", icon = "🎼", type = "sheet-music",
        desc = "A lullaby. Use it in a fight to put a non-boss enemy to sleep for 2 turns.")

    internal fun choose(id: String, choice: Int, run: Run, dice: Dice, wallet: Wallet): Encounters.Outcome? {
        if (id == wellId) return when (choice) {
            0 -> {
                if (run.gold < wishCost || !wallet.spendGold(wishCost))
                    return Encounters.Outcome("You search your pockets. You don't have $wishCost gold. The well waits.", retry = true)
                run.gold -= wishCost
                when (dice.roll(0..2)) {
                    0 -> {
                        run.atkBonus += 3
                        Encounters.Outcome("The coin falls a long way. Then a warm wind rises out of the well. Your wish is heard: plus 3 attack for the rest of this run.")
                    }
                    1 -> {
                        run.maxHp += 15
                        run.hp = minOf(run.maxHp, run.hp + 15)
                        Encounters.Outcome("The coin falls a long way. The water hums, and you feel sturdier. Your wish is heard: plus 15 max HP for this run.")
                    }
                    else -> {
                        run.inventory.add(wishingCoin.copy())
                        Encounters.Outcome("The coin falls a long way, and then something flies back up and lands in your hand: a different coin, glowing faintly. You got a Wishing Coin.")
                    }
                }
            }
            1 -> {
                run.sp = run.maxSp
                run.hp = minOf(run.maxHp, run.hp + 15)
                Encounters.Outcome("The water is cold and tastes of old stone. Your mind clears. SP fully restored, and plus 15 HP.")
            }
            else -> Encounters.Outcome("You leave the well to its whispering.")
        }
        if (id == musicId) return when (choice) {
            0 -> when (dice.roll(0..2)) {
                0 -> {
                    val heal = maxOf(1, run.maxHp * 3 / 10)
                    run.hp = minOf(run.maxHp, run.hp + heal)
                    Encounters.Outcome("You play a slow, gentle song. The room seems to breathe out. You heal $heal HP.")
                }
                1 -> {
                    run.tempAtk = 6
                    run.tempAtkTurns = 5
                    Encounters.Outcome("You play something fast and fierce. Your blood answers. Plus 6 attack for 5 turns.")
                }
                else -> Encounters.Outcome("You play a haunting melody. Halfway through, something in the dark starts humming along. It's coming.",
                    enemy = Combat.nextEnemy(run, dice))
            }
            1 -> {
                run.inventory.add(sheetMusic.copy())
                Encounters.Outcome("You fold the sheet music carefully and put it away. It's a lullaby. You got Sheet Music.")
            }
            else -> Encounters.Outcome("You leave the piano to its silence.")
        }
        return null
    }

    /** The two items, from the inventory. */
    internal fun use(run: Run, item: Item): Inventory.Outcome? = when (item.type) {
        "wishing-coin" -> {
            run.hp = run.maxHp
            run.sp = minOf(run.maxSp, run.sp + 20)
            Inventory.Outcome("🪙 You make a wish on the coin. Light runs through you. HP fully restored, plus 20 SP.")
        }
        "sheet-music" -> {
            val e = run.enemy
            when {
                !run.inCombat || e == null -> Inventory.Outcome("Save the lullaby for a fight.", used = false)
                e.isBoss -> Inventory.Outcome("The boss doesn't listen to lullabies.", used = false)
                else -> {
                    e.stunTurns = maxOf(e.stunTurns, 2)
                    Inventory.Outcome("🎼 You hum the lullaby. ${e.name}'s eyes grow heavy. It falls asleep for 2 turns.")
                }
            }
        }
        else -> null
    }
}
