package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.AFKRun
import com.dungeon.descent.core.AFKSave
import com.dungeon.descent.core.AFKStats
import com.dungeon.descent.core.BattlePass
import com.dungeon.descent.core.CoinShop
import com.dungeon.descent.core.DailyDeals
import com.dungeon.descent.core.GameJson
import com.dungeon.descent.core.SeededDice
import com.dungeon.descent.core.Skill
import com.dungeon.descent.core.Skills
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.random.Random

/**
 * Runs Endless Descent, like iOS's AFKModel. A fight happens every 15
 * seconds. While the app is open a one-second tick fights them as they come;
 * when it isn't, [AFKWorker] wakes every 15 minutes or so and fights the ones
 * that came due, and opening the app catches up the rest, so the run comes
 * out where it would have been. The run is saved after every fight, and the
 * notification ([AFKNotification], a Live Update on Android 16) shows it.
 */
class AFKModel(private val game: GameModel) {
    enum class Phase { setup, running, skills, summary, shop }

    var phase by mutableStateOf(Phase.setup)
    var run by mutableStateOf<AFKRun?>(null); private set
    /** The run changes in place: this tells the screen to look again. */
    var version by mutableIntStateOf(0); private set
    var picked by mutableIntStateOf(0)
    var skillChoices by mutableStateOf<List<Skill>>(emptyList()); private set
    var skillsChosen by mutableStateOf<Set<String>>(emptySet()); private set
    /** What happened while the app wasn't looking, until the next fight. */
    var awayReport by mutableStateOf<String?>(null); private set
    var shopMessage by mutableStateOf(""); private set

    /**
     * True while the app is on screen (MainActivity sets it). Otherwise, in the
     * background worker, big moments alert on the lock screen instead of being spoken.
     */
    var inForeground = false

    private val main = Handler(Looper.getMainLooper())
    private var ticking = false
    private val tick = object : Runnable {
        override fun run() {
            catchUp()
            if (ticking) main.postDelayed(this, 1000)
        }
    }

    init {
        val r = saved()
        if (r != null && r.running) {
            run = r
            phase = Phase.running
        } else {
            AFKNotification.cancel(game.context)
        }
    }

    private fun saved(): AFKRun? = game.store.getItem(SAVE_KEY)?.let {
        runCatching { GameJson.decodeFromString(AFKRun.serializer(), it) }.getOrNull()
    }

    val isRunning get() = run?.running == true
    val save: AFKSave get() = AFKSave.load(game.store)

    private fun persist() {
        val r = run ?: return
        game.store.setItem(SAVE_KEY, GameJson.encodeToString(AFKRun.serializer(), r))
        version++
    }

    // Running

    fun begin(beyond: Boolean = false) {
        val ch = game.characters.getOrNull(picked) ?: run {
            Speech.announce("Select a character first.")
            return
        }
        val inv = game.globalInventory
        val r = AFKRun.start(ch, picked, save, inv.equippedWeapon, inv.equippedArmor, beyond = beyond)
        r.diceState = Random.nextLong().toULong() or 1uL
        // 12.4.2: the Mystery Coin Shop's Endless upgrades and today's Endless deals.
        CoinShop.applyEndless(game.store, r)
        for (line in DailyDeals.applyEndless(game.store, r)) r.addLine(line)
        run = r
        awayReport = null
        phase = Phase.running
        persist()
        game.saveNow()
        Speech.announce(
            if (beyond) "The Spire Beyond. ${ch.name} climbs from floor ${r.floor}. HP: ${r.hp}. Auto-combat every ${r.fightSeconds.toInt()} seconds."
            else "Endless Descent started. ${ch.name}. Floor 1. HP: ${r.hp}. Auto-combat every ${r.fightSeconds.toInt()} seconds."
        )
        AFKNotification.show(game.context, r)
        AFKWorker.schedule(game.context)
        Account.loadRivals(game, save.bestFloor, ch.name)
        startTicking()
    }

    /** Back on the screen with a run going (or the app reopened). */
    fun resume() {
        val r = run ?: return
        if (!r.running) return
        Account.loadRivals(game, save.bestFloor, r.charName)
        if (r.fightsDue(now()) == 0) {
            Speech.announce("${if (r.beyond == true) "The Spire Beyond" else "Endless Descent"}. Floor ${r.floor}. HP ${r.hp} of ${r.maxHp}. ${r.points} points this run.")
        }
        catchUp()
    }

    /** The app is open: fight each fight as it comes. */
    fun startTicking() {
        if (ticking || !isRunning) return
        ticking = true
        main.post(tick)
    }

    fun stopTicking() {
        ticking = false
        main.removeCallbacks(tick)
    }

    /** Settings, Reset Everything: the run is dropped, not finished (nothing is paid out). */
    fun forget() {
        stopTicking()
        AFKNotification.cancel(game.context)
        AFKWorker.cancel(game.context)
        run = null
        phase = Phase.setup
        version++
    }

    /** Seconds until the next fight, for the timer bar. */
    val nextFightIn: Double
        get() = run?.takeIf { it.running }?.let { maxOf(0.0, it.lastFightAt + it.fightSeconds - now()) } ?: 0.0

    /** Fights every fight that's due: one on a normal tick, many after time away. */
    fun catchUp(at: Double = now()) {
        val r = run ?: return
        if (!r.running) return
        val due = r.fightsDue(at)
        if (due <= 0) return
        val floor0 = r.floor
        val before = r.tally
        var rubies = 0
        var diamonds = 0
        val s = save
        val dice = SeededDice(r.diceState ?: (Random.nextLong().toULong() or 1uL))
        val spoken = mutableListOf<String>()
        var alert: String? = null
        var fought = 0
        repeat(minOf(due, 50_000)) {
            if (!r.running) return@repeat
            val step = r.fight(dice, s, r.lastFightAt + r.fightSeconds)
            r.diceState = dice.state
            fought++
            rubies += step.rubies
            diamonds += step.diamonds
            spoken += step.spoken
            step.alert?.let { alert = it }
            s.checkChallenge(r)?.let { c ->
                spoken += c
                if (alert == null) alert = "Daily challenge complete"
            }
        }
        s.save(game.store)
        // 12.4.1: Rubies and milestone-chest diamonds go to the wallet.
        if (rubies > 0) game.wallet.addRubies(rubies)
        if (diamonds > 0) game.wallet.addDiamonds(diamonds)
        persist()
        // Battle Pass: each new floor of the descent.
        repeat(maxOf(0, r.floor - floor0)) { game.pass(BattlePass.Event.EndlessFloor) }
        if (fought == 1) {
            awayReport = null
            if (inForeground) Speech.announce(spoken.joinToString(" "))
        } else {
            val report = r.report(before, fought) + if (r.running) "" else " " + (spoken.lastOrNull() ?: "")
            awayReport = report
            if (inForeground) Speech.announce(report)
        }
        if (r.running) AFKNotification.show(game.context, r, alert = if (inForeground) null else alert)
        else {
            if (!inForeground) AFKNotification.show(game.context, r, alert = alert)
            finish()
        }
    }

    /** 12.4.1: Aggressive, Balanced or Careful, any time in a run. */
    fun setStance(st: AFKRun.Stance) {
        val r = run ?: return
        val msg = r.setStance(st)
        persist()
        Speech.announce(msg)
    }

    fun usePotion(): String {
        val r = run ?: return "No run going."
        val msg = r.usePotion()
        persist()
        if (r.running) AFKNotification.show(game.context, r)
        Speech.announce(msg)
        return msg
    }

    /** The End Run button. */
    fun endRun() {
        val r = run
        if (r == null || !r.running) { phase = Phase.setup; return }
        r.running = false
        persist()
        finish()
    }

    /** Points, best floor, the character's level, then skills or the summary. */
    private fun finish() {
        stopTicking()
        AFKWorker.cancel(game.context)
        val r = run ?: return
        val s = save
        s.finish(r)
        s.save(game.store)
        if (r.beyond == true) AFKRun.saveBeyondBest(r.floor, game.store)
        else game.postFloorLegend("endless", s.bestFloor, 25)
        val a = game.achievements
        if (r.beyond != true) a.setMax("afkBestFloor", r.floor.toDouble())
        a.setMax("afkTotalPoints", s.totalPoints.toDouble())
        a.setMax("afkMaxLevel", r.level.toDouble())
        if (r.level >= 10 && r.floor >= 50) a.setMax("afkLevel10Floor50", 1.0)
        a.check()
        savePersistentLevel(r)
        // One stat point for every level gained, spent on the summary.
        if (game.characters.getOrNull(r.charIndex)?.name == r.charName) {
            game.updateCharacter(r.charIndex) { AFKStats.earn(r.levelsGainedThisRun, it) }
        }
        game.store.removeItem(SAVE_KEY)
        game.saveNow()
        AFKNotification.ended(game.context, r)

        val learned = r.skills.toSet()
        val available = Skills.all(r.cls).filter { it.effect !in learned }
        if (r.levelsGainedThisRun > 0 && available.isNotEmpty()) {
            skillChoices = available.shuffled().take(6)
            skillsChosen = emptySet()
            phase = Phase.skills
            val n = r.levelsGainedThisRun
            Speech.announce("Level up skill selection. You gained $n level${if (n > 1) "s" else ""}. Choose $n skill${if (n > 1) "s" else ""} for your character.")
        } else showSummary()
    }

    /** The level carries into every mode, never lowered. */
    private fun savePersistentLevel(r: AFKRun) {
        if (game.characters.getOrNull(r.charIndex)?.name != r.charName) return
        game.updateCharacter(r.charIndex) { ch ->
            ch.persistLevel = maxOf(ch.persistLevel ?: 1, r.level)
            ch.extra["persistXp"] = JsonPrimitive(r.xp)
            ch.extra["persistSkills"] = JsonArray(r.skills.map { JsonPrimitive(it) })
            ch.extra["persistMaxHp"] = JsonPrimitive(r.maxHp)
            ch.extra["persistAtk"] = JsonPrimitive(r.atk - 20)
        }
    }

    // Stat points (12.0.1)

    /** The character the stat points belong to: the run's, or the one picked. */
    val statsIndex: Int? get() = (run?.charIndex ?: picked).takeIf { it in game.characters.indices }

    val trained: AFKStats.Trained
        get() = statsIndex?.let { AFKStats.trained(game.characters[it]) } ?: AFKStats.Trained()

    fun train(s: AFKStats.Stat) {
        val i = statsIndex ?: return
        var ok = false
        game.updateCharacter(i) { ok = AFKStats.spend(s, it) }
        if (!ok) { Speech.announce("No stat points left."); return }
        version++
        val t = trained
        Speech.announce("${s.spoken} for every Endless run. ${t.points} point${if (t.points == 1) "" else "s"} left.")
    }

    val skillsToChoose: Int get() = minOf(run?.levelsGainedThisRun ?: 0, skillChoices.size)

    fun pickSkill(s: Skill) {
        val r = run ?: return
        if (s.effect in skillsChosen || skillsChosen.size >= skillsToChoose) return
        skillsChosen = skillsChosen + s.effect
        if (s.effect !in r.skills) r.skills = r.skills + s.effect
        savePersistentLevel(r)
        Speech.announce("${s.name} selected.")
        if (skillsChosen.size >= skillsToChoose) main.postDelayed({ showSummary() }, 800)
    }

    private fun showSummary() {
        val r = run ?: run { phase = Phase.setup; return }
        phase = Phase.summary
        val pts = trained.points
        Speech.announce("Run ended. Floor ${r.floor} reached. Level ${r.level}. ${r.levelsGainedThisRun} levels gained. ${r.points} descent points earned. Your progress is saved and carries into all game modes." +
            if (pts > 0) " You have $pts stat point${if (pts == 1) "" else "s"} to spend below." else "", 0.6)
    }

    // Shop

    fun openShop() {
        phase = Phase.shop
        shopMessage = ""
        Speech.announce("Descent Shop. ${save.totalPoints} descent points. ${AFKRun.shop.size} items available.", 0.6)
    }

    fun buy(item: AFKRun.ShopItem, count: Int = 1) {
        val s = save
        val (msg, n) = s.buy(item, count, game.store)
        if (n > 0) {
            s.save(game.store)
            if (item.id == "afk-mystery-coins") game.addMysteryCoins(2 * n)
        }
        shopMessage = msg
        version++
        Speech.announce(msg)
    }

    fun buyDeal(deal: DailyDeals.Deal) {
        val (msg, _) = DailyDeals.buy(deal, DailyDeals.Shop.endless, game.store, game.wallet)
        shopMessage = msg
        version++
        Speech.announce(msg)
    }

    companion object {
        const val SAVE_KEY = "swift_afk_run"
        fun now() = System.currentTimeMillis() / 1000.0
    }
}
