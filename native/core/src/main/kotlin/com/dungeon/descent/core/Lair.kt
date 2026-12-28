package com.dungeon.descent.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 12.6 HEIST MODE (Lair.swift): every player can build a Lair, a dungeon of
 * their own guarding a vault of gold, and raid other players' Lairs while
 * they're away.
 *
 * The owner picks up to 15 monsters (from the dungeons they've unlocked,
 * their own community enemies and their minions, one of them a boss at
 * most), up to 15 traps, up to 5 of the game's dungeon events and one
 * puzzle, and puts them in the order raiders meet them. The vault fills
 * over time; a raider who reaches it takes part of what the owner hasn't
 * collected, and the Lair gets a shield for a while. A raider who falls
 * leaves their entry fee in the vault instead.
 *
 * A raid is a run ([Run.lairRaid]) whose rooms follow the plan: monsters
 * fight like any enemy, at the raider's level; traps, events and the puzzle
 * are events ([Encounters.event]), so the event screen shows them.
 *
 * The plan's JSON is the same as the iPhone's, so Lairs online are shared.
 */
object Lair {
    const val maxMonsters = 15
    const val maxTraps = 15
    const val maxEvents = 5
    const val maxPuzzles = 1
    const val maxBosses = 1
    const val nameLimit = 30
    /** Gold a raider puts down to enter. Lost if they fall; it goes to the Lair's vault. */
    const val entryFee = 25
    /** The share of the vault a successful raid takes. */
    const val stealShare = 0.30
    /** A failed puzzle jams the vault's lock: half as much. */
    const val jammedShare = 0.5
    /** After a successful raid, nobody can raid the Lair for this long. */
    const val shieldHours = 4.0
    /** Raiders are matched with Lairs whose owners are within this many levels. */
    const val levelRange = 5
    /** Gold the vault keeps at most: this many hours of its rate. */
    const val capHours = 24.0

    /** Heist music (see the credits): sneaking, fights and the vault. */
    const val sneakTrack = "heist-sneak"
    const val fightTrack = "heist-fight"
    const val vaultTrack = "heist-vault"

    // The plan

    @Serializable
    enum class Kind {
        @SerialName("monster") MONSTER,
        @SerialName("trap") TRAP,
        @SerialName("event") EVENT,
        @SerialName("puzzle") PUZZLE,
    }

    /**
     * A monster as the Lair keeps it: a game enemy (found again by dungeon,
     * tier and name, with its abilities) or a fixed one (a community enemy or
     * a minion).
     */
    @Serializable
    data class Monster(
        /** "t1", "t2", "t3", "elites", "bosses", or "custom". */
        val tier: String,
        /** The dungeon it comes from ("" for custom ones). */
        val dungeon: String,
        val name: String,
        val icon: String,
        val hp: Int,
        val atkLo: Int,
        val atkHi: Int,
        val desc: String? = null,
        /** Who made a community enemy. */
        val creator: String? = null,
    ) {
        val isBoss get() = tier == "bosses"
        /** "Boss", "Elite", "Deadly"… for the builder's list. */
        val tierLabel get() = tierLabel(tier)

        companion object {
            fun make(tier: String, dungeon: String, name: String, icon: String, hp: Int, atkLo: Int, atkHi: Int,
                     desc: String? = null, creator: String? = null) =
                Monster(tier, dungeon, name, icon, hp, atkLo, max(atkLo, atkHi), desc, creator)
        }
    }

    @Serializable
    data class Step(
        val id: String = UUID.randomUUID().toString().uppercase(),
        val kind: Kind,
        /** The trap, event or puzzle id; a monster's name. */
        val ref: String,
        val monster: Monster? = null,
    ) {
        /** How the builder reads it: "Monster: 💀 Brittle Skeleton, Common, from Crypt of Malachar." */
        val label: String get() = when (kind) {
            Kind.MONSTER -> monster?.let { m ->
                val from = if (m.dungeon.isEmpty()) (m.creator?.let { ", made by $it" } ?: "") else ", from ${m.dungeon}"
                "Monster: ${m.icon} ${m.name}, ${m.tierLabel}$from"
            } ?: "Monster: $ref"
            Kind.TRAP -> "Trap: " + (Lair.trap(ref)?.let { "${it.icon} ${it.name}" } ?: ref)
            Kind.EVENT -> "Event: " + (Lair.eventChoice(ref)?.name ?: ref)
            Kind.PUZZLE -> "Puzzle: " + (Lair.puzzle(ref)?.let { "${it.icon} ${it.name}" } ?: ref)
        }

        companion object {
            fun monster(m: Monster) = Step(kind = Kind.MONSTER, ref = m.name, monster = m)
            fun trap(id: String) = Step(kind = Kind.TRAP, ref = id)
            fun event(id: String) = Step(kind = Kind.EVENT, ref = id)
            fun puzzle(id: String) = Step(kind = Kind.PUZZLE, ref = id)
        }
    }

    @Serializable
    data class Plan(
        val name: String,
        /** The dungeon whose rooms and sounds the Lair uses. */
        val theme: String = GameData.dungeons[0],
        val steps: List<Step> = emptyList(),
    ) {
        fun count(k: Kind) = steps.count { it.kind == k }
        val bosses get() = steps.count { it.monster?.isBoss == true }

        /** "8 monsters, 6 traps, 2 events and a puzzle." */
        val summary: String get() {
            fun n(c: Int, one: String, many: String) = "$c ${if (c == 1) one else many}"
            val parts = listOf(n(count(Kind.MONSTER), "monster", "monsters"), n(count(Kind.TRAP), "trap", "traps"),
                n(count(Kind.EVENT), "event", "events"), if (count(Kind.PUZZLE) > 0) "a puzzle" else "no puzzle")
            return parts.dropLast(1).joinToString(", ") + " and " + parts.last() + "."
        }
    }

    /** What's wrong with a plan, or null when it can be saved. */
    fun problem(p: Plan): String? {
        val name = p.name.trim()
        if (name.isEmpty()) return "Give your Lair a name."
        val letters = name.codePointCount(0, name.length)
        if (letters > nameLimit) return "The name can be up to $nameLimit letters."
        if (letters < 2) return "The name is too short."
        if (CommunityEnemies.hasBadWord(name)) return "That name isn't allowed. Please choose another."
        if (p.theme !in GameData.dungeons) return "Choose what your Lair looks like."
        if (p.count(Kind.MONSTER) == 0) return "Add at least one monster to guard your vault."
        if (p.count(Kind.MONSTER) > maxMonsters) return "Up to $maxMonsters monsters."
        if (p.bosses > maxBosses) return "Only one boss can guard a Lair."
        if (p.count(Kind.TRAP) > maxTraps) return "Up to $maxTraps traps."
        if (p.count(Kind.EVENT) > maxEvents) return "Up to $maxEvents events."
        if (p.count(Kind.PUZZLE) > maxPuzzles) return "Only one puzzle."
        for (s in p.steps) when (s.kind) {
            Kind.MONSTER -> if (s.monster == null) return "A monster in your Lair is missing. Remove it and add it again."
            Kind.TRAP -> if (trap(s.ref) == null) return "A trap in your Lair no longer exists. Remove it."
            Kind.EVENT -> if (eventChoice(s.ref) == null) return "An event in your Lair no longer exists. Remove it."
            Kind.PUZZLE -> if (puzzle(s.ref) == null) return "The puzzle in your Lair no longer exists. Remove it."
        }
        return null
    }

    /** Whether one more of this kind fits ("Your Lair already has 15 traps." when it doesn't). */
    fun canAdd(step: Step, p: Plan): String? = when (step.kind) {
        Kind.MONSTER -> when {
            p.count(Kind.MONSTER) >= maxMonsters -> "Your Lair already has $maxMonsters monsters."
            step.monster?.isBoss == true && p.bosses >= maxBosses -> "Your Lair already has a boss. Only one boss can guard it."
            else -> null
        }
        Kind.TRAP -> if (p.count(Kind.TRAP) >= maxTraps) "Your Lair already has $maxTraps traps." else null
        Kind.EVENT -> if (p.count(Kind.EVENT) >= maxEvents) "Your Lair already has $maxEvents events." else null
        Kind.PUZZLE -> if (p.count(Kind.PUZZLE) >= maxPuzzles) "Your Lair already has a puzzle. Remove it to choose another." else null
    }

    /** Adds a step at the end. Returns the new plan, or the reason it doesn't fit. */
    fun add(step: Step, p: Plan): Pair<Plan, String?> {
        canAdd(step, p)?.let { return p to it }
        return p.copy(steps = p.steps + step) to null
    }

    /** Moves a step one place up (toward the entrance) or down (toward the vault). Null if it can't move. */
    fun move(p: Plan, i: Int, up: Boolean): Plan? {
        val j = if (up) i - 1 else i + 1
        if (i !in p.steps.indices || j !in p.steps.indices) return null
        val s = p.steps.toMutableList()
        s[i] = s[j].also { s[j] = s[i] }
        return p.copy(steps = s)
    }

    // Monsters

    fun tierLabel(tier: String) = when (tier) {
        "t1" -> "Common"
        "t2" -> "Strong"
        "t3" -> "Deadly"
        "elites" -> "Elite"
        "bosses" -> "Boss"
        else -> "Custom"
    }

    /** The tiers in the order the builder lists them. */
    val tiers = listOf("t1", "t2", "t3", "elites", "bosses")

    internal fun templates(dungeon: String, tier: String): List<EnemyTemplate> {
        val t = Bestiary.enemies(dungeon)
        return when (tier) {
            "t1" -> t.t1
            "t2" -> t.t2
            "t3" -> t.t3
            "elites" -> t.elites
            "bosses" -> t.bosses
            else -> emptyList()
        }
    }

    /** A dungeon's monsters for the builder, tier by tier. */
    fun monsters(dungeon: String): List<Pair<String, List<Monster>>> = tiers.map { tier ->
        tier to templates(dungeon, tier).map {
            Monster.make(tier, dungeon, it.name, it.icon, it.hp, it.atk.first, it.atk.last, it.desc)
        }
    }

    /** One of your community enemies. */
    fun monster(ce: CommunityEnemies.Entry): Monster = Monster.make("custom", "", ce.name, ce.icon.ifEmpty { "👤" }, max(1, ce.hp),
        max(1, (ce.atk * 0.8).toInt()), (ce.atk * 1.2).toInt(), ce.desc, ce.creator)

    /** One of your minions: as tough as its tier. */
    fun monster(m: Minion): Monster {
        val hpPer = when (m.tier) { "elite", "boss" -> 9; "t3" -> 7; "t2" -> 6; else -> 5 }
        return Monster.make("custom", "", m.name, m.icon, max(10, m.atk * hpPer), max(1, m.atk - 2), m.atk + 3,
            "Your own minion, guarding your vault.")
    }

    /** The floor whose strength a tier fights at. */
    internal fun floorFor(tier: String) = when (tier) { "t1" -> 2; "t2" -> 5; "t3", "elites" -> 8; else -> 10 }

    /**
     * The enemy a raider meets: game monsters at the raider's level, with
     * their abilities; custom ones as they were made. An alarm makes it 25% tougher.
     */
    /** The most HP and attack a Lair's monster can bring to a raid (12.7). */
    internal const val maxMonsterHp = 1_000_000
    internal const val maxMonsterAtk = 100_000
    /** The most gold a vault can hold, whatever the network says. */
    internal const val maxVault = 10_000_000

    fun enemy(m0: Monster, run: Run, alarm: Boolean): Enemy {
        // A Lair comes from someone else's phone: clamp numbers that would overflow a fight.
        val lo = m0.atkLo.coerceIn(1, maxMonsterAtk)
        val m = m0.copy(hp = m0.hp.coerceIn(1, maxMonsterHp), atkLo = lo, atkHi = m0.atkHi.coerceIn(lo, maxMonsterAtk))
        val template = templates(m.dungeon, m.tier).firstOrNull { it.name == m.name }
            ?: EnemyTemplate(m.name, m.icon, m.hp, m.atkLo..max(m.atkLo, m.atkHi), 3..9, m.desc)
        val e: Enemy
        if (m.tier == "custom") {
            val hp = max(1, m.hp)
            e = Enemy(m.name, m.icon, hp, hp, max(1, m.atkLo)..maxOf(1, m.atkLo, m.atkHi), (hp / 4)..(hp / 4))
            e.desc = m.desc
            m.creator?.let { e.mechanics = e.mechanics + ("creator" to JsonPrimitive(it)) }
        } else if (m.isBoss) {
            e = Enemy.spawnBoss(template, run.level, run.atk.last)
            e.desc = template.desc
        } else {
            e = Enemy.spawn(template, floorFor(m.tier), run.level)
            e.desc = template.desc
            if (m.tier == "elites") e.isElite = true
        }
        if (alarm) {
            e.hp = (e.hp * 1.25).roundToInt()
            e.maxHp = e.hp
        }
        e.mechanics = e.mechanics + ("lairMonster" to JsonPrimitive(true))
        return e
    }

    // Traps

    /** [effect]: "none", "poison", "burn", "sp", "freeze" or "alarm" (the next monster is tougher). */
    data class TrapInfo(val id: String, val name: String, val icon: String, val desc: String, val damage: Int,
                        val effect: String, val turns: Int, val msg: String)

    /** The game's own traps, then traps made for Lairs. */
    val traps: List<TrapInfo> by lazy {
        val list = mutableListOf<TrapInfo>()
        val t = GameContent.shared.traps
        val icons = mapOf("poison" to "🧪", "burn" to "🔥", "sp" to "🌀", "freeze" to "❄️", "pushback" to "💨")
        for (key in listOf("crypt", "ashbound", "frosthold", "nightmare")) {
            for (trap in t[key] ?: emptyList()) {
                val id = "game-" + trap.name.lowercase().replace(" ", "-")
                if (list.any { it.id == id }) continue
                // Pushing you back a room means nothing in a Lair: those hurt instead.
                val push = trap.effect == "pushback"
                list += TrapInfo(id, trap.name, icons[trap.effect] ?: "⚠️", trap.msg,
                    if (push) max(trap.damage, 12) else trap.damage, if (push) "none" else trap.effect, trap.turns, trap.msg)
            }
        }
        list += listOf(
            TrapInfo("lair-blade", "Swinging Blade", "🪓", "A blade swings out of the dark. 18 damage.",
                18, "none", 0, "A blade swings out of the dark and cuts you for 18 damage!"),
            TrapInfo("lair-pit", "Spike Pit", "🕳️", "The floor gives way over spikes. 22 damage.",
                22, "none", 0, "The floor gives way! You land on spikes for 22 damage!"),
            TrapInfo("lair-ceiling", "Crushing Ceiling", "🧱", "The ceiling drops. 26 damage.",
                26, "none", 0, "The ceiling drops on you! 26 damage!"),
            TrapInfo("lair-gas", "Poison Gas", "☠️", "Green gas fills the room. 6 damage a turn for 4 turns.",
                4, "poison", 4, "Green gas fills the room. You're poisoned for 4 turns."),
            TrapInfo("lair-glyph", "Flame Glyph", "🔥", "A glyph bursts into flame. 10 damage, then burning.",
                10, "burn", 3, "A glyph bursts into flame! 10 damage, and you're burning."),
            TrapInfo("lair-frost", "Frost Rune", "❄️", "A rune freezes you in place: you lose your first move in the next fight.",
                8, "freeze", 0, "A frost rune freezes you! 8 damage, and you're frozen."),
            TrapInfo("lair-leech", "Soul Leech", "🌀", "A glyph drains your spirit. Minus 8 SP.",
                0, "sp", 0, "A glyph drains your spirit. You lose 8 SP."),
            TrapInfo("lair-alarm", "Alarm Bell", "🔔", "A bell rings out. The next monster is ready for you: 25% more HP.",
                0, "alarm", 0, "A bell rings out through the Lair! The next monster knows you're coming."),
        )
        list
    }

    fun trap(id: String) = traps.firstOrNull { it.id == id }

    // Events

    /** [from]: the dungeon it comes from, or "Any dungeon". */
    data class EventChoice(val id: String, val name: String, val from: String)

    /**
     * The game's dungeon events a Lair can hold: ones that play out in a room
     * of their own (not the ones that drop you a floor, give a spirit or a
     * minion for good, or need a timer).
     */
    val events: List<EventChoice> = listOf(
        EventChoice("shrine", "⛩ Ancient Shrine", "Any dungeon"),
        EventChoice("chest", "📦 Mysterious Chest", "Any dungeon"),
        EventChoice("wounded", "🩸 Wounded Adventurer", "Any dungeon"),
        EventChoice("inscription", "📜 Ancient Inscription", "Any dungeon"),
        EventChoice("julio", "🧍 A Familiar Stranger (Julio)", "Any dungeon"),
        EventChoice(Bargains.fairyId, "🧚 The Fairy's Bargain", "Any dungeon"),
        EventChoice(Bargains.altarId, "🗿 The Relic Altar", "Any dungeon"),
        EventChoice("abyssal-singing", "🧜 The Singing", "The Abyssal Deep"),
        EventChoice("abyssal-crack", "🌊 Pressure Crack", "The Abyssal Deep"),
        EventChoice("abyssal-ship", "⚓ The Sunken Ship", "The Abyssal Deep"),
        EventChoice("abyssal-shrine", "✨ Bioluminescent Shrine", "The Abyssal Deep"),
        EventChoice("weeping-child", "👶 The Weeping Child", "The Hollow"),
        EventChoice("weeping-mother", "👩 The Weeping Mother", "The Hollow"),
        EventChoice("shadow-mirror", "🪞 The Mirror", "The Shadow World"),
        EventChoice("shadow-voice", "🗣 The Voice", "The Shadow World"),
        EventChoice("shadow-handwriting", "✍️ The Handwriting", "The Shadow World"),
        EventChoice("shadow-offering", "🎁 The Offering", "The Shadow World"),
        EventChoice("shadow-two-doors", "🚪 The Two Doors", "The Shadow World"),
        EventChoice("sky-ivy", "🌿 Strangling Ivy", "The Sky Ruins"),
        EventChoice("sky-spore", "🍄 Spore Pod", "The Sky Ruins"),
        EventChoice("sky-thornwall", "🌹 Thornwall", "The Sky Ruins"),
        EventChoice("sky-siren", "🌸 Siren Bloom", "The Sky Ruins"),
    )

    fun eventChoice(id: String) = events.firstOrNull { it.id == id }

    // Puzzles

    data class Puzzle(val id: String, val name: String, val icon: String, val desc: String)

    val puzzles: List<Puzzle> = listOf(
        Puzzle("riddle-gate", "Riddle Gate", "🗝️",
            "A stone face asks the raider a riddle. A wrong answer jams the vault: they take half as much."),
        Puzzle("rune-lock", "Rune Lock", "🔢",
            "Glowing runes count out a pattern; the raider picks the next one. A wrong answer jams the vault and rings the alarm."),
        Puzzle("lever-room", "Three Levers", "🎚️",
            "Three levers, and a hint scratched on the wall. The wrong lever jams the vault and drops a trap."),
    )

    fun puzzle(id: String) = puzzles.firstOrNull { it.id == id }

    /** A question for the puzzle, with three answers (the right one at `correct`). */
    internal fun question(id: String, dice: Dice): BossRiddles.Riddle {
        fun shuffled(right: String, wrong: List<String>): Pair<List<String>, Int> {
            val answers = (listOf(right) + wrong).toMutableList()
            for (i in answers.size - 1 downTo 1) { val j = dice.roll(0..i); answers[i] = answers[j].also { answers[j] = answers[i] } }
            return answers to answers.indexOf(right).coerceAtLeast(0)
        }
        return when (id) {
            "rune-lock" -> {
                val start = dice.roll(1..9); val step = dice.roll(2..7)
                val seq = (0 until 4).map { start + it * step }
                val next = start + 4 * step
                val (a, c) = shuffled(next.toString(), listOf((next + step).toString(), (next - 1).toString()))
                BossRiddles.Riddle("The runes glow one by one: ${seq.joinToString(", ")}. Which rune comes next?", a, c)
            }
            "lever-room" -> {
                val hints = listOf(
                    Triple("Scratched on the wall: the one that is not first and not last.", "The middle lever", 1),
                    Triple("Scratched on the wall: where the sun sets.", "The left lever", 0),
                    Triple("Scratched on the wall: the hand most people write with.", "The right lever", 2),
                )
                val h = hints[dice.roll(0 until hints.size)]
                BossRiddles.Riddle("Three levers stand in a row. ${h.first} Which do you pull?",
                    listOf("The left lever", "The middle lever", "The right lever"), h.third)
            }
            else -> {
                val q = BossRiddles.all[dice.roll(0 until BossRiddles.all.size)]
                val (a, c) = shuffled(q.second[0], q.second.drop(1))
                BossRiddles.Riddle(q.first, a, c)
            }
        }
    }

    // A raid

    /** The raid a run is playing ([Run.lairRaid]). */
    @Serializable
    data class Raid(
        val lairId: String,
        val lairName: String,
        val owner: String,
        val theme: String,
        val steps: List<Step>,
        /** Gold in the vault when the raid began. */
        val vault: Int,
        /** The next step to meet. */
        var index: Int = 0,
        var jammed: Boolean = false,
        /** An Alarm Bell rang: the next monster is tougher. */
        var alarm: Boolean = false,
        /** The puzzle's question while it's being asked. */
        var question: BossRiddles.Riddle? = null,
        var monstersBeaten: Int = 0,
        var trapsDisarmed: Int = 0,
        var trapsSprung: Int = 0,
        /** 12.7: what happened, room by room, for the owner's raid story (LairStory.kt). */
        var log: List<Beat>? = null,
    ) {
        /** Adds a moment to the log (up to [logLimit]). */
        fun addBeat(b: Beat) {
            val l = log ?: emptyList()
            if (l.size < logLimit) log = l + b
        }

        /** Rooms left before the vault (the vault counts as one). */
        val roomsLeft get() = max(0, steps.size - index) + 1
        /** The gold the vault gives when reached. */
        val loot get() = floor(vault * stealShare * (if (jammed) jammedShare else 1.0)).toInt()

        companion object {
            fun make(lairId: String, lairName: String, owner: String, theme: String, steps: List<Step>, vault: Int) =
                Raid(lairId, lairName, owner, theme, steps, vault.coerceIn(0, maxVault))
        }
    }

    /** A run set up for the raid: the Lair's look, one floor of rooms ending at the vault, one life. */
    fun start(run: Run, raid: Raid) {
        run.lairRaid = raid
        run.dungeon = raid.theme
        run.floor = 1
        run.roomsOnFloor = 0
        run.floorRoomsNeeded = raid.steps.size + 1
        run.roomPlan = emptyList()
        run.upcomingRooms = emptyList()
        run.lives = 1
        run.maxLives = 1
        note(run, Beat(BeatKind.START, n = "${run.race} ${run.cls}", v = run.level, hp = run.hp, mx = run.maxHp, r = raid.steps.size))
    }

    sealed class Room {
        data class Fight(val enemy: Enemy) : Room()
        /** An event id for `run.pendingEvent` (a trap, the puzzle, or a dungeon event). */
        data class Event(val id: String) : Room()
        data class Vault(val gold: Int) : Room()
    }

    const val trapEventId = "lair-trap"
    const val puzzleEventId = "lair-puzzle"

    /** The next room of the raid. Moves the raid on. */
    fun enter(run: Run, dice: Dice): Room? {
        val raid = run.lairRaid ?: return null
        if (raid.index !in raid.steps.indices) return Room.Vault(raid.loot)
        val step = raid.steps[raid.index]
        raid.index += 1
        return when (step.kind) {
            Kind.MONSTER -> {
                val m = step.monster ?: Monster.make("t1", raid.theme, step.ref, "👹", 30, 4, 9)
                val e = enemy(m, run, raid.alarm)
                raid.alarm = false
                raid.addBeat(Beat(if (e.isBoss) BeatKind.BOSS else BeatKind.MONSTER, n = e.name, v = e.hp, hp = run.hp, mx = run.maxHp, r = raid.index))
                Room.Fight(e)
            }
            Kind.TRAP -> Room.Event(trapEventId)
            Kind.PUZZLE -> { raid.question = question(step.ref, dice); Room.Event(puzzleEventId) }
            Kind.EVENT -> {
                raid.addBeat(Beat(BeatKind.EVENT, n = eventChoice(step.ref)?.name ?: step.ref, hp = run.hp, mx = run.maxHp, r = raid.index))
                if (step.ref == "shadow-two-doors") Room.Event("shadow-two-doors-${dice.roll(0 until ShadowEvents.doors.size)}") else Room.Event(step.ref)
            }
        }
    }

    /** The step the raider is in now. */
    internal fun current(run: Run): Step? = run.lairRaid?.let { r -> r.steps.getOrNull(r.index - 1) }

    /** A monster of the Lair fell. */
    fun monsterBeaten(run: Run) {
        run.lairRaid?.let { it.monstersBeaten += 1 }
        val name = current(run)?.monster?.name ?: current(run)?.ref
        note(run, Beat(BeatKind.BEATEN, n = name, hp = run.hp, mx = run.maxHp, r = roomNumber(run)))
    }

    /** The trap and puzzle rooms, as events. */
    fun event(id: String, run: Run): Encounters.Event? {
        val raid = run.lairRaid ?: return null
        return when (id) {
            trapEventId -> Encounters.Event(id, "⚠️ Something Feels Wrong",
                "The floor here is too clean, and the air too still. ${raid.owner} set a trap in this room.",
                listOf("Search carefully and try to disarm it", "Rush through"), 0, null)
            puzzleEventId -> {
                val p = current(run)?.let { puzzle(it.ref) }
                val q = raid.question
                Encounters.Event(id, "${p?.icon ?: "🗝️"} ${p?.name ?: "The Puzzle"}",
                    (q?.question ?: "") + " Get it wrong and the vault's lock jams.", q?.answers ?: listOf("Go on"), 0, null)
            }
            else -> null
        }
    }

    /** The chance to disarm a trap by searching: better for nimble classes. */
    fun disarmChance(run: Run): Double {
        var c = 0.55
        if (run.cls in setOf("Rogue", "Thief", "Ranger", "Assassin", "Monk")) c += 0.20
        if (run.prof == "Thief") c += 0.10
        return min(0.9, c)
    }

    /** Carries out the raider's choice in a trap or puzzle room. */
    fun choose(id: String, choice: Int, run: Run, dice: Dice): Encounters.Outcome? {
        val raid = run.lairRaid ?: return null
        return when (id) {
            trapEventId -> {
                val t = current(run)?.let { trap(it.ref) } ?: return Encounters.Outcome("The room is empty.")
                // The Frost Sprite and a Warding Bell find traps, as in any dungeon.
                if (run.spirit == "frost-sprite") {
                    raid.trapsDisarmed += 1
                    note(run, Beat(BeatKind.TRAP_SPRITE, n = t.name, hp = run.hp, mx = run.maxHp, r = roomNumber(run)))
                    return Encounters.Outcome("❄️ Frost Sprite senses the ${t.name} and you step around it.")
                }
                if (run.wardingBell > 0) {
                    run.wardingBell -= 1
                    raid.trapsDisarmed += 1
                    note(run, Beat(BeatKind.TRAP_BELL, n = t.name, hp = run.hp, mx = run.maxHp, r = roomNumber(run)))
                    return Encounters.Outcome("🔔 The Warding Bell rings sharply. You find the ${t.name} and step around it.")
                }
                if (choice == 0) {
                    if (dice.chance(disarmChance(run))) {
                        raid.trapsDisarmed += 1
                        note(run, Beat(BeatKind.TRAP_DISARMED, n = t.name, hp = run.hp, mx = run.maxHp, r = roomNumber(run)))
                        return Encounters.Outcome("You search slowly and find it: ${t.icon} ${t.name}. You disarm it.")
                    }
                    return spring(t, run, "You search, but miss it.")
                }
                if (dice.chance(0.30)) note(run, Beat(BeatKind.TRAP_RUSHED, n = t.name, hp = run.hp, mx = run.maxHp, r = roomNumber(run)))
                    .also { return Encounters.Outcome("You sprint through. Something clicks behind you, too late. You made it.") }
                spring(t, run, "You rush in.")
            }
            puzzleEventId -> {
                val q = raid.question ?: return Encounters.Outcome("")
                raid.question = null
                val step = current(run)
                val pname = step?.let { puzzle(it.ref)?.name } ?: "puzzle"
                if (choice == q.correct) note(run, Beat(BeatKind.PUZZLE_RIGHT, n = pname, hp = run.hp, mx = run.maxHp, r = roomNumber(run)))
                    .also { return Encounters.Outcome("Correct. Something heavy unlocks deep in the Lair. The way to the vault is clear.") }
                raid.jammed = true
                val right = q.answers.getOrNull(q.correct) ?: ""
                var msg = "Wrong. The answer was $right. Deep in the Lair, the vault's lock jams: you'll only get half as much."
                if (step?.ref == "rune-lock") {
                    raid.alarm = true
                    msg += " An alarm rings: the next monster is ready for you."
                }
                if (step?.ref == "lever-room") {
                    run.hp = max(0, run.hp - 12)
                    msg += " A trapdoor drops you onto stone: 12 damage. HP: ${run.hp} of ${run.maxHp}."
                    note(run, Beat(BeatKind.PUZZLE_WRONG, n = pname, hp = run.hp, mx = run.maxHp, r = roomNumber(run)))
                    return Encounters.Outcome(msg, playerDied = run.isDead)
                }
                note(run, Beat(BeatKind.PUZZLE_WRONG, n = pname, hp = run.hp, mx = run.maxHp, r = roomNumber(run)))
                Encounters.Outcome(msg)
            }
            else -> null
        }
    }

    internal fun spring(t: TrapInfo, run: Run, prefix: String): Encounters.Outcome {
        run.lairRaid?.let { it.trapsSprung += 1 }
        run.hp = max(0, run.hp - t.damage)
        when (t.effect) {
            "poison" -> if (!Races.immune(run)) { run.poisonTurns = t.turns; run.poisonDamage = 6 }
            "burn" -> { run.poisonTurns = t.turns; run.poisonDamage = 6 }
            "sp" -> run.sp = max(0, run.sp - 8)
            "freeze" -> if (run.armorEffect != "juggernaut" && !Races.immune(run)) run.frozen = true
            "alarm" -> run.lairRaid?.alarm = true
        }
        note(run, Beat(BeatKind.TRAP_SPRUNG, n = t.name, v = t.damage, hp = run.hp, mx = run.maxHp, r = roomNumber(run)))
        return Encounters.Outcome("$prefix Trap! ${t.icon} ${t.name}: ${t.msg} HP: ${run.hp} of ${run.maxHp}.", playerDied = run.isDead)
    }

    // The vault

    /** Gold an hour: more defenses, more gold. */
    fun rate(p: Plan) = 10 + p.count(Kind.MONSTER) + p.count(Kind.TRAP) + 2 * p.count(Kind.EVENT) + 3 * p.count(Kind.PUZZLE)

    fun cap(p: Plan) = (rate(p) * capHours).toInt()

    /** What's in the vault now: what was there, plus what it earned since (up to the cap). */
    fun vault(stored: Int, since: Double, now: Double, plan: Plan): Int {
        // Clamped: a Lair's numbers come from the network.
        val st = stored.coerceIn(0, maxVault)
        val gap = now - since
        val hours = if (gap.isFinite()) min(max(0.0, gap) / 3600, capHours) else 0.0
        val earned = floor(rate(plan) * hours).toInt()
        return min(max(cap(plan), st), st + earned)
    }

    // Your Lair (saved on this device, "dd_lair")

    @Serializable
    data class Report(
        val id: String,
        val raider: String,
        /** True when the raider reached the vault. */
        val won: Boolean,
        /** Gold they took, or the entry fee they left behind. */
        val gold: Int,
        val at: Double,
        /** What stopped them, or how far they got. */
        val note: String,
        /** 12.7: the raid, room by room, for its story (null from a game that doesn't keep one). */
        val log: List<Beat>? = null,
    ) {
        val line get() = if (won) "$raider broke into your vault and stole $gold gold. $note"
            else "$raider raided your Lair and fell. $note Their $gold gold entry fee is in your vault."
    }

    @Serializable
    data class Save(
        /** The Lair's id online. */
        val id: String,
        var plan: Plan? = null,
        var stored: Int = 0,
        var since: Double = 0.0,
        var shieldUntil: Double = 0.0,
        var reports: List<Report> = emptyList(),
        var collected: Int = 0,
        var defended: Int = 0,
        var robbed: Int = 0,
        var raidsWon: Int = 0,
        var raidsLost: Int = 0,
        var goldStolen: Int = 0,
    )

    const val key = "dd_lair"

    fun load(store: GameStore): Save =
        store.getItem(key)?.let { runCatching { GameJson.decodeFromString(Save.serializer(), it) }.getOrNull() }
            ?: Save("lair_" + UUID.randomUUID().toString().replace("-", "").lowercase().take(12))

    fun save(v: Save, store: GameStore) = store.setItem(key, GameJson.encodeToString(Save.serializer(), v))

    /** The gold in your vault now. */
    fun vault(s: Save, now: Double): Int = s.plan?.let { vault(s.stored, s.since, now, it) } ?: 0

    /** Saves a new plan; the vault keeps what it had. */
    fun setPlan(p: Plan, s: Save, now: Double) {
        val had = if (s.plan == null) 0 else vault(s, now)
        s.plan = p
        s.stored = had
        s.since = now
    }

    /** Moves the vault's gold into your wallet. */
    fun collect(s: Save, now: Double, wallet: Wallet): Int {
        val g = vault(s, now)
        if (g <= 0) return 0
        wallet.addGold(g)
        s.stored = 0
        s.since = now
        s.collected += g
        return g
    }

    /**
     * Raids reported since you last looked: thefts come out of the vault
     * (never below empty), fallen raiders' fees go in, and a theft raises the
     * shield. Returns the new reports, newest first.
     */
    fun receive(incoming: List<Report>, s: Save, now: Double): List<Report> {
        val seen = s.reports.map { it.id }.toSet()
        val fresh = incoming.filter { it.id !in seen }.sortedBy { it.at }
        if (fresh.isEmpty()) return emptyList()
        var v = vault(s, now)
        for (r in fresh) {
            if (r.won) {
                v -= min(v, max(0, r.gold))
                s.robbed += 1
                s.shieldUntil = max(s.shieldUntil, r.at + shieldHours * 3600)
            } else {
                v += max(0, min(r.gold, entryFee))
                s.defended += 1
            }
        }
        s.stored = v
        s.since = now
        s.reports = (fresh.reversed() + s.reports).take(30)
        return fresh.reversed()
    }

    fun shielded(s: Save, now: Double) = s.shieldUntil > now

    // Finding a Lair to raid

    /** A Lair as others see it online. */
    data class Listing(val id: String, val owner: String, val level: Int, val plan: Plan,
                       val stored: Int, val since: Double, val shieldUntil: Double) {
        fun vault(now: Double) = vault(stored, since, now, plan)
        fun summary(now: Double) = "${plan.name}, $owner's Lair. Level $level. About ${vault(now)} gold in the vault. ${plan.summary}"
    }

    /** Lairs you can raid: not yours, not shielded, near your level (any level if none are near), richest first. */
    fun targets(all: List<Listing>, mine: String, level: Int, now: Double): List<Listing> {
        val open = all.filter { it.id != mine && it.shieldUntil <= now && problem(it.plan) == null }
        val near = open.filter { abs(it.level.toLong() - level.toLong()) <= levelRange }
        return (near.ifEmpty { open }).sortedByDescending { it.vault(now) }
    }

    /** The raid on a listing. */
    fun raid(l: Listing, now: Double) = Raid.make(l.id, l.plan.name, l.owner, l.plan.theme, l.plan.steps, l.vault(now))

    /** What the owner hears about a raid. */
    fun report(raid: Raid, raider: String, won: Boolean, killedBy: String?, id: String, now: Double): Report {
        val got = "${raid.monstersBeaten} monster${if (raid.monstersBeaten == 1) "" else "s"} beaten, " +
            "${raid.trapsDisarmed} trap${if (raid.trapsDisarmed == 1) "" else "s"} disarmed."
        val note = if (won) got else "Stopped by ${killedBy ?: "your Lair"} after ${max(0, raid.index - 1)} of ${raid.steps.size} rooms."
        val log = (raid.log ?: emptyList()).toMutableList()
        if (log.size < logLimit) log += if (won) Beat(BeatKind.VAULT, v = raid.loot, r = raid.steps.size + 1, b = raid.jammed)
            else Beat(BeatKind.FELL, n = killedBy, hp = 0, r = max(1, raid.index))
        return Report(id, raider, won, if (won) raid.loot else entryFee, now, note, log)
    }

    /** The plan as the iPhone writes it online (pvp_rooms/<id>/plan). */
    fun planJson(p: Plan): String = GameJson.encodeToString(Plan.serializer(), p)
    fun planFromJson(s: String): Plan? = runCatching { GameJson.decodeFromString(Plan.serializer(), s) }.getOrNull()
}
