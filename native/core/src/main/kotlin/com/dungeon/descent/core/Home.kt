package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.ceil

/** A captured enemy that fights beside you (MINION SYSTEM, "dd_minions"). */
@Serializable
data class Minion(val id: String, val name: String, val icon: String, val atk: Int, val tier: String, val capturedOn: Double)

/**
 * Your Home on the edge of the dungeon ("dd_home"): bought once for 500
 * gold, with a bed, a gold safe and skill upgrades, plus the minions and the
 * dreams you have when you sleep.
 */
object Home {
    const val cost = 500
    const val bedCost = 75
    const val sleepRooms = 5
    const val maxSkillLevel = 5
    const val skillCooldown = 3 * 60.0
    const val maxMinions = 8

    // The save

    fun save(store: GameStore): Map<String, JsonElement> =
        store.getItem("dd_home")?.let { runCatching { GameJson.parseToJsonElement(it).jsonObject.toMap() }.getOrNull() } ?: emptyMap()

    internal fun write(v: Map<String, JsonElement>, store: GameStore) = store.setItem("dd_home", JsonObject(v).toString())

    /** A whole number is written without ".0", as Swift's encoder does. */
    internal fun n(d: Double): JsonPrimitive = if (d == Math.floor(d) && kotlin.math.abs(d) < 1e15) JsonPrimitive(d.toLong()) else JsonPrimitive(d)

    internal fun num(v: Map<String, JsonElement>, k: String): Int = ((v[k] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull)?.toInt() ?: 0

    private fun isTrue(v: JsonElement?) = (v as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true

    fun owned(store: GameStore) = isTrue(save(store)["owned"])
    fun hasBed(store: GameStore) = isTrue(save(store)["bed"])
    fun safe(store: GameStore) = num(save(store), "safe")

    /** buyHome / buyBed: paid from your global gold. */
    fun buyHome(store: GameStore, wallet: Wallet): Boolean {
        if (!wallet.spendGold(cost)) return false
        write(save(store) + mapOf("owned" to JsonPrimitive(true), "safe" to n(0.0)), store)
        return true
    }

    fun buyBed(store: GameStore, wallet: Wallet): Boolean {
        if (!wallet.spendGold(bedCost)) return false
        write(save(store) + ("bed" to JsonPrimitive(true)), store)
        return true
    }

    /** homeDeposit / homeWithdraw */
    fun deposit(amount: Int, store: GameStore, wallet: Wallet): Boolean {
        if (amount <= 0 || !wallet.spendGold(amount)) return false
        val h = save(store)
        write(h + ("safe" to n((num(h, "safe") + amount).toDouble())), store)
        return true
    }

    fun withdraw(amount: Int, store: GameStore, wallet: Wallet): Boolean {
        val h = save(store)
        if (amount <= 0 || amount > num(h, "safe")) return false
        write(h + ("safe" to n((num(h, "safe") - amount).toDouble())), store)
        wallet.addGold(amount)
        return true
    }

    // Sleeping and dreams

    /** Rooms still to explore before the bed can be used again (0 = ready). */
    fun roomsBeforeSleep(run: Run, store: GameStore) = maxOf(0, sleepRooms - (run.totalRooms - num(save(store), "lastSleepRoom")))

    /** Each run starts with the bed ready. */
    fun resetSleep(store: GameStore) = write(save(store) + ("lastSleepRoom" to n(0.0)), store)

    data class Dream(val id: String, val type: String, val icon: String, val title: String, val story: String, val buff: String)

    /** HOME_DREAMS */
    val dreams = listOf(
        Dream("warriors-dream", "buff", "⚔️", "A Warrior's Dream", "You stand on a battlefield that stretches to every horizon. You have already won.", "ATK +3 for your next run."),
        Dream("golden-dream", "buff", "💰", "The Golden Dream", "Coins fall like rain. You catch them all. Your hands never fill.", "Gold drops +30% for your next run."),
        Dream("iron-dream", "buff", "🛡️", "Iron Sleep", "Your armor fuses to your skin in the dream. It does not hurt. It feels right.", "DEF +3 for your next run."),
        Dream("healers-dream", "buff", "❤️", "The Healer's Grace", "A figure you cannot name presses their hand to your chest. The wound closes.", "Potions heal 25% more next run."),
        Dream("spirit-dream", "buff", "✨", "The Spirit Dream", "Your spirit companion speaks to you in words you almost understand.", "+15 max SP for your next run."),
        Dream("fleet-dream", "buff", "🏃", "Swift as Shadow", "You run through the dark and nothing catches you. Not tonight.", "+10% flee chance next run."),
        Dream("void-lore", "lore", "🌑", "The Void Speaks", "A voice from the dark: The dungeons are not places. They are tests. You were chosen.", "No buff. The dungeon remembers."),
        Dream("leviathan-lore", "lore", "🌊", "The Deep Memory", "You see the Leviathan before it was a monster. It was something else entirely once.", "No buff. Knowledge has a cost."),
        Dream("malachar-lore", "lore", "💀", "Malachar's Confession", "The dead king speaks: I built the crypt to hide something. I am what I was hiding.", "No buff. The truth is its own reward."),
        Dream("crypt-lore", "lore", "🕯️", "Candlelight and Nothing", "You see every adventurer who died in the dungeon before you. They are waiting.", "No buff. You are not alone."),
        Dream("nightmare-dream", "dark", "👁️", "The Watching Dream", "Something watched you sleep. It did not move. It was still watching when you woke.", "No buff. It knows your name now."),
        Dream("falling-dream", "dark", "🕳️", "The Fall", "You fell for a long time. You never landed. You woke up on the floor.", "No buff. You feel rested somehow."),
    )

    /** homeSleep: full HP and SP and a dream; its buff applies when the next run starts. */
    fun sleep(run: Run, store: GameStore, dice: Dice): Dream? {
        if (roomsBeforeSleep(run, store) != 0) return null
        run.hp = run.maxHp
        run.sp = run.maxSp
        write(save(store) + ("lastSleepRoom" to n(run.totalRooms.toDouble())), store)
        return dreams[dice.roll(0..dreams.size - 1)]
    }

    /** The dream buffs at run start. */
    fun applyDream(id: String?, run: Run): String? = when (id) {
        "warriors-dream" -> { run.atkBonus += 3; "Dream buff: +3 ATK" }
        "iron-dream" -> { run.defBonus += 3; "Dream buff: +3 DEF" }
        "spirit-dream" -> { run.maxSp += 15; run.sp = run.maxSp; "Dream buff: +15 max SP" }
        "healers-dream" -> { run.potionMult *= 1.25; "Dream buff: potions heal more" }
        "fleet-dream" -> { run.fleeBonus += 0.10; "Dream buff: +flee chance" }
        "golden-dream" -> { run.dreamGoldMult = 1.30; "Dream buff: +30% gold" }
        else -> null
    }

    // Skill upgrades

    /** The upgrade's key, like "Warrior_Shield_Bash". */
    fun skillKey(cls: String, name: String) = "${cls}_$name".replace(" ", "_")

    fun skillLevels(store: GameStore): Map<String, Int> =
        (save(store)["skillLevels"] as? JsonObject)?.mapNotNull { (k, v) ->
            (v as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.let { k to it.toInt() }
        }?.toMap() ?: emptyMap()

    /** Seconds until upgrades are allowed again (0 = now). [now] is seconds since 1970. */
    fun skillCooldownLeft(store: GameStore, now: Double = System.currentTimeMillis() / 1000.0): Int =
        maxOf(0, ceil(num(save(store), "skillCooldownUntil") / 1000.0 - now).toInt())

    /** homeUpgradeSkill: level × 80 gold, up to level 5; five upgrades in a row start a 3-minute cooldown. */
    fun upgradeSkill(cls: String, name: String, store: GameStore, wallet: Wallet, now: Double = System.currentTimeMillis() / 1000.0): String {
        val h = save(store).toMutableMap()
        if (skillCooldownLeft(store, now) > 0) return "On cooldown."
        val key = skillKey(cls, name)
        val levels = skillLevels(store).toMutableMap()
        val level = levels[key] ?: 1
        if (level >= maxSkillLevel) return "$name is maxed."
        if (!wallet.spendGold(level * 80)) return "Not enough gold."
        levels[key] = level + 1
        h["skillLevels"] = JsonObject(levels.mapValues { n(it.value.toDouble()) })
        var count = num(h, "upgradeCount") + 1
        if (count >= maxSkillLevel) {
            h["skillCooldownUntil"] = n((now + skillCooldown) * 1000)
            count = 0
        }
        h["upgradeCount"] = n(count.toDouble())
        write(h, store)
        return "$name upgraded to level ${level + 1}."
    }

    // Skill Orbs

    /** One upgraded skill kept from a fallen character (dd_skill_orbs). */
    @Serializable
    data class SkillOrb(val id: String, val skillName: String, val className: String, val level: Int, val fromChar: String, val created: Double)

    private val orbList = ListSerializer(SkillOrb.serializer())

    fun skillOrbs(store: GameStore): List<SkillOrb> =
        store.getItem("dd_skill_orbs")?.let { runCatching { GameJson.decodeFromString(orbList, it) }.getOrNull() } ?: emptyList()

    internal fun saveOrbs(o: List<SkillOrb>, store: GameStore) = store.setItem("dd_skill_orbs", GameJson.encodeToString(orbList, o))

    /** homeCreateSkillOrbs: when a character falls, every skill above level 1 becomes an orb. Returns how many. */
    fun makeSkillOrbs(fromChar: String, store: GameStore, now: Double = System.currentTimeMillis() / 1000.0): Int {
        val levels = skillLevels(store).filter { it.value > 1 }
        if (levels.isEmpty()) return 0
        val orbs = skillOrbs(store).toMutableList()
        for ((id, level) in levels.toSortedMap()) {
            val parts = id.split("_").filter { it.isNotEmpty() }
            orbs += SkillOrb(id, parts.drop(1).joinToString(" "), parts.firstOrNull() ?: "", level, fromChar, now * 1000)
        }
        saveOrbs(orbs, store)
        write(save(store) + mapOf("skillLevels" to JsonObject(emptyMap()), "upgradeCount" to n(0.0)), store)
        return levels.size
    }

    /** useSkillOrb: only a character of the orb's class can take it. The skill goes to the orb's level (never down). */
    fun useSkillOrb(index: Int, cls: String, store: GameStore): Pair<Boolean, String> {
        val orbs = skillOrbs(store).toMutableList()
        val o = orbs.getOrNull(index) ?: return false to "That orb is gone."
        if (o.className != cls) {
            return false to "This orb is for a ${o.className}. Your character is a ${cls.ifEmpty { "nobody yet" }}. You need to play the same class to use this orb."
        }
        val levels = skillLevels(store).toMutableMap()
        levels[o.id] = maxOf(levels[o.id] ?: 1, o.level)
        write(save(store) + ("skillLevels" to JsonObject(levels.mapValues { n(it.value.toDouble()) })), store)
        orbs.removeAt(index)
        saveOrbs(orbs, store)
        return true to "Skill Orb used. ${o.skillName} upgraded to level ${o.level} from ${o.fromChar}."
    }

    // Minions

    private val minionList = ListSerializer(Minion.serializer())

    fun minions(store: GameStore): List<Minion> =
        store.getItem("dd_minions")?.let { runCatching { GameJson.decodeFromString(minionList, it) }.getOrNull() } ?: emptyList()

    fun saveMinions(m: List<Minion>, store: GameStore) = store.setItem("dd_minions", GameJson.encodeToString(minionList, m))

    fun activeMinion(store: GameStore): Minion? {
        val id = store.getItem("dd_active_minion") ?: return null
        return minions(store).firstOrNull { it.id == id }
    }

    fun setActive(id: String?, store: GameStore) {
        if (id != null) store.setItem("dd_active_minion", id) else store.removeItem("dd_active_minion")
    }

    fun release(id: String, store: GameStore) {
        saveMinions(minions(store).filter { it.id != id }, store)
        if (store.getItem("dd_active_minion") == id) setActive(null, store)
    }

    sealed class CaptureResult {
        data class Captured(val minion: Minion) : CaptureResult()
        data object Duplicate : CaptureResult()
        data object Full : CaptureResult()
        data object Boss : CaptureResult()
        data object NoTrap : CaptureResult()
    }

    /** doFight('soul-trap') + captureMinion: 60% of the enemy's top attack, 85% for an elite. Up to 8. */
    fun capture(run: Run, store: GameStore, now: Long = System.currentTimeMillis()): CaptureResult {
        val e = run.enemy ?: return CaptureResult.NoTrap
        if (e.isBoss) return CaptureResult.Boss
        val trap = run.inventory.indexOfFirst { it.type == "soul-trap" }
        if (trap < 0) return CaptureResult.NoTrap
        val list = minions(store)
        val id = e.name.lowercase().replace(" ", "_")
        if (list.any { it.id == id }) return CaptureResult.Duplicate
        if (list.size >= maxMinions) return CaptureResult.Full
        val m = Minion(id, e.name, e.icon, maxOf(1, (e.atk.last * (if (e.isElite) 0.85 else 0.60)).toInt()),
            if (e.isElite) "elite" else "common", now.toDouble())
        saveMinions(list + m, store)
        run.inventory.removeAt(trap)
        run.inCombat = false
        run.enemy = null
        run.kills += 1
        return CaptureResult.Captured(m)
    }
}
