package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.BattlePass
import com.dungeon.descent.core.Guns
import com.dungeon.descent.core.GunState
import com.dungeon.descent.core.PlayerCharacter
import com.dungeon.descent.core.Spire
import com.dungeon.descent.core.SpireRun
import com.dungeon.descent.core.SystemDice
import com.dungeon.descent.core.asNumber
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.time.LocalDate

/** The Spire's climb (SpireModel.swift): the run, its log and Auto Mode's 4-second step. */
class SpireModel(val game: GameModel) {
    enum class Stage { setup, climbing, dead, won }

    var stage by mutableStateOf(Stage.setup); private set
    var run by mutableStateOf<SpireRun?>(null); private set
    var log by mutableStateOf(listOf<String>()); private set
    var autoMode by mutableStateOf(false); private set
    var characterIndex by mutableIntStateOf(0)
    var message by mutableStateOf(""); private set
    var deathLine by mutableStateOf(""); private set
    /** Bumped after every change to the run, which is changed in place. */
    var version by mutableIntStateOf(0); private set

    private val dice = SystemDice()
    private val main = Handler(Looper.getMainLooper())
    private val autoStep = Runnable { tick() }

    val character: PlayerCharacter? get() = game.characters.getOrNull(characterIndex)
    val characterLevel get() = character?.persistLevel ?: 1

    fun toggleAuto() {
        if (!autoMode && characterLevel < 5) {
            message = "Auto Mode unlocks at Level 5. Current level: $characterLevel."
            Speech.announce("Auto Mode requires a Level 5 character. Your character is Level $characterLevel. Keep descending and running Endless Descent to level up, then return to unlock Auto Mode.")
            return
        }
        autoMode = !autoMode
        message = ""
        if (autoMode && game.store.getItem("dd_spire_auto_seen") == null) {
            game.store.setItem("dd_spire_auto_seen", "1")
            Speech.announce("Auto Mode enabled. The Spire will advance automatically every 4 seconds. You can still open the Blacksmith or return to the menu at any time.")
        } else Speech.announce("Auto Mode ${if (autoMode) "enabled." else "disabled."}")
        if (stage == Stage.climbing) { if (autoMode) scheduleAuto() else stopTimer() }
    }

    fun start() {
        val ch = character ?: run { message = "Select a character first."; Speech.announce(message); return }
        val r = Spire.start(ch, game.store, game.wallet)
        log = emptyList()
        val lines = Spire.enter(r, game.store, game.wallet, dice)
        run = r
        stage = Stage.climbing
        add(lines)
        Speech.announce("Entering The Spire. ${ch.name}. Floor ${r.floor}. HP: ${r.hp}. " +
            (if (autoMode) "Auto Mode active." else "Manual Mode. Defeat the enemy then press Next Floor.") + " " + lines.joinToString(" "))
        afterStep()
    }

    private fun add(lines: List<String>) {
        log = (lines.reversed() + log).take(200)
        version++
    }

    private fun takeControl() {
        if (!autoMode) return
        autoMode = false
        stopTimer()
        add(listOf("Auto Mode paused — you took manual control."))
    }

    /** Taking a turn by hand pauses Auto Mode. */
    fun act(a: Spire.Action) { takeControl(); step(a, spoken = true) }

    /** The gun: charge it, then a shot takes your turn's attack. */
    fun shoot() {
        val g = Guns.equipped(game.store) ?: return
        takeControl()
        when (val s = GunBelt.pull(g)) {
            GunState.Step.Charged -> Speech.announce("${g.name} charged. Ready to fire.")
            is GunState.Step.Reloading -> Speech.announce("Gun reloading. ${s.seconds} seconds remaining.")
            GunState.Step.Fire -> {
                step(Spire.Action.attack, spoken = true, gun = Spire.Shot(g.name, Guns.damage(g, 0, dice)))
                if (run?.cleared == true) GunBelt.killed()
            }
        }
        version++
    }

    private fun step(a: Spire.Action, spoken: Boolean, gun: Spire.Shot? = null) {
        val r = run ?: return
        val lines = Spire.turn(r, a, game.store, game.wallet, dice, gun)
        add(lines)
        val tail = if (spoken && r.cleared) " Press Next Floor to continue." else ""
        Speech.announce(lines.joinToString(" ") + tail, latest = autoMode)
        Sfx.play(if (a == Spire.Action.heavy) R.raw.sfx_heavy_hit else R.raw.sfx_attack)
        afterStep()
    }

    fun potion() {
        val r = run ?: return
        val msg = Spire.potion(r)
        add(listOf(msg))
        Speech.announce(msg)
    }

    fun next() {
        val r = run ?: return
        if (!r.cleared) return
        val floor0 = r.floor
        val lines = Spire.next(r, game.store, game.wallet, dice)
        repeat(maxOf(0, r.floor - floor0)) { game.pass(BattlePass.Event.SpireFloor) }
        add(lines)
        Sfx.play(R.raw.sfx_stairs)
        Speech.announce(lines.joinToString(" "), latest = autoMode)
        afterStep()
    }

    /** Records progress, then death, victory, or Auto Mode's next step. */
    private fun afterStep() {
        val r = run ?: return
        saveLevel(r)
        game.achievements.setGlobalMax("spireBestFloor", Spire.bestFloor(game.store).toDouble())
        game.postFloorLegend("spire", Spire.bestFloor(game.store), 10)
        if (r.won) {
            stopTimer()
            stage = Stage.won
            game.achievements.trackGlobal("timeEaterDefeated")
            game.achievements.award("ach-time-eater")
            // #hall-of-legends: the server posts it once per player, ever.
            if (game.store.getItem("dd_legend_timeeater") == null) {
                game.store.setItem("dd_legend_timeeater", "1")
                game.postLegend("timeeater", mapOf("cls" to r.cls))
            }
            Sfx.play(R.raw.sfx_unlock)
            Speech.announce("THE TIME EATER IS DEFEATED. You have climbed all 1800 floors of The Spire. 1000 gold awarded. 25 Mystery Coins awarded. 25 percent Blacksmith discount active for 2 hours. You have conquered The Spire. This has never been done before.")
            return
        }
        if (r.dead) { stopTimer(); died(r); return }
        game.achievements.check()
        if (autoMode) scheduleAuto()
    }

    /** Spire levels count everywhere: never lowers the level; XP is saved as it changes. */
    private fun saveLevel(r: SpireRun) {
        val ch = character ?: return
        if (ch.name != r.charName) return
        val xp = ch.extra["persistXp"].asNumber()?.toInt() ?: 0
        val level = ch.persistLevel ?: 1
        if (!(r.level > level || (r.level == level && r.xp != xp))) return
        game.updateCharacter(characterIndex) { c ->
            c.persistLevel = maxOf(c.persistLevel ?: 1, r.level)
            c.extra["persistXp"] = JsonPrimitive(r.xp.toDouble())
        }
    }

    private fun died(r: SpireRun) {
        stage = Stage.dead
        deathLine = Spire.deathLines.random()
        val d = LocalDate.now()
        character?.let { ch ->
            com.dungeon.descent.core.CharacterRoster(game.store).addToGraveyard(buildJsonObject {
                put("name", JsonPrimitive(ch.name)); put("cls", JsonPrimitive(ch.cls)); put("race", JsonPrimitive(ch.race))
                put("level", JsonPrimitive((ch.persistLevel ?: 1).toDouble())); put("dungeon", JsonPrimitive("The Spire"))
                put("difficulty", JsonPrimitive("Spire")); put("killedBy", JsonPrimitive("The Spire, Floor ${r.floor}"))
                put("topFloor", JsonPrimitive(r.floor.toDouble())); put("date", JsonPrimitive("${d.monthValue}/${d.dayOfMonth}/${d.year}"))
            })
            game.postDeath(Cloud.DeathNotice(ch.name, ch.cls, "The Spire", "The Spire at Floor ${r.floor}", r.floor, 0, r.gold))
        }
        Speech.announce("You have fallen on floor ${r.floor}. Your progress is saved. You can ascend again from floor ${Spire.bestFloor(game.store)}.")
    }

    fun ascend() {
        val msg = Spire.ascend(game.store)
        Sfx.play(R.raw.sfx_unlock)
        Speech.announce(msg)
        start()
    }

    fun leave() {
        stopTimer()
        run = null
        stage = Stage.setup
        Speech.announce("Progress saved. You can return to The Spire anytime from the main menu.")
    }

    // Auto Mode

    private fun scheduleAuto() {
        stopTimer()
        main.postDelayed(autoStep, AUTO_MS)
    }

    private fun tick() {
        val r = run ?: return
        if (!autoMode || stage != Stage.climbing || paused) return
        if (r.cleared) next() else step(Spire.Action.attack, spoken = false)
    }

    fun stopTimer() = main.removeCallbacks(autoStep)

    /** The Blacksmith is open over the climb: Auto Mode waits. */
    var paused = false
        private set

    fun openBlacksmith() { stopTimer(); paused = true }

    fun closeBlacksmith() {
        paused = false
        val r = run
        val ch = character
        if (r != null && ch != null) Spire.refreshGear(r, ch, game.store, game.wallet)
        version++
        if (autoMode) scheduleAuto()
        Speech.announce("Back in The Spire.")
    }

    companion object { const val AUTO_MS = 4000L }
}
