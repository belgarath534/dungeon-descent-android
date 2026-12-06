package com.dungeon.descent.core

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The Command Center (CommandCenter.swift; executeCommand, ccHandleInput):
 * play by typing or speaking commands — go places, start or schedule Endless
 * Descent, claim the Daily Descent, check gold and stats, play music, and
 * build a character step by step. This works out what a line means; the app
 * carries out the action. Times are milliseconds.
 */
class CommandCenter {
    enum class Kind { cmd, info, ok, err }

    data class Line(val text: String, val kind: Kind)

    sealed class Action {
        /** One of [destinations]. */
        data class Go(val place: String) : Action()
        data object AFK : Action()
        data class ScheduleAFK(val at: Long) : Action()
        data object CancelSchedule : Action()
        data object Daily : Action()
        data class Play(val track: String) : Action()
        data object StopMusic : Action()
        /** A finished character; launch Endless Descent with it or not. */
        data class Create(val character: PlayerCharacter, val afk: Boolean) : Action()
    }

    class Reply {
        val lines = mutableListOf<Line>()
        var spoken = ""
        var action: Action? = null
    }

    /** What the stats command reads out. */
    data class Account(val gold: Int, val characters: Int, val fragments: Int, val coins: Int)

    internal enum class Step { cls, race, prof, dungeon, difficulty, heroName, confirm }
    internal var step: Step? = null
    internal var draft = mutableMapOf<String, String>()
    internal var difficulty = Difficulty.WANDERER

    val creating get() = step != null

    fun run(raw: String, account: Account, scheduled: Boolean, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Reply {
        val r = Reply()
        val line = raw.trim()
        if (line.isEmpty()) return r
        r.lines += Line("> $line", Kind.cmd)
        val cmd = line.lowercase()
        val words = cmd.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val verb = words.firstOrNull() ?: ""
        val args = words.drop(1).joinToString(" ")
        fun ok(t: String) { r.lines += Line(t, Kind.ok) }
        fun err(t: String) { r.lines += Line(t, Kind.err) }
        val short = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(zone)

        if (cmd in listOf("create character", "create", "new character")) {
            startCreation(r)
            return r
        }
        if (step != null) {
            handleCreation(line, r)
            return r
        }
        if (verb in listOf("go", "open", "navigate")) {
            if (args in destinations) {
                ok("Opening ${args.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }}...")
                r.spoken = "Going to $args."
                r.action = Action.Go(args)
            } else {
                err("Unknown destination: \"$args\". Try: blacksmith, spire, chronicles, events, bestiary, settings, menu.")
                r.spoken = "Unknown destination."
            }
            return r
        }
        if (cmd in listOf("start afk", "afk", "endless descent")) {
            ok("Opening Endless Descent...")
            r.spoken = "Opening Endless Descent."
            r.action = Action.AFK
            return r
        }
        for (p in listOf("start afk at ", "afk at ", "schedule afk ")) {
            if (!cmd.startsWith(p)) continue
            val t = cmd.drop(p.length)
            val target = parseTime(t, now, zone)
            if (target == null) {
                err("Could not parse time \"$t\". Try: start afk at 12am, afk at 11:30pm")
                r.spoken = "Could not understand that time."
                return r
            }
            val mins = ((target - now) / 60_000).toInt()
            val label = short.format(Instant.ofEpochMilli(target))
            ok("AFK run scheduled for $label (${mins / 60}h ${mins % 60}m from now).")
            r.spoken = "AFK run scheduled for $label. ${mins / 60} hours and ${mins % 60} minutes from now. Sleep well."
            r.action = Action.ScheduleAFK(target)
            return r
        }
        if (cmd in listOf("cancel schedule", "cancel afk", "unschedule")) {
            if (scheduled) {
                ok("Scheduled command cancelled.")
                r.spoken = "Scheduled AFK run cancelled."
                r.action = Action.CancelSchedule
            } else {
                err("No scheduled command to cancel.")
                r.spoken = "No scheduled command to cancel."
            }
            return r
        }
        if (cmd in listOf("claim daily", "daily", "claim reward")) {
            ok("Opening Daily Descent reward...")
            r.spoken = "Opening Daily Descent."
            r.action = Action.Daily
            return r
        }
        if (cmd in listOf("gold", "how much gold", "money")) {
            ok("You have ${account.gold} gold.")
            r.spoken = "You have ${account.gold} gold."
            return r
        }
        if (cmd.startsWith("play ")) {
            r.lines += Line("Attempting to play: $args...", Kind.info)
            r.spoken = "Playing $args."
            r.action = Action.Play(args)
            return r
        }
        if (cmd in listOf("stop music", "mute music", "pause music")) {
            ok("Music stopped.")
            r.spoken = "Music stopped."
            r.action = Action.StopMusic
            return r
        }
        if (cmd in listOf("stats", "my stats", "status")) {
            ok("Gold: ${account.gold}g")
            ok("Characters: ${account.characters}")
            ok("Soul Fragments: ${account.fragments}")
            ok("Mystery Coins: ${account.coins}")
            r.spoken = "Gold ${account.gold}. Characters ${account.characters}. Soul Fragments ${account.fragments}. Mystery Coins ${account.coins}."
            return r
        }
        if (cmd == "time" || cmd == "what time is it") {
            val t = short.format(Instant.ofEpochMilli(now))
            ok("Current time: $t")
            r.spoken = "The time is $t."
            return r
        }
        if (cmd in listOf("help", "?", "commands")) {
            r.lines += help.map { Line(it, Kind.info) }
            r.spoken = "Help displayed. ${help.size} commands available."
            return r
        }
        err("Unknown command: \"$line\". Type help to see all commands.")
        r.spoken = "Unknown command. Type help to see all available commands."
        return r
    }

    // MARK: Terminal character creator

    internal fun startCreation(r: Reply) {
        draft = mutableMapOf()
        step = Step.cls
        r.lines += Line("── CHARACTER CREATOR ───────────────", Kind.cmd)
        r.lines += Line("Creating a new character through the terminal.", Kind.info)
        r.lines += Line("Type a number or name. Type cancel to stop.", Kind.info)
        r.lines += Line("STEP 1 — Choose your Class:", Kind.cmd)
        r.lines += GameData.classes.mapIndexed { i, c -> Line("${i + 1}. ${c.id} — ${c.tagline}", Kind.info) }
        r.spoken = "Step 1. Choose your class. " + GameData.classes.mapIndexed { i, c -> "${i + 1} ${c.id}" }.joinToString(", ")
    }

    internal fun handleCreation(raw: String, r: Reply) {
        val input = raw.lowercase()
        fun ok(t: String) { r.lines += Line(t, Kind.ok) }
        fun err(t: String, said: String) { r.lines += Line(t, Kind.err); r.spoken = said }
        fun header(t: String) { r.lines += Line(t, Kind.cmd) }
        if (input in listOf("cancel", "quit", "exit")) {
            step = null
            draft = mutableMapOf()
            err("Character creation cancelled.", "Character creation cancelled.")
            return
        }
        when (step) {
            Step.cls -> {
                val c = pick(input, GameData.classes, { it.id })
                    ?: return err("Invalid class. Type a number 1-${GameData.classes.size} or a class name.", "Invalid class. Try again.")
                draft["cls"] = c.id
                ok("✓ Class: ${c.id}")
                step = Step.race
                header("STEP 2 — Choose your Race:")
                r.lines += GameData.races.mapIndexed { i, x -> Line("${i + 1}. ${x.id} — ${x.desc}", Kind.info) }
                r.spoken = "Step 2. Choose your race. " + GameData.races.mapIndexed { i, x -> "${i + 1} ${x.id}" }.joinToString(", ")
            }
            Step.race -> {
                val x = pick(input, GameData.races, { it.id })
                    ?: return err("Invalid race. Type a number 1-${GameData.races.size} or a race name.", "Invalid race. Try again.")
                draft["race"] = x.id
                ok("✓ Race: ${x.id}")
                step = Step.prof
                header("STEP 3 — Choose your Profession:")
                r.lines += GameData.professions.mapIndexed { i, p -> Line("${i + 1}. ${p.id} — ${p.desc}", Kind.info) }
                r.spoken = "Step 3. Choose your profession. " + GameData.professions.mapIndexed { i, p -> "${i + 1} ${p.id}" }.joinToString(", ")
            }
            Step.prof -> {
                val x = pick(input, GameData.professions, { it.id })
                    ?: return err("Invalid profession. Type a number 1-${GameData.professions.size} or a profession name.", "Invalid profession. Try again.")
                draft["prof"] = x.id
                ok("✓ Profession: ${x.id}")
                step = Step.dungeon
                header("STEP 4 — Choose your Dungeon:")
                r.lines += GameData.dungeons.mapIndexed { i, d -> Line("${i + 1}. $d", Kind.info) }
                r.spoken = "Step 4. Choose your dungeon. " + GameData.dungeons.mapIndexed { i, d -> "${i + 1} $d" }.joinToString(", ")
            }
            Step.dungeon -> {
                val d = pick(input, GameData.dungeons, { it }, contains = true)
                    ?: return err("Invalid dungeon. Type a number 1-${GameData.dungeons.size}.", "Invalid dungeon. Try again.")
                draft["dungeon"] = d
                ok("✓ Dungeon: $d")
                step = Step.difficulty
                header("STEP 5 — Choose your Difficulty:")
                r.lines += difficulties.mapIndexed { i, x -> Line("${i + 1}. ${x.id}", Kind.info) }
                r.spoken = "Step 5. Choose difficulty. " + difficulties.mapIndexed { i, x -> "${i + 1} ${x.id}" }.joinToString(", ") + "."
            }
            Step.difficulty -> {
                val d = pick(input, difficulties, { it.id })
                    ?: return err("Invalid difficulty. Type 1-${difficulties.size}.", "Invalid difficulty. Try again.")
                difficulty = d
                ok("✓ Difficulty: ${d.id}")
                step = Step.heroName
                header("STEP 6 — What is your character's name?")
                r.spoken = "Step 6. What is your character name? Type it and press run."
            }
            Step.heroName -> {
                val name = raw.take(20)
                draft["name"] = name
                ok("✓ Name: $name")
                step = Step.confirm
                header("── CHARACTER SUMMARY ───────────────")
                for ((k, v) in listOf("Name:      " to name, "Class:     " to (draft["cls"] ?: ""), "Race:      " to (draft["race"] ?: ""),
                        "Profession:" to (draft["prof"] ?: ""), "Dungeon:   " to (draft["dungeon"] ?: ""), "Difficulty:" to difficulty.id)) {
                    ok("$k $v")
                }
                header("Launch into AFK mode? Type yes or no.")
                r.spoken = "Character summary. $name the ${draft["race"] ?: ""} ${draft["cls"] ?: ""}, ${draft["prof"] ?: ""}. " +
                    "Dungeon: ${draft["dungeon"] ?: ""}. Difficulty: ${difficulty.id}. Launch into AFK mode? Type yes or no."
            }
            Step.confirm -> {
                val yes = input == "yes" || input == "y"
                if (!yes && input != "no" && input != "n") return err("Type yes to launch AFK or no to save without launching.", "Type yes or no.")
                val ch = PlayerCharacter.create(draft["name"] ?: "", draft["cls"] ?: "Warrior", draft["race"] ?: "Human",
                    draft["prof"] ?: "Blacksmith", draft["dungeon"] ?: GameData.dungeons[0], difficulty)
                r.action = Action.Create(ch, yes)
                step = null
                draft = mutableMapOf()
            }
            null -> {}
        }
    }

    companion object {
        val destinations = listOf("blacksmith", "spire", "chronicles", "events", "bestiary", "settings", "menu", "highscore", "hall of records")

        /** The difficulties a character can be made on. */
        internal val difficulties: List<Difficulty> = Difficulty.entries.filter { it != Difficulty.ENDLESS }

        internal val help = listOf(
            "── NAVIGATION ──────────────────",
            "go blacksmith         → Open Blacksmith",
            "go spire              → Open The Spire",
            "go chronicles         → Open Chronicles",
            "go events             → Open Events",
            "go bestiary           → Open Bestiary",
            "go settings           → Open Settings",
            "go highscore          → Open High Score",
            "go hall of records    → Open Hall of Records",
            "go menu               → Main menu",
            "── CHARACTER ───────────────────",
            "create character      → Build a character in terminal",
            "── AFK ─────────────────────────",
            "start afk             → Launch AFK mode now",
            "start afk at 12am     → Schedule AFK at midnight",
            "start afk at 11:30pm  → Schedule at specific time",
            "cancel schedule       → Cancel scheduled command",
            "── REWARDS ─────────────────────",
            "claim daily           → Claim Daily Descent reward",
            "gold                  → Check your gold",
            "stats                 → Full account stats",
            "── MUSIC ───────────────────────",
            "play [track]          → Play a music track",
            "stop music            → Stop music",
            "── OTHER ───────────────────────",
            "time                  → Current time",
            "help                  → Show this list",
        )

        /** parseTime: "12am", "11:30pm", "23:00"; the next time it comes round. */
        fun parseTime(s: String, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
            val str = s.lowercase().trim()
            var h: Int; val m: Int
            val ampm = Regex("^(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)$").matchEntire(str)
            if (ampm != null) {
                val pm = ampm.groupValues[3] == "pm"
                h = ampm.groupValues[1].toInt()
                m = ampm.groupValues[2].ifEmpty { "0" }.toInt()
                if (h !in 1..12 || m !in 0..59) return null
                if (pm && h != 12) h += 12
                if (!pm && h == 12) h = 0
            } else {
                val plain = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(str) ?: return null
                h = plain.groupValues[1].toInt()
                m = plain.groupValues[2].toInt()
                if (h !in 0..23 || m !in 0..59) return null
            }
            val today = Instant.ofEpochMilli(now).atZone(zone)
            var target = today.with(LocalTime.of(h, m))
            if (target.toInstant().toEpochMilli() <= now) target = target.plusDays(1)
            return target.toInstant().toEpochMilli()
        }

        internal fun <T> pick(input: String, list: List<T>, name: (T) -> String, contains: Boolean = false): T? {
            val s = input.lowercase()
            s.toIntOrNull()?.let { n -> list.getOrNull(n - 1)?.let { return it } }
            if (s.isEmpty()) return null
            return list.firstOrNull { if (contains) name(it).lowercase().contains(s) else name(it).lowercase().startsWith(s) }
        }
    }
}
