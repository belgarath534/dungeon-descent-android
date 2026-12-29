package com.dungeon.descent

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.time.LocalDate

/** App-wide state: the save, the wallet and the character list (GameModel.swift). */
class GameModel(ctx: Context) {
    val context: Context = ctx.applicationContext
    val store = AndroidStore(File(context.filesDir, "dd_store.json"))
    val wallet = Wallet(store)
    val achievements = AchievementBook(store, wallet)
    val dailyQuests = DailyQuests(store)
    private var roster = CharacterRoster(store)
    val settings = Settings(context.getSharedPreferences("settings", Context.MODE_PRIVATE))

    var characters by mutableStateOf<List<PlayerCharacter>>(emptyList()); private set
    var gold by mutableIntStateOf(0); private set
    var diamonds by mutableIntStateOf(0); private set
    var rubies by mutableIntStateOf(0); private set

    init {
        wallet.onChange = { refresh() }
        achievements.onUnlock = { list ->
            HighScore.add("achievements", 250 * list.size, store)
            PlayGames.unlock(list)
            for (a in list) Speech.announce("Achievement unlocked: ${a.name}. ${a.desc} Plus ${a.gold} gold and ${a.trophies} troph${if (a.trophies == 1) "y" else "ies"}.")
        }
        achievements.onEvent = { e ->
            when (e) {
                is GameEvent.EnemyKilled -> pass(BattlePass.Event.Kill(e.enemy.isElite, e.enemy.isBoss))
                is GameEvent.FloorReached -> pass(BattlePass.Event.Floor)
                is GameEvent.RunWon -> pass(BattlePass.Event.DungeonCleared)
                is GameEvent.DailyQuestCompleted -> pass(BattlePass.Event.DailyQuest)
                else -> {}
            }
        }
        achievements.payOutstandingRewards()
        Blacksmith.grantSorry(store)
        refresh()
    }

    /** The Battle Pass hears everything the achievements do. */
    fun pass(e: BattlePass.Event) {
        val o = BattlePass.record(e, store)
        if (o.lines.isNotEmpty()) Speech.announce(o.lines.joinToString(" "), 0.6)
        if (o.newTier) refresh()
    }

    /** 12.8: the holiday gift's lines, shown on the menu until read. */
    var holidayNotes by mutableStateOf(listOf<String>())

    /** Only what changed is set again. */
    fun refresh() {
        // Copies (with their own extra), so a change made in place still shows as a change.
        characters = roster.characters.map { it.copy(extra = it.extra.toMutableMap()) }
        gold = wallet.gold
        diamonds = wallet.diamonds
        rubies = wallet.rubies
    }

    val isRosterFull get() = roster.isFull
    fun saveNow() = store.writeNow()
    fun unlockedDungeons() = roster.unlockedDungeons()

    /** A save from the cloud (importWebSave on iOS): every dd_ key, then everything reloaded. */
    fun importSave(data: Map<String, String>) {
        store.setItems(data.filterKeys { it.startsWith("dd_") })
        roster = CharacterRoster(store)
        achievements.reload()
        achievements.payOutstandingRewards()
        refresh()
    }

    // The old Android app's save (importWebSave on iOS)

    private val importPrefs get() = context.getSharedPreferences("web_import", Context.MODE_PRIVATE)
    /** True until the player has imported or skipped the old app's save once. */
    val shouldOfferWebImport get() = !importPrefs.getBoolean("done", false)
    fun skipWebImport() = importPrefs.edit().putBoolean("done", true).apply()

    /** Replaces this app's save with the old app's; native runs in progress go with the characters they belong to. */
    fun importWebSave(data: Map<String, String>) {
        importSave(data.filterKeys { !it.startsWith("dd_swift_") && !it.startsWith("dd_native_") })
        skipWebImport()
        saveNow()
    }

    /** What an old save holds, for the question: "3 characters, 1200 gold." */
    fun summarizeWebSave(data: Map<String, String>): String {
        val probe = com.dungeon.descent.core.MemoryStore(data)
        val chars = CharacterRoster(probe).characters
        val gold = Wallet(probe).gold
        return "${chars.size} character${if (chars.size == 1) "" else "s"}" +
            (if (chars.isNotEmpty()) " (" + chars.take(6).joinToString(", ") { it.name } + (if (chars.size > 6) ", and more" else "") + ")" else "") +
            ", $gold gold."
    }

    /** The shared Realtime Database by path (PvP rooms, presence); tests use one in memory. */
    var tree: LiveTree = FirebaseTree(this)

    /** Guilds, their chat and boss hits (Firestore); tests use them in memory. */
    var guilds: GuildBackend = FirestoreGuilds(this)

    /** Where the cloud save lives (Firestore "saves"); tests use one in memory. */
    var saveBackend: CloudSave.Backend = CloudSave.Firestore(this)

    /** Settings, Reset Everything (resetEverything on iOS): every save key and every setting. */
    fun resetEverything() {
        if (afkStarted) afk.forget()
        for (k in store.snapshot().keys) if (k.startsWith("dd_")) store.removeItem(k)
        settings.clear()
        roster = CharacterRoster(store)
        achievements.reload()
        refresh()
        saveNow()
    }

    fun create(ch: PlayerCharacter): Boolean {
        val ok = roster.add(ch) != null
        refresh()
        return ok
    }

    fun updateCharacter(index: Int, change: (PlayerCharacter) -> Unit) {
        roster.update(index, change)
        refresh()
    }

    /** The player deleted the character: it goes to The Graveyard. */
    fun buryCharacter(index: Int) {
        clearRun(index)
        roster.bury(index)
        refresh()
    }

    fun deleteCharacter(index: Int) {
        clearRun(index)
        roster.remove(index)
        refresh()
    }

    val globalInventory get() = GlobalInventory(store)

    // Saved runs: a run in progress is saved after every action, under its character's creation time.

    private fun runKey(index: Int) = characters.getOrNull(index)?.let { "dd_swift_run_${it.created.toLong()}" }

    /**
     * 12.8 (FightFireWithFire): the hero as the menu and Stats show them: the
     * saved run if there is one, else as a new run would start (Legacy level
     * and skills, prestige stars, the saved items), not the class's level 1 numbers.
     */
    fun preview(index: Int): Run? {
        savedRun(index)?.let { return it }
        val ch = characters.getOrNull(index) ?: return null
        return runCatching {
            val r = Run(ch.copy(extra = ch.extra.toMutableMap()))
            com.dungeon.descent.core.GlobalInventory(store).loadInto(r)
            com.dungeon.descent.core.Legacy.start(r, ch)
            com.dungeon.descent.core.Prestige.start(r, ch)
            r
        }.getOrNull()
    }

    fun savedRun(index: Int): Run? = runKey(index)?.let { store.getItem(it) }?.let { Run.decodeSaved(it) }

    fun saveRun(run: Run, index: Int) {
        val key = runKey(index) ?: return
        store.setItem(key, GameJson.encodeToString(Run.serializer(), run))
    }

    fun clearRun(index: Int) { runKey(index)?.let { store.removeItem(it) } }

    /** A run lost with all lives gone: The Graveyard gets an entry and the run's gear is kept. */
    fun recordDeath(run: Run, killedBy: String) {
        val d = LocalDate.now()
        val ch = characters.firstOrNull { it.name == run.name }
        val journal = ((ch?.extra?.get("journal") as? JsonArray)?.firstOrNull() as? JsonObject)?.get("text").asString() ?: ""
        roster.addToGraveyard(JsonObject(mapOf(
            "name" to JsonPrimitive(run.name), "cls" to JsonPrimitive(run.cls), "race" to JsonPrimitive(run.race),
            "level" to JsonPrimitive((ch?.persistLevel ?: run.level).toDouble()),
            "dungeon" to JsonPrimitive(run.dungeon), "difficulty" to JsonPrimitive(run.difficulty.id),
            "killedBy" to JsonPrimitive(killedBy), "topFloor" to JsonPrimitive(run.floor.toDouble()),
            "journal" to JsonPrimitive(journal),
            "date" to JsonPrimitive("${d.monthValue}/${d.dayOfMonth}/${d.year}"),
        )))
        globalInventory.keepOnDeath(run)
        checkLegends(run)
        postDeath(Cloud.DeathNotice(run.name, run.cls, run.dungeon, killedBy, run.floor, run.kills, run.gold))
    }

    // Permanent rewards

    fun jsonObject(key: String): Map<String, kotlinx.serialization.json.JsonElement> =
        store.getItem(key)?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: emptyMap()
    fun setJson(key: String, value: Map<String, kotlinx.serialization.json.JsonElement>) =
        store.setItem(key, JsonObject(value).toString())

    /** "dd_milestone_effects": how many times each permanent effect was earned. */
    val milestoneEffects: Map<String, Int>
        get() = jsonObject("dd_milestone_effects").mapNotNull { (k, v) -> v.asNumber()?.let { k to it.toInt() } }.toMap()

    /** "dd_milestone_effects": a permanent effect earned once more. */
    fun addMilestoneEffect(effect: String) {
        val fx = jsonObject("dd_milestone_effects").toMutableMap()
        fx[effect] = JsonPrimitive((fx[effect].asNumber() ?: 0.0) + 1)
        setJson("dd_milestone_effects", fx)
    }

    /** Kills per bestiary entry ("dd_bestiary"), shared with the web version. */
    val bestiaryKills: Map<String, Int>
        get() = jsonObject("dd_bestiary").mapNotNull { (k, v) -> v.asNumber()?.let { k to it.toInt() } }.toMap()

    /** recordKill(): only enemies with a bestiary entry count. The milestone line, when this kill earns one. */
    fun recordBestiaryKill(enemyName: String): String? {
        val b = BestiaryData.shared
        val id = b.nameToId[enemyName] ?: return null
        val k = bestiaryKills.toMutableMap()
        k[id] = (k[id] ?: 0) + 1
        setJson("dd_bestiary", k.mapValues { JsonPrimitive(it.value.toDouble()) })
        val m = b.milestones[id] ?: return null
        if ((k[id] ?: 0) < m.kills) return null
        val earned = jsonObject("dd_milestones").toMutableMap()
        if (earned[id] != null) return null
        earned[id] = JsonPrimitive(true)
        setJson("dd_milestones", earned)
        m.effect?.let { addMilestoneEffect(it) }
        return "Bestiary Milestone! ${id.replace("-", " ")} — ${m.reward}"
    }

    val mysteryCoins get() = jsParseInt(store.getItem("dd_mystery_coins")) ?: 0

    fun addMysteryCoins(n: Int) {
        val total = mysteryCoins + n
        store.setItem("dd_mystery_coins", total.toString())
        RaidSave.syncCoins(store, total)
    }

    /** checkLegends: the best run records, kept forever ("dd_legends"). */
    fun checkLegends(r: Run) {
        val l = jsonObject("dd_legends").toMutableMap()
        fun num(key: String, field: String) = (l[key] as? JsonObject)?.get(field).asNumber() ?: -1.0
        val who = mapOf("name" to JsonPrimitive(r.name), "cls" to JsonPrimitive(r.cls), "race" to JsonPrimitive(r.race),
            "dungeon" to JsonPrimitive(r.dungeon))
        var changed = false
        if (r.kills > num("bestKills", "kills")) {
            l["bestKills"] = JsonObject(who + mapOf("kills" to JsonPrimitive(r.kills.toDouble()), "diff" to JsonPrimitive(r.difficulty.id))); changed = true
        }
        if (r.gold > num("bestGold", "gold")) { l["bestGold"] = JsonObject(who + ("gold" to JsonPrimitive(r.gold.toDouble()))); changed = true }
        if (r.floor > num("deepestFloor", "floor")) { l["deepestFloor"] = JsonObject(who + ("floor" to JsonPrimitive(r.floor.toDouble()))); changed = true }
        if (r.bestHit > 0 && r.bestHit > num("bestDmg", "dmg")) { l["bestDmg"] = JsonObject(who + ("dmg" to JsonPrimitive(r.bestHit.toDouble()))); changed = true }
        if (changed) setJson("dd_legends", l)
    }

    /** recordDungeonFirstClear: the first character to finish each dungeon. */
    fun recordFirstClear(r: Run) {
        val l = jsonObject("dd_legends").toMutableMap()
        val fc = (l["firstClears"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
        if (fc[r.dungeon] != null) return
        val d = LocalDate.now()
        fc[r.dungeon] = JsonObject(mapOf("name" to JsonPrimitive(r.name), "cls" to JsonPrimitive(r.cls), "race" to JsonPrimitive(r.race),
            "date" to JsonPrimitive("${d.year}-${d.monthValue}-${d.dayOfMonth}")))
        l["firstClears"] = JsonObject(fc)
        setJson("dd_legends", l)
    }

    /** Endless Descent: one per app, so the screen and the background worker share it. */
    /** Firestore's shared lists (the Obituary, graves, leaderboards), or a stand-in under tests. */
    var cloud: CloudStore = FirestoreCloud(this)
    /** Gifts other players left at this player's graves, for the main menu. */
    var graveGiftNotes by mutableStateOf(listOf<String>())

    /** Every death goes to the worldwide Obituary (and becomes a grave others can find). */
    fun postDeath(d: Cloud.DeathNotice) = Cloud.postDeath(this, d)

    /** Global Chat's messages: Firebase, or a stand-in under tests. */
    var chatBackend: ChatBackend = FirebaseChat(this)

    val afk by lazy { afkStarted = true; AFKModel(this) }
    private var afkStarted = false

    /** Dungeon Descent Chat's #hall-of-legends (GameModel.postLegend). */
    fun postLegend(event: String, info: Map<String, Any?> = emptyMap()) = Account.postLegend(event, info)

    /** Endless Descent and The Spire post each new milestone once (every 25
     *  and every 10 floors), remembered on this device. */
    fun postFloorLegend(event: String, best: Int, every: Int) {
        val milestone = (best / every) * every
        val key = "dd_legend_$event"
        if (milestone < every || milestone <= (store.getItem(key)?.toIntOrNull() ?: 0)) return
        store.setItem(key, milestone.toString())
        postLegend(event, mapOf("floor" to milestone))
    }

    companion object {
        @Volatile private var shared: GameModel? = null
        /** The one GameModel of the app's process (the screens and AFKWorker use it). */
        fun get(context: Context): GameModel =
            shared ?: synchronized(this) { shared ?: GameModel(context).also { shared = it } }

        /** Tests only: each test starts with a fresh app. */
        internal fun forgetShared() {
            shared?.afk?.stopTicking()
            shared = null
        }
    }
}

/** Player settings (AppSettings on the iPhone). */
class Settings(private val prefs: SharedPreferences) {
    private fun flag(key: String, fallback: Boolean = true) = prefs.getBoolean(key, fallback)
    fun set(key: String, on: Boolean) = prefs.edit().putBoolean(key, on).apply()

    val classTraits get() = flag("class_traits")
    val verboseRooms get() = flag("verbose_rooms")
    val combatAnnouncements get() = flag("combat_announcements")
    /** Combat read as "Hit 12. Took 5. HP 40 of 90. Skeleton 22." instead of sentences. */
    val briefCombat get() = flag("brief_combat", false)
    val haptics get() = flag("haptics")
    val sfxOn get() = flag("sfx_on")
    val sfxVolume get() = prefs.getFloat("sfx_volume", 0.8f)
    fun setVolume(v: Float) = prefs.edit().putFloat("sfx_volume", v.coerceIn(0f, 1f)).apply()
    /**
     * Hunter Ears Only: his distance isn't spoken or shown, only heard.
     * Ignored while sound effects are off (there would be nothing to go by).
     */
    val hunterEars get() = flag("hunter_ears", false)
    val hunterEarsOnly get() = hunterEars && sfxOn && sfxVolume > 0f
    /** Turns Ears Only on or off; returns the line to speak. */
    fun toggleHunterEars(): String {
        set("hunter_ears", !hunterEars)
        return if (hunterEars) "Ears Only on. The hunter's distance is hidden. Listen for his footsteps." +
            (if (hunterEarsOnly) "" else " Sound effects are off, so the distance is still announced for now.")
        else "Ears Only off. The hunter's distance is announced."
    }
    /** The forest and other places' background sound. */
    val ambientOn get() = flag("ambient_on")
    /** The game's music (the iPhone's swift_music_on, swift_music_volume). */
    val musicOn get() = flag("music_on")
    val musicVolume get() = prefs.getFloat("music_volume", 0.7f)
    val ambientVolume get() = prefs.getFloat("ambient_volume", 0.6f)
    /** Lewis, the Hunting Grounds narrator. */
    val narratorVolume get() = prefs.getFloat("narrator_volume", 1f)
    fun setLevel(key: String, v: Float) = prefs.edit().putFloat(key, v.coerceIn(0f, 1f)).apply()
    fun clear() = prefs.edit().clear().apply()
}
