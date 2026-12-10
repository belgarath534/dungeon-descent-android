package com.dungeon.descent.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Special rooms and dungeon events. Ports of SPECIAL_ROOMS / generateFloorRooms
 * and DUNGEON_EVENTS / rollDungeonEvent.
 */
object Encounters {
    // Special rooms

    data class SpecialRoom(val type: String, val icon: String, val name: String, val desc: String, internal val chance: Double)

    val specialRooms: List<SpecialRoom> = listOf(
        SpecialRoom("treasure", "💎", "Treasure Chamber",
            "The walls glitter with forgotten wealth. No enemies — just riches waiting to be claimed.", 0.10),
        SpecialRoom("rest", "🕯️", "Sanctuary",
            "A moment of stillness. Ancient candles burn. The darkness holds no threat here.", 0.08),
        SpecialRoom("cursed", "💀", "Cursed Chamber",
            "Dark energy radiates from the walls. Something powerful stirs. The reward will be great — if you survive.", 0.08),
        SpecialRoom("secret", "🔍", "Hidden Passage",
            "A crack in the wall reveals a forgotten path. Someone was here before you.", 0.07),
        SpecialRoom("merchant", "🛒", "Wandering Merchant",
            "A hooded figure sits cross-legged in the darkness, wares spread before them.", 0.06),
    )

    /**
     * Plans the floor: the first and last rooms are normal, the ones between
     * may be special (generateFloorRooms).
     */
    fun planFloor(run: Run, dice: Dice) {
        val total = maxOf(1, run.floorRoomsNeeded)
        val plan = mutableListOf("normal")
        if (total > 2) {
            repeat(total - 2) {
                var roll = 0.0
                // One roll against the running total, done as a chain of chances.
                var picked = "normal"
                for (room in specialRooms) {
                    val chance = if (room.type == "merchant") Festival.merchantChance(run, room.chance) else room.chance
                    if (dice.chance(chance / maxOf(0.0001, 1 - roll))) { picked = room.type; break }
                    roll += chance
                }
                plan.add(picked)
            }
        }
        if (total > 1) plan.add("normal")
        run.roomPlan = plan
    }

    /** The planned type of the room being entered (roomsOnFloor already counts it). */
    fun plannedRoom(run: Run): SpecialRoom? {
        val i = run.roomsOnFloor - 1
        if (i !in run.roomPlan.indices) return null
        return specialRooms.firstOrNull { it.type == run.roomPlan[i] }
    }

    data class Outcome(
        var message: String,
        var enemy: Enemy? = null,
        var openShop: Boolean = false,
        var item: Item? = null,
        var gold: Int = 0,
        var playerDied: Boolean = false,
        /** An achievement stat to count (dd_ach_stats). */
        var stat: String? = null,
        /** A music track to play over the moment. */
        var music: String? = null,
        /** Nothing happened yet (a requirement wasn't met): the choice stays open. */
        var retry: Boolean = false,
        /** A spirit to keep for good. */
        var spirit: String? = null,
        /** A Void Fragment for the Void Chronicles. */
        var voidFragment: Boolean = false,
        /** 12.3 Sky Ruins: you fell to the next floor, or the wind carried you past the room. */
        var skyFall: Boolean = false,
        var skyCarried: Boolean = false,
        /** 12.5: a gift left at another player's grave, for the app to send. */
        var graveGift: Graves.Gift? = null,
    )

    fun enterSpecial(room: SpecialRoom, run: Run, dice: Dice, wallet: Wallet, store: GameStore): Outcome {
        when (room.type) {
            "treasure" -> {
                val gold = 20 + run.floor * 5
                run.gold += gold
                wallet.addGold(gold)
                var msg = "💎 Treasure Chamber! +$gold gold"
                val loot = ItemTables.loot(run.dungeon)
                var found: Item? = null
                if (loot.isNotEmpty()) {
                    val item = loot[dice.roll(0..loot.size - 1)]
                    val (_, kept) = Inventory.pickUp(run, item, wallet)
                    if (kept != null) { found = item; msg += " and found ${item.name}" }
                }
                msg += "."
                if (dice.chance(0.30)) {
                    val coins = (jsParseInt(store.getItem("dd_mystery_coins")) ?: 0) + 1
                    store.setItem("dd_mystery_coins", coins.toString())
                    msg += " +1 mystery coin!"
                }
                if (dice.chance(0.10)) {
                    wallet.addDiamonds(1)
                    msg += " +1 diamond!"
                }
                return Outcome("$msg No enemies here.", item = found, gold = gold)
            }
            "rest" -> {
                val heal = jsRound(run.maxHp * 0.20)
                run.hp = minOf(run.maxHp, run.hp + heal)
                run.sp = minOf(run.maxSp, run.sp + 10)
                return Outcome("🕯️ Sanctuary. You rest briefly. Restored $heal HP and 10 SP. No enemies here.")
            }
            "cursed" -> {
                // The web version looked this enemy up in the wrong kind of table, so the
                // Cursed Chamber never actually spawned one. This is what it meant to do.
                val e = Combat.nextEnemy(run, dice)
                e.name = "Cursed " + e.name
                e.hp = jsRound(e.hp * 1.8)
                e.maxHp = e.hp
                e.gold = (e.gold.first * 3)..(e.gold.last * 3)
                return Outcome("💀 Cursed Chamber! A ${e.name} blocks your path. It is stronger than normal but carries triple gold.", enemy = e)
            }
            "secret" -> {
                val gold = 15 + run.floor * 3
                run.gold += gold
                wallet.addGold(gold)
                val loot = ItemTables.loot(run.dungeon)
                if (dice.chance(0.4) && loot.isNotEmpty()) {
                    val item = loot[dice.roll(0..loot.size - 1)]
                    Inventory.pickUp(run, item, wallet)
                    return Outcome("🔍 Hidden Passage. You find $gold gold and ${item.name} tucked away in the dark.", item = item, gold = gold)
                }
                return Outcome("🔍 Hidden Passage. You find $gold gold hidden in the shadows.", gold = gold)
            }
            "merchant" -> return Outcome("🛒 Wandering Merchant! A trader has set up shop here.", openShop = true)
            else -> return Outcome(room.desc)
        }
    }

    // Dungeon events

    data class Event(
        val id: String,
        val title: String,
        val text: String,
        val choices: List<String>,
        internal val weight: Int,
        internal val dungeons: List<String>?,
    )

    val events: List<Event> by lazy {
        listOf(
            Event("abyssal-singing", "The Singing",
                "From somewhere below, a voice drifts upward through the water. Beautiful. Wrong. A Siren call.",
                listOf("Follow the voice", "Ignore it"), 2, listOf("The Abyssal Deep")),
            Event("abyssal-crack", "Pressure Crack",
                "A crack runs through the wall. Water seeps through it. The pressure here could shatter the room at any moment.",
                listOf("Seal the crack (costs 10 HP)", "Leave it"), 2, listOf("The Abyssal Deep")),
            Event("abyssal-ship", "The Sunken Ship",
                "A wrecked vessel is wedged between the walls. Old. Very old. The hull is intact enough to search.",
                listOf("Search the ship", "Pass by"), 2, listOf("The Abyssal Deep")),
            Event("abyssal-shrine", "Bioluminescent Shrine",
                "A glowing altar rises from the ocean floor. Ancient. The light it produces is alive.",
                listOf("Pray at the shrine", "Ignore it"), 2, listOf("The Abyssal Deep")),
            Event("abyssal-witness", "The Witness",
                "A shark drifts from the dark. Large. Calm. It circles you slowly. It does not attack immediately. It watches. It has been watching for a long time.",
                listOf("Fight the shark"), 1, listOf("The Abyssal Deep")),
            Event("julio", "A Familiar Stranger",
                "A figure sits in the corner of the room. He does not look up. His name tag reads: JULIO. You have no idea who this is or how he got here.",
                listOf("Talk to Julio", "Offer Julio gold", "Leave quietly"), 1, null),
            MagicChamber.event,
            RareRooms.events[0],
            RareRooms.events[1],
            Bargains.events[0],
            Bargains.events[1],
            Event("shrine", "Ancient Shrine",
                "A crumbling shrine stands here, still faintly warm. Something about it feels like an offer.",
                listOf("Pray at the shrine", "Leave it alone"), 3, null),
            Event("chest", "Mysterious Chest",
                "A chest sits in the middle of the room. It was not here last time someone passed through. Or if it was, it moved.",
                listOf("Open the chest", "Leave it"), 3, null),
            Event("wounded", "Wounded Adventurer",
                "A figure slumps against the wall. Still breathing. Their eyes find yours and they hold up one hand — not attacking. Asking.",
                listOf("Give them a potion", "Keep moving"), 2, null),
            Event("shadow-mirror", "The Mirror",
                "A mirror stands in the corridor. It should not be here. It shows you — but the version in the mirror is at full health. It looks at you with something like pity. It offers you a deal.",
                listOf("Accept the deal", "Ignore it", "Shatter it"), 3, listOf(ShadowWorld.name)),
            Event("shadow-voice", "The Voice",
                "You hear your own voice coming from the next room. It says something you have not said yet. It sounds frightened. You recognize the words — you will say them eventually. The question is when.",
                listOf("Follow the voice", "Ignore it and move on"), 3, listOf(ShadowWorld.name)),
            Event("shadow-handwriting", "The Handwriting",
                "Notes on the wall. Your handwriting. You have no memory of writing them. They describe the next enemy in precise detail — its weaknesses, its patterns, how it moves. You do not know how you knew this.",
                listOf("Read the notes carefully", "Ignore them"), 3, listOf(ShadowWorld.name)),
            Event("shadow-offering", "The Offering",
                "Something left on the floor. It was not there a moment ago. It is wrapped in shadow cloth. It is addressed to you — your name, your class, your current floor. Whatever left it knows exactly who you are.",
                listOf("Take it", "Leave it"), 3, listOf(ShadowWorld.name)),
            Event("shadow-security-room", "The Security Room", "", emptyList(), 2, listOf(ShadowWorld.name)),
            Event("shadow-two-doors", "The Two Doors", "", emptyList(), 2, listOf(ShadowWorld.name)),
            Event("inscription", "Ancient Inscription",
                "Words carved into the wall in a language older than this kingdom. You can read three of them. They say something about what is below.",
                listOf("Study the inscription", "Move on"), 2, null),
        )
    }

    private fun Compass.raw() = name

    /**
     * An event by id. The Two Doors and the Security Room carry their roll in
     * the id ("shadow-two-doors-2", "shadow-security-east").
     */
    fun event(id: String): Event? {
        if (id.startsWith("shadow-two-doors-")) {
            val n = id.removePrefix("shadow-two-doors-").toIntOrNull()
            if (n != null && n in ShadowEvents.doors.indices) {
                val d = ShadowEvents.doors[n]
                return Event(id, "The Two Doors",
                    "The corridor ends in two doors. There is no going back. You must choose one. The dungeon does not offer alternatives. Door one: ${d.first} Door two: ${d.second}",
                    listOf("Door One: ${d.first}", "Door Two: ${d.second}"), 0, null)
            }
        }
        if (id.startsWith("shadow-security-")) {
            val dir = ShadowEvents.securityDirection(id)
            if (dir != null) {
                return Event(id, "The Security Room",
                    "Four camera feeds — North, South, East, West. The Darkness Swallower is on one feed. Listen for the growl: it comes from its camera. Then escape the opposite direction. You have ${ShadowEvents.securitySeconds.toInt()} seconds. The growl is coming from the ${dir.raw()}.",
                    Compass.entries.map { "Escape ${it.raw()}" }, 0, null)
            }
        }
        if (id == EchoChamber.id) return EchoChamber.event
        SkyRuins.event(id)?.let { return it }
        HollowEvents.event(id)?.let { return it }
        SpecialEncounters.event(id)?.let { return it }
        return events.firstOrNull { it.id == id }
    }

    /** An event by id, including the ones only the run knows (12.5's graves). */
    fun event(id: String, run: Run): Event? = Lair.event(id, run) ?: Graves.event(id, run) ?: event(id)

    /**
     * A quiet room has a 10% chance of an event (rollDungeonEvent). General events
     * don't happen in the Abyssal Deep, which has its own.
     */
    fun rollEvent(run: Run, dice: Dice): Event? {
        // The Watching: no event rooms.
        if (RunModifiers.noEvents(run) || !dice.chance(0.10)) return null
        val pool = mutableListOf<Event>()
        for (e in events) {
            if (e.dungeons != null && run.dungeon !in e.dungeons) continue
            if (e.dungeons == null && (run.dungeon == "The Abyssal Deep" || run.dungeon == ShadowWorld.name)) continue
            repeat(e.weight) { pool.add(e) }
        }
        // 12.5: another player's grave, in the dungeons that have general events, and the Echo Chamber.
        if (run.dungeon != "The Abyssal Deep" && run.dungeon != ShadowWorld.name) pool += Graves.rollable(run) + EchoChamber.rollable(run)
        if (pool.isEmpty()) return null
        val e = pool[dice.roll(0..pool.size - 1)]
        if (e.id == "shadow-two-doors") return event("shadow-two-doors-${dice.roll(0..ShadowEvents.doors.size - 1)}")
        if (e.id == "shadow-security-room") return event("shadow-security-${Compass.entries[dice.roll(0..3)].raw()}")
        return e
    }

    internal val potion get() = Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "Restores 40 HP.", heal = 40)
    internal val greaterPotion get() = Item(name = "Greater Potion", icon = "💊", type = "potion", desc = "Restores 80 HP.", heal = 80)
    internal val spiritTonic get() = Item(name = "Spirit Tonic", icon = "🔵", type = "sp-potion", desc = "Restores 15 SP.", sp = 15)

    /**
     * 12.5: an event's enemy, as strong as the floor and the hero, like any
     * other (the Sunken Ship's and the Siren's came at their floor 1 strength,
     * so a max-level hero met a level 1 monster).
     */
    internal fun scaled(t: EnemyTemplate, run: Run): Enemy {
        val e = Enemy.spawn(t, run.floor, run.level, Combat.ngCount(run), run.difficulty == Difficulty.ENDLESS)
        Challenges.shape(e, run)
        return e
    }

    /**
     * Carries out the player's choice for the pending event.
     * [julioMet]: how many times you've talked to Julio (julioFound), this time included.
     */
    fun choose(choice: Int, run: Run, dice: Dice, wallet: Wallet, julioMet: Int = 0, store: GameStore? = null): Outcome {
        // A requirement wasn't met (no potion, not enough gold): the event stays open
        // to choose again. Swift gets this from working on a copy of the run.
        val id = run.pendingEvent
        val out = resolve(choice, run, dice, wallet, julioMet, store)
        if (out.retry && run.pendingEvent == null) run.pendingEvent = id
        return out
    }

    private fun resolve(choice: Int, run: Run, dice: Dice, wallet: Wallet, julioMet: Int, store: GameStore?): Outcome {
        val id = run.pendingEvent ?: return Outcome("")
        run.pendingEvent = null
        fun gold(g: Int) { run.gold += g; wallet.addGold(g) }

        if (id.startsWith("npc-") || id in setOf("black-box", "easter-bunny", "easter-bunny-owned", "abyssal-witness")) {
            return SpecialEncounters.choose(id, choice, run, dice, wallet)
        }
        // 12.6 Heist Mode: a Lair's trap and puzzle rooms.
        if (id.startsWith("lair-")) Lair.choose(id, choice, run, dice)?.let { return it }
        if (id == MagicChamber.id) return MagicChamber.choose(choice, run, store)
        RareRooms.choose(id, choice, run, dice, wallet)?.let { return it }
        if (id.startsWith(Graves.prefix)) Graves.choose(id, choice, run, wallet, store)?.let { return it }
        if (id == EchoChamber.id) return EchoChamber.choose(choice, run, dice)
        Bargains.choose(id, choice, run)?.let { return it }
        if (id.startsWith("weeping-")) return HollowEvents.choose(id, choice, run, dice, wallet)
        if (id.startsWith("shadow-")) return ShadowEvents.choose(id, choice, run, dice, wallet)
        if (id.startsWith("sky-")) {
            val (o, fall, carried) = SkyRuins.choose(id, choice, run)
            o.skyFall = fall
            o.skyCarried = carried
            return o
        }

        when (id) {
            "abyssal-singing" -> if (choice == 0) {
                if (dice.chance(0.5)) {
                    run.inventory.add(Item(id = "rune-strength", name = "Coral Charm", icon = "🪸", type = "rune", desc = "A charm from the deep. +6 attack for the rest of this run."))
                    return Outcome("You find a Coral Charm where the voice led. It is beautiful. You take it.")
                }
                val siren = scaled(EnemyTemplate(name = "Siren", icon = "🧜", hp = 65, atk = 12..20, gold = 9..17), run)
                return Outcome("The voice belonged to a Siren. It was waiting. It is no longer singing.", enemy = siren)
            } else return Outcome("You walk past the corridor. The singing fades. You feel watched.")
            "abyssal-crack" -> if (choice == 0) {
                if (run.hp <= 10) return Outcome("You are too weak to seal it. The crack widens.")
                run.hp -= 10
                val g = 25 + run.floor * 5
                gold(g)
                return Outcome("You seal the crack with your hands. It costs you 10 HP. The room holds. You find $g gold in the wall as it seals.", gold = g)
            } else {
                run.hp = maxOf(1, run.hp - 5)
                return Outcome("The crack widens as you pass. The pressure punishes your indifference. Minus 5 HP.")
            }
            "abyssal-ship" -> if (choice == 0) {
                val roll = dice.roll(0..9)
                if (roll < 4) {
                    val item = listOf(potion, greaterPotion, spiritTonic)[dice.roll(0..2)]
                    run.inventory.add(item)
                    return Outcome("Inside the hull you find a ${item.name}. The crew left in a hurry.", item = item)
                }
                if (roll < 7) {
                    val g = 30 + run.floor * 8
                    gold(g)
                    return Outcome("The captain's chest is still sealed. Inside: $g gold and nothing else. The captain valued simplicity.", gold = g)
                }
                val t2 = Bestiary.enemies("The Abyssal Deep").t2
                val t = t2[dice.roll(0..t2.size - 1)]
                return Outcome("Something was living in the ship. It is not happy.", enemy = scaled(t, run))
            } else return Outcome("You leave the ship undisturbed. It earned its rest.")
            "abyssal-shrine" -> if (choice == 0) {
                return when (dice.roll(0..2)) {
                    0 -> { run.hp = minOf(run.maxHp, run.hp + 30); Outcome("The shrine heals you. Plus 30 HP. The light dims slightly after. A fair trade.") }
                    1 -> { run.sp = minOf(run.maxSp, run.sp + 20); Outcome("The shrine restores your spirit. Plus 20 SP. The ocean approves.") }
                    else -> { run.atkBonus += 3; Outcome("The shrine grants strength. Plus 3 attack for the rest of this run.") }
                }
            } else return Outcome("You leave the shrine alone. It continues to glow behind you as you walk away.")
            "julio" -> when (choice) {
                0 -> {
                    // The third time on, he acknowledges you (and the potion is a Greater one).
                    val knows = julioMet >= 3
                    val msgs = if (knows) listOf(
                        "He looks up. For the first time, he looks directly at you. \"You keep finding me,\" he says. \"That is either very good or very bad.\" He does not say which.",
                        "\"You again,\" he says. He does not sound surprised. He sounds like someone who has never been surprised by anything. \"Sit down.\" There is nowhere to sit. You sit anyway.",
                        "He slides something across the floor. It is the DDDI founding charter. Your name is on it. You have never signed anything. \"You were always going to be here,\" he says.",
                        "\"I have been here longer than the dungeon,\" he says. \"I will be here after it ends.\" He hands you a Greater Potion. \"You look like you need this more than I do.\"",
                    ) else listOf(
                        "He looks up slowly. \"The audit went well,\" he says. Then he is gone.",
                        "He slides a potion across the floor without looking at you. You gain a Health Potion.",
                        "\"Three hundred fifty-nine million years,\" he says quietly. \"Give or take.\" He does not elaborate.",
                        "He hands you a crumpled note. It reads: COMPLIANCE IS MANDATORY. The handwriting is yours somehow.",
                        "He nods once. You feel 10 HP restored. He returns to staring at the wall.",
                        "\"The Department is watching,\" he says. \"It is always watching.\" He gestures vaguely at everything.",
                    )
                    val roll = dice.roll(0..msgs.size - 1)
                    if (roll == 1 && !knows) run.inventory.add(potion)
                    if (roll == 3 && knows) run.inventory.add(greaterPotion)
                    if (roll == 4) run.hp = minOf(run.maxHp, run.hp + 10)
                    // julioRestoresSanity: he is completely unbothered, which is grounding.
                    if (Sanity.active(run)) {
                        Sanity.restore(run, 15)
                        return Outcome("Julio. " + msgs[roll] + " Julio is completely unbothered by everything around him. This is somehow grounding. Plus 15 sanity.")
                    }
                    return Outcome("Julio. " + msgs[roll])
                }
                1 -> {
                    if (run.gold < 10 || !wallet.spendGold(10)) {
                        return Outcome("You do not have enough gold. Julio watches you search your pockets. He says nothing. This is somehow worse.")
                    }
                    run.gold -= 10
                    return when (dice.roll(0..3)) {
                        0 -> {
                            run.maxHp += 5
                            run.hp = minOf(run.maxHp, run.hp + 5)
                            Outcome("He accepts the gold without comment. Your max HP increases by 5.")
                        }
                        1 -> Outcome("He looks at the gold. He looks at you. He puts it in his pocket. Nothing happens. Nothing was supposed to happen.")
                        2 -> { gold(10); Outcome("He refuses. \"The DDDI does not accept bribes,\" he says. \"The DDDI accepts compliance.\" Your gold is returned.") }
                        else -> { run.inventory.add(spiritTonic); Outcome("He takes the gold and hands you a Spirit Tonic in return.") }
                    }
                }
                else -> {
                    val msgs = listOf(
                        "You back away slowly. He watches you go. His expression does not change. It never changes.",
                        "As you leave you hear him say: \"Noted.\" You do not know what he noted. You do not ask.",
                        "You leave. When you glance back the room is empty. The name tag is on the floor.",
                        "He waves. It is the most unsettling wave you have ever seen.",
                    )
                    return Outcome(msgs[dice.roll(0..msgs.size - 1)])
                }
            }
            "shrine" -> if (choice == 0) {
                return when (dice.roll(0..3)) {
                    0 -> { run.hp = minOf(run.maxHp, run.hp + 20); Outcome("The shrine's warmth heals you. +20 HP.") }
                    1 -> { run.atkBonus += 2; Outcome("Your weapon feels keener. +2 attack.") }
                    2 -> { run.defBonus += 2; Outcome("Your resolve hardens. +2 defense.") }
                    else -> { run.sp = minOf(run.maxSp, run.sp + 8); Outcome("Your mind clears. +8 SP.") }
                }
            } else return Outcome("You leave the shrine undisturbed.")
            "chest" -> if (choice == 0) {
                if (dice.chance(0.35)) {
                    val bite = dice.roll(10..20)
                    run.hp = maxOf(0, run.hp - bite)
                    return Outcome("MIMIC! The chest bites you for $bite damage! HP: ${run.hp} of ${run.maxHp}.", playerDied = run.isDead)
                }
                val g = dice.roll(15..35)
                gold(g)
                return Outcome("The chest contains $g gold and something that smells like old paper.", gold = g)
            } else return Outcome("You leave the chest. Some decisions are wisdom.")
            "wounded" -> if (choice == 0) {
                val i = run.inventory.indexOfFirst { it.type == "potion" }
                if (i < 0) return Outcome("You have no potions to give. They nod and close their eyes.")
                run.inventory.removeAt(i)
                Progression.gainXP(run, 40)
                return Outcome("They drink it and their color returns. They press a coin into your hand and point down a side passage. +40 XP.")
            } else return Outcome("You step over them and keep moving. The dungeon does not judge. Probably.")
            "inscription" -> if (choice == 0) {
                val xp = dice.roll(20..35)
                Progression.gainXP(run, xp)
                return Outcome("You spend time translating. Most of it is a warning. Some of it is a map. +$xp XP.")
            } else return Outcome("The inscription watches you leave. Inscriptions cannot watch. You are fairly certain.")
        }
        return Outcome("")
    }
}

// Julio's fragments (JULIO_FRAGMENTS, collectJulioFragment)

/**
 * Talking to Julio hands you one of five fragments, kept across characters;
 * the fifth unlocks his story in the Chronicles Library (dd_julio_story).
 */
object JulioFragments {
    data class Fragment(val id: String, val text: String)
    data class Collected(val fragment: Fragment, val count: Int, val storyUnlocked: Boolean)

    val all: List<Fragment> = listOf(
        Fragment("jf1", "A folded piece of paper. It reads: \"Back at 3AM. — J\""),
        Fragment("jf2", "A name tag. It says JULIO. Someone has written underneath in small letters: \"still here.\""),
        Fragment("jf3", "A memo. \"RE: Founding Charter signatures. I signed it because it was on my desk. I thought it needed a signature. — J\""),
        Fragment("jf4", "A lunch schedule. 3AM to 3:15AM. Every day. The dungeon is listed as the lunch location."),
        Fragment("jf5", "A note. \"The Department keeps asking where I am. I am right here. I am always right here. — Julio\""),
    )

    private val strings = ListSerializer(String.serializer())

    fun collected(store: GameStore): List<String> =
        store.getItem("dd_julio_fragments")?.let { runCatching { GameJson.decodeFromString(strings, it) }.getOrNull() } ?: emptyList()

    /** One not yet found (null once all five are); storyUnlocked the moment the fifth is found. */
    fun collect(store: GameStore, dice: Dice): Collected? {
        val have = collected(store).toMutableList()
        val left = all.filter { it.id !in have }
        if (left.isEmpty()) return null
        val f = left[dice.roll(0..left.size - 1)]
        have.add(f.id)
        store.setItem("dd_julio_fragments", GameJson.encodeToString(strings, have))
        var unlocked = false
        if (have.size >= all.size && store.getItem("dd_julio_story") == null) {
            store.setItem("dd_julio_story", "true")
            unlocked = true
        }
        return Collected(f, have.size, unlocked)
    }
}

// The Sunken Archives' lore pages (SUNKEN_LORE_FRAGMENTS)

/**
 * Eight pages of the Archives' records. The web version wrote them but
 * never handed them out; here, studying an inscription in the Sunken
 * Archives finds the next one (kept across characters).
 */
object SunkenPages {
    data class Page(val name: String, val text: String)

    val all: List<Page> = listOf(
        Page("Page 1 of the Founding Record", "The Archives were established in the year of the Second Tide. We chose this location because the water preserves. The Chancellor said nothing drowns here. The Chancellor has not been seen in forty years."),
        Page("A Cataloguer Log", "Day 847. Found another section today that does not appear on any map of the building. The books there are in perfect condition. I cannot read the title of a single one. They seem different each time I look."),
        Page("Torn Research Note", "The Leviathan arrived three hundred years before the Archives were built. We built around it. This was not a choice. This was the only option. You cannot move something that has always been there."),
        Page("The Last Curator Manifesto", "I have been here long enough to understand. The Archives do not preserve knowledge. The Archives preserve everything. Every thought that has ever been thought in this place still exists here. That includes the bad ones."),
        Page("Expedition Journal — Final Entry", "The water is rising again. This happens twice a year. The books do not get wet. The researchers do. I have stopped questioning this. I have stopped questioning most things. It is easier."),
        Page("Classification Record — Item 7,891", "Item: Unknown. Origin: Unknown. Date catalogued: Unknown. Current location: Unknown. Notes: Do not look for it. It will find the catalog entry on its own. This is fine. This has always been fine."),
        Page("A Child Drawing", "[A drawing of the Archives, rendered in faded ink. Everything is accurate — the shelves, the reading desks, the flooded floors — except in the drawing, every bookshelf has eyes. In the corner, in small handwriting: I found the special section. I did not come back out the same way I went in. This is an improvement.]"),
        Page("The Archivist Oath — Partial", "...and I swear to preserve what is written, to catalog what is found, to shelve what arrives, and to ask no questions about where it came from. The Archives hold all knowledge. Some of it is knowledge of things that should not be known. This is not my concern. My concern is correct shelving procedure."),
    )

    /** The next page not yet found, or null once all eight are. Returns the page and its number. */
    fun next(store: GameStore): Pair<Page, Int>? {
        val have = store.getItem("swift_sunken_pages")?.toIntOrNull() ?: 0
        if (have >= all.size) return null
        store.setItem("swift_sunken_pages", (have + 1).toString())
        return all[have] to have + 1
    }
}
