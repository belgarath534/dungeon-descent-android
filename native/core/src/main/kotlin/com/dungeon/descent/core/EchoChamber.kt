package com.dungeon.descent.core

import kotlinx.serialization.Serializable

/**
 * 12.5: THE ECHO CHAMBER, a sound memory event (Leo's idea).
 *
 * A round stone room plays a pattern of notes, each its own pitch and its
 * own side (low on the far left, high on the far right), and you play it
 * back on one button per note. Four rounds, each one note longer than the
 * last, the same pattern growing like a song. Every wrong note brings a
 * growl from the dark, closer each time, and the round starts over. Three
 * wrong notes: the thing in the dark comes out and you fight it. Get through
 * every round: a chest. You hear each round's notes once, and may ask to
 * hear them once more. Harder difficulties start with longer patterns.
 *
 * The game's state lives in the run (`Run.echo`), so closing the app in the
 * middle brings you back to the same round.
 */
object EchoChamber {
    const val id = "echo-chamber"
    /** How many different notes (buttons). */
    const val notes = 4
    const val rounds = 4
    const val maxMisses = 3
    /** Times you may hear a round's notes: once, then once more. */
    const val listensPerRound = 2

    /** The notes from left to right, lowest to highest. */
    val noteNames = listOf("Low", "Middle low", "Middle high", "High")

    @Serializable
    data class Game(
        /** The whole song: each round plays the first `length` notes. */
        var pattern: List<Int>,
        var startLength: Int,
        /** 0-based. */
        var round: Int = 0,
        /** Notes played back right so far this round. */
        var entered: Int = 0,
        var misses: Int = 0,
        /** Times this round's notes have been played to you. */
        var listens: Int = 0,
    ) {
        val length get() = startLength + round
        /** This round's notes. */
        val notes get() = pattern.take(length)
        val canListen get() = listens < listensPerRound
        val missesLeft get() = maxMisses - misses
    }

    /**
     * The first round's length: 3 notes, 4 on the middle difficulties,
     * 5 on the hardest (so the last round is 6, 7 or 8 notes).
     */
    internal fun startLength(d: Difficulty) = when (d) {
        Difficulty.WANDERER, Difficulty.IRONBLOOD -> 3
        Difficulty.CONDEMNED, Difficulty.FORSAKEN, Difficulty.ENDLESS -> 4
        Difficulty.NIGHTMARE, Difficulty.INSANE, Difficulty.IMPOSSIBLE -> 5
    }

    /** A song with no note three times in a row (too easy, and dull to hear). */
    internal fun song(length: Int, dice: Dice): List<Int> {
        val s = mutableListOf<Int>()
        while (s.size < length) {
            val n = dice.roll(0..notes - 1)
            if (s.size >= 2 && s[s.size - 1] == n && s[s.size - 2] == n) continue
            s.add(n)
        }
        return s
    }

    internal fun newGame(run: Run, dice: Dice): Game {
        val start = startLength(run.difficulty)
        return Game(song(start + rounds - 1, dice), start)
    }

    // The event

    val event = Encounters.Event(
        id = id, title = "🎵 The Echo Chamber",
        text = "A round room of smooth black stone. When you step in, the walls answer you: a low note from your far left, a high one from your far right, and two between. Something set this room to sing. Something else is breathing in the dark beyond it.",
        choices = listOf("Step in and listen", "Leave it be"),
        weight = 0, dungeons = null)

    /** For Encounters.rollEvent: as likely as most events. */
    internal fun rollable(run: Run): List<Encounters.Event> = if (run.echo == null) listOf(event, event) else emptyList()

    internal fun choose(choice: Int, run: Run, dice: Dice): Encounters.Outcome {
        if (choice != 0) {
            return Encounters.Outcome("You back away. As you go, the chamber hums one last note, low and patient, as if it will wait for you.")
        }
        val g = newGame(run, dice)
        run.echo = g
        return Encounters.Outcome("You step inside and the door grinds shut. The notes will play, and you play them back. $rounds rounds, starting with ${g.startLength} notes, each round one note longer. Get one wrong and something in the dark growls. Get $maxMisses wrong and it comes for you.")
    }

    // Playing

    sealed class Press {
        /** Right; [count] of this round's [of] notes done. */
        data class Right(val count: Int, val of: Int) : Press()
        /** Round done; the next one has [length] notes. */
        data class RoundCleared(val nextRound: Int, val length: Int) : Press()
        /** Wrong; the round starts over. */
        data class Wrong(val missesLeft: Int) : Press()
        /** The third wrong note: the beast comes (EchoChamber.beast). */
        data object Monster : Press()
        /** Every round done: open the chest (EchoChamber.chest). */
        data class Won(val perfect: Boolean) : Press()
    }

    /** The notes are being played to you. False when you've heard them enough. */
    fun listen(run: Run): Boolean {
        val g = run.echo?.copy() ?: return false
        if (!g.canListen) return false
        g.listens += 1
        g.entered = 0
        run.echo = g
        return true
    }

    /** You pressed a note's button. */
    fun press(note: Int, run: Run): Press? {
        val g = run.echo?.copy() ?: return null
        val want = g.notes
        if (g.entered !in want.indices) return null
        if (note != want[g.entered]) {
            g.misses += 1
            g.entered = 0
            g.listens = 0
            run.echo = g
            if (g.misses >= maxMisses) return Press.Monster
            return Press.Wrong(g.missesLeft)
        }
        g.entered += 1
        if (g.entered < want.size) {
            run.echo = g
            return Press.Right(g.entered, want.size)
        }
        if (g.round + 1 >= rounds) return Press.Won(g.misses == 0)
        g.round += 1
        g.entered = 0
        g.listens = 0
        run.echo = g
        return Press.RoundCleared(g.round + 1, g.length)
    }

    // Endings

    /** Three wrong notes: the room's listener. Bigger than the floor's usual monsters, scaled like any other. */
    fun beast(run: Run): Enemy {
        run.echo = null
        val e = Encounters.scaled(EnemyTemplate(name = "The Echo Beast", icon = "🦇", hp = 110, atk = 16..26, gold = 30..45), run)
        e.desc = "It has no eyes. It found you by the wrong notes."
        return e
    }

    /**
     * Every round done: a chest with gold and items (better, and one more,
     * when you made no mistakes; one more on the harder difficulties).
     */
    fun chest(run: Run, dice: Dice, wallet: Wallet): Encounters.Outcome {
        val perfect = run.echo?.misses == 0
        val start = run.echo?.startLength ?: 3
        run.echo = null
        var gold = 25 + run.floor * 6
        if (perfect) gold += gold / 2
        run.gold += gold
        wallet.addGold(gold)
        val lines = mutableListOf(
            if (perfect) "🎵 The last note rings out, perfect, and the whole chamber sings it back. A chest rises out of the floor."
            else "🎵 The last note rings out and the chamber falls silent. A chest rises out of the floor.",
            "+$gold gold.")
        val count = 2 + (if (perfect) 1 else 0) + (if (start >= 4) 1 else 0)
        // At least uncommon, and at least rare for a perfect song.
        val lowest = if (perfect) 2 else 1
        var first: Item? = null
        val table = ItemTables.loot(run.dungeon)
        repeat(count) {
            if (table.isEmpty()) return@repeat
            var item = table[dice.roll(0..table.size - 1)]
            if (item.isWeapon || item.isArmor) {
                var tier = Rarity.roll(dice)
                val i = Rarity.tiers.indexOfFirst { it.id == tier.id }
                if (i in 0 until lowest) tier = Rarity.tiers[lowest]
                item = Rarity.apply(tier, item, dice)
            }
            val found = Inventory.lootRoomFind(run, item, wallet)
            lines.add(found.message)
            if (first == null) found.item?.let { first = it }
        }
        return Encounters.Outcome(lines.joinToString(" "), item = first, gold = gold,
            stat = if (perfect) "echoChamberPerfect" else "echoChamberCleared")
    }
}
