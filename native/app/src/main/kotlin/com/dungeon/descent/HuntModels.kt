package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.BattlePass
import com.dungeon.descent.core.Bounties
import com.dungeon.descent.core.Compass
import com.dungeon.descent.core.Hunt
import com.dungeon.descent.core.PlayerCharacter
import com.dungeon.descent.core.SystemDice
import com.dungeon.descent.core.Tracking

/**
 * The relaxing hunt (HuntingGroundsView.swift's HuntModel): it keeps going
 * while you look around the rest of the app, with Lewis narrating.
 */
object HuntModel {
    var hunter by mutableStateOf<Hunt.Hunter?>(null); private set
    var active by mutableStateOf(false); private set
    var log by mutableStateOf(listOf<String>()); private set
    var charIndex by mutableIntStateOf(0)
    /** Bumped when the hunter (changed in place) changes. */
    var version by mutableIntStateOf(0); private set

    private val main = Handler(Looper.getMainLooper())
    private val dice = SystemDice()
    private var game: GameModel? = null
    private val tickRun = Runnable { tick() }

    fun start(game: GameModel) {
        val ch = game.characters.getOrNull(charIndex) ?: run { Speech.announce("Select a character first."); return }
        this.game = game
        val h = Hunt.Hunter(ch)
        hunter = h
        active = true
        log = listOf("🌲 ${h.name} enters the Hunting Grounds.")
        Sfx.ambient(R.raw.hunt_forest)
        Speech.announce("Hunt started. Lewis will narrate. Your hunter keeps fighting while you look around.")
        // The forest's sound first, then the narrator, then the first moment.
        val enter = Hunt.say("enter", dice)
        main.postDelayed({
            if (!active) return@postDelayed
            log = log + enter
            Narrator.say(enter)
        }, 5000)
        schedule(8.0)
    }

    /** stopHunt */
    fun stop(died: Boolean = false) {
        main.removeCallbacks(tickRun)
        if (!active) return
        active = false
        Sfx.ambient(null)
        val h = hunter
        if (!died && h != null) {
            log = log + "📯 Hunt ended. ${h.kills} enemies slain, ${h.items} items found, ${h.gold}g earned."
            Narrator.say(Hunt.say("return", dice) + " You slew ${h.kills} enemies and found ${h.items} items.")
        }
    }

    private fun schedule(seconds: Double) {
        main.removeCallbacks(tickRun)
        main.postDelayed(tickRun, (seconds * 1000).toLong())
    }

    private fun tick() {
        val h = hunter ?: return
        val game = game ?: return
        if (!active) return
        val m = Hunt.tick(h, Hunt.rank(game.store), dice)
        var lines = log + m.log
        if (m.gold > 0) game.wallet.addGold(m.gold)
        m.item?.let { game.globalInventory.add(it) }
        m.brian.forEach { Narrator.say(it) }
        if (m.xp > 0) Hunt.addXP(m.xp, game.store)?.let { up ->
            lines = lines + "🏹 RANK UP! You are now a ${up.name}!"
            Sfx.play(R.raw.sfx_levelup)
            Narrator.say(listOf("rank_up"))
            Speech.announce("${up.name}. ${up.desc}", 2.0)
        }
        m.killed?.let { name ->
            Bounties.record(Bounties.Event.Kill(name, elite = false, boss = false, dungeon = "Hunting Grounds"), game.store)?.let { done ->
                Bounties.complete(done, game.store, game.wallet)
                game.achievements.check()
                lines = lines + "📋 Bounty Complete! ${done.title}. +${done.gold} gold, +${done.trophies} trophies."
                Speech.announce("Bounty complete! ${done.title}. You earned ${done.gold} gold.")
            }
        }
        log = lines.takeLast(120)
        version++
        game.refresh()
        if (h.dead) {
            Sfx.play(R.raw.sfx_death)
            stop(died = true)
            return
        }
        schedule(dice.roll(25..45).toDouble())
    }
}

/** 12.0: tracking one beast by sound (HuntTrackView.swift's TrackModel). */
object TrackModel {
    var hunt by mutableStateOf<Tracking.Hunt?>(null); private set
    var log by mutableStateOf(listOf<String>()); private set
    var sneak by mutableStateOf(true)
    /** What the finished hunt paid, for the end screen. */
    var result by mutableStateOf<String?>(null); private set
    var version by mutableIntStateOf(0); private set

    private val main = Handler(Looper.getMainLooper())
    private val dice = SystemDice()
    private var game: GameModel? = null

    fun begin(preyId: String, ch: PlayerCharacter, bounty: Boolean, game: GameModel) {
        this.game = game
        HuntModel.stop()
        hunt = Tracking.start(preyId, ch, bounty, dice)
        log = emptyList()
        result = null
        sneak = true
        Sfx.ambient(R.raw.hunt_forest)
        Narrator.stop()
        say(listOf("intro_$preyId"))
        // Its first call, from where it is.
        main.postDelayed({ call() }, 4500)
    }

    fun leave() {
        hunt = null
        main.removeCallbacksAndMessages(null)
        Narrator.stop()
        Sfx.ambient(null)
    }

    fun move(d: Compass) {
        val h = hunt ?: return
        val ids = Tracking.move(h, d, sneak, dice)
        if (ids.firstOrNull() != "tree") Sfx.play(R.raw.sfx_footstep, pan = d.dx * 0.6f)
        after(ids)
    }

    fun listen() {
        val h = hunt ?: return
        val ids = Tracking.listen(h, dice)
        call()
        after(ids, 1.2)
    }

    fun search() { val h = hunt ?: return; after(Tracking.search(h, dice)) }
    fun ambush() { val h = hunt ?: return; after(Tracking.ambush(h, dice)) }
    fun trap() { val h = hunt ?: return; Sfx.play(R.raw.sfx_trap); after(Tracking.trap(h, dice)) }
    fun face() { val h = hunt ?: return; after(Tracking.face(h)) }

    fun strike(s: Tracking.Strike) {
        val h = hunt ?: return
        val ids = Tracking.strike(h, s, dice)
        when (s) {
            Tracking.Strike.attack, Tracking.Strike.defend -> Sfx.play(R.raw.sfx_attack)
            Tracking.Strike.heavy -> Sfx.play(if ("miss" in ids) R.raw.sfx_heavy_miss else R.raw.sfx_heavy_hit)
            Tracking.Strike.bandage -> Sfx.play(R.raw.sfx_potion)
        }
        if (ids.any { it.startsWith("its_hit") }) Sfx.play(R.raw.sfx_hurt, delaySeconds = 0.5)
        after(ids)
    }

    private fun callRes(c: Tracking.Call) = when (c) {
        Tracking.Call.howl -> R.raw.hunt_call_howl
        Tracking.Call.snort -> R.raw.hunt_call_snort
        Tracking.Call.wings -> R.raw.hunt_call_wings
        Tracking.Call.hiss -> R.raw.hunt_call_hiss
        Tracking.Call.growl -> R.raw.hunt_call_growl
    }

    /** The beast's call from where it is: to its side, louder when it's close. */
    fun call() {
        val h = hunt ?: return
        if (h.phase != Tracking.Phase.tracking && h.phase != Tracking.Phase.found) return
        val d = maxOf(1, h.distance).toDouble()
        val pan = if (h.dx == 0) 0f else (h.dx / d).toFloat().coerceIn(-0.9f, 0.9f)
        // Behind you (south) sounds a little lower, as on iOS's 3D sound.
        Sfx.play(callRes(h.prey.call), maxOf(0.25, 1.1 - d * 0.12).toFloat(), pan, rate = if (h.dy > 0) 0.9f else 1f)
    }

    private fun after(ids: List<String>, delay: Double = 0.0) {
        val h = hunt ?: return
        version++
        if ("heard_charge" in ids || ids.any { it.startsWith("found_") }) Sfx.play(callRes(h.prey.call))
        val all = ids.toMutableList()
        when (h.phase) {
            Tracking.Phase.won -> finish(h, all)
            Tracking.Phase.lost -> { Sfx.play(R.raw.sfx_death); result = Narrator.text("lost") }
            Tracking.Phase.cold -> result = Narrator.text("cold")
            else -> {}
        }
        if (delay > 0) main.postDelayed({ say(all) }, (delay * 1000).toLong()) else say(all)
    }

    private fun finish(h: Tracking.Hunt, ids: MutableList<String>) {
        val game = game ?: return
        Sfx.play(R.raw.sfx_victory)
        val (reward, up) = Tracking.collect(h, game.store, game.wallet) ?: return
        game.pass(BattlePass.Event.Kill(elite = h.prey.legendary, boss = false))
        if (up != null) { ids += "rank_up"; Sfx.play(R.raw.sfx_levelup) }
        game.refresh()
        result = Narrator.text("win_${h.preyId}") +
            (if (h.bounty) " " + Narrator.text("bounty_done") else "") +
            " +${reward.xp} XP." + (up?.let { " 🏹 ${it.name}!" } ?: "")
    }

    private fun say(ids: List<String>) {
        if (ids.isEmpty()) return
        log = (ids.map(Narrator::text).reversed() + log).take(60)
        Narrator.say(ids)
    }
}
