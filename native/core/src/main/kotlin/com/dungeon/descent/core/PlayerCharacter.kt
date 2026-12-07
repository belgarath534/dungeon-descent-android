package com.dungeon.descent.core

import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Base64
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * A saved character, in the same JSON shape as the web version's CHARS entries
 * (PlayerCharacter.swift). Fields not used yet are kept in [extra] and written
 * back untouched, so a web or iPhone save survives a round trip.
 */
@Serializable(with = PlayerCharacterSerializer::class)
data class PlayerCharacter(
    var name: String,
    var cls: String,
    var race: String,
    var prof: String,
    var dungeon: String,
    var difficulty: String,
    var floor: Int = 0,
    /** Milliseconds since 1970, as JavaScript's Date.now(). */
    var created: Double = 0.0,
    var runMode: String = "classic",
    var lastSpirit: String? = null,
    var corruptionMode: Boolean = false,
    var corruption: Int = 0,
    var hunterMode: Boolean = false,
    var hardcoreMode: Boolean = false,
    var guidePersonality: String = "encouraging",
    var guideEnabled: Boolean = true,
    var levelCap: Int = 10,
    var dungeonTier: Int? = null,
    var persistLevel: Int? = null,
    var completed: Boolean = false,
    var ngPlusActive: Boolean = false,
    /** Every other field from the save, kept as-is. */
    var extra: MutableMap<String, JsonElement> = mutableMapOf(),
) {
    val difficultyLevel get() = Difficulty.of(difficulty)

    /** The completion check repairDungeonUnlocks() uses. */
    val finishedDungeon: Boolean
        get() {
            if (completed || floor >= 10) return true
            val log = extra["deathLog"] as? JsonArray ?: return false
            return log.any { ((it as? JsonObject)?.num("floor") ?: 0.0) >= 9 }
        }

    /** After a victory: go on to the next dungeon, keeping level and XP (continueJourney). */
    fun continueJourney(level: Int, xp: Int): Boolean {
        val i = GameData.dungeons.indexOf(dungeon)
        if (i < 0 || i >= GameData.dungeons.size - 1) return false
        dungeon = GameData.dungeons[i + 1]
        floor = 1; completed = false
        extra.remove("midRunSave")
        extra["carryLevel"] = JsonPrimitive(level.toDouble())
        extra["carryXp"] = JsonPrimitive(xp.toDouble())
        return true
    }

    /** After a victory: replay the dungeon with stronger enemies (startNGPlus). */
    fun startNewGamePlus() {
        floor = 1; completed = false; ngPlusActive = true
        extra["ngPlus"] = JsonPrimitive(true)
        extra["ngPlusCount"] = JsonPrimitive((extra["ngPlusCount"].asNumber() ?: 0.0) + 1)
        extra.remove("midRunSave"); extra.remove("carryLevel"); extra.remove("carryXp")
    }

    /** 12.1: after a victory, go to any dungeon you've unlocked. */
    fun travel(to: String, newGamePlus: Boolean, level: Int, xp: Int) {
        dungeon = to
        if (newGamePlus) { startNewGamePlus(); return }
        floor = 1; completed = false; ngPlusActive = false
        extra.remove("ngPlus"); extra.remove("midRunSave")
        extra["carryLevel"] = JsonPrimitive(level.toDouble())
        extra["carryXp"] = JsonPrimitive(xp.toDouble())
    }

    val ngPlusCount get() = extra["ngPlusCount"].asNumber()?.toInt() ?: 0

    /** Adds a death to "deathLog", newest first, like logDeath(); the last 5 are kept. */
    fun logDeath(floor: Int, killedBy: String, run: Run? = null, date: LocalDateTime = LocalDateTime.now()) {
        val flavor = mapOf(
            "Crypt of Malachar" to "The Crypt is silent again. As if you were never there.",
            "The Ashbound Wastes" to "The ash settles. The fire does not notice.",
            "Frosthold Abyss" to "The cold closes over the gap you left. Perfectly.",
            "The Sunken Archives" to "The water was always still. Now it is still again.",
            "Nightmare" to "The nightmare continues. You simply stopped being in it.",
        )
        val where = run?.dungeon ?: dungeon
        val o = mutableMapOf<String, JsonElement>(
            "floor" to JsonPrimitive(floor.toDouble()),
            "killedBy" to JsonPrimitive(killedBy),
            "date" to JsonPrimitive("${date.monthValue}/${date.dayOfMonth}/${date.year}"),
            "time" to JsonPrimitive("${date.hour}:" + "%02d".format(date.minute)),
            "dungeon" to JsonPrimitive(where),
            "diff" to JsonPrimitive(run?.difficulty?.id ?: difficulty),
            "flavor" to JsonPrimitive(flavor[where] ?: "The dungeon continues without you."),
            "spirit" to JsonPrimitive("None"),
            "bestDmg" to JsonPrimitive(0.0),
        )
        if (run != null) {
            o["level"] = JsonPrimitive(run.level.toDouble())
            o["kills"] = JsonPrimitive(run.kills.toDouble())
            o["gold"] = JsonPrimitive(run.gold.toDouble())
            o["skillsUnlocked"] = JsonPrimitive(run.unlockedSkills.size.toDouble())
        }
        val log = (extra["deathLog"] as? JsonArray)?.toMutableList() ?: mutableListOf()
        log.add(0, JsonObject(o))
        extra["deathLog"] = JsonArray(log.take(5))
    }

    data class Death(
        val floor: Int, val killedBy: String, val date: String, val dungeon: String, val diff: String,
        val level: Int, val kills: Int, val gold: Int, val bestDmg: Int, val flavor: String,
    )

    /** The deaths in "deathLog", oldest last. */
    val deaths: List<Death>
        get() = (extra["deathLog"] as? JsonArray)?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            fun str(k: String) = o.str(k) ?: o.num(k)?.toInt()?.toString() ?: ""
            fun num(k: String) = o.num(k)?.toInt() ?: jsParseInt(str(k)) ?: 0
            Death(num("floor"), str("killedBy"), str("date"), str("dungeon"), str("diff"), num("level"), num("kills"),
                num("gold"), num("bestDmg"), str("flavor"))
        } ?: emptyList()

    /** Endless best floor (getEndlessBestStr). */
    val endlessBestText: String
        get() = extra["endlessBest"].asNumber()?.takeIf { it >= 1 }?.let { " · ⬇ Floor ${it.toInt()} (Endless)" } ?: ""

    val spiritsEarned get() = (extra["earnedSpirits"] as? JsonArray)?.size ?: 0
    val ngPlus get() = (extra["ngPlus"] as? JsonPrimitive)?.takeIf { !it.isString }?.content == "true"

    companion object {
        /** Same defaults as the web version's finalizeChar(). */
        fun create(
            name: String, cls: String, race: String, prof: String, dungeon: String, difficulty: Difficulty,
            runMode: String = "classic", spirit: String? = null, corruptionMode: Boolean = false,
            hunterMode: Boolean = false, hardcoreMode: Boolean = false, guidePersonality: String = "encouraging",
            created: Long = System.currentTimeMillis(),
        ): PlayerCharacter {
            val legacy = runMode == "legacy"
            return PlayerCharacter(
                name, cls, race, prof, dungeon, difficulty.id, 0, created.toDouble(), runMode, spirit,
                corruptionMode, 0, hunterMode, hardcoreMode, guidePersonality, true,
                levelCap = if (legacy) Legacy.maxLevel else 10,
                dungeonTier = if (legacy) 1 else null, persistLevel = if (legacy) 1 else null,
                extra = mutableMapOf("earnedSpirits" to JsonArray(emptyList())),
            )
        }

        /** Name rule from character creation: 2 to 24 characters. */
        fun isValidName(name: String) = name.trim().length in 2..24

        internal val knownKeys = setOf(
            "name", "cls", "race", "prof", "dungeon", "difficulty", "floor", "created", "runMode",
            "lastSpirit", "corruptionMode", "corruption", "hunterMode", "hardcoreMode",
            "guidePersonality", "guideEnabled", "levelCap", "dungeonTier", "persistLevel",
            "completed", "ngPlusActive",
        )

        /** Old saves can be missing fields or hold odd types; read leniently. */
        fun fromJson(e: JsonElement): PlayerCharacter {
            val o = e as? JsonObject ?: JsonObject(emptyMap())
            val runMode = o.str("runMode") ?: "classic"
            var cap = o.num("levelCap")?.toInt() ?: 10
            // 12.0.2: Legacy goes to 50.
            if (runMode == "legacy") cap = maxOf(cap, Legacy.maxLevel)
            return PlayerCharacter(
                name = o.str("name") ?: "", cls = o.str("cls") ?: "", race = o.str("race") ?: "", prof = o.str("prof") ?: "",
                dungeon = o.str("dungeon") ?: GameData.dungeons[0], difficulty = o.str("difficulty") ?: "Wanderer",
                floor = o.num("floor")?.toInt() ?: 0, created = o.num("created") ?: 0.0, runMode = runMode,
                lastSpirit = o.str("lastSpirit"), corruptionMode = o.bool("corruptionMode") ?: false,
                corruption = o.num("corruption")?.toInt() ?: 0, hunterMode = o.bool("hunterMode") ?: false,
                hardcoreMode = o.bool("hardcoreMode") ?: false, guidePersonality = o.str("guidePersonality") ?: "encouraging",
                guideEnabled = o.bool("guideEnabled") ?: true, levelCap = cap,
                dungeonTier = o.num("dungeonTier")?.toInt(), persistLevel = o.num("persistLevel")?.toInt(),
                completed = o.bool("completed") ?: false, ngPlusActive = o.bool("ngPlusActive") ?: false,
                extra = o.filterKeys { it !in knownKeys }.toMutableMap(),
            )
        }
    }

    fun toJson(): JsonObject = buildJsonObject {
        for ((k, v) in extra) put(k, v)
        put("name", JsonPrimitive(name)); put("cls", JsonPrimitive(cls)); put("race", JsonPrimitive(race))
        put("prof", JsonPrimitive(prof)); put("dungeon", JsonPrimitive(dungeon)); put("difficulty", JsonPrimitive(difficulty))
        put("floor", JsonPrimitive(floor)); put("created", JsonPrimitive(created)); put("runMode", JsonPrimitive(runMode))
        put("lastSpirit", lastSpirit?.let(::JsonPrimitive) ?: JsonNull)
        put("corruptionMode", JsonPrimitive(corruptionMode)); put("corruption", JsonPrimitive(corruption))
        put("hunterMode", JsonPrimitive(hunterMode)); put("hardcoreMode", JsonPrimitive(hardcoreMode))
        put("guidePersonality", JsonPrimitive(guidePersonality)); put("guideEnabled", JsonPrimitive(guideEnabled))
        put("levelCap", JsonPrimitive(levelCap))
        dungeonTier?.let { put("dungeonTier", JsonPrimitive(it)) }
        persistLevel?.let { put("persistLevel", JsonPrimitive(it)) }
        if (completed) put("completed", JsonPrimitive(true))
        if (ngPlusActive) put("ngPlusActive", JsonPrimitive(true))
    }
}

object PlayerCharacterSerializer : KSerializer<PlayerCharacter> {
    override val descriptor: SerialDescriptor = SerialDescriptor("PlayerCharacter", JsonElement.serializer().descriptor)
    override fun serialize(encoder: Encoder, value: PlayerCharacter) = (encoder as JsonEncoder).encodeJsonElement(value.toJson())
    override fun deserialize(decoder: Decoder) = PlayerCharacter.fromJson((decoder as JsonDecoder).decodeJsonElement())
}

/** Loads and saves the character list under "dd_chars", like saveChars(). */
class CharacterRoster(private val store: GameStore) {
    var characters: MutableList<PlayerCharacter> = runCatching {
        GameJson.decodeFromString(ListSerializer(PlayerCharacterSerializer), store.getItem(StoreKey.chars)!!).toMutableList()
    }.getOrElse { mutableListOf() }
        private set

    val isFull get() = characters.size >= GameData.maxCharacters

    /** Adds a character and saves. Returns its index, or null if all slots are used. */
    fun add(ch: PlayerCharacter): Int? {
        if (isFull) return null
        characters.add(ch); save()
        return characters.size - 1
    }

    fun update(index: Int, change: (PlayerCharacter) -> Unit) {
        if (index !in characters.indices) return
        val ch = characters[index].copy(extra = characters[index].extra.toMutableMap())
        change(ch)
        if (index !in characters.indices) return
        characters[index] = ch; save()
    }

    fun remove(index: Int) { if (index in characters.indices) { characters.removeAt(index); save() } }

    /** Adds an entry to The Graveyard ("dd_graveyard", newest first, 50 kept). */
    fun addToGraveyard(entry: JsonElement) {
        val list = runCatching { GameJson.parseToJsonElement(store.getItem("dd_graveyard")!!).jsonArray.toMutableList() }
            .getOrElse { mutableListOf() }
        list.add(0, entry)
        store.setItem("dd_graveyard", JsonArray(list.take(50)).toString())
    }

    /** Deleting a character puts it in The Graveyard first, like confirmDelete(). */
    fun bury(index: Int, date: LocalDateTime = LocalDateTime.now()) {
        if (index !in characters.indices) return
        val ch = characters[index]
        val deaths = ch.deaths
        val journal = when (val j = ch.extra["journal"]) {
            is JsonArray -> (j.firstOrNull() as? JsonObject)?.str("text") ?: ""
            is JsonPrimitive -> j.asString() ?: ""
            is JsonObject -> j.str("text") ?: ""
            else -> ""
        }
        addToGraveyard(buildJsonObject {
            put("name", JsonPrimitive(ch.name)); put("cls", JsonPrimitive(ch.cls)); put("race", JsonPrimitive(ch.race))
            put("prof", JsonPrimitive(ch.prof)); put("dungeon", JsonPrimitive(ch.dungeon)); put("difficulty", JsonPrimitive(ch.difficulty))
            put("level", JsonPrimitive((ch.persistLevel ?: 1).toDouble()))
            put("deaths", JsonPrimitive(deaths.size.toDouble()))
            put("topFloor", JsonPrimitive((deaths.firstOrNull()?.floor ?: 0).toDouble()))
            put("killedBy", JsonPrimitive(deaths.firstOrNull()?.killedBy ?: "unknown causes"))
            put("journal", JsonPrimitive(journal))
            put("date", JsonPrimitive("${date.monthValue}/${date.dayOfMonth}/${date.year}"))
        })
        remove(index)
    }

    fun save() = store.setItem(StoreKey.chars, GameJson.encodeToString(ListSerializer(PlayerCharacterSerializer), characters))

    /** Dungeons this player can pick (getUnlockedDungeons plus repairDungeonUnlocks). */
    fun unlockedDungeons(): List<String> {
        val unlocks = runCatching { GameJson.parseToJsonElement(store.getItem(StoreKey.unlocks)!!).jsonObject.toMutableMap() }
            .getOrElse { mutableMapOf() }
        fun isUnlocked(d: String): Boolean = when (val v = unlocks[d]) {
            is JsonArray, is JsonObject -> true
            is JsonPrimitive -> if (v.isString) v.content.isNotEmpty() else v.content == "true" || (v.content.toDoubleOrNull()?.let { it != 0.0 } ?: false)
            else -> false
        }
        var changed = false
        for (ch in characters) {
            if (!ch.finishedDungeon) continue
            val i = GameData.dungeons.indexOf(ch.dungeon)
            if (i >= 0 && i < GameData.dungeons.size - 1) {
                val next = GameData.dungeons[i + 1]
                if (!isUnlocked(next)) { unlocks[next] = JsonPrimitive(true); changed = true }
            }
        }
        if (changed) store.setItem(StoreKey.unlocks, JsonObject(unlocks).toString())
        return GameData.dungeons.filterIndexed { i, d ->
            when (d) {
                "The Infernal Descent" -> infernalUnlocked
                "The Abyssal Deep" -> isUnlocked(d) || abyssalUnlocked
                ShadowWorld.name -> isUnlocked(d) || ShadowWorld.unlocked(store)
                SkyRuins.name -> isUnlocked(d) || SkyRuins.unlocked(store)
                else -> i == 0 || isUnlocked(d)
            }
        }
    }

    /** The Infernal opens at 100 trophies (isInfernalUnlocked). */
    val infernalUnlocked: Boolean
        get() {
            if (store.getItem("dd_dev_mode") == "1" || store.getItem("dd_infernal_unlocked") == "1") return true
            if ((jsParseInt(store.getItem("dd_trophies")) ?: 0) >= 100) { store.setItem("dd_infernal_unlocked", "1"); return true }
            return false
        }

    /** The Abyssal Deep opens with The Infernal (isAbyssalUnlocked). */
    val abyssalUnlocked: Boolean
        get() {
            if (store.getItem("dd_dev_mode") == "1" || store.getItem("dd_abyssal_unlocked") == "1") return true
            if (infernalUnlocked) { store.setItem("dd_abyssal_unlocked", "1"); return true }
            return false
        }
}

/** Export / Import: the whole character as base64 JSON, the same code the web and iPhone make. */
object CharacterCode {
    fun export(ch: PlayerCharacter): String = Base64.getEncoder().encodeToString(ch.toJson().toString().toByteArray())

    enum class ImportError { invalid, full }

    /** Reads a code: the character starts fresh (floor 0, not completed, no run in progress). */
    fun read(code: String): PlayerCharacter? {
        val text = runCatching { String(Base64.getDecoder().decode(code.filterNot { it.isWhitespace() })) }.getOrNull() ?: return null
        val ch = runCatching { PlayerCharacter.fromJson(GameJson.parseToJsonElement(text)) }.getOrNull() ?: return null
        if (ch.name.isEmpty() || ch.cls.isEmpty()) return null
        if (ch.race.isEmpty()) ch.race = "Human"
        if (ch.prof.isEmpty()) ch.prof = "Blacksmith"
        ch.floor = 0; ch.completed = false
        ch.extra["midRunSave"] = JsonNull
        return ch
    }

    fun importCode(code: String, roster: CharacterRoster): Result<PlayerCharacter> {
        val ch = read(code) ?: return Result.failure(IllegalArgumentException(ImportError.invalid.name))
        if (roster.add(ch) == null) return Result.failure(IllegalStateException(ImportError.full.name))
        return Result.success(ch)
    }
}


/**
 * "New dungeon unlocked!" (DUNGEON_UNLOCK_INFO, checkDungeonUnlockPopups):
 * each dungeon announces itself once, the first time Your Champions opens
 * after it unlocks. Seen ones are kept in "dd_dungeon_popup_seen".
 */
object DungeonUnlockNews {
    data class Info(val dungeon: String, val icon: String, val desc: String, val details: String)

    internal val info: Map<String, Triple<String, String, String>> = mapOf(
        "The Ashbound Wastes" to Triple("🔥", "A scorched wasteland of eternal flame. Fire creatures and ash storms await.", "Floors 1-10 · New enemies · Unique boss · Ashbound weather system"),
        "Frosthold Abyss" to Triple("❄️", "A frozen abyss where the cold never ends. Ice beasts patrol the dark.", "Floors 1-10 · New enemies · Unique boss · Frosthold weather system"),
        "The Sunken Archives" to Triple("📚", "A drowned library beneath the waves. Ancient knowledge — and ancient dangers.", "Floors 1-10 · New enemies · Unique boss · Sunken weather system"),
        "The Hollow" to Triple("🕯️", "A haunted manor where grief has taken form. Something watches from inside the walls.", "Floors 1-10 · Unique weather system · The Hollow Matron awaits"),
        "The Whispering Forest" to Triple("🌲", "An ancient forest that speaks. The trees remember everything — and they do not forgive.", "Floors 1-10 · New enemies · The Chimera boss · Forest ambient"),
        "The Infernal Descent" to Triple("🔥", "The deepest fire. A dungeon of pure void and flame only the strongest reach.", "Floors 1-10 · Unlocked with 100 trophies · Infernal enemies · Unique boss"),
        "The Abyssal Deep" to Triple("🌊", "The bottom of the ocean where no light reaches. Ancient creatures have waited for you.", "Floors 1-10 · Unlocked after The Infernal · Ocean enemies · The Leviathan awaits"),
        // The web version had no entry for the newest dungeon; its dungeon card's text.
        "The Shadow World" to Triple("🌑", "It has existed for 3000 years beneath a cursed forest. It does not obey your rules. The Shapeshifter waits at the end — wearing your face, using your skills, knowing your every move.", "Floors 1-10 · Unlocked after The Abyssal Deep · Shadow Corruption · The Shapeshifter awaits"),
        "The Sky Ruins" to Triple("☁️", "A kingdom torn out of the earth by a flower that could not die. The garden is still growing.", "Floors 1-10 · Unlocked after The Shadow World · Poison, killer plants and wind · Queen Verdana awaits"),
    )

    private val strings = kotlinx.serialization.builtins.ListSerializer(String.serializer())

    /** The next dungeon to announce, marked as seen; null when there's none. */
    fun next(unlocked: List<String>, store: GameStore): Info? {
        val seen = store.getItem("dd_dungeon_popup_seen")?.let { runCatching { GameJson.decodeFromString(strings, it) }.getOrNull() } ?: emptyList()
        val name = unlocked.firstOrNull { it !in seen && info[it] != null } ?: return null
        val i = info.getValue(name)
        store.setItem("dd_dungeon_popup_seen", GameJson.encodeToString(strings, seen + name))
        return Info(name, i.first, i.second, i.third)
    }
}
