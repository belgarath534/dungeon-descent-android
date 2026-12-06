package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * The rest of the dungeon's special moments (SpecialEncounters.swift): the
 * wandering NPCs, the Abyssal Deep's Witness, the Easter Bunny and Friday the
 * 13th's Black Box.
 */
object SpecialEncounters {
    data class NPC(val id: String, val name: String, val icon: String, val greeting: String, val choices: List<String>)

    val npcs = listOf(
        NPC("wounded-warrior", "A Wounded Warrior", "⚔️",
            "A warrior sits against the wall, clutching a wound. He looks up at you with tired eyes. \"Still standing?\" he rasps.",
            listOf("🩹 Give him a potion", "💬 Ask about the boss", "🚶 Leave him be")),
        NPC("lost-merchant", "A Lost Merchant", "🛒",
            "A small nervous man huddles behind an overturned cart. He spots you and waves frantically. \"Oh thank the gods! A real person! I got lost — I have wares but I need out of here!\"",
            listOf("💰 Buy his secret item (80g)", "🗺 Give him directions", "🚶 Ignore him")),
        NPC("mysterious-stranger", "A Mysterious Stranger", "🌑",
            "A figure stands in the center of the room, facing away from you. They do not move when you enter. After a long moment they speak. \"I have been watching you.\"",
            listOf("⚡ Challenge them", "🤝 Ask who they are", "🚶 Back away slowly")),
        NPC("dungeon-child", "A Lost Child", "👁️",
            "Impossible. There is a child here — sitting cross-legged in the middle of a dungeon room, arranging small bones into patterns. They look up at you with eyes too old for their face. \"Hello. Are you lost too?\"",
            listOf("🛡 Protect them", "❓ Ask what they are", "🚶 Leave immediately")),
    )

    /** tryNPCEncounter: once a run, 12% of rooms on floors 2–9. */
    fun npc(run: Run, dice: Dice): String? {
        if (run.npcMet || run.floor !in 2..9 || !dice.chance(0.12)) return null
        run.npcMet = true
        return "npc-" + npcs[dice.roll(0..npcs.size - 1)].id
    }

    /** Friday the 13th: 20% of rooms from floor 2, once a floor. */
    fun blackBox(run: Run, dice: Dice): String? {
        if (run.event != "friday13" || run.floor < 2 || run.blackBoxFloor == run.floor || !dice.chance(0.20)) return null
        run.blackBoxFloor = run.floor
        return "black-box"
    }

    /** Easter: 15% of fights. */
    fun easterBunny(run: Run, earned: Set<String>, dice: Dice): String? {
        if (run.event != "easter" || !dice.chance(0.15)) return null
        return if ("easter-bunny" in earned) "easter-bunny-owned" else "easter-bunny"
    }

    const val bunnyText = "A rabbit sits in the middle of the room. It is larger than a rabbit should be. It is wearing a small bow tie. It looks at you with complete calm. It has a basket. The basket is full of eggs. You are not sure what is happening."

    fun event(id: String): Encounters.Event? {
        if (id.startsWith("npc-")) npcs.firstOrNull { "npc-" + it.id == id }?.let { n ->
            return Encounters.Event(id, "${n.icon} ${n.name}", n.greeting, n.choices, 0, null)
        }
        return when (id) {
            "black-box" -> Encounters.Event(id, "A Black Box",
                "You find a black box. It is not making any sound. It is not moving. It is watching you. Do you open it?",
                listOf("🔲 Open It", "🚪 Leave It"), 0, null)
            "easter-bunny" -> Encounters.Event(id, "The Easter Bunny", bunnyText, listOf("⚔ Fight It", "🐰 Adopt It", "🕊 Let It Go"), 0, null)
            "easter-bunny-owned" -> Encounters.Event(id, "The Easter Bunny", "$bunnyText You already adopted one.", listOf("⚔ Fight It", "🕊 Let It Go"), 0, null)
            else -> null
        }
    }

    /** The Witness: the Abyssal Deep's shark. Beat it and it chooses you. */
    val witness: Enemy
        get() {
            val e = Enemy("The Witness", "🦈", 60, 60, 10..16, 0..0)
            e.desc = "It was never really fighting you."
            e.setMechanic("isWitness", JsonPrimitive(true))
            return e
        }

    fun isWitness(e: Enemy) = e.flag("isWitness")

    const val witnessText = "The shark does not fall. It circles you one final time. Then it stops. It looks at you directly. You realize — it was never real. A projection. A test. The real shark rises from below. It has been watching you since you entered this dungeon. Every fight. Every floor. Every choice. It has decided. You passed."

    /** checkWitnessAfterKill: the Witness joins you as a minion for good. */
    fun witnessJoins(store: GameStore): Boolean {
        val list = Home.minions(store)
        if (list.any { it.id == "the-witness" }) return false
        Home.saveMinions(list + Minion("the-witness", "The Witness", "🦈", 12, "elite", System.currentTimeMillis().toDouble()), store)
        return true
    }

    val unluckyOne: Enemy
        get() {
            val e = Enemy("The Unlucky One", "🔲", 120, 120, 18..28, 50..80)
            e.isElite = true
            e.desc = "It has been waiting. It does not speak. It only takes. Your critical chance is zero, and it may steal your gold."
            e.setMechanic("unlucky", JsonPrimitive(true))
            return e
        }

    /** Half its turns, The Unlucky One takes 10–39 gold. */
    fun steal(run: Run, dice: Dice, log: MutableList<String>) {
        val e = run.enemy ?: return
        if (!e.flag("unlucky") || !dice.chance(0.5)) return
        val n = minOf(run.gold, dice.roll(10..39))
        if (n <= 0) return
        run.gold -= n
        run.fight.stolenGold += n
        log.add("🔲 The Unlucky One takes $n gold. It does not spend gold. It just takes.")
    }

    fun choose(id: String, choice: Int, run: Run, dice: Dice, wallet: Wallet): Encounters.Outcome {
        fun gold(g: Int) { run.gold += g; wallet.addGold(g) }
        fun out(m: String) = Encounters.Outcome(m)
        return when {
            id == "abyssal-witness" -> Encounters.Outcome("A shark drifts from the dark. Large. Calm. It circles you slowly. It does not attack. It watches. Something feels different about this fight.", enemy = witness)
            id == "black-box" && choice == 0 -> Encounters.Outcome("You open the black box. Something steps out. The Unlucky One has found you. Your luck drops to zero. It wants your gold.", enemy = unluckyOne)
            id == "black-box" -> out("You leave the box. It does not follow. It does not need to.")
            (id == "easter-bunny" || id == "easter-bunny-owned") && choice == 0 -> {
                val e = Enemy("The Easter Bunny", "🐰", 20, 20, 2..5, 10..20)
                e.desc = "It is not very strong but it has dignity."
                Encounters.Outcome("The Easter Bunny adjusts its bow tie. It does not look afraid. It should look afraid.", enemy = e)
            }
            id == "easter-bunny" && choice == 1 -> {
                run.spirit = "easter-bunny"
                Encounters.Outcome("The Easter Bunny looks at you for a long moment. Then it hops over. It sits beside you. It is your spirit companion now — for this run and every run after. It brought the basket. You are not sure what to do with the eggs. Neither is it.", spirit = "easter-bunny")
            }
            id == "easter-bunny" || id == "easter-bunny-owned" -> {
                gold(15)
                Encounters.Outcome("You step aside. The Easter Bunny hops past you without looking back. It leaves one egg behind, worth 15 gold. You are not sure if this is a gift or a warning.", gold = 15)
            }
            id == "npc-wounded-warrior" && choice == 0 -> {
                val i = run.inventory.indexOfFirst { it.type == "potion" }
                if (i < 0) Encounters.Outcome("You do not have a potion to give.", retry = true)
                else {
                    run.inventory.removeAt(i)
                    gold(50)
                    Encounters.Outcome("He drinks it gratefully. \"You saved my life. Take this — I will not be needing it.\" He presses a gold coin pouch into your hand. You gained 50 gold.", gold = 50)
                }
            }
            id == "npc-wounded-warrior" && choice == 1 -> out("He shakes his head slowly. \"Three phases. It gets meaner each time. Save your best skill for phase three — that is when it really wakes up.\" He closes his eyes.")
            id == "npc-wounded-warrior" -> out("You nod and move on. Some burdens are not yours to carry.")
            id == "npc-lost-merchant" && choice == 0 -> {
                if (run.gold < 80 || !wallet.spendGold(80)) Encounters.Outcome("Not enough gold. You need 80 gold.", retry = true)
                else {
                    run.gold -= 80
                    val rare = listOf(
                        Item(name = "Dungeon Pearl", icon = "⚪", type = "material", desc = "A rare pearl found deep in the dungeon. Worth a lot to the right buyer.", cost = 150),
                        Item(name = "Ancient Coin", icon = "🪙", type = "material", desc = "From a civilization that no longer exists. Strangely warm to the touch.", cost = 200),
                        Item(name = "Void Crystal", icon = "💎", type = "material", desc = "Crystallized nothingness. The dungeon made something from nothing.", cost = 250))
                    val item = rare[dice.roll(0..2)]
                    run.inventory.add(item)
                    Encounters.Outcome("He thrusts a wrapped package into your hands. \"Finest thing I had. Now please, is there an exit?\" He scurries off before you can answer. You received ${item.name}.", item = item)
                }
            }
            id == "npc-lost-merchant" && choice == 1 -> {
                gold(30)
                Encounters.Outcome("\"The exit is back the way I came,\" you tell him. He looks relieved and hands you a small pouch. \"A tip! A tip for the nice adventurer!\" He runs off immediately. You gained 30 gold.", gold = 30)
            }
            id == "npc-lost-merchant" -> out("You keep moving. The dungeon is no place for merchants.")
            id == "npc-mysterious-stranger" && choice == 0 -> {
                gold(75)
                Encounters.Outcome("\"Brave.\" They turn. There is no face under the hood — just darkness. A pouch falls from their sleeve to the floor. When you look up they are gone. You gained 75 gold.", gold = 75)
            }
            id == "npc-mysterious-stranger" && choice == 1 -> {
                val rune = Item(name = "Wanderers Rune", icon = "🔮", type = "material", desc = "Left by someone who was here before you. Its purpose is unclear but it feels important.", cost = 100)
                run.inventory.add(rune)
                Encounters.Outcome("Long pause. \"Someone who was where you are, once.\" They reach into their cloak and press something cold into your palm — a rune stone. Then they simply are not there anymore. You received a Wanderers Rune.", item = rune)
            }
            id == "npc-mysterious-stranger" -> out("You back toward the door. The figure does not move. When you glance back they are gone. The room feels colder.")
            id == "npc-dungeon-child" -> Encounters.Outcome(listOf(
                "\"Thank you,\" they say. They reach into their pocket and press something cold into your hand — a small dark shard that seems to absorb light. \"A piece of my story,\" they say quietly. Then they walk into the wall and are gone.",
                "\"I am what the dungeon keeps,\" they say. They press one of the small bones into your hand — then something else. A shard of something dark and cold. \"You are the first to ask,\" they say. \"Keep listening.\"",
                "You leave. Fast. Some things in dungeons are better left alone. As you go, you feel something slip into your pocket. You look back. She is gone.",
            )[minOf(choice, 2)], voidFragment = true)
            else -> out("")
        }
    }
}
