package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.Guns
import com.dungeon.descent.core.Legacy
import com.dungeon.descent.core.Mine
import com.dungeon.descent.core.MineFoe
import com.dungeon.descent.core.MineRun
import com.dungeon.descent.core.Mountainbreaker
import com.dungeon.descent.core.Prestige
import com.dungeon.descent.core.Progression
import com.dungeon.descent.core.Run
import com.dungeon.descent.core.SystemDice

/** The Mine's trip (MineView.swift's MineModel): digging with its 1.5-second swing, fights, and the haul. */
class MineModel(val game: GameModel) {
    enum class Stage { choose, mining, summary }

    var stage by mutableStateOf(Stage.choose)
    var run by mutableStateOf<MineRun?>(null); private set
    var log by mutableStateOf(listOf<String>()); private set
    var fightLog by mutableStateOf(listOf<String>()); private set
    var digging by mutableStateOf(false); private set
    var haul by mutableStateOf<Mine.Haul?>(null); private set
    var choosingSkill by mutableStateOf(false)
    /** Bumped after every change to the trip, which is changed in place. */
    var version by mutableIntStateOf(0); private set

    private val dice = SystemDice()
    private val main = Handler(Looper.getMainLooper())

    private fun add(line: String) { log = (log + line).takeLast(120) }

    fun start(index: Int) {
        val ch = game.characters.getOrNull(index) ?: return
        // 12.1: your real gear, level points and prestige come along.
        val r = Run(ch, game.wallet.gold)
        game.globalInventory.loadInto(r)
        Legacy.start(r, ch)
        if (r.level > 1) Progression.restore(r, Progression.savedSpend(ch))
        Prestige.start(r, ch)
        run = Mine.start(ch, r)
        log = emptyList(); fightLog = emptyList(); haul = null
        stage = Stage.mining
        add("⛏ ${ch.name} enters the mine at depth 1.")
        Speech.announce("${ch.name} enters the mine. Mine for resources, descend for better loot, surface to collect. Watch your hands — you can only carry 15 items.")
    }

    fun dig() {
        val m = run ?: return
        if (digging) return
        if (m.inCombat) { Speech.announce("Finish the fight first!"); return }
        if (m.handsFull) {
            add("🎒 Hands full! You cannot carry more.")
            Speech.announce("Your hands are full. Surface${if (m.hasChest) " or use the chest" else ""}.")
            return
        }
        digging = true
        Sfx.play(R.raw.sfx_footstep)
        main.postDelayed({
            digging = false
            val cur = run ?: return@postDelayed
            when (val out = Mine.dig(cur, dice)) {
                Mine.Dig.HandsFull -> Speech.announce("Your hands are full.")
                is Mine.Dig.Empty -> { add("🪨 ${out.line}"); Speech.announce(out.line) }
                is Mine.Dig.Found -> {
                    out.items.forEach { add("${it.icon} Found: ${it.name}!") }
                    Sfx.play(R.raw.sfx_unlock)
                    Speech.announce(out.items.joinToString(" ") { "Found ${it.name}!" } + if (cur.handsFull) " Your hands are full." else "")
                }
                is Mine.Dig.Enemy -> enemyAppears(out.foe)
            }
            version++
        }, DIG_MS)
    }

    private fun enemyAppears(e: MineFoe) {
        fightLog = listOfNotNull(e.special?.let { "👁 $it" })
        add("⚠️ A ${e.name} blocks your path!")
        Sfx.play(R.raw.monster_growl)
        Speech.announce("Enemy encountered in the mine! ${e.name}. HP: ${e.hp}. " + (e.special?.let { "$it " } ?: "") + "Attack or flee.")
    }

    fun descend() {
        val m = run ?: return
        if (m.inCombat || digging) { Speech.announce("Finish the fight first!"); return }
        val boss = Mine.descend(m)
        game.achievements.setMax("mineMaxDepth", m.depth.toDouble())
        game.achievements.check()
        Sfx.play(R.raw.sfx_stairs)
        version++
        if (boss != null) {
            fightLog = listOfNotNull("💀 ${boss.name.uppercase()} blocks your path!", boss.lore?.let { "📖 \"$it\"" })
            add("⚠️ Something stirs in the darkness below. A presence. Old. Heavy. Wrong.")
            Speech.announce("You feel something wrong at depth ${m.depth}. Milestone boss! ${boss.name}. HP: ${boss.hp}. ${boss.lore ?: ""}")
            return
        }
        add("⬇ Descending to depth ${m.depth}...")
        Speech.announce("Descending to depth ${m.depth}. Enemies are stronger. Loot is rarer and better. HP ${m.hp} of ${m.maxHp}.")
    }

    fun stash() {
        val m = run ?: return
        if (!m.hasChest) return
        val n = Mine.stash(m)
        add("📦 Stored $n item${if (n == 1) "" else "s"} in the chest. Hands free!")
        version++
        Speech.announce("Stored $n items in the mine chest. Your hands are free.")
    }

    fun act(a: Mine.Action) {
        val m = run ?: return
        if (!m.inCombat) return
        resolve(Mine.act(m, a, dice), heavy = a == Mine.Action.heavy)
    }

    fun skill(effect: String) {
        choosingSkill = false
        val m = run ?: return
        if (!m.inCombat) return
        resolve(Mine.useSkill(m, effect, dice), heavy = true)
    }

    /** The gun: charge it, then fire. */
    fun shoot() {
        val m = run ?: return
        if (!m.inCombat) return
        val g = Guns.equipped(game.store) ?: run { Speech.announce("No gun equipped. Craft one at Home or buy one from the Blacksmith."); return }
        when (val s = GunBelt.pull(g)) {
            com.dungeon.descent.core.GunState.Step.Charged -> Speech.announce("${g.name} charged. Ready to fire.")
            is com.dungeon.descent.core.GunState.Step.Reloading -> Speech.announce("Gun reloading. ${s.seconds} seconds remaining.")
            com.dungeon.descent.core.GunState.Step.Fire -> {
                val t = Mine.shoot(m, g, dice)
                if (t.enemyDied) GunBelt.killed()
                resolve(t, heavy = false)
            }
        }
        version++
    }

    private fun resolve(t: Mine.Turn, heavy: Boolean) {
        fightLog = (fightLog + t.log).takeLast(30)
        version++
        if (!t.acted) { Speech.announce(t.log.joinToString(" ")); return }
        Sfx.play(if (heavy) R.raw.sfx_heavy_hit else R.raw.sfx_attack)
        if (t.fled) { t.log.forEach(::add); Speech.announce(t.log.joinToString(" ")); return }
        val e = t.defeated
        if (t.enemyDied && e != null) {
            game.wallet.addGold(t.gold)
            game.recordBestiaryKill(e.name)
            add("💀 You defeated ${e.name}. +${t.gold} gold.")
            t.loot.forEach { add("${it.icon} ${it.name}") }
            Speech.announce(t.log.joinToString(" "))
            return
        }
        if (t.playerDied) {
            Speech.announce(t.log.joinToString(" ") + " Surfacing with chest items only.")
            surface(defeated = true)
            return
        }
        Speech.announce(t.log.joinToString(" "))
    }

    /** mineSurface: everything in hand and chest comes home with you. */
    fun surface(defeated: Boolean = false) {
        val m = run ?: return
        if (m.inCombat && !defeated) { Speech.announce("Finish the fight first!"); return }
        val h = Mine.surface(m, defeated)
        if (h.gold > 0) game.wallet.addGold(h.gold)
        if (h.diamonds > 0) game.wallet.addDiamonds(h.diamonds)
        if (h.rubies > 0) game.wallet.addRubies(h.rubies)
        if (h.coins > 0) game.addMysteryCoins(h.coins)
        h.potions.forEach { game.globalInventory.add(it) }
        Mine.storeParts(h, game.store)
        Mountainbreaker.addShards(h.heartstones, game.store)
        game.achievements.setMax("mineMaxDepth", m.depth.toDouble())
        game.achievements.check()
        haul = h
        run = null
        stage = Stage.summary
        var said = (if (defeated) "Defeated in the mine. " else "Surfaced from the mine. ") + "Depth reached: ${h.depth}. "
        if (h.gold > 0) said += "${h.gold} gold. "
        if (h.diamonds > 0) said += "${h.diamonds} diamonds. "
        if (h.rubies > 0) said += "${h.rubies} Rub${if (h.rubies == 1) "y" else "ies"}. "
        if (h.coins > 0) said += "${h.coins} Mystery Coins. "
        if (h.potions.isNotEmpty()) said += "${h.potions.size} potions saved to your items. "
        for ((p, n) in h.parts.toSortedMap()) said += "${Mine.partNames[p] ?: p}: $n. "
        if (h.herbs > 0) said += "${h.herbs} alchemy herbs. "
        if (h.heartstones > 0) said += "${h.heartstones} Heartstone Shard${if (h.heartstones == 1) "" else "s"}. You have ${Mountainbreaker.shards(game.store)} of ${Mountainbreaker.shardsNeeded} for the Mountainbreaker. "
        if (h.isEmpty) said += "Nothing found this run."
        Speech.announce(said)
    }

    /** Leaving without surfacing loses what you carry, and the chest too. */
    val leaveLoses get() = (run?.hand?.size ?: 0) + (run?.chest?.size ?: 0)

    fun abandon() { run = null; stage = Stage.choose }

    companion object { const val DIG_MS = 1500L }
}
