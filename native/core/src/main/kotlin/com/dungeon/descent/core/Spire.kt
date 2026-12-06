package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.math.ln

/** THE SPIRE: 1800 floors with The Time Eater at the top. Your best floor is saved ("dd_spire"), and every climb starts there. */
@Serializable
data class SpireRun(
    var floor: Int,
    var hp: Int,
    var maxHp: Int,
    var atk: Int,
    var def: Int,
    var potions: Int,
    var gold: Int,
    var charName: String,
    var cls: String,
    var enemy: Foe? = null,
    /** 12.0.2: the character's level and XP, raised by Spire kills and saved to the character. */
    var level: Int = 1,
    var xp: Int = 0,
    /** The floor's fight is over (or it's a rest floor): Next Floor is up. */
    var cleared: Boolean = false,
    var won: Boolean = false,
    var dead: Boolean = false,
    /** 12.4.1: the climb's Ascension (null for the first climb). */
    var ascension: Int? = null,
    /** The Time Eater, Unbound's turn count (it rewinds every fourth). */
    internal var bossTurns: Int? = null,
) {
    @Serializable
    data class Foe(
        var name: String, var icon: String, var hp: Int, var maxHp: Int,
        @Serializable(with = IntRangeSerializer::class) var atk: IntRange, var isBoss: Boolean,
    )
}

object Spire {
    const val top = 1800
    const val unbound = "The Time Eater, Unbound"

    internal data class T(val name: String, val icon: String, val hp: Int, val atk: IntRange)
    internal data class Boss(val name: String, val icon: String, val hp: Int, val atk: IntRange, val floor: Int, val msg: String)

    /** SPIRE_ENEMIES */
    internal val tiers: List<List<T>> = listOf(
        listOf(T("Spire Rat", "🐀", 30, 4..8), T("Crumbling Golem", "🪨", 45, 5..10), T("Hollow Shade", "👤", 35, 6..11),
            T("Spire Bat", "🦇", 25, 5..9), T("Echo Crawler", "🔊", 28, 5..9), T("Spire Ember", "🔥", 30, 5..9),
            T("Cracked Husk", "💀", 40, 3..6), T("Spire Wisp", "🔵", 20, 4..8)),
        listOf(T("Stone Sentinel", "🗿", 70, 10..16), T("Ash Wraith", "💨", 60, 12..18), T("Spire Knight", "⚔️", 80, 11..17),
            T("Void Tendril", "🌑", 65, 13..19), T("Mirror Stalker", "🪞", 55, 11..17), T("Spire Soul Eater", "😈", 58, 10..16),
            T("Spire Phantom", "🌫️", 50, 11..18), T("Tower Stalker", "👁️", 52, 10..16), T("Spire Drainer", "⬛", 55, 9..14)),
        listOf(T("Crimson Warden", "🔴", 120, 16..24), T("Time Phantom", "⏳", 110, 18..26), T("Spire Colossus", "🏛️", 140, 15..22),
            T("Rift Stalker", "🌀", 100, 20..28), T("Spire Champion", "⚔️", 115, 17..25), T("The Ascending", "🧗", 105, 16..24),
            T("Spire Brute", "👹", 130, 20..30), T("Fracture Shade", "🌑", 108, 16..23)),
        listOf(T("Eternal Husk", "💀", 200, 22..32), T("Voidborn", "🌌", 180, 25..35), T("Spire Titan", "🗼", 220, 20..30),
            T("Consumed Soul", "😶", 190, 24..34)),
        listOf(T("Time Devourer", "⌛", 300, 30..42), T("The Forgotten", "🫥", 280, 32..44), T("Apex Construct", "🤖", 320, 28..40),
            T("Void Ancient", "🔮", 290, 34..46)),
    )

    /** SPIRE_BOSSES */
    internal val bosses = listOf(
        Boss("The Gate Warden", "🚪", 150, 12..18, 10, "The first door will not open itself."),
        Boss("The Ashen Judge", "⚖️", 280, 18..26, 50, "It has judged every climber before you."),
        Boss("The Iron Sovereign", "👑", 450, 24..34, 100, "A king of stone and silence."),
        Boss("The Rift Weaver", "🌀", 650, 28..38, 200, "It unravels those who come too close."),
        Boss("The Eternal Siege", "⚔️", 900, 32..44, 300, "It has been fighting something for centuries."),
        Boss("The Void Throne", "🌑", 1200, 36..50, 500, "Something sits on it. You cannot quite see what."),
        Boss("The Consumed", "😶", 1600, 40..55, 750, "It used to be someone who climbed like you."),
        Boss("The Last Barrier", "🔒", 2000, 44..60, 1000, "Beyond this, only the top remains."),
        Boss("The Time Eater", "⏳", 3000, 50..70, 1800, "It has been waiting at the top since before the Spire existed."),
    )

    /** SPIRE_MILESTONES */
    internal val milestones: Map<Int, Pair<Int, String>> = mapOf(
        100 to (50 to "Floor 100 reached. The Spire acknowledges your persistence. +50 gold."),
        200 to (80 to "Floor 200. The air grows thinner. Something watches from above. +80 gold."),
        300 to (100 to "Floor 300. Halfway to the silence. +100 gold."),
        500 to (150 to "Floor 500. The Spire shudders. +150 gold."),
        750 to (200 to "Floor 750. You should not be here. +200 gold."),
        1000 to (300 to "Floor 1000. The summit is visible now. +300 gold."),
        1500 to (400 to "Floor 1500. The Time Eater stirs. +400 gold."),
    )

    internal val lore = listOf(
        "The Time Eater has no name it gave itself. The name came from the first climber who reached floor 900 and came back down. No one knows what they saw.",
        "The Spire predates every map of this region. Cartographers draw around it. They do not draw it.",
        "Every 100 years, someone reaches the top. The records stop there. The person does not come back to continue them.",
        "The enemies in the upper floors are not native to the Spire. They wandered in from somewhere else and could not find the way out.",
        "The Time Eater does not sleep. It does not need to. It has been waiting so long that waiting has become the same as existing.",
    )

    val deathLines = listOf(
        "The Spire remembers everyone who fell. It does not mourn them.",
        "You will try again. The Spire has always known this.",
        "The floor you reached is saved. The Spire will be waiting.",
        "Something higher up noticed you before you stopped moving.",
    )

    // Saved progress ("dd_spire": bestFloor, rewardedFloor, ascension, bestAscension, timebreaker, beyondUnlocked)

    private fun data(store: GameStore): Map<String, JsonElement> = CoinShop.readObject(store, "dd_spire")

    internal fun value(key: String, store: GameStore): Int = data(store)[key].asNumber()?.toInt() ?: 0

    internal fun setValue(key: String, n: Int, store: GameStore) =
        store.setItem("dd_spire", JsonObject(data(store) + (key to numJson(n.toDouble()))).toString())

    fun bestFloor(store: GameStore): Int = data(store)["bestFloor"].asNumber()?.let { maxOf(1, it.toInt()) } ?: 1

    fun saveBest(floor: Int, store: GameStore) = setValue("bestFloor", maxOf(bestFloor(store), floor), store)

    /** The highest floor whose drops were paid, so leaving and climbing back onto a rest floor can't farm them. */
    internal fun rewarded(store: GameStore) = value("rewardedFloor", store)
    internal fun setRewarded(floor: Int, store: GameStore) = setValue("rewardedFloor", floor, store)

    // Starting

    internal fun num(ch: PlayerCharacter, k: String): Int = ch.extra[k].asNumber()?.toInt() ?: 0

    /** startSpire: stats from the character's class and level and the saved gear. */
    fun start(ch: PlayerCharacter, store: GameStore, wallet: Wallet): SpireRun {
        val floor = bestFloor(store)
        val level = ch.persistLevel ?: 1
        val maxHp = GameData.classInfo(ch.cls).maxHp + (level - 1) * 25 + 150 + floor / 10 * 5
        val stash = GlobalInventory(store)
        val wpn = stash.equippedWeapon?.weaponAttack?.let { (it.first + it.last) / 2 } ?: 0
        val arm = stash.equippedArmor?.armorDefense ?: 0
        val r = SpireRun(floor, maxHp, maxHp, 20 + num(ch, "atkBonus") + (level - 1) * 2 + wpn, num(ch, "defBonus") + arm,
            3 + floor / 100, wallet.gold, ch.name, ch.cls)
        r.level = maxOf(1, level)
        r.xp = maxOf(0, num(ch, "persistXp"))
        val asc = ascension(store)
        r.ascension = if (asc > 0) asc else null
        return r
    }

    /** After the Blacksmith: gear bought or upgraded there counts right away. */
    fun refreshGear(run: SpireRun, ch: PlayerCharacter, store: GameStore, wallet: Wallet) {
        val fresh = start(ch, store, wallet)
        run.atk = fresh.atk
        run.def = fresh.def
        run.gold = wallet.gold
    }

    // Floors

    fun boss(floor: Int) = bosses.any { it.floor == floor }

    /** A rest floor: every 10th floor that isn't a boss floor. */
    fun isRest(floor: Int) = floor % 10 == 0 && !boss(floor)

    /** spireSpawnEnemy / spireRestFloor. Returns the lines to log and read. */
    fun enter(run: SpireRun, store: GameStore, wallet: Wallet, dice: Dice): List<String> {
        run.cleared = false
        if (isRest(run.floor)) return rest(run, store, wallet, dice)
        // Each Ascension: 25% stronger (12.4.1).
        val m = (1 + ln(1 + (run.floor - 1) * 0.05)) * ascensionMult(run)
        fun scaled(r: IntRange): IntRange { val lo = jsRound(r.first * m); val hi = jsRound(r.last * m); return lo..maxOf(lo, hi) }
        if (run.floor == top && (run.ascension ?: 0) > 0) {
            // The Time Eater's revenge.
            run.bossTurns = 0
            val hp = jsRound(3000 * m * (1.5 + 0.5 * (run.ascension ?: 1)))
            run.enemy = SpireRun.Foe(unbound, "⌛", hp, hp, scaled(55..78), true)
            return listOf("⚡ THE SUMMIT — ⌛ $unbound", "It remembers you. It has been rewinding this moment since you left.",
                "Boss HP: $hp | Your HP: ${run.hp}/${run.maxHp}")
        }
        bosses.firstOrNull { it.floor == run.floor }?.let { b ->
            val hp = jsRound(b.hp * m)
            run.enemy = SpireRun.Foe(b.name, b.icon, hp, hp, scaled(b.atk), true)
            return listOf("⚡ BOSS FLOOR — ${b.icon} ${b.name}", b.msg, "Boss HP: $hp | Your HP: ${run.hp}/${run.maxHp}")
        }
        val pool = when {
            run.floor <= 50 -> tiers[0]; run.floor <= 200 -> tiers[1]; run.floor <= 500 -> tiers[2]
            run.floor <= 1000 -> tiers[3]; else -> tiers[4]
        }
        val t = pool[dice.roll(0..pool.size - 1)]
        val hp = jsRound(t.hp * m)
        run.enemy = SpireRun.Foe(t.name, t.icon, hp, hp, scaled(t.atk), false)
        return listOf("Floor ${run.floor} — ${t.icon} ${t.name} appears.", "Enemy HP: $hp | Your HP: ${run.hp}/${run.maxHp}")
    }

    internal fun rest(run: SpireRun, store: GameStore, wallet: Wallet, dice: Dice): List<String> {
        run.enemy = null
        val pct = minOf(0.60, 0.40 + run.floor.toDouble() / top * 0.20)
        val heal = jsRound(run.maxHp * pct)
        run.hp = minOf(run.maxHp, run.hp + heal)
        run.potions = minOf(run.potions + 1, 10)
        val g = jsRound((20 + run.floor) * goldMult(run))
        run.gold += g
        wallet.addGold(g)
        val lines = mutableListOf("🕯 REST FLOOR ${run.floor}", "You find a moment of stillness in the Spire.",
            "❤ Restored $heal HP. HP: ${run.hp}/${run.maxHp}.", "💰 +$g gold found.", "📖 " + lore[(run.floor / 50) % lore.size])
        lines += floorRewards(run, store, wallet, dice)
        run.cleared = true
        saveBest(run.floor, store)
        return lines
    }

    /** Every 10th floor (boss or rest): its milestone gold, and a chance of diamonds and Mystery Coins. */
    internal fun floorRewards(run: SpireRun, store: GameStore, wallet: Wallet, dice: Dice): List<String> {
        if (run.floor % 10 != 0 || run.floor <= rewarded(store)) return emptyList()
        setRewarded(run.floor, store)
        val lines = mutableListOf<String>()
        milestones[run.floor]?.let { (gold, msg) ->
            run.gold += gold
            wallet.addGold(gold)
            lines += "🏆 MILESTONE: $msg"
        }
        val depth = run.floor / 100
        if (dice.chance(0.20 + depth * 0.03)) {
            val n = maxOf(1, depth / 2 + 1)
            wallet.addDiamonds(n)
            lines += "💎 Floor ${run.floor} drop: $n diamond${if (n > 1) "s" else ""}!"
        }
        if (dice.chance(0.25 + depth * 0.02)) {
            val n = if (dice.chance(0.3)) 2 else 1
            addCoins(n, store)
            lines += "🪙 Floor ${run.floor} drop: $n mystery coin${if (n > 1) "s" else ""}!"
        }
        return lines
    }

    fun addCoins(n: Int, store: GameStore) {
        val total = CoinShop.coins(store) + n
        store.setItem("dd_mystery_coins", total.toString())
        RaidSave.syncCoins(store, total)
    }

    enum class Action { attack, heavy, defend }

    /** A gun shot taking the turn's attack. */
    data class Shot(val name: String, val damage: Int)

    /** spireDoPlayerTurn: your hit, the enemy's answer, and the auto-potion at 40% HP. */
    fun turn(run: SpireRun, action: Action, store: GameStore, wallet: Wallet, dice: Dice, gun: Shot? = null): List<String> {
        val e = run.enemy?.copy() ?: return emptyList()
        if (run.cleared || run.dead) return emptyList()
        val lines = mutableListOf<String>()
        var dmg = maxOf(1, dice.roll((run.atk - 2)..(run.atk + 8)))
        when (action) {
            Action.heavy -> if (dice.chance(0.30)) { lines += "Heavy strike misses!"; dmg = 0 } else dmg = jsRound(dmg * 1.7)
            Action.defend -> dmg = jsRound(dmg * 0.4)
            Action.attack -> {}
        }
        // spireGunAction: a shot takes the turn's attack.
        if (gun != null) dmg = gun.damage
        if (dmg > 0) {
            e.hp = maxOf(0, e.hp - dmg)
            lines += gun?.let { "🔫 ${it.name} fires! $dmg damage!" } ?: when (action) {
                Action.heavy -> "Heavy strike — $dmg damage!"
                Action.defend -> "Defend and counter — $dmg."
                Action.attack -> "Attack — $dmg damage!"
            }
        }
        run.enemy = e
        if (e.hp <= 0) return lines + defeated(run, store, wallet, dice)
        // The Time Eater, Unbound: every fourth turn it rewinds 10% of its health; under half, it strikes twice.
        val unboundFight = e.name == unbound
        if (unboundFight) {
            run.bossTurns = (run.bossTurns ?: 0) + 1
            if ((run.bossTurns ?: 0) % 4 == 0) {
                val back = jsRound(e.maxHp * 0.10)
                e.hp = minOf(e.maxHp, e.hp + back)
                run.enemy = e.copy()
                lines += "⏪ The Time Eater rewinds. It takes back $back HP. (${e.hp}/${e.maxHp})"
            }
        }
        val strikes = if (unboundFight && e.hp * 2 < e.maxHp) 2 else 1
        for (strike in 0 until strikes) {
            var hit = maxOf(1, dice.roll(e.atk) - run.def)
            if (action == Action.defend) hit = maxOf(1, jsRound(hit * 0.4))
            run.hp = maxOf(0, run.hp - hit)
            lines += if (strike == 0) "${e.name} strikes for $hit. HP: ${run.hp}/${run.maxHp}."
                     else "⏳ Time folds — it strikes again for $hit. HP: ${run.hp}/${run.maxHp}."
            if (run.hp <= 0) break
        }
        if (run.hp > 0 && run.hp <= jsRound(run.maxHp * 0.40) && run.potions > 0) {
            run.hp = minOf(run.maxHp, run.hp + jsRound(run.maxHp * 0.50))
            run.potions -= 1
            lines += "🧪 Auto-potion used. HP: ${run.hp}/${run.maxHp}. ${run.potions} left."
        }
        if (run.hp <= 0) {
            run.dead = true
            saveBest(run.floor, store)
        }
        return lines
    }

    /** spireUsePotion: 45% of max HP. */
    fun potion(run: SpireRun): String {
        if (run.potions <= 0) return "No potions left."
        val heal = jsRound(run.maxHp * 0.45)
        run.hp = minOf(run.maxHp, run.hp + heal)
        run.potions -= 1
        return "🧪 Potion used. Restored $heal HP. HP: ${run.hp}/${run.maxHp}. Potions left: ${run.potions}."
    }

    /** spireEnemyDefeated. */
    internal fun defeated(run: SpireRun, store: GameStore, wallet: Wallet, dice: Dice): List<String> {
        val e = run.enemy ?: return emptyList()
        val g = jsRound((3 + run.floor * 0.5) * goldMult(run))
        run.gold += g
        wallet.addGold(g)
        val lines = mutableListOf("${e.icon} ${e.name} defeated! +${g}g. Your HP: ${run.hp}/${run.maxHp}.")
        lines += gainXP(run, if (e.isBoss) 150 + run.floor * 5 else 20 + run.floor * 3)
        lines += floorRewards(run, store, wallet, dice)
        saveBest(run.floor, store)
        run.cleared = true
        if (run.floor >= top) lines += victory(run, store, wallet)
        return lines
    }

    /** 12.0.2: XP for a kill, as in Endless Descent. Each level gives +25 max HP and +2 attack, up to level 50. */
    internal fun gainXP(run: SpireRun, amount: Int): List<String> {
        if (run.level >= Progression.afkLevelCap) return emptyList()
        run.xp += amount
        val lines = mutableListOf("+$amount XP.")
        while (true) {
            val needed = Progression.afkXpToLevelUp(run.level) ?: break
            if (run.xp < needed) break
            run.xp -= needed
            run.level += 1
            run.maxHp += 25
            run.hp = minOf(run.maxHp, run.hp + 25)
            run.atk += 2
            lines += "⬆ LEVEL UP! Level ${run.level}. +25 max HP, +2 attack. HP: ${run.hp}/${run.maxHp}."
        }
        if (run.level >= Progression.afkLevelCap) run.xp = 0
        return lines
    }

    /** spireVictory: 1000 gold, 25 Mystery Coins and 25% off at the Blacksmith for two hours. [now] is in milliseconds. */
    internal fun victory(run: SpireRun, store: GameStore, wallet: Wallet, now: Long = System.currentTimeMillis()): List<String> {
        run.won = true
        saveBest(top, store)
        // 12.4.1: the summit opens the Spire Beyond, and the Unbound's fall names you Timebreaker.
        setValue("beyondUnlocked", 1, store)
        if ((run.ascension ?: 0) > 0) {
            setValue("bestAscension", maxOf(value("bestAscension", store), run.ascension ?: 0), store)
            setValue("timebreaker", 1, store)
        }
        wallet.addGold(1000)
        run.gold += 1000
        addCoins(25, store)
        val exp = now + 2 * 3600 * 1000L
        store.setItem("dd_blacksmith_discount", "{\"pct\":0.25,\"expires\":$exp,\"source\":\"Time Eater\"}")
        return listOf(if ((run.ascension ?: 0) > 0) "⌛ THE TIME EATER, UNBOUND, IS DEFEATED. You are a Timebreaker." else "⏳ THE TIME EATER IS DEFEATED.",
            "The Spire Beyond is open. Or ascend, and climb again stronger.")
    }

    /** spireNextFloor */
    fun next(run: SpireRun, store: GameStore, wallet: Wallet, dice: Dice): List<String> {
        if (!run.cleared || run.won) return emptyList()
        run.floor += 1
        saveBest(run.floor, store)
        return enter(run, store, wallet, dice)
    }

    // 12.4.1 Ascension and the Time Eater, Unbound

    internal fun ascensionMult(run: SpireRun) = 1 + 0.25 * (run.ascension ?: 0)
    internal fun goldMult(run: SpireRun) = 1 + 0.20 * (run.ascension ?: 0)

    /** The Ascension of the current climb (0: the first). */
    fun ascension(store: GameStore) = value("ascension", store)
    fun bestAscension(store: GameStore) = value("bestAscension", store)
    fun isTimebreaker(store: GameStore) = value("timebreaker", store) > 0
    /** The Spire Beyond opens once the Time Eater falls (or for anyone already at the top). */
    fun beyondUnlocked(store: GameStore) = value("beyondUnlocked", store) > 0 || bestFloor(store) >= top
    /** You can ascend from the top. */
    fun canAscend(store: GameStore) = bestFloor(store) >= top

    /** Ascend: climb again from floor 1, 25% stronger enemies and 20% more gold for each Ascension. */
    fun ascend(store: GameStore): String {
        if (!canAscend(store)) return "Reach the top of the Spire first."
        val next = ascension(store) + 1
        setValue("beyondUnlocked", 1, store)
        setValue("ascension", next, store)
        setValue("bestFloor", 1, store)
        setValue("rewardedFloor", 0, store)
        return "⭐ Ascension $next. The Spire is ${25 * next}% stronger, its gold ${20 * next}% richer, and the Time Eater, Unbound waits at the top."
    }
}
