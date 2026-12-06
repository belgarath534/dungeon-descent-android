package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * The Shadow World's events (THE SHADOW WORLD EVENTS in DUNGEON_EVENTS):
 * The Mirror, The Voice, The Handwriting, The Offering, the Security Room and
 * The Two Doors. Their corruption is Shadow Corruption: the web version
 * added it with the Whispering Forest's meter, which ignores every other
 * dungeon, so these events never corrupted anyone.
 */
object ShadowEvents {
    /** _DOOR_DESCS */
    internal val doors: List<Pair<String, String>> = listOf(
        "A door that looks exactly like every other door you have ever opened." to
            "A door with no handle. You are not sure how it opens. You are not sure it does.",
        "A door that is slightly warm to the touch." to
            "A door that has your name carved into it in handwriting you do not recognize.",
        "A door with light coming from under it. The light is the wrong color." to
            "A door that sounds like it is breathing. Very slowly. Very deeply.",
        "A door made of something that is not wood and is not stone." to
            "A door that was not there when you entered this corridor.",
        "A door that feels like it is watching you decide." to
            "A door that opens before you touch it, then closes when you step back.",
    )

    /** The Security Room's clock, once its announcement has had time to be heard. */
    const val securitySeconds = 15.0

    /** Where the Security Room's Darkness Swallower is, for the growl. */
    fun securityDirection(id: String?): Compass? {
        if (id == null || !id.startsWith("shadow-security-")) return null
        val raw = id.removePrefix("shadow-security-")
        return Compass.entries.firstOrNull { it.name == raw }
    }

    internal fun has(run: Run, shadowItem: String) = run.inventory.any { it.extra["shadowItem"] == JsonPrimitive(shadowItem) }

    /** One of SHADOW_LOOT, into your bag. */
    internal fun loot(run: Run, dice: Dice): Item? {
        val table = GameContent.shared.dungeon(ShadowWorld.name).loot
        if (table.isEmpty()) return null
        val item = table[dice.roll(0..table.size - 1)]
        run.inventory.add(item)
        return item
    }

    internal fun corrupt(run: Run, n: Int, source: String): String {
        val log = mutableListOf<String>()
        ShadowWorld.corrupt(run, n, source, log)
        return if (log.isEmpty()) "" else " " + log.joinToString(" ")
    }

    internal fun choose(id: String, choice: Int, run: Run, dice: Dice, wallet: Wallet): Encounters.Outcome {
        val before = run.gold
        val out = outcome(id, choice, run, dice)
        if (run.gold > before) wallet.addGold(run.gold - before)
        return out
    }

    internal fun outcome(id: String, choice: Int, run: Run, dice: Dice): Encounters.Outcome {
        securityDirection(id)?.let { return security(it, choice, run, dice) }
        if (id.startsWith("shadow-two-doors-")) return twoDoors(choice, run, dice)
        fun o(m: String) = Encounters.Outcome(m)
        return when (id) {
            "shadow-mirror" -> when (choice) {
                0 -> {
                    run.hp = run.maxHp
                    o("Your reflection smiles as you trade places. You are at full health. Something is different now." + corrupt(run, 2, "The Mirror"))
                }
                2 -> if (dice.chance(0.5)) {
                    val shard = Item(name = "Mirror Shard", icon = "🔷", type = "atk-potion",
                        desc = "A shard of the shadow mirror. +15 ATK for 3 turns when used.", atk = 15)
                    run.inventory.add(shard)
                    Encounters.Outcome("The mirror shatters. Something bright falls from it. You pick up a Mirror Shard: plus 15 attack for 3 turns when used.", item = shard)
                } else o("The shards cut you as they fall. Shadow seeps from the cracks into you." + corrupt(run, 1, "Mirror shards"))
                else -> o("You walk past. The mirror shows your reflection walking in the opposite direction. You do not look back.")
            }
            "shadow-voice" -> if (choice == 0) {
                if (dice.chance(0.6)) {
                    run.gold += 120
                    Encounters.Outcome("You find a cache of 120 gold where the voice led. You understand now. Your future self was trying to help.", gold = 120)
                } else {
                    val echo = Enemy(name = "The Echo", icon = "🔄", hp = 80, maxHp = 80, atk = 10..18, gold = 12..20)
                    echo.desc = "It was imitating your voice. It has been waiting."
                    echo.setMechanic("isEcho", JsonPrimitive(true))
                    echo.setMechanic("corruptOnHit", JsonPrimitive(1.0))
                    Encounters.Outcome("The voice was not yours. An Echo steps out of the dark. Its hits add corruption.", enemy = echo)
                }
            } else o("You keep walking. Behind you, your voice says the frightened words anyway. You do not hear what they were.")
            "shadow-handwriting" -> if (choice == 0) {
                run.shadowNotes = true
                o("📝 You study the notes. Your next attack is a guaranteed critical hit. You already knew this somehow.")
            } else o("You walk past. The notes fade as you leave, as if they were only there for you.")
            "shadow-offering" -> if (choice == 0) {
                val cloth = has(run, "offeringCloth")
                // The Offering Cloth guarantees a real gift: loot or gold.
                val roll = if (cloth) dice.roll(0..1) else dice.roll(0..2)
                val note = if (cloth) "🩶 Offering Cloth — the shadow guarantees its gift is real. " else ""
                val item = if (roll == 0) loot(run, dice) else null
                when {
                    item != null -> Encounters.Outcome(note + "Inside — ${item.name}. The offering was genuine. You are not sure that is a good thing.", item = item)
                    roll <= 1 -> {
                        run.gold += 80
                        Encounters.Outcome(note + "Inside — 80 gold. The shadow knows what you need. That is terrifying.", gold = 80)
                    }
                    else -> o("Inside — nothing. The shadow was empty. The corruption was in the act of taking." + corrupt(run, 2, "The Offering"))
                }
            } else o("You walk past. When you look back, it is gone. It was only ever meant for you.")
            else -> o("")
        }
    }

    /**
     * chooseDoor: 40% a chest, 35% something waiting, 25% shadow passing
     * through you. The Door Key always finds the chest.
     */
    internal fun twoDoors(choice: Int, run: Run, dice: Dice): Encounters.Outcome {
        val n = choice + 1
        val key = has(run, "doorKey")
        val roll = if (key) 0 else dice.roll(0..99)
        val note = if (key) "🗝️ Door Key — the good path is revealed. " else ""
        if (roll < 40) {
            val item = loot(run, dice)
            run.gold += 60
            return Encounters.Outcome(note + "🚪 Door $n opens into a small room. A chest. Inside — ${item?.let { it.name + " and " } ?: ""}60 gold. The other door was probably worse.",
                item = item, gold = 60)
        }
        if (roll < 75) {
            val t = Bestiary.enemies(ShadowWorld.name, run.difficulty)
            val pool = if (run.floor <= 3) t.t1 else if (run.floor <= 6) t.t2 else t.t3
            if (pool.isNotEmpty()) {
                val e = Enemy.spawn(pool[dice.roll(0..pool.size - 1)], run.floor, run.level, Combat.ngCount(run))
                return Encounters.Outcome("🚪 Door $n opens. ${e.name} was waiting behind it. Fight.", enemy = e)
            }
        }
        return Encounters.Outcome("🚪 Door $n opens into darkness. Something passes through you as you enter." + corrupt(run, 1, "The Wrong Door"))
    }

    /** securityRoomEscape / securityRoomCaught. A choice of -1 is time running out. */
    internal fun security(swallower: Compass, choice: Int, run: Run, dice: Dice): Encounters.Outcome {
        val chosen = Compass.entries.getOrNull(choice)
        if (chosen != null && chosen == swallower.opposite) {
            val item = loot(run, dice)
            run.gold += 50
            return Encounters.Outcome("📹 You escaped! The Darkness Swallower was on the ${swallower.name} camera and you fled ${chosen.name}. The room rewards the aware. You found ${item?.let { it.name + " and " } ?: ""}50 gold.",
                item = item, gold = 50)
        }
        val dmg = jsRound(run.maxHp * 0.30)
        run.hp = maxOf(1, run.hp - dmg)
        val why = if (chosen == null)
            "📹 Time ran out. The Darkness Swallower was on the ${swallower.name} camera. It was already behind you."
        else "📹 Wrong direction. The Darkness Swallower was on the ${swallower.name} camera. You ran straight toward it."
        return Encounters.Outcome(why + " $dmg shadow damage." + corrupt(run, 1, "Security Room"))
    }
}
