package com.dungeon.descent.core

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

/**
 * THE VOID REAPER (VoidReaper.swift): a world boss every player fights
 * together. It sleeps for 1–3 weeks, then wakes for 48 hours with 2,000,000
 * shared HP (or what the developer set in "configuredHp"). You fight it as
 * yourself. It's weak to Holy and drinks in Corruption. If it isn't stopped,
 * every dungeon is cursed for 24 hours. The shared state lives in the
 * Realtime Database at "void_reaper" as a plain map (numbers, booleans,
 * strings and maps); this is its rules. Times are milliseconds.
 */
object VoidReaper {
    const val name = "The Void Reaper"
    /** Shared HP for a new cycle when the database doesn't set one. */
    const val defaultHp = 2_000_000
    const val minHp = 1_000
    const val maxHp = 100_000_000
    const val windowHours = 48.0
    const val punishHours = 24.0
    const val goldReward = 2000
    const val coinReward = 50
    const val potions = 3

    private fun fmt(n: Int) = "%,d".format(Locale.US, n)
    private fun num(v: Any?): Double? = (v as? Number)?.toDouble()

    /** Why the cycle last restarted, who did it and when. */
    data class ResetNote(val why: String, val by: String, val at: Double) {
        val dict: Map<String, Any?> get() = mapOf("why" to why, "by" to by, "at" to at)

        companion object {
            internal fun of(v: Any?): ResetNote? {
                val d = v as? Map<*, *> ?: return null
                return ResetNote(d["why"] as? String ?: "", d["by"] as? String ?: "", num(d["at"]) ?: 0.0)
            }
        }
    }

    /** The shared record (times in milliseconds, like the web version). */
    data class State(
        var countdownStart: Double = 0.0,
        var targetWakeDate: Double = 0.0,
        var currentHp: Int = defaultHp,
        var totalHp: Int = defaultHp,
        var awake: Boolean = false,
        var defeated: Boolean = false,
        var punishmentUntil: Double = 0.0,
        var killCount: Int = 0,
        var lastKiller: String? = null,
        var awakenedAt: Double = 0.0,
        var windowExpiredAt: Double = 0.0,
        /** The countdownStart of the last cycle that ended in a kill. */
        var lastDefeatedCycle: Double = 0.0,
        /** The developer's HP for new cycles (Dev Tools), else defaultHp. */
        var configuredHp: Int? = null,
        var lastReset: ResetNote? = null,
        /** Which chat posts this cycle already has ("awake", "phase2" …). */
        var posted: Set<String> = emptySet(),
    ) {
        /** HP the next cycle starts with. */
        val nextHp get() = configuredHp ?: defaultHp

        /** getVRState */
        fun pct(now: Double): Int {
            if (awake) return 100
            if (countdownStart <= 0 || targetWakeDate <= countdownStart) return 0
            return minOf(99, floor((now - countdownStart) / (targetWakeDate - countdownStart) * 100).toInt())
        }

        fun windowExpired(now: Double) = awake && awakenedAt > 0 && now - awakenedAt > windowHours * 3_600_000 && !defeated
        fun isAwake(now: Double) = awake && !defeated && !windowExpired(now)
        fun hoursLeft(now: Double): Int =
            if (awakenedAt <= 0) 0 else maxOf(0, ceil((windowHours * 3_600_000 - (now - awakenedAt)) / 3_600_000).toInt())
        fun daysLeft(now: Double): Int = if (targetWakeDate > 0) maxOf(0, ceil((targetWakeDate - now) / 86_400_000).toInt()) else 0
        fun cursed(now: Double) = punishmentUntil > now

        /** Phase from the shared HP: 1 above 66%, 2 above 33%, then 3. */
        val phase get() = phase(currentHp, totalHp)

        companion object {
            fun of(d: Map<String, Any?>): State {
                fun n(k: String) = num(d[k]) ?: 0.0
                val total = if (d["totalHp"] == null) defaultHp else maxOf(1, n("totalHp").toInt())
                return State(
                    countdownStart = n("countdownStart"), targetWakeDate = n("targetWakeDate"),
                    totalHp = total,
                    currentHp = if (d["currentHp"] == null) total else maxOf(0, n("currentHp").toInt()),
                    awake = d["awake"] as? Boolean ?: false, defeated = d["defeated"] as? Boolean ?: false,
                    punishmentUntil = n("punishmentUntil"), killCount = n("killCount").toInt(),
                    lastKiller = d["lastKiller"] as? String, awakenedAt = n("awakenedAt"),
                    windowExpiredAt = n("windowExpiredAt"), lastDefeatedCycle = n("lastDefeatedCycle"),
                    configuredHp = num(d["configuredHp"])?.let { clampHp(it.toInt()) },
                    lastReset = ResetNote.of(d["lastReset"]),
                    posted = (d["posted"] as? Map<*, *>)?.keys?.mapNotNull { it as? String }?.toSet() ?: emptySet(),
                )
            }
        }
    }

    fun phase(hp: Int, total: Int): Int {
        val p = hp.toDouble() / maxOf(1, total) * 100
        return if (p > 66) 1 else if (p > 33) 2 else 3
    }

    fun clampHp(hp: Int) = minOf(maxHp, maxOf(minHp, hp))

    /** vrCheckServerTransitions: what any client should write next. */
    enum class Transition { none, restart, wake, expire }

    fun transition(s: State, now: Double): Transition = when {
        s.defeated -> Transition.restart
        !s.awake && s.targetWakeDate > 0 && now >= s.targetWakeDate -> Transition.wake
        s.windowExpired(now) -> Transition.expire
        else -> Transition.none
    }

    /** vrRestartCycle / vrSeedState: sleep 7 to 20 days, at the configured HP. Null values mean "remove". */
    fun restartFields(now: Double, hp: Int = defaultHp, note: ResetNote? = null, dice: Dice): Map<String, Any?> {
        val days = 7 + dice.roll(0..13)
        val h = clampHp(hp)
        val f = mutableMapOf<String, Any?>(
            "countdownStart" to now, "targetWakeDate" to now + days * 86_400_000.0,
            "currentHp" to h, "totalHp" to h, "awake" to false, "defeated" to false,
            "awakenedAt" to 0, "windowExpiredAt" to 0, "killCount" to 0, "lastKiller" to null, "posted" to null,
        )
        if (note != null) f["lastReset"] = note.dict
        return f
    }

    /**
     * The record after the next transition, worked out from what's in the
     * database right now (inside a transaction), so a client holding an old
     * copy can't wake a boss that was just killed. Null: nothing to do.
     */
    fun advanced(d: Map<String, Any?>, now: Double, by: String, dice: Dice): Pair<Map<String, Any?>, Transition>? {
        val s = State.of(d)
        val t = transition(s, now)
        val out = d.toMutableMap()
        when (t) {
            Transition.none -> return null
            Transition.restart -> out.putAll(restartFields(now, s.nextHp, ResetNote("defeated", by, now), dice))
            Transition.wake -> {
                out["awake"] = true
                out["awakenedAt"] = now
                out["defeated"] = false
                out["currentHp"] = s.totalHp
                out["killCount"] = 0
                out["lastKiller"] = null
                out["posted"] = mapOf("awake" to true)
            }
            Transition.expire -> {
                out.putAll(restartFields(now, s.nextHp, ResetNote("window expired", by, now), dice))
                out["windowExpiredAt"] = now
                out["punishmentUntil"] = now + punishHours * 3_600_000
            }
        }
        return clean(out) to t
    }

    /** Firebase drops keys set to null. */
    fun clean(d: Map<String, Any?>): Map<String, Any?> = d.filterValues { it != null }

    // MARK: Chat posts

    enum class Post { awake, phase2, phase3, defeated, cursed }

    fun message(p: Post, hp: Int = 0, killer: String = ""): String = when (p) {
        Post.awake -> "🌑 THE VOID REAPER HAS AWAKENED. You have ${windowHours.toInt()} hours and ${fmt(hp)} HP to break. Fight together."
        Post.phase2 -> "⚡ Phase 2 — The Void Hungers. HP: ${fmt(hp)}. Keep pushing!"
        Post.phase3 -> "🔥 FINAL PHASE — The Void Consumes. ${fmt(hp)} HP remaining. Finish it!"
        Post.defeated -> "🌑 $killer dealt the killing blow! The Void Reaper has been defeated. Everyone who struck earns ${fmt(goldReward)} gold + $coinReward Mystery Coins. The cycle resets."
        Post.cursed -> "💀 The Void Reaper was not stopped. All dungeons are cursed for ${punishHours.toInt()} hours."
    }

    // MARK: A strike on the shared HP (inside a transaction)

    sealed class StrikeOutcome {
        data object Abort : StrikeOutcome()
        /** The new record, and the posts this strike earned (phase lines, the kill). */
        data class Write(val record: Map<String, Any?>, val posts: List<Post>, val killed: Boolean) : StrikeOutcome()
    }

    /** [damage] below zero heals it (Corruption, which it drinks in). */
    fun struck(d: Map<String, Any?>, damage: Int, username: String, now: Double): StrikeOutcome {
        val s = State.of(d)
        if (!s.isAwake(now) || s.currentHp <= 0) return StrikeOutcome.Abort
        val out = d.toMutableMap()
        val hp = minOf(s.totalHp, maxOf(0, s.currentHp - damage))
        out["currentHp"] = hp
        out["killCount"] = s.killCount + 1
        out["lastKiller"] = username
        val posts = mutableListOf<Post>()
        val posted = (d["posted"] as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v }?.toMutableMap() ?: mutableMapOf()
        val before = phase(s.currentHp, s.totalHp); val after = phase(hp, s.totalHp)
        if (hp > 0) {
            if (before < 2 && after >= 2 && posted["phase2"] == null) { posts += Post.phase2; posted["phase2"] = true }
            if (before < 3 && after >= 3 && posted["phase3"] == null) { posts += Post.phase3; posted["phase3"] = true }
        }
        val killed = hp == 0
        if (killed) {
            out["defeated"] = true
            out["awake"] = false
            out["lastDefeatedCycle"] = s.countdownStart
            if (posted["defeated"] == null) { posts += Post.defeated; posted["defeated"] = true }
        }
        out["posted"] = posted
        return StrikeOutcome.Write(clean(out), posts, killed)
    }

    // MARK: Your own fight

    enum class Swing { attack, heavy, defend, gun }

    /**
     * You, as your character: a copy of the run at full HP, against a local
     * copy of the boss so enchantments, affinities and corruption work as in
     * any fight.
     */
    class Fight(run: Run) {
        val run: Run = GameJson.decodeFromString(Run.serializer(), GameJson.encodeToString(Run.serializer(), run))
        var boss: Enemy = Enemy(name = VoidReaper.name, icon = "🌑", hp = defaultHp, maxHp = defaultHp, atk = 18..32, gold = 0..0).also { it.isBoss = true }
        var potions = VoidReaper.potions
        var struck = false

        init {
            this.run.hp = this.run.maxHp
            this.run.inCombat = true
            this.run.defending = false
            this.run.frozen = false
            this.run.darkness = null
            this.run.enemy = boss.copy()
        }

        val name get() = run.name
        val hp get() = run.hp
        val maxHp get() = run.maxHp
        val level get() = run.level
        val dead get() = run.hp <= 0
        /** What your attacks carry: Physical, or your weapon's enchantment. */
        val attackType: DamageType get() = Enchantments.attackType(run)
    }

    class Blow {
        /** Taken from the shared HP; below zero heals it. */
        var damage = 0
        var crit = false
        var missed = false
        var type = DamageType.physical
        val log = mutableListOf<String>()
    }

    /**
     * Your strike: your real attack roll, crits, heavy and defend, your
     * weapon's enchantments and damage type, against the Reaper's affinities
     * (Holy ×1.75, Corruption heals it by half).
     */
    fun strike(f: Fight, swing: Swing, shared: State, gun: Gun? = null, dice: Dice): Blow {
        val b = Blow()
        f.struck = true
        f.boss.hp = maxOf(1, shared.currentHp)
        f.boss.maxHp = maxOf(1, shared.totalHp)
        f.run.enemy = f.boss.copy()
        f.run.defending = swing == Swing.defend
        var dmg: Int
        if (swing == Swing.gun && gun != null) {
            dmg = Prestige.hit(f.run, Guns.damage(gun, f.run.atkBonus, dice))
            b.type = DamageType.physical
            b.log += "${gun.icon} ${gun.name} fires!"
        } else {
            val base = Combat.attackRoll(f.run, dice)
            when (swing) {
                Swing.heavy -> {
                    if (f.run.weaponEffect != "weighted" && dice.chance(0.30)) {
                        b.missed = true
                        b.log += "Your heavy strike misses! The Reaper drifts aside."
                        return b
                    }
                    dmg = jsRound(base * 1.7)
                }
                Swing.defend -> dmg = jsRound(base * 0.5)
                else -> {
                    b.crit = dice.chance(0.10 + f.run.critBonus + (if (f.run.weaponEffect == "keen") 0.05 else 0.0))
                    dmg = if (b.crit) jsRound(base * Subclasses.critMultiplier(f.run)) else base
                }
            }
            dmg = Combat.scaleDamage(f.run, dmg)
            dmg = Enchantments.beforeHit(f.run, dmg, dice, b.log)
            b.type = f.attackType
        }
        val boss = (f.run.enemy ?: f.boss).copy()
        val before = boss.hp
        // Room to heal: the shared total caps it when the strike is written.
        val total = boss.maxHp
        boss.maxHp = Int.MAX_VALUE / 4
        f.run.enemy = boss
        val dealt = DamageTypes.apply(dmg, b.type, boss, f.run, dice = dice, log = b.log)
        // Corruption heals it: the heal comes off the shared HP too.
        b.damage = if (dealt > 0) dealt else -(boss.hp - before)
        boss.hp = maxOf(1, before - maxOf(0, dealt))
        boss.maxHp = total
        f.run.enemy = boss
        if (dealt > 0) Enchantments.afterHit(f.run, dealt, dice, b.log)
        f.boss = (f.run.enemy ?: boss).copy()
        val word = if (b.type == DamageType.physical) "" else " ${b.type.name}"
        if (dealt > 0) {
            when (swing) {
                Swing.heavy -> b.log.add(0, "💥 Heavy strike — ${fmt(dealt)}$word damage!")
                Swing.defend -> b.log.add(0, "🛡 Defended and struck back — ${fmt(dealt)}$word damage!")
                Swing.gun -> b.log += "${fmt(dealt)} damage!"
                Swing.attack -> b.log.add(0, if (b.crit) "CRITICAL HIT! ${fmt(dealt)}$word damage!" else "⚔ Attack — ${fmt(dealt)}$word damage!")
            }
        }
        return b
    }

    /**
     * The Reaper's answer. It hits by your level, harder in later phases, less
     * through your defense (up to 60% blocked), and 35% of it when you defend.
     * A stagger or slow from your weapon makes it lose the turn.
     */
    fun counter(f: Fight, phase: Int, dice: Dice, log: MutableList<String>): Int {
        if (f.boss.stunTurns > 0) {
            f.boss.stunTurns -= 1
            f.run.enemy = f.boss.copy()
            log += "🌑 The Void Reaper reels and cannot strike."
            return 0
        }
        var raw = dice.roll(18..32) * (1 + 0.08 * maxOf(0, f.run.level - 1))
        if (phase == 2) raw *= 1.25
        if (phase == 3) raw *= 1.5
        var hit = jsRound(raw)
        val def = f.run.totalDef + ClassTraits.defense(f.run) + (if (f.run.defending) 4 else 0)
        hit = maxOf(1, hit - minOf(def, (hit * 0.60).toInt()))
        if (f.run.defending) hit = maxOf(1, jsRound(hit * 0.35))
        hit = Enchantments.incoming(f.run, hit, log)
        f.run.hp = maxOf(0, f.run.hp - hit)
        Enchantments.afterHurt(f.run, hit, log)
        f.boss = (f.run.enemy ?: f.boss).copy()
        log += if (f.run.defending) "🛡 Defended — the Reaper hits you for $hit. Your HP: ${f.run.hp}."
            else "The Void Reaper strikes — $hit damage! Your HP: ${f.run.hp}."
        return hit
    }

    /** vrHeal: 35% of your max HP, clears your Darkness, and the Reaper strikes while you drink. */
    fun heal(f: Fight, phase: Int, dice: Dice): Pair<Int, List<String>>? {
        if (f.potions <= 0) return null
        val h = jsRound(f.run.maxHp * 0.35)
        f.run.hp = minOf(f.run.maxHp, f.run.hp + h)
        f.potions -= 1
        CorruptionDamage.clear(f.run)
        f.run.defending = false
        val log = mutableListOf("🧪 Potion used — +$h HP. Potions left: ${f.potions}.")
        counter(f, phase, dice, log)
        return h to log
    }
}
