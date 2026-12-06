package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * The Hollow's special encounters before a fight (HollowEvents.swift): the
 * Weeping Child and the Weeping Mother, and the Music Box enemy's melody.
 */
object HollowEvents {
    const val hollow = "The Hollow"

    /** A Weeping Child (floor 3+, 10%) or Weeping Mother (floor 5+, 7%) in place of this room's fight. Returns (event, line). */
    fun encounter(run: Run, classTraits: Boolean, dice: Dice): Pair<String?, String?> {
        if (run.dungeon != hollow) return null to null
        if (run.floor >= 3 && dice.chance(if (run.weather?.silentNight == true) 0.20 else 0.10)) {
            if (run.cls == "Paladin" && classTraits && !run.weepingChildSoothed) {
                run.weepingChildSoothed = true
                return null to "🛡 Divine Presence. The Weeping Child is soothed by your holy aura."
            }
            return (if (hasBox(run)) "weeping-child-box" else "weeping-child") to null
        }
        if (run.floor >= 5 && dice.chance(0.07)) return (if (run.weepingChildSoothed) "weeping-mother-child" else "weeping-mother") to null
        return null to null
    }

    const val childText = "In the corner of the room, something small is sitting with its knees pulled to its chest. It is crying. The sound fills the entire floor. You do not know how long it has been here. You do not know what it is. But something about it makes you very reluctant to draw your weapon."
    const val motherText = "A woman stands in the hallway. She is not looking at you. She is looking past you, through walls, through floors, through everything. She has been searching this house for longer than the house has existed."

    fun event(id: String): Encounters.Event? = when (id) {
        "weeping-child" -> Encounters.Event(id, "The Weeping Child", childText, listOf("🤱 Pick It Up Gently", "🎵 Hum a Lullaby"), 0, null)
        "weeping-child-box" -> Encounters.Event(id, "The Weeping Child", childText, listOf("🤱 Pick It Up Gently", "🎵 Hum a Lullaby", "🎵 Play the Music Box (75%)"), 0, null)
        "weeping-mother-child" -> Encounters.Event(id, "The Weeping Mother", "$motherText You realize you know what she is looking for.", listOf("👶 Lead Her to the Child", "⚔ Fight Her"), 0, null)
        "weeping-mother" -> Encounters.Event(id, "The Weeping Mother", "$motherText You do not have what she is looking for.", listOf("🧹 Do a Chore For Her", "⚔ Fight Her"), 0, null)
        else -> null
    }

    fun isBoxItem(i: Item) = i.extra["isMusicBoxItem"] == JsonPrimitive(true)
    fun hasBox(run: Run) = run.inventory.any(::isBoxItem)

    val boxItem: Item
        get() = Item(name = "Music Box", icon = "🎵", type = "keyitem",
            desc = "A small mechanical box. The melody it plays is familiar. Use it on the Weeping Child.",
            extra = mapOf("isMusicBoxItem" to JsonPrimitive(true)))

    /** Beating The Music Box leaves its box behind, for the Weeping Child. */
    fun onKill(e: Enemy, run: Run): String? {
        if (!e.flag("isMusicBox")) return null
        run.inventory.add(boxItem)
        return "🎵 The Music Box dropped a Music Box item. It is now in your inventory. Use it on the Weeping Child."
    }

    /** musicBoxMelody: instead of attacking, three notes of 6–10 damage (half while defending). */
    fun melody(run: Run, dice: Dice, log: MutableList<String>): Boolean {
        val e = run.enemy ?: return false
        if (!e.flag("isMusicBox")) return false
        log.add("♪ The Music Box plays. Brace yourself.")
        for (n in 1..3) {
            if (run.hp <= 0) continue
            var d = dice.roll(6..10)
            if (run.defending) d = maxOf(1, jsRound(d * 0.5))
            run.hp = maxOf(0, run.hp - d)
            log.add("♪ Note $n of 3. $d damage. HP: ${run.hp}/${run.maxHp}.")
        }
        return true
    }

    fun child(run: Run): Enemy {
        val ng = if (run.ngPlus) 1.20 else 1.0
        val e = Enemy("The Weeping Child", "😢", jsRound(45 * ng), jsRound(45 * ng), jsRound(12 * ng)..jsRound(20 * ng), 15..25)
        e.desc = "It is small but it is furious."
        return e
    }

    fun mother(run: Run): Enemy {
        val ng = if (run.ngPlus) 1.20 else 1.0
        val e = Enemy("The Weeping Mother", "👩", jsRound(80 * ng), jsRound(80 * ng), jsRound(16 * ng)..jsRound(26 * ng), 25..40)
        e.desc = "She is not angry. She is simply looking for something and you are in the way."
        return e
    }

    fun choose(id: String, choice: Int, run: Run, dice: Dice, wallet: Wallet): Encounters.Outcome {
        fun soothed(reward: Int, text: String): Encounters.Outcome {
            run.weepingChildSoothed = true
            run.gold += reward
            wallet.addGold(reward)
            return Encounters.Outcome(text, gold = reward, stat = "wepingChildSoothed")
        }
        if (id.startsWith("weeping-child")) {
            if (choice == 2) {
                val i = run.inventory.indexOfFirst(::isBoxItem)
                if (i >= 0) run.inventory.removeAt(i)
                val o = if (dice.chance(0.75)) {
                    soothed(dice.roll(22..33), "You open the music box. The melody fills the room. The child goes very still. Its eyes grow heavy. It has heard this melody before. It remembers something safe. The child closes its eyes. It is asleep.")
                        .also { it.message += " You gain ${it.gold} gold." }
                } else {
                    Encounters.Outcome("You open the music box. The melody plays. Then it stops. The child opens its eyes. It stares at the music box. Then at you. It begins to scream.", enemy = child(run))
                }
                o.music = "music-box"
                return o
            }
            val pick = choice == 0
            if (dice.chance(if (pick) 0.50 else 0.55)) {
                val reward = dice.roll(18..29)
                return soothed(reward, if (pick)
                    "You pick up the child carefully. For a moment nothing happens. Then it stops crying. It closes its eyes. Its breathing slows. You set it down gently. It is asleep. You gain $reward gold and leave the room quietly."
                else "You begin to hum. It is not a song you know. It comes from somewhere older. The child stops crying and listens. Its eyes grow heavy. It is asleep. You gain $reward gold and stand there for a moment before leaving.")
            }
            return Encounters.Outcome(if (pick)
                "The child startles awake as you reach for it. Its eyes fly open. What you see in them is not fear. It begins to scream."
            else "The humming stops working. The child looks up at you. Its expression changes. It was never just crying. It was warning you.",
                enemy = child(run))
        }
        if (choice == 1) return Encounters.Outcome("She turns to face you fully for the first time. Her expression does not change. It was never going to change.", enemy = mother(run))
        if (id == "weeping-mother-child") {
            val reward = dice.roll(30..49)
            run.gold += reward
            wallet.addGold(reward)
            run.maxHp += 5
            run.hp = minOf(run.maxHp, run.hp + 20)
            return Encounters.Outcome("You lead her through the corridors. She follows without a word. When she sees the child sleeping in the corner she stops. She kneels down. She does not cry anymore. She looks at you once. Then she is gone. Both of them are gone. The room feels different now. Lighter. You gain $reward gold. Your max HP increases by 5.",
                gold = reward, stat = "motherReunion")
        }
        val cost = dice.roll(15..24)
        run.hp = maxOf(1, run.hp - cost)
        return Encounters.Outcome("You spend time helping her. Moving furniture. Searching rooms. Looking in places you would rather not look. She watches without speaking. Eventually she steps aside. You lost $cost HP but you are still alive.")
    }
}
