package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive

/**
 * Boss previews (BOSS_INTROS, showBossPreview), dungeon intros (DUNGEON_INTROS,
 * showDungeonIntro), run start quotes (RUN_START_QUOTES, showRunStartQuote) and the
 * class item in every floor shop (getClassShopItem).
 */
object Intros {
    val bossIntros: Map<String, String> = mapOf(
        "Malachar the Undying" to "He refused to die. He still refuses. He has been refusing for a very long time.",
        "The Bone Colossus" to "Assembled from every skeleton in the Crypt. It remembers all of their deaths.",
        "The Crypt Sovereign" to "The dungeon itself built this thing. For occasions exactly like this one.",
        "Vel Ashara Reborn" to "The city did not just burn. It became this.",
        "The Eternal Pyre" to "The fire became aware three hundred years ago. It has been thinking ever since.",
        "The Ash Sovereign" to "It rules what the flames left behind. Which is everything.",
        "The Glacial Titan" to "It has been here since before the ice. The ice formed around it.",
        "The Frosthold Sovereign" to "Nothing survives the Abyss. Except this.",
        "The Eternal Winter" to "The cold does not want you here. It will make this very clear.",
        "The Drowned Curator" to "It has read every book in the Archives. It did not enjoy what it learned.",
        "Leviathan of the Deep" to "The Archives were built around it. Not on top of it. Around it.",
        "The Last Librarian" to "She stayed when everyone else drowned. She has had a very long time to be angry.",
        "The Dungeon Itself" to "You have descended far enough that the dungeon noticed you. This is not good.",
        "The Nightmare Sovereign" to "It was always here. You simply could not see it until now.",
        "Void Incarnate" to "The void has a name. You cannot pronounce it. This is for the best.",
        "Grand Overseer of the DDDI" to "The audit begins NOW.",
        "The Leviathan" to "It did not come here. It has always been here. You descended into it.",
        "The Ancient Tide" to "The ocean remembers every ship that sank. This is what memory becomes.",
        "The Drowned God" to "It was worshipped once. Then the sea rose. It is still waiting for the prayers to resume.",
        "The Abyssal Crown" to "Something at the bottom of everything decided it wanted to be in charge.",
        "The Deep Archivist" to "It has catalogued every creature that ever drowned. You are about to become an entry.",
        "The Echo" to "It is a copy of something you already killed. It remembers the fight. It will not make the same mistakes.",
        "The Shapeshifter" to "It has waited 3000 years for someone worth copying. Now it wears your face. It knows every move you will make.",
    )
    const val bossFallback = "Something ancient stirs at the end of the hall. Something that has been waiting."

    val dungeonIntros: Map<String, Pair<String, String>> = mapOf(
        "Crypt of Malachar" to Pair("Entering the Crypt", "Malachar has been waiting. He has been waiting for a very long time. He is patient in the way that only things which cannot die are patient."),
        "The Ashbound Wastes" to Pair("Entering the Wastes", "The fire remembers everyone who has come here. It has a very good memory. It has had a long time to practice."),
        "Frosthold Abyss" to Pair("Entering the Abyss", "The cold is not a temperature. It is a presence. It has noticed you. It is deciding what to do about that."),
        "The Sunken Archives" to Pair("Entering the Archives", "The water is perfectly still. The candles are still lit. Something has been cataloguing. It has found a new entry."),
        "The Hollow" to Pair("Entering the Hollow", "The house knows you are here. It has always known. It has been waiting for you specifically. It does not explain how it knew."),
        "The Whispering Forest" to Pair("Entering the Forest", "The trees do not move in the wind here. There is no wind. The sound you hear is not the wind. The forest would like you to know that."),
        "The Infernal Descent" to Pair("Entering the Infernal", "Everything here has already burned. It burns still. The things that live in the fire have stopped noticing the fire. They will notice you."),
        "The Abyssal Deep" to Pair("Descending into the Deep", "The deepest dungeon. Every boss here has four phases and at least 600 HP. It hits harder than anything you have faced. Stock every potion. Use every skill. Cast every spell. You have been warned."),
        "The Shadow World" to Pair("Entering the Shadow World", "It has existed for 3000 years beneath a cursed forest. It does not obey your rules. The Shapeshifter waits at the end — wearing your face, using your skills, knowing your every move. Nothing that enters here leaves unchanged."),
        "The Sky Ruins" to Pair("Climbing into the Sky Ruins", "The stairs end in open sky. Below you, clouds. Ahead, broken towers wrapped in vines thicker than your arm. Something sweet is in the air. It burns a little when you breathe."),
    )

    val runStartQuotes: Map<String, Map<String, String>> = mapOf(
        "Crypt of Malachar" to mapOf(
            "Warrior" to "The Crypt has broken stronger than you. That is not a warning. It is a challenge.",
            "Monk" to "The dead here have forgotten stillness. You have not. Remind them.",
            "Assassin" to "The Crypt sees everything. Move anyway.",
            "Paladin" to "The divine light you carry is the first light this place has seen in a thousand years. Use it.",
            "Naturalist" to "Nothing grows in the Crypt. You are about to change that.",
            "Sorcerer" to "The magic here is old and angry. Yours is newer. Show it the difference.",
            "Necromancer" to "The dead here are not your enemies. They are your colleagues. Introduce yourself.",
            "Berserker" to "The undead have been angry for a thousand years. You have been angry longer. You win.",
            "Bard" to "You will sing in the Crypt. The dead will listen. They have not heard music in centuries.",
            "Alchemist" to "The Crypt is one giant experiment. You are the variable it did not account for.",
            "BloodKnight" to "Blood answers blood. The Crypt has plenty. So do you.",
            "Druid" to "Nothing lives here. Yet. Give it time.",
        ),
        "The Ashbound Wastes" to mapOf(
            "Warrior" to "The fire has never met a wall before. You are the wall.",
            "Monk" to "The Wastes burn everything. Find the stillness inside the fire.",
            "Assassin" to "Everything in the Wastes is on fire. Smoke makes excellent cover.",
            "Paladin" to "Your faith burns hotter than this place. Prove it.",
            "Naturalist" to "The Wastes forgot what living things feel like. Be a reminder.",
            "Sorcerer" to "The fire here is ancient. Ancient things can still be surprised.",
            "Necromancer" to "Even ash remembers what it was. Ask it.",
            "Berserker" to "The Wastes want to make you rage. You were already raging. You are ahead.",
            "Bard" to "No one has sung in the Wastes. The silence has gone on long enough.",
            "Alchemist" to "Heat plus pressure plus the right compound equals opportunity. Calculate accordingly.",
            "BloodKnight" to "The Wastes run red beneath the ash. You will feel at home.",
            "Druid" to "One green thing. That is all you need to leave behind. Start small.",
        ),
        "Frosthold Abyss" to mapOf(
            "Warrior" to "The cold slows everything down. Not you. Never you.",
            "Monk" to "The Abyss is perfectly still. So are you. One of you will move first.",
            "Assassin" to "Ice reflects everything. Do not let it reflect you.",
            "Paladin" to "The cold cannot touch what has already been claimed by the divine.",
            "Naturalist" to "The Abyss has been frozen so long it forgot spring exists. Teach it.",
            "Sorcerer" to "Old cold magic versus new hot magic. The math is in your favor.",
            "Necromancer" to "The frozen dead are the most patient dead. They have been waiting for someone to talk to.",
            "Berserker" to "The cold tries to slow your anger. Your anger is faster than cold.",
            "Bard" to "The Abyss has been silent forever. That ends today.",
            "Alchemist" to "Freezing point. Boiling point. You know exactly where the interesting things happen.",
            "BloodKnight" to "Blood does not freeze. You have tested this.",
            "Druid" to "Under all that ice something is still alive. Find it.",
        ),
        "The Sunken Archives" to mapOf(
            "Warrior" to "The Archives recorded every warrior who entered. None of them finished the index.",
            "Monk" to "The Archives contain every answer ever written. The question is whether you survive long enough to read them.",
            "Assassin" to "The Archives know everything. Make sure they do not learn too much about you.",
            "Paladin" to "The drowned scholars chose knowledge over faith. Show them what faith chose.",
            "Naturalist" to "The Archives catalogued every living thing. They missed a few. You will find them.",
            "Sorcerer" to "Every spell ever written is in here somewhere. Try not to accidentally read one.",
            "Necromancer" to "The drowned scholars died for knowledge. They will appreciate the professional courtesy.",
            "Berserker" to "Knowledge is power. Power is what you hit things with. You are ready.",
            "Bard" to "You are about to become the most dramatic entry in the Archives. Make it worth reading.",
            "Alchemist" to "The restricted section exists for a reason. That reason is about to become your opportunity.",
            "BloodKnight" to "The Archives are written in ink. You prefer a different medium. Make your mark.",
            "Druid" to "The waterlogged plants in the Archives are trying very hard. Help them.",
        ),
        "The Hollow" to mapOf(
            "Warrior" to "The house wants you afraid. Refuse.",
            "Monk" to "The Hollow is full of noise disguised as silence. Listen through it.",
            "Assassin" to "The house watches every room. Every room except the one you are already in.",
            "Paladin" to "The Hollow has not felt holy light in a very long time. It is about to.",
            "Naturalist" to "Something alive is in the Hollow. Something that should not be. It might be you.",
            "Sorcerer" to "The Hollow runs on old grief. Grief is just energy with nowhere to go. Redirect it.",
            "Necromancer" to "The dead in the Hollow were not expecting a colleague. The surprise is yours to exploit.",
            "Berserker" to "The house is built on fear. You are not afraid. This is already over.",
            "Bard" to "The Hollow has been silent for decades. You are going to fix that whether it wants you to or not.",
            "Alchemist" to "The Hollow is a controlled environment. You are the uncontrolled variable.",
            "BloodKnight" to "The house keeps what it takes. Make sure it remembers what it took from you.",
            "Druid" to "The garden died when the house did. One of you is going to fix that today.",
        ),    )

    /** classItems: the type, then heal / atk / sp. */
    internal val classItems: Map<String, Item> = mapOf(
        "Warrior" to Item(name = "War Banner", icon = "🏴", type = "atk-potion", desc = "Permanent +5 attack this run.", cost = 20, atk = 5),
        "Monk" to Item(name = "Meditation Stone", icon = "🧘", type = "sp-potion", desc = "Restore 25 SP instantly.", cost = 18, sp = 25),
        "Assassin" to Item(name = "Shadow Oil", icon = "🌑", type = "def-potion", desc = "Next attack guaranteed critical hit.", cost = 15),
        "Paladin" to Item(name = "Holy Water", icon = "✝️", type = "potion", desc = "Restores 60 HP with divine blessing.", heal = 60, cost = 20),
        "Naturalist" to Item(name = "Nature Salve", icon = "🍃", type = "potion", desc = "Natural remedy. Restores 45 HP.", heal = 45, cost = 14),
        "Sorcerer" to Item(name = "Spell Scroll", icon = "📜", type = "sp-potion", desc = "Restores 35 SP. Arcane knowledge.", cost = 22, sp = 35),
        "Necromancer" to Item(name = "Soul Shard", icon = "💠", type = "sp-potion", desc = "Crystallized soul energy. +20 SP.", cost = 16, sp = 20),
        "Berserker" to Item(name = "Rage Brew", icon = "🍺", type = "atk-potion", desc = "Permanent +8 attack. Pure fury.", cost = 22, atk = 8),
        "Bard" to Item(name = "Inspiration", icon = "🎵", type = "sp-potion", desc = "Musical inspiration. +20 SP.", cost = 15, sp = 20),
        "Alchemist" to Item(name = "Base Reagents", icon = "⚗️", type = "cursed", desc = "Raw alchemical components. Unpredictable.", cost = 5),
        "BloodKnight" to Item(name = "Blood Vial", icon = "🩸", type = "potion", desc = "Dark crimson brew. Restores 50 HP.", heal = 50, cost = 18),
        "Druid" to Item(name = "Ancient Root", icon = "🌿", type = "potion", desc = "Ancient healing root. Restores 45 HP.", heal = 45, cost = 14),
        "Warlock" to Item(name = "Soul Fragment", icon = "🧿", type = "sp-potion", desc = "Dark soul energy. Restores 30 SP.", cost = 18, sp = 30),
        "DeathKnight" to Item(name = "Death Rune", icon = "💀", type = "atk-potion", desc = "Runic power. Permanent +6 attack this run.", cost = 20, atk = 6),
        "Dragonborn" to Item(name = "Dragon Scale", icon = "🐉", type = "atk-potion", desc = "A scale that radiates ancient power. +7 attack.", cost = 22, atk = 7),
        "Cleric" to Item(name = "Holy Relic", icon = "✝️", type = "potion", desc = "Sacred relic. Restores 70 HP with divine light.", heal = 70, cost = 24),
        "Wizard" to Item(name = "Spell Scroll", icon = "📜", type = "sp-potion", desc = "Arcane scroll. Restores 40 SP instantly.", cost = 20, sp = 40),
    )

    /**
     * One item for your class in every floor shop; on NG+ the Veteran Elixir instead.
     * Class items that say "permanent" add to your attack for the run, and Shadow Oil
     * makes your next attack a critical (the web version's handler for it never ran).
     */
    fun classShopItem(run: Run): Item? {
        if (run.ngPlus) {
            return Item(name = "Veteran Elixir", icon = "⭐", type = "potion", desc = "NG+ exclusive. Restores 100 HP. For survivors.", heal = 100, cost = 35)
        }
        val item = classItems[run.cls] ?: return null
        return when {
            item.name == "Shadow Oil" -> item.copy(extra = item.extra + ("classItem" to JsonPrimitive("crit")))
            item.type == "atk-potion" -> item.copy(extra = item.extra + ("classItem" to JsonPrimitive("permanent")))
            else -> item.copy()
        }
    }

    /** Using a class item. Null when the item is an ordinary one. */
    internal fun use(run: Run, index: Int): Inventory.Outcome? {
        val item = run.inventory[index]
        return when (item.extra["classItem"]?.asString()) {
            "crit" -> {
                run.markedKill = true
                run.inventory.removeAt(index)
                Inventory.Outcome("Shadow Oil applied. Next attack guaranteed critical!")
            }
            "permanent" -> {
                val n = item.atk ?: 4
                run.atkBonus += n
                run.inventory.removeAt(index)
                Inventory.Outcome("Used ${item.name}. +$n attack for the rest of this run.")
            }
            else -> null
        }
    }

    fun bossIntro(name: String): String = bossIntros[name] ?: bossFallback

    /** showRunStartQuote: the quote for this dungeon and class, if there is one. */
    fun runStartQuote(dungeon: String, cls: String): String? = runStartQuotes[dungeon]?.get(cls)
}
