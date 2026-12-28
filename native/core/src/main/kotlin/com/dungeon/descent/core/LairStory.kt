package com.dungeon.descent.core

import kotlinx.serialization.Serializable

/**
 * 12.7 RAID STORIES (LairStory.swift): the raider's game keeps a short log of
 * the raid, room by room ([Lair.Raid.log]), and sends it with the report. The
 * owner's game turns it into a story, read a scene at a time. The log is the
 * same JSON on every version, so a raid from the iPhone tells its story on
 * Android too, and the other way around.
 */
enum class BeatKind(val key: String) {
    START("start"), MONSTER("monster"), BOSS("boss"), BEATEN("beaten"),
    TRAP_SPRUNG("trap"), TRAP_DISARMED("disarm"), TRAP_SPRITE("sprite"), TRAP_BELL("bell"), TRAP_RUSHED("rush"),
    EVENT("event"), PUZZLE_RIGHT("right"), PUZZLE_WRONG("wrong"), VAULT("vault"), FELL("fell");

    companion object { fun of(k: String) = entries.firstOrNull { it.key == k } }
}

/** One moment of a raid. Short keys keep a whole raid to a few kilobytes online. */
@Serializable
data class Beat(
    val k: String,
    val n: String? = null,
    val v: Int? = null,
    val hp: Int? = null,
    val mx: Int? = null,
    val r: Int? = null,
    val b: Boolean? = null,
) {
    constructor(kind: BeatKind, n: String? = null, v: Int? = null, hp: Int? = null, mx: Int? = null, r: Int? = null, b: Boolean? = null) :
        this(kind.key, n, v, hp, mx, r, b)
    val kind get() = BeatKind.of(k)
}

/** The most a log keeps: more than a full Lair's rooms. */
const val logLimit = 80

internal fun Lair.note(run: Run, beat: Beat) { run.lairRaid?.addBeat(beat) }
internal fun Lair.roomNumber(run: Run) = maxOf(1, run.lairRaid?.index ?: 1)

object LairStory {
    /** A part of the story, read as one: the raider arriving, a room, or the end. */
    data class Scene(val id: Int, val title: String, val text: String)

    /** Picks the wording, the same way every time for the same raid (the iPhone's FNV and LCG). */
    private class Picker(seed: String) {
        var state: ULong
        init {
            var h = 0xcbf29ce484222325UL
            for (b in seed.encodeToByteArray()) h = (h xor (b.toUByte().toULong())) * 0x100000001b3UL
            state = h
        }
        fun one(options: List<String>): String {
            state = state * 6364136223846793005UL + 1442695040888963407UL
            return options[((state shr 33) % options.size.toULong()).toInt()]
        }
    }

    fun the(name: String): String {
        val l = name.lowercase()
        return if (l.startsWith("the ") || l.startsWith("a ") || l.startsWith("an ")) name else "the $name"
    }

    /** A name as it's spoken: without its emoji. */
    fun plain(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val emoji = cp == 0xFE0F || cp == 0x200D || (cp > 0x238C && (Character.getType(cp) == Character.OTHER_SYMBOL.toInt() || cp >= 0x1F000))
            if (!emoji) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString().trim()
    }

    fun story(report: Lair.Report): List<Scene> {
        val log = report.log
        if (log.isNullOrEmpty()) return listOf(Scene(0, if (report.won) "The Vault" else "The Raid", report.line))
        val pick = Picker(report.id)
        val who = report.raider
        val scenes = mutableListOf<Pair<String, MutableList<String>>>()
        var rooms = 0
        var bossRoom = false
        fun add(title: String, line: String) {
            if (scenes.isNotEmpty() && scenes.last().first == title) scenes.last().second += line else scenes += title to mutableListOf(line)
        }
        fun hpLeft(b: Beat): String {
            val hp = b.hp ?: return ""
            val mx = b.mx
            if (mx != null && mx > 0 && hp * 4 <= mx) return pick.one(listOf("barely standing, with $hp HP", "with only $hp HP left", "bleeding, $hp HP left"))
            return "with $hp${mx?.let { " of $it" } ?: ""} HP"
        }
        for (b in log) {
            val room = "Room ${b.r ?: 1}"
            val name = plain(b.n ?: "")
            when (b.kind) {
                BeatKind.START -> {
                    rooms = b.r ?: 0
                    val what = listOfNotNull(b.v?.let { "a level $it" }, name.ifEmpty { null }).joinToString(" ")
                    val hpBit = b.hp?.let { " with $it HP" } ?: ""
                    val whoWhat = who + if (what.isEmpty()) "" else ", $what,"
                    add("The Raider", pick.one(listOf(
                        "A raid on your Lair. $whoWhat paid the ${Lair.entryFee} gold entry fee and slipped through your gate$hpBit.",
                        "Someone came for your vault. $whoWhat paid ${Lair.entryFee} gold at your gate and stepped into the dark$hpBit.",
                    )) + if (rooms > 0) " $rooms room${if (rooms == 1) "" else "s"} stood between them and your gold." else "")
                }
                BeatKind.MONSTER -> { bossRoom = false; add(room, pick.one(listOf("Your $name was waiting.", "Your $name stepped out of the shadows.", "Your $name blocked the way."))) }
                BeatKind.BOSS -> { bossRoom = true; add(room, pick.one(listOf("Before the vault stood your boss, $name.", "Your boss, $name, rose to guard the vault."))) }
                BeatKind.BEATEN -> add(room, if (bossRoom)
                    pick.one(listOf("After a hard fight, $name fell. $who pressed on, ${hpLeft(b)}.", "$who defeated $name and went on, ${hpLeft(b)}."))
                    else pick.one(listOf("$who cut it down and walked on, ${hpLeft(b)}.", "Your $name fell. $who moved on, ${hpLeft(b)}.", "After a hard fight, your $name went down. $who pressed on, ${hpLeft(b)}.")))
                BeatKind.TRAP_SPRUNG -> {
                    val dead = (b.hp ?: 1) <= 0
                    add(room, if ((b.v ?: 0) > 0) "Your $name caught them: ${b.v ?: 0} damage." + (if (dead) "" else " They limped on, ${hpLeft(b)}.")
                        else "Your $name caught them." + (if (dead) "" else " They went on, ${hpLeft(b)}."))
                }
                BeatKind.TRAP_DISARMED -> add(room, pick.one(listOf("$who searched slowly, found your $name, and disarmed it.", "$who spotted your $name and took it apart.")))
                BeatKind.TRAP_SPRITE -> add(room, "A Frost Sprite warned $who about your $name. They stepped around it.")
                BeatKind.TRAP_BELL -> add(room, "A Warding Bell rang, and $who stepped around your $name.")
                BeatKind.TRAP_RUSHED -> add(room, "$who sprinted through. Your $name clicked, a moment too late.")
                BeatKind.EVENT -> add(room, pick.one(listOf("$who found ${the(name)}.", "In this room, $who came upon ${the(name)}.")))
                BeatKind.PUZZLE_RIGHT -> add(room, "At your $name, $who answered correctly. Deep in the Lair, the vault's lock opened.")
                BeatKind.PUZZLE_WRONG -> add(room, "At your $name, $who got it wrong. Your vault's lock jammed.")
                BeatKind.VAULT -> {
                    val gold = b.v ?: report.gold
                    add("The Vault", pick.one(listOf("$who cracked your vault and carried off $gold gold.", "Your vault swung open. $who took $gold gold.")) +
                        (if (b.b == true) " The jammed lock kept the rest safe: they only got half." else "") +
                        " Your Lair is shielded for ${Lair.shieldHours.toInt()} hours.")
                }
                BeatKind.FELL -> {
                    val at = b.r?.let { if (rooms > 0) " in room $it of $rooms" else " in room $it" } ?: ""
                    add("The End", "$who fell to ${name.ifEmpty { "your Lair" }}$at. Their ${Lair.entryFee} gold entry fee is in your vault.")
                }
                null -> continue
            }
        }
        if (scenes.isEmpty()) return listOf(Scene(0, "The Raid", report.line))
        return scenes.mapIndexed { i, (t, lines) -> Scene(i, t, lines.joinToString(" ")) }
    }

    /** The music a raid story can play: the heist tracks, then each dungeon's. */
    val tracks = listOf(
        Lair.sneakTrack to "Heist: Sneaking", Lair.fightTrack to "Heist: The Fight", Lair.vaultTrack to "Heist: The Vault",
        "floor1" to "Crypt of Malachar", "ash1" to "The Ashbound Wastes", "frost1" to "Frosthold Abyss",
        "sunken1" to "The Sunken Archives", "hollow1" to "The Hollow", "whisper1" to "The Whispering Forest",
        "infernal1" to "The Infernal Descent", "abyssal1" to "The Abyssal Deep", "shadow1" to "The Shadow World",
        "skyruins1" to "The Sky Ruins", "boss" to "Boss Battle",
    )
}
