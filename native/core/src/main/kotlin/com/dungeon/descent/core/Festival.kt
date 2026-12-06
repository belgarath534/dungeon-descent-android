package com.dungeon.descent.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The v11.8 events (Festival.swift; js/26-events-11-8.js): nine more days on the calendar.
 *
 *  🌼 Día de los Muertos (Nov 1–2): a fallen hero fights beside you; Marigolds and the Ofrenda
 *  🇲🇽 Independencia de México (Sep 15–16): ¡El Grito!, +30% attack for 3 turns, once a fight
 *  🎆 New Year (Dec 31–Jan 1): double XP
 *  🐉 Lunar New Year (three days, by the lunar calendar): red envelopes
 *  🃏 Chaos Day (Apr 1): every fight rolls a random twist
 *  🌑 The Longest Night (Dec 21): night all day
 *  🌘 The Eclipse (one evening a month, 18:00–22:00 UTC, the same for everyone)
 *  🏮 Night Market (first weekend of the month): the merchant comes often, 25% off
 *  🐾 Monster Migration (two days a month): enemies from the other dungeons
 */
object Festival {
    val ids = setOf("muertos", "mexico", "newyear", "lunar", "chaos", "longestnight", "eclipse", "nightmarket", "migration")

    data class Lunar(val month: Int, val day: Int, val animal: String, val icon: String)

    /** The first day of the lunar new year, and its animal. */
    val lunarNewYear: Map<Int, Lunar> = mapOf(
        2025 to Lunar(1, 29, "Snake", "🐍"), 2026 to Lunar(2, 17, "Horse", "🐴"), 2027 to Lunar(2, 6, "Goat", "🐐"),
        2028 to Lunar(1, 26, "Monkey", "🐒"), 2029 to Lunar(2, 13, "Rooster", "🐓"), 2030 to Lunar(2, 3, "Dog", "🐕"),
        2031 to Lunar(1, 23, "Pig", "🐖"), 2032 to Lunar(2, 11, "Rat", "🐀"), 2033 to Lunar(1, 31, "Ox", "🐂"),
        2034 to Lunar(2, 19, "Tiger", "🐅"), 2035 to Lunar(2, 8, "Rabbit", "🐇"),
    )

    fun eclipseDay(year: Int, month: Int) = ((year * 12 + month) * 7) % 26 + 2

    fun migrationDay(year: Int, month: Int): Int {
        val d = ((year * 31 + month * 11) % 24) + 3
        val e = eclipseDay(year, month)
        return if (Math.abs(d - e) < 2) ((d + 5 - 1) % 26) + 2 else d
    }

    /** The dated events, which come before every other event. */
    internal fun dated(now: Long, zone: ZoneId): String? {
        val t = Events.at(now, zone)
        val month = t.monthValue; val day = t.dayOfMonth; val year = t.year
        if (month == 11 && day <= 2) return "muertos"
        if (month == 9 && (day == 15 || day == 16)) return "mexico"
        if ((month == 12 && day == 31) || (month == 1 && day == 1)) return "newyear"
        lunarNewYear[year]?.let { l ->
            val start = LocalDate.of(year, l.month, l.day).atStartOfDay(zone)
            if (!t.isBefore(start) && t.isBefore(start.plusDays(3))) return "lunar"
        }
        if (month == 4 && day == 1) return "chaos"
        if (month == 12 && day == 21) return "longestnight"
        return null
    }

    /** The monthly ones only take a day no other dated event wants. */
    internal fun recurring(now: Long, zone: ZoneId): String? {
        val u = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC)
        if (u.dayOfMonth == eclipseDay(u.year, u.monthValue) && u.hour in 18..21) return "eclipse"
        val t = Events.at(now, zone)
        val md = migrationDay(t.year, t.monthValue)
        if (t.dayOfMonth == md || t.dayOfMonth == md + 1) return "migration"
        if (t.dayOfMonth <= 7 && (t.dayOfWeek == DayOfWeek.SATURDAY || t.dayOfWeek == DayOfWeek.SUNDAY)) return "nightmarket"
        return null
    }

    internal val weekly = setOf("xpweekend", "voidweek", "bloodmoon", "architect")

    internal fun bonuses(id: String, year: Int = LocalDate.now().year): Events.Bonuses? = when (id) {
        "muertos" -> Events.Bonuses(id, "🌼 Día de los Muertos", xpMult = 1.30, enemyMult = 1.10, goldMult = 1.20,
            currency = Events.Currency("marigolds", "🌼", "Marigolds", "🌼 The Ofrenda"))
        "mexico" -> Events.Bonuses(id, "🇲🇽 Independencia de México", xpMult = 1.30, enemyMult = 1.10, goldMult = 1.16)
        "newyear" -> Events.Bonuses(id, "🎆 New Year", xpMult = 2.00, goldMult = 1.20)
        "lunar" -> {
            val animal = lunarNewYear[year]?.let { " — Year of the ${it.animal}" } ?: ""
            Events.Bonuses(id, "🐉 Lunar New Year$animal", xpMult = 1.40, enemyMult = 1.10, goldMult = 1.28)
        }
        "chaos" -> Events.Bonuses(id, "🃏 Chaos Day", xpMult = 1.25, goldMult = 1.25)
        "longestnight" -> Events.Bonuses(id, "🌑 The Longest Night", xpMult = 1.30, enemyMult = 1.20, goldMult = 1.10)
        "eclipse" -> Events.Bonuses(id, "🌘 The Eclipse", xpMult = 1.50, enemyMult = 1.30, goldMult = 2.00)
        "nightmarket" -> Events.Bonuses(id, "🏮 Night Market", xpMult = 1.10, goldMult = 1.10)
        "migration" -> Events.Bonuses(id, "🐾 Monster Migration", xpMult = 1.25, enemyMult = 1.05)
        else -> null
    }

    // Hooks

    /** The Longest Night: night all day. */
    fun isNight(event: String? = Events.active()) = event == "longestnight"

    /** The shop's 25% off: night time, or the Night Market. */
    fun shopDiscount(event: String?) = event == "nightmarket" || event == "longestnight"

    /** The Night Market: the merchant comes 4 times as often. */
    fun merchantChance(run: Run, base: Double) = if (run.event == "nightmarket") 0.25 else base

    /** Monster Migration: the other dungeons' enemies at this floor's tier. */
    internal fun migrants(run: Run): List<EnemyTemplate> =
        TrueEnding.dungeons.filter { it != run.dungeon }.flatMap { d ->
            Bestiary.enemies(d).pool(run.floor).map { t ->
                t.copy(desc = (t.desc ?: "") + " (Wandered in from $d.)", mechanics = t.mechanics + ("migrant" to JsonPrimitive(true)))
            }
        }

    /** Día de los Muertos: a hero from The Graveyard, picked at the start of a run. */
    fun ghost(store: GameStore, dice: Dice): Enemy? {
        val raw = store.getItem("dd_graveyard") ?: return null
        val list = runCatching { GameJson.parseToJsonElement(raw) as? JsonArray }.getOrNull()
        if (list.isNullOrEmpty()) return null
        val o = list[dice.roll(0..list.size - 1)] as? JsonObject ?: return null
        val name = o.str("name")?.takeIf { it.isNotEmpty() } ?: "a fallen hero"
        val cls = o.str("cls") ?: ""
        val lvl = o.num("level")?.let { maxOf(1, it.toInt()) } ?: 1
        val g = Enemy(name = "ghost of $name", icon = "🌼", hp = 1, maxHp = 1, atk = (3 + lvl)..(7 + lvl * 2), gold = 0..0)
        g.setMechanic("ghost", JsonPrimitive(true))
        g.setMechanic("cls", JsonPrimitive(cls))
        return g
    }

    /** The start of every fight: the ghost ally, and Chaos Day's twist. */
    internal fun combatStart(run: Run, log: MutableList<String>, dice: Dice = SystemDice()) {
        val e = run.enemy ?: return
        val g = run.festivalGhost
        if (run.event == "muertos" && run.fight.ally == null && g != null) {
            run.fight.ally = g
            val c = g.mechanics["cls"].asString()
            val cls = if (!c.isNullOrEmpty()) " the $c" else ""
            log.add("🌼 The ${g.name}$cls returns to fight beside you.")
        }
        if (run.event == "chaos") {
            val msg = when (dice.roll(0..4)) {
                0 -> {
                    e.hp = maxOf(1, jsRound(e.hp * 0.5)); e.maxHp = e.hp
                    "It forgot half its HP at home."
                }
                1 -> {
                    val lo = maxOf(1, jsRound(e.atk.first * 1.5)); val hi = maxOf(2, jsRound(e.atk.last * 1.5))
                    e.atk = lo..maxOf(lo, hi)
                    e.gold = (e.gold.first * 3)..(e.gold.last * 3)
                    "It hits 50% harder — and carries triple gold."
                }
                2 -> { run.markedKill = true; "It trips. Your first strike is a critical." }
                3 -> { e.stunTurns = maxOf(e.stunTurns, 1); "It is laughing too hard to attack this turn." }
                else -> {
                    val names = listOf("Sir Wobbles", "The Unimpressed", "Gerald", "Definitely Not A Mimic", "Mr. Bones Jr.")
                    e.name = names[dice.roll(0..names.size - 1)] + " (${e.name})"
                    "It insists on a new name."
                }
            }
            run.enemy = e
            log.add("🃏 Chaos Day: $msg")
        }
    }

    /** After a kill: red envelopes, and the migrants' bonus XP. */
    data class KillBonus(var gold: Int = 0, var xp: Int = 0, var mysteryCoin: Boolean = false, var note: String = "")

    internal fun onKill(run: Run, e: Enemy, dice: Dice): KillBonus {
        val b = KillBonus()
        if (run.event == "lunar" && dice.chance(0.15)) {
            if (dice.chance(0.15)) {
                b.mysteryCoin = true
                b.note = " 🧧 A red envelope! It holds a Mystery Coin."
            } else {
                b.gold = dice.roll(20..60)
                b.note = " 🧧 A red envelope! ${b.gold} gold inside."
            }
        }
        if (run.event == "migration" && e.flag("migrant")) {
            b.xp = 15
            b.note += " 🐾 A wanderer from another dungeon — +15 XP."
        }
        return b
    }

    /** Fourth of July: Eagle's Cry. The enemy's next 3 hits deal 30% less. A free action. */
    fun canEaglesCry(run: Run) = run.event == "july4" && run.inCombat && run.enemy != null

    fun eaglesCry(run: Run): String {
        if (!canEaglesCry(run)) return ""
        if (run.fight.softenHits > 0) return "Eagle's Cry is already active."
        run.fight.soften = 0.70
        run.fight.softenHits = 3
        return "🦅 Eagle's Cry! The eagle screams. The enemy hesitates. Its attack is reduced by 30 percent for 3 turns."
    }

    /** ¡El Grito!: once a fight, +30% attack for 3 turns. It doesn't use your turn. */
    fun canGrito(run: Run) = run.event == "mexico" && run.inCombat && run.enemy != null

    fun grito(run: Run): String {
        if (!canGrito(run)) return ""
        if (run.fight.gritoUsed) return "You already gave your grito this fight."
        run.fight.gritoUsed = true
        val base = (run.atk.first + run.atk.last) / 2 + run.atkBonus
        val add = maxOf(2, jsRound(base * 0.3))
        run.fight.buffAtk = add
        run.fight.buffDef = 0
        run.fight.buffTurns = 3
        return "🇲🇽 ¡VIVA MÉXICO! Your grito echoes through the dungeon — +$add attack for 3 turns!"
    }
}
