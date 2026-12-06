package com.dungeon.descent.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.ceil

/**
 * The seasonal Tournament (Tournament.swift): for the first 7 days of January,
 * April, July and October, one boss to hurt as much as possible. The score is
 * the damage dealt, plus speed and survival bonuses for a kill.
 */
class Tournament(character: PlayerCharacter, val boss: Boss) {
    data class Boss(
        val id: String, val name: String, val icon: String, val hp: Int, val atk: IntRange,
        val desc: String, val phaseMsg2: String, val phaseMsg3: String,
    )

    data class Season(
        val index: Int, val year: Int, val active: Boolean, val boss: Boss, val name: String,
        val hoursLeft: Int, val daysUntil: Int,
    ) {
        /** "season_3_2026": the save and leaderboard key. */
        val key get() = "season_${index}_$year"
    }

    enum class Action { attack, heavy, defend }

    class Turn {
        val log: MutableList<Pair<String, Boolean>> = mutableListOf()
        val spoken: MutableList<String> = mutableListOf()
    }

    var bossHp = boss.hp
    val maxHp = GameData.classInfo(character.cls).maxHp + 30
    var hp = maxHp
    val atkBonus = character.extra["atkBonus"].asNumber()?.toInt() ?: 0
    val defBonus = character.extra["defBonus"].asNumber()?.toInt() ?: 0
    var phase = 1
    var damageDealt = 0
    var turnsUsed = 0
    var done = false
    var won = false

    companion object {
        /** TOURNAMENT_BOSSES */
        val bosses = listOf(
            Boss("tournament-colossus", "The Eternal Colossus", "🏛️", 500, 20..35,
                "An ancient construct from before the dungeons had names. It has been waiting.",
                "The Colossus awakens fully. The ground shakes.",
                "FINAL FORM — The Colossus burns with the light of a thousand defeated champions."),
            Boss("tournament-void-sovereign", "The Void Sovereign", "⬛", 480, 22..38,
                "Whatever rules the void between dungeons. It has a name but it will not say it.",
                "The Sovereign tears reality. Your skills cost double SP.",
                "FINAL FORM — The Void Sovereign becomes everything and nothing at once."),
            Boss("tournament-ancient-king", "The Ancient King", "👑", 520, 18..32,
                "He ruled before Malachar. Before the Crypt. Before everything. He is very tired of waiting.",
                "The Ancient King remembers who he was. He hits harder.",
                "FINAL FORM — The Ancient King dies as he lived. Loudly."),
        )

        /** getTournamentSeason, counting down to next year's first season from October on. */
        fun season(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Season {
            val year = Instant.ofEpochMilli(now).atZone(zone).year
            fun start(y: Int, m: Int) = LocalDate.of(y, m, 1).atStartOfDay(zone).toInstant().toEpochMilli()
            val starts = listOf(1, 4, 7, 10).map { start(year, it) }
            val index = starts.indexOfLast { now >= it }.coerceAtLeast(0)
            val begin = starts[index]
            val end = begin + 7 * 86_400_000L
            val active = now in begin until end
            val next = if (index < 3) starts[index + 1] else start(year + 1, 1)
            return Season(index, year, active, bosses[index % bosses.size],
                listOf("Winter", "Spring", "Summer", "Autumn")[index] + " $year",
                if (active) maxOf(0, ceil((end - now) / 3_600_000.0).toInt()) else 0,
                if (active) 0 else ceil((next - now) / 86_400_000.0).toInt())
        }

        // MARK: Best scores ("dd_tournament")

        fun best(season: Season, store: GameStore): Int =
            CoinShop.readObject(store, "dd_tournament")[season.key].asNumber()?.toInt() ?: 0

        /** saveTournamentScore. True when it's a new best (and so worth uploading). */
        fun record(score: Int, season: Season, store: GameStore): Boolean {
            if (score <= best(season, store)) return false
            val v = CoinShop.readObject(store, "dd_tournament") + (season.key to numJson(score.toDouble()))
            store.setItem("dd_tournament", kotlinx.serialization.json.JsonObject(v).toString())
            return true
        }
    }

    /** tnAttack */
    fun act(action: Action, dice: Dice): Turn {
        val t = Turn()
        if (done) return t
        var base = dice.roll(12..22) + atkBonus
        var missed = false
        when (action) {
            Action.heavy -> if (dice.chance(0.30)) {
                base = 0
                missed = true
                t.log.add("Heavy strike misses!" to false)
                t.spoken.add("Heavy strike missed.")
            } else {
                base = jsRound(base * 1.7)
            }
            Action.defend -> base = jsRound(base * 0.4)
            Action.attack -> {}
        }
        bossHp = maxOf(0, bossHp - base)
        damageDealt += base
        turnsUsed += 1
        if (!missed) {
            val msg = when (action) {
                Action.heavy -> "Heavy strike — $base damage!"
                Action.defend -> "Defend and counter — $base damage."
                Action.attack -> "Attack — $base damage!"
            }
            t.log.add(msg to true)
            t.spoken.add("$msg Boss HP: $bossHp. Total damage: $damageDealt.")
        }
        if (bossHp <= jsRound(boss.hp * 0.66) && phase == 1) {
            phase = 2
            t.log.add("⚡ " + boss.phaseMsg2 to false)
            t.spoken.add("Phase 2. " + boss.phaseMsg2)
        }
        if (bossHp <= jsRound(boss.hp * 0.33) && phase == 2) {
            phase = 3
            t.log.add("⚡ " + boss.phaseMsg3 to false)
            t.spoken.add("Final phase. " + boss.phaseMsg3)
        }
        if (bossHp <= 0) {
            done = true
            won = true
            return t
        }
        var bAtk = dice.roll(boss.atk)
        if (phase == 2) bAtk = jsRound(bAtk * 1.25)
        if (phase == 3) bAtk = jsRound(bAtk * 1.5)
        if (action == Action.defend) bAtk = maxOf(1, jsRound(bAtk * 0.4))
        val taken = maxOf(1, bAtk - defBonus)
        hp = maxOf(0, hp - taken)
        t.log.add("${boss.name} strikes for $taken." to false)
        t.spoken.add("${boss.name} attacks for $taken. Your HP: $hp.")
        if (hp <= 0) done = true
        return t
    }

    /** tnVictory / tnDeath: a kill adds up to 500 for speed and 300 for HP left. */
    val speedBonus get() = if (won) maxOf(0, 500 - turnsUsed * 10) else 0
    val survivalBonus get() = if (won) jsRound(hp.toDouble() / maxHp * 300) else 0
    val score get() = damageDealt + speedBonus + survivalBonus
}
