package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The play bot shared by AutoPlayTest, CreationBotTest and NewHeroesTest (AutoPlayTests.swift). */
object Bot {
    val apocalypseAxe = Item(id = "axe", name = "Battle Axe", icon = "🪓", type = "weapon", desc = "Heavy.",
        atkBase = listOf(10, 20), level = 1, isEquippable = true, extra = mapOf("rarityEffect" to JsonPrimitive("apocalypse")))

    fun newRun(cls: String, dungeon: String = "Crypt of Malachar", difficulty: Difficulty = Difficulty.WANDERER) =
        Run(PlayerCharacter.create("Bot", cls, "Human", "Thief", dungeon, difficulty))

    fun brokenState(r: Run): String? {
        if (r.maxHp < 1) return "max HP is ${r.maxHp}"
        if (r.hp < 0) return "HP is negative (${r.hp})"
        if (r.hp > r.maxHp) return "HP ${r.hp} is above max HP ${r.maxHp}"
        if (r.sp < 0) return "SP is negative (${r.sp})"
        if (r.fight.shield < 0) return "shield is negative (${r.fight.shield})"
        if (r.gold < 0) return "gold is negative (${r.gold})"
        r.enemy?.let { e ->
            if (e.maxHp < 1) return "${e.name}'s max HP is ${e.maxHp}"
            if (e.hp > e.maxHp) return "${e.name} has ${e.hp} HP, above its max ${e.maxHp}"
        }
        return null
    }

    private val buttons = listOf(PlayerAction.attack, PlayerAction.attack, PlayerAction.heavy, PlayerAction.defend, PlayerAction.flee)

    /** One fight with random buttons; the first broken state, or null. */
    fun playOne(r: Run, dice: Dice): String? {
        val recent = ArrayDeque<String>()
        repeat(150) {
            val e = r.enemy
            if (!r.inCombat || e == null) return@repeat
            val res = if (dice.roll(0..9) < 5 && r.unlockedSkills.isNotEmpty()) {
                val s = r.unlockedSkills[dice.roll(0..r.unlockedSkills.size - 1)]
                recent.add("skill $s vs ${e.name} (${e.hp} HP)")
                Skills.use(r, s, dice)
            } else {
                val a = buttons[dice.roll(0..4)]
                recent.add("${a.name} vs ${e.name} (${e.hp} HP)")
                Combat.takeTurn(r, a, dice)
            }
            if (recent.size > 6) recent.removeFirst()
            brokenState(r)?.let { return it + "\n    last actions: " + recent.joinToString(" → ") }
            if (res.playerDied || r.hp <= 0) { endFight(r); return null }
        }
        endFight(r)
        return null
    }

    private fun endFight(r: Run) {
        if (r.inCombat) { r.inCombat = false; r.enemy = null; r.foes = emptyList() }
    }

    /** CreationBotTests.fight: every skill unlocked, fights on rising floors. */
    fun fight(r: Run, dice: Dice, fights: Int): String? {
        r.unlockedSkills = Skills.all(r.cls).map { it.effect }
        for (f in 0 until fights) {
            r.floor = listOf(1, 4, 7, 10)[f % 4]
            r.hp = r.maxHp; r.sp = r.maxSp
            val foe = if (r.floor % 5 == 0) Combat.nextBoss(r, dice) else Combat.nextEnemy(r, dice)
            Combat.begin(r, foe)
            playOne(r, dice)?.let { return "fight ${f + 1} vs ${foe.name}: $it" }
            if (r.hp <= 0) return null
        }
        return null
    }
}

/** Ports AutoPlayTests. */
class AutoPlayTest {
    private fun snapshot(r: Run) = listOf(
        "shield" to r.fight.shield.toDouble(), "dodges" to r.fight.dodges.toDouble(),
        "max HP" to r.maxHp.toDouble(), "max SP" to r.maxSp.toDouble(),
        "attack bonus" to r.atkBonus.toDouble(), "defense bonus" to r.defBonus.toDouble(),
        "fight attack" to r.fight.atk.toDouble(), "fight defense" to r.fight.def.toDouble(),
        "free skills" to r.freeSkills.toDouble(), "skill damage bonus" to r.skillDamageBonus,
        "all damage bonus" to r.allDamageBonus, "gold" to r.gold.toDouble(), "xp" to r.xp.toDouble(),
    )

    @Test fun freeSkillsCannotGrowWithoutLimit() {
        val problems = mutableListOf<String>()
        for (info in GameData.classes) {
            val cls = info.id
            for (skill in Skills.all(cls).filter { SkillTable.spec(cls, it.effect).isFree }) {
                val r = Bot.newRun(cls)
                r.equippedWeapon = Bot.apocalypseAxe
                r.maxHp = 100_000; r.hp = 100_000
                r.maxSp = 500; r.sp = 500
                r.unlockedSkills = listOf(skill.effect)
                Combat.begin(r, Enemy(name = "Wall", icon = "", hp = 10_000_000, maxHp = 10_000_000, atk = 1..1, gold = 1..1))
                val dice = SeededDice(7u)
                var early: List<Pair<String, Double>>? = null
                for (i in 1..300) {
                    if (!r.inCombat || r.enemy == null) break
                    Skills.use(r, skill.effect, dice)
                    if (i == 30) early = snapshot(r)
                }
                val e = early ?: continue
                if (!r.inCombat) continue
                val grown = e.zip(snapshot(r)).filter { (a, b) -> b.second > a.second }.map { (a, b) -> "${a.first} ${a.second} → ${b.second}" }
                if (grown.isNotEmpty()) problems.add("$cls ${skill.name} (${skill.effect}): ${grown.joinToString()} between cast 30 and 300")
            }
        }
        assertTrue(problems.isEmpty(), "Free skills that grow without limit at 0 SP:\n" + problems.joinToString("\n"))
    }

    @Test fun randomFightsKeepTheGameSane() {
        val problems = mutableListOf<String>()
        var seed = 1uL
        for (info in GameData.classes) for (dungeon in GameData.dungeons) for (difficulty in listOf(Difficulty.WANDERER, Difficulty.NIGHTMARE)) {
            seed++
            playFights(info.id, dungeon, difficulty, seed)?.let { problems.add("${info.id} in $dungeon (${difficulty.id}), seed $seed: $it") }
            if (problems.size >= 20) break
        }
        assertTrue(problems.isEmpty(), "The bot found broken game states:\n" + problems.joinToString("\n"))
    }

    private fun playFights(cls: String, dungeon: String, difficulty: Difficulty, seed: ULong): String? {
        val dice = SeededDice(seed)
        val r = Bot.newRun(cls, dungeon, difficulty)
        r.unlockedSkills = Skills.all(cls).map { it.effect }
        if (dice.chance(0.3)) r.equippedWeapon = Bot.apocalypseAxe
        for (fight in 0 until 6) {
            r.floor = listOf(1, 3, 5, 8, 10, 15)[fight]
            r.hp = r.maxHp; r.sp = r.maxSp
            val foe = if (r.floor % 5 == 0) Combat.nextBoss(r, dice) else Combat.nextEnemy(r, dice)
            Combat.begin(r, foe)
            Bot.playOne(r, dice)?.let { return "fight ${fight + 1} on floor ${r.floor} vs ${foe.name}: $it" }
        }
        return null
    }
}

/** Ports CreationBotTests, and NewHeroesTests' fight test. */
class CreationBotTest {
    private fun startRun(ch: PlayerCharacter, store: MemoryStore, wallet: Wallet, classTraits: Boolean): Run {
        val r = Run(ch, wallet.gold)
        r.applyStartBonuses(wallet)
        Legacy.start(r, ch)
        Prestige.start(r, ch)
        Professions.start(r, r.prof)
        BossRelics.start(r)
        Races.start(r, classTraits, wallet)
        DailyChallenge.start(r, store, wallet)
        ClassTraits.start(r, classTraits)
        r.event = Events.active()
        Events.applyNextRun(r, store)
        return r
    }

    private fun startProblem(r: Run): String? = when {
        r.hp != r.maxHp && r.hp <= 0 -> "starts with ${r.hp} HP"
        r.maxSp < 0 -> "max SP is ${r.maxSp}"
        r.level < 1 -> "level is ${r.level}"
        r.lives < 1 && r.difficulty != Difficulty.ENDLESS -> "starts with ${r.lives} lives"
        r.floor < 0 -> "floor is ${r.floor}"
        else -> null
    }

    @Test fun everyCharacterCanBeCreatedAndStarted() {
        val problems = mutableListOf<String>()
        val all = Difficulty.entries
        var n = 0
        for (info in GameData.classes) for (race in GameData.races) for (prof in GameData.professions) for (mode in listOf("classic", "legacy")) {
            n++
            val difficulty = all[n % all.size]
            val dungeon = GameData.dungeons[n % GameData.dungeons.size]
            val spirit = Spirits.all[n % Spirits.all.size].id
            val ch = PlayerCharacter.create("Bot $n", info.id, race.id, prof.id, dungeon, difficulty, mode, spirit,
                corruptionMode = n % 3 == 0, hunterMode = n % 5 == 0, hardcoreMode = n % 7 == 0)
            if (mode == "legacy" && n % 2 == 0) { ch.persistLevel = 1 + n % 50; ch.dungeonTier = 1 + n % 5 }
            val back = GameJson.decodeFromString(PlayerCharacter.serializer(), GameJson.encodeToString(PlayerCharacter.serializer(), ch))
            val store = MemoryStore()
            val r = startRun(back, store, Wallet(store), n % 2 == 0)
            (Bot.brokenState(r) ?: startProblem(r))?.let {
                if (problems.size < 25) problems.add("${info.id} ${race.id} ${prof.id} $mode ${difficulty.id}: $it")
            }
        }
        assertTrue(n > 100)
        assertTrue(problems.isEmpty(), "Character creation made broken characters:\n" + problems.joinToString("\n"))
    }

    @Test fun newCharactersPlayFights() {
        val problems = mutableListOf<String>()
        var seed = 5_000uL
        for (info in GameData.classes) for (round in 0 until 6) {
            seed++
            val dice = SeededDice(seed)
            val race = GameData.races[dice.roll(0..GameData.races.size - 1)].id
            val prof = GameData.professions[dice.roll(0..GameData.professions.size - 1)].id
            val dungeon = GameData.dungeons[dice.roll(0..GameData.dungeons.size - 1)]
            val mode = if (round % 2 == 0) "classic" else "legacy"
            val ch = PlayerCharacter.create("Bot", info.id, race, prof, dungeon,
                listOf(Difficulty.WANDERER, Difficulty.FORSAKEN, Difficulty.NIGHTMARE)[round % 3], mode)
            val store = MemoryStore()
            val r = startRun(ch, store, Wallet(store), round % 2 == 1)
            Bot.fight(r, dice, 4)?.let { if (problems.size < 20) problems.add("${info.id} $race $prof $mode in $dungeon, seed $seed: $it") }
        }
        assertTrue(problems.isEmpty(), "New characters hit broken states:\n" + problems.joinToString("\n"))
    }

    @Test fun communityEnemiesCanBeMadeAndFought() {
        val problems = mutableListOf<String>()
        val dice = SeededDice(77u)
        val entries = mutableListOf<CommunityEnemies.Entry>()
        for (kind in CommunityEnemies.Kind.entries) {
            val s = CommunityEnemies.roll(kind, dice)
            val e = CommunityEnemies.Entry(name = "Bot ${kind.id}", desc = "Made by the bot.", type = kind.id, dungeon = "all",
                creator = "Bot", icon = kind.icon, hp = s.hp, atk = s.atk, def = s.def)
            assertNull(CommunityEnemies.problem(e.name, e.desc, e.creator))
            entries.add(e)
            val (edited, problem) = CommunityEnemies.edit(e, "Renamed ${kind.id}", "Edited.", kind, true, dice)
            assertNull(problem)
            entries.add(edited)
        }
        val odd = listOf(Triple(0, 0, 0), Triple(-50, -5, -3), Triple(1, 1, 0), Triple(999_999, 99_999, 9_999),
            Triple(5, 2_000_000_000, 0), Triple(2_000_000_000, 1, 0))
        for ((i, s) in odd.withIndex()) {
            entries.add(CommunityEnemies.Entry(name = if (i % 2 == 0) "🦇 Odd $i" else "Long".repeat(30), desc = "", type = "nonsense",
                dungeon = "Nowhere", music = "missing-track", creator = "", icon = "", hp = s.first, atk = s.second, def = s.third))
        }
        for (text in listOf("", " ", "a", "🦇🦇", "x".repeat(5_000), "Hellhound", "ass")) CommunityEnemies.problem(text, text, text)
        for ((i, ce) in entries.withIndex()) {
            val r = Bot.newRun(GameData.classes[i % GameData.classes.size].id)
            r.unlockedSkills = Skills.all(r.cls).map { it.effect }
            val foe = CommunityEnemies.fight(ce)
            CommunityEnemies.announcement(foe)
            CommunityEnemies.music(foe)
            r.floor = 3
            Combat.begin(r, foe)
            Bot.playOne(r, dice)?.let { problems.add("${ce.name} (${ce.hp} HP, ${ce.atk} attack): $it") }
        }
        CommunityEnemies.pool = entries
        try {
            for (i in 0 until 200) {
                val r = Bot.newRun(GameData.classes[i % GameData.classes.size].id, GameData.dungeons[i % GameData.dungeons.size])
                r.floor = 1 + i % 9
                val foe = CommunityEnemies.spawn(r, dice) ?: continue
                Combat.begin(r, foe)
                Bot.playOne(r, dice)?.let { problems.add("spawned ${foe.name}: $it") }
            }
        } finally {
            CommunityEnemies.pool = emptyList()
        }
        assertTrue(problems.isEmpty(), "Community enemies broke the game:\n" + problems.joinToString("\n"))
    }

    @Test fun bothNewClassesFightWithEverySkill() {
        for (cls in listOf("PlagueDoctor", "Artificer")) {
            val r = Run(PlayerCharacter.create("H", cls, if (cls == "PlagueDoctor") "Goliath" else "Aarakocra", "Thief",
                "Crypt of Malachar", Difficulty.WANDERER))
            Races.start(r, true, Wallet(MemoryStore()))
            assertNull(Bot.fight(r, SeededDice(21u), 12), cls)
        }
    }
}
