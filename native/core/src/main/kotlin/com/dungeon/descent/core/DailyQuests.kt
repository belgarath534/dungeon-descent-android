package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

/** A daily quest from the web version's DAILY_QUESTS. */
@Serializable
data class DailyQuest(
    val id: String, val desc: String, val type: String, val target: Int, val reward: String,
    val rewardGold: Int? = null, val rewardPotion: Boolean? = null,
)

/**
 * Today's quest and its progress, saved under "dd_daily_quest" like the web
 * version. Everyone gets the same quest on the same day (day of the year).
 */
class DailyQuests(private val store: GameStore, private val zone: ZoneId = ZoneId.systemDefault()) {
    @Serializable
    private data class Save(var date: String, var id: String, var progress: Int, var complete: Boolean)

    /** Milliseconds since 1970. */
    var now: () -> Long = System::currentTimeMillis

    companion object {
        internal val supported = setOf("kills", "floor", "loot", "gold", "nopotion", "crits", "boss",
            "elite", "hollow", "skilluse", "survive", "nodmg", "rarespirit", "fragment")

        /** Pays a finished quest's reward into the run (completeDailyQuestReward). */
        fun payReward(q: DailyQuest, run: Run, wallet: Wallet) {
            q.rewardGold?.let { if (it > 0) { run.gold += it; wallet.addGold(it) } }
            if (q.rewardPotion == true) {
                run.inventory.add(Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "Restores 40 HP.", heal = 40))
            }
        }
    }

    private val today get() = Instant.ofEpochMilli(now()).atZone(zone).toLocalDate()
    private val todayKey get() = today.let { "${it.year}-${it.monthValue}-${it.dayOfMonth}" }

    private val save: Save
        get() {
            val key = todayKey
            store.getItem("dd_daily_quest")?.let { runCatching { GameJson.decodeFromString(Save.serializer(), it) }.getOrNull() }
                ?.takeIf { it.date == key }?.let { return it }
            val list = GameContent.shared.dailyQuests
            var i = today.dayOfYear % list.size
            for (n in list.indices) { if (list[i].type in supported) break; i = (i + 1) % list.size }
            return Save(key, list[i].id, 0, false).also { write(it) }
        }

    private fun write(s: Save) = store.setItem("dd_daily_quest", GameJson.encodeToString(Save.serializer(), s))

    val quest: DailyQuest
        get() { val id = save.id; return GameContent.shared.dailyQuests.firstOrNull { it.id == id } ?: GameContent.shared.dailyQuests[0] }

    val progress: Int get() = save.progress
    val isComplete: Boolean get() = save.complete

    /** "Defeat 10 enemies in a single run. 4 of 10. Reward: 100 gold." */
    val summary: String
        get() { val q = quest; return if (isComplete) "${q.desc} Complete!" else "${q.desc} $progress of ${q.target}. Reward: ${q.reward}." }

    /** Adds progress for a quest type. Returns the completed quest, once, when it finishes. */
    fun report(type: String, amount: Int = 1): DailyQuest? {
        val s = save
        val q = quest
        if (s.complete || q.type != type || amount <= 0) return null
        s.progress = minOf(q.target, s.progress + amount)
        if (s.progress >= q.target) s.complete = true
        write(s)
        return if (s.complete) q else null
    }

    /** Floor quests count the floor reached, not a running total (checkFloorQuest). */
    fun reachedFloor(floor: Int, usedPotion: Boolean): DailyQuest? {
        val s = save
        val q = quest
        if (s.complete || !(q.type == "floor" || (q.type == "nopotion" && !usedPotion))) return null
        s.progress = minOf(q.target, maxOf(s.progress, floor))
        if (floor >= q.target) s.complete = true
        write(s)
        return if (s.complete) q else null
    }
}
