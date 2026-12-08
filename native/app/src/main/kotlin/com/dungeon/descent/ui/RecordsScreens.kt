package com.dungeon.descent.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dungeon.descent.GameModel
import com.dungeon.descent.R
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.AchievementBook
import com.dungeon.descent.core.DailyChallenge
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.GameJson
import com.dungeon.descent.core.asNumber
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.roundToInt

/** Quests & Achievements (AchievementsView.swift): the quests, every achievement, and the Daily Challenge. */
@Composable
fun QuestsScreen(game: GameModel, back: () -> Unit) {
    var tab by remember { mutableStateOf("quests") }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    var visible by remember { mutableIntStateOf(30) }
    LaunchedEffect(Unit) { Speech.announce("Quests and Achievements. Quests.", 0.6) }
    Place("📜 Quests & Achievements", back) {
        ChoiceGroup(listOf(Choice("quests", "Quests"), Choice("achievements", "Achievements"), Choice("challenge", "Daily Challenge")), tab) { id ->
            tab = id
            when (id) {
                "quests" -> Speech.announce("Quests.")
                "achievements" -> {
                    val all = AchievementBook.all
                    val n = all.count { it.id in game.achievements.unlockedIDs }
                    Speech.announce("Achievements. $n of ${all.size} unlocked. ${if (all.isEmpty()) 0 else (n * 100.0 / all.size).roundToInt()} percent complete.")
                }
                else -> {
                    val dc = DailyChallenge.today()
                    Speech.announce(when {
                        DailyChallenge.isCompleted(game.store) -> "Daily Challenge complete. Coin earned."
                        DailyChallenge.isRegistered(game.store) -> "Registered for ${dc.name}. Enter a dungeon to complete it."
                        else -> "Today's Daily Challenge: ${dc.name}. ${dc.desc} Reward: 1 Mystery Coin. Press Register to opt in."
                    })
                }
            }
        }
        when (tab) {
            "quests" -> {
                val dq = game.dailyQuests
                val q = dq.quest
                Heading("⚔ Main Quest")
                InfoText("Descend to floor 10 and defeat the dungeon boss. Applies to each dungeon run.\nReward: Dungeon cleared + next dungeon unlocked.")
                Heading("☀ Daily Quest${if (dq.isComplete) ", complete" else ""}")
                InfoText("${q.desc}\nProgress: ${dq.progress} of ${q.target}${if (dq.isComplete) ". Done!" else ""}\nReward: ${q.reward}")
            }
            "achievements" -> {
                val unlocked = game.achievements.unlockedIDs.toSet()
                val all = AchievementBook.all
                val n = all.count { it.id in unlocked }
                InfoText("$n of ${all.size} unlocked, ${if (all.isEmpty()) 0 else (n * 100.0 / all.size).roundToInt()}% complete.", color = Gold)
                var gpg by remember { mutableStateOf(com.dungeon.descent.PlayGames.signedIn) }
                if (gpg) ActionButton("🎮 Google Play achievements", { com.dungeon.descent.PlayGames.showAchievements() }, spoken = "Open your achievements in Google Play Games")
                else ActionButton("🎮 Sign in to Google Play Games", {
                    com.dungeon.descent.PlayGames.signIn { ok -> gpg = ok; Speech.announce(if (ok) "Signed in to Google Play Games. Your achievements are on Google Play now." else "Google Play Games sign-in didn't finish.") }
                }, spoken = "Sign in to Google Play Games, so achievements unlock on Google Play too")
                for (a in all.take(visible)) {
                    val earned = a.id in unlocked
                    InfoText("${if (earned) a.icon else "🔒"} ${a.name}${if (earned) " ✓" else ""}\n${a.desc}" + if (earned) "" else "\n🔓 ${a.hint}",
                        spoken = "${a.name}. ${a.desc}" + if (earned) " Unlocked." else " Locked. To unlock: ${a.hint}",
                        color = if (earned) androidx.compose.ui.graphics.Color.Unspecified else Dim)
                }
                if (all.size > visible) {
                    val left = all.size - visible
                    ActionButton("Load More ($left remaining)", { visible += 30 }, spoken = "Load ${minOf(30, left)} more achievements. $left remaining.")
                }
            }
            else -> {
                val dc = DailyChallenge.today()
                val done = DailyChallenge.isCompleted(game.store)
                val reg = DailyChallenge.isRegistered(game.store)
                Heading(dc.name)
                InfoText("Status: ${if (done) "✦ Completed" else if (reg) "✓ Registered" else "Not registered"}")
                InfoText(dc.desc)
                InfoText(dc.warning, color = Danger)
                InfoText("🪙 Reward: 1 Mystery Coin for completing a dungeon today", color = Gold)
                when {
                    done -> InfoText("✦ Challenge complete! Mystery Coin earned. Come back tomorrow.")
                    reg -> {
                        InfoText("You are registered. Enter a dungeon and complete it to earn your coin.")
                        ActionButton("Cancel Registration", {
                            DailyChallenge.decline(game.store)
                            tick++
                            Speech.announce("Daily Challenge declined for today. You can still register from the Quests screen.")
                        }, spoken = "Cancel registration")
                    }
                    else -> ActionButton("⚡ Register for Challenge", {
                        DailyChallenge.register(game.store)
                        tick++
                        Sfx.play(R.raw.sfx_unlock)
                        Speech.announce("Registered for today's Daily Challenge: ${dc.name}. The modifier will apply when you enter a dungeon today. Complete the dungeon to earn 1 Mystery Coin.")
                    }, spoken = "Register for today's Daily Challenge", primary = true)
                }
                val past = DailyChallenge.history(game.store).takeLast(5).reversed()
                if (past.isNotEmpty()) {
                    Heading("Recent Challenges")
                    for (h in past) InfoText("${h.name}: ${if (h.completed) "✦ Coin earned" else "Not completed"}")
                }
            }
        }
    }
}

/** GLOBAL_AWARDS: lifetime milestones to claim in the Hall of Records. */
private data class Award(val id: String, val name: String, val icon: String, val desc: String, val stat: String,
                         val target: Int, val reward: String, val coins: Int, val effect: String? = null)

private val awards = listOf(
    Award("ga-kills-100", "Century Slayer", "⚔️", "Defeat 100 enemies total.", "totalKills", 100, "1 Mystery Coin", 1),
    Award("ga-kills-500", "Mass Exterminator", "💀", "Defeat 500 enemies total.", "totalKills", 500, "3 Mystery Coins", 3),
    Award("ga-runs-10", "Seasoned Descender", "🏰", "Complete 10 dungeon runs.", "runsCompleted", 10, "2 Mystery Coins", 2),
    Award("ga-runs-25", "Veteran Explorer", "👑", "Complete 25 dungeon runs.", "runsCompleted", 25, "5 Mystery Coins", 5),
    Award("ga-raids-5", "Raid Survivor", "⚔️", "Win 5 raids.", "raidsWon", 5, "2 Mystery Coins", 2),
    Award("ga-gold-1000", "Gilded Adventurer", "💰", "Earn 1000 total gold.", "totalGold", 1000, "+10 Max HP forever", 0, "hpUp"),
    Award("ga-gold-5000", "Lord of Gold", "🪙", "Earn 5000 total gold.", "totalGold", 5000, "5 Mystery Coins", 5),
    Award("ga-deaths-10", "Stubborn Soul", "💔", "Die 10 times and keep coming back.", "totalDeaths", 10, "1 Mystery Coin", 1),
    Award("ga-deaths-50", "The Unkillable", "🩸", "Die 50 times total.", "totalDeaths", 50, "Second Wind free", 0, "secondWind"),
    Award("ga-floors-50", "Deep Diver", "🪜", "Descend 50 floors total.", "totalFloors", 50, "1 Mystery Coin", 1),
    Award("ga-floors-100", "Abyss Walker", "🌑", "Descend 100 floors total.", "totalFloors", 100, "3 Mystery Coins", 3),
    Award("ga-crits-50", "Critical Eye", "🎯", "Land 50 critical hits.", "totalCrits", 50, "+2 Attack forever", 0, "atkUp"),
)

/** Hall of Records (HallOfRecordsView.swift): lifetime stats, milestone awards, and the Hall of Legends. */
@Composable
fun RecordsScreen(game: GameModel, back: () -> Unit) {
    var tab by remember { mutableStateOf("stats") }
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    val stats = game.achievements.globalStats.mapNotNull { (k, v) -> v.asNumber()?.let { k to it.toInt() } }.toMap()
    fun claimed(): List<String> = runCatching {
        (GameJson.parseToJsonElement(game.store.getItem("dd_claimed_awards") ?: "[]") as JsonArray).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    }.getOrDefault(emptyList())
    val done = claimed()
    LaunchedEffect(Unit) {
        val ready = awards.count { (stats[it.stat] ?: 0) >= it.target && it.id !in done }
        Speech.announce("Hall of Records. ${stats["totalKills"] ?: 0} total kills. ${stats["runsCompleted"] ?: 0} runs completed. " +
            if (ready > 0) "$ready award${if (ready > 1) "s" else ""} ready to claim!" else "No new awards ready.", 0.6)
    }
    Place("🏛 Hall of Records", back) {
        ChoiceGroup(listOf(Choice("stats", "📊 Stats"), Choice("awards", "🏅 Milestones"), Choice("legends", "👑 Legends")), tab) { id ->
            tab = id
            Speech.announce(when (id) {
                "stats" -> "Stats. Your lifetime statistics."
                "awards" -> "Milestones. Your earned milestone rewards."
                else -> "Hall of Legends. Your greatest moments preserved forever."
            })
        }
        when (tab) {
            "stats" -> {
                Heading("Lifetime Statistics")
                val chars = game.characters
                val fav = chars.groupingBy { it.cls }.eachCount().maxByOrNull { it.value }?.key ?: "None yet"
                for ((label, value) in listOf(
                    "Total kills" to "${stats["totalKills"] ?: 0}", "Total gold" to "${stats["totalGold"] ?: 0}",
                    "Total deaths" to "${stats["totalDeaths"] ?: 0}", "Floors descended" to "${stats["totalFloors"] ?: 0}",
                    "Runs started" to "${stats["runsStarted"] ?: 0}", "Runs completed" to "${stats["runsCompleted"] ?: 0}",
                    "Raids won" to "${stats["raidsWon"] ?: 0}", "Critical hits" to "${stats["totalCrits"] ?: 0}",
                    "Potions drunk" to "${stats["totalPotions"] ?: 0}", "Best floor" to "${stats["bestFloor"] ?: 0}",
                    "Characters" to "${chars.size}", "Favorite class" to fav,
                )) InfoText("$label: $value")
            }
            "awards" -> {
                Heading("Milestone Awards")
                for (a in awards) {
                    val cur = stats[a.stat] ?: 0
                    val isClaimed = a.id in done
                    val ready = cur >= a.target && !isClaimed
                    InfoText("${a.icon} ${a.name}\n${a.desc}\n${minOf(cur, a.target)} of ${a.target}. Reward: ${a.reward}${if (isClaimed) ". ✦ Claimed" else ""}",
                        spoken = "${a.name}. ${a.desc} Progress: $cur of ${a.target}. " +
                            if (isClaimed) "Claimed." else if (ready) "Ready to claim! Reward: ${a.reward}." else "Reward: ${a.reward}.",
                        color = if (isClaimed) Dim else androidx.compose.ui.graphics.Color.Unspecified)
                    if (ready) ActionButton("✦ Claim ${a.name}", {
                        if (a.id !in claimed()) {
                            game.store.setItem("dd_claimed_awards", JsonArray((claimed() + a.id).map { JsonPrimitive(it) }).toString())
                            if (a.coins > 0) game.addMysteryCoins(a.coins)
                            a.effect?.let { game.addMilestoneEffect(it) }
                            Sfx.play(R.raw.sfx_unlock)
                            Speech.announce("Award claimed: ${a.name}. Reward: ${a.reward}!")
                            tick++
                        }
                    }, spoken = "Claim reward: ${a.reward}", primary = true)
                }
            }
            else -> {
                val l = game.jsonObject("dd_legends")
                fun o(k: String) = l[k] as? JsonObject
                fun str(x: JsonObject, k: String): String = (x[k] as? JsonPrimitive)?.let { p ->
                    if (p.isString) p.contentOrNull else p.doubleOrNull?.toInt()?.toString()
                } ?: ""
                Heading("Your Greatest Moments")
                fun legend(title: String, b: JsonObject?, value: (JsonObject) -> String, who: (JsonObject) -> String, none: String) =
                    if (b == null) "$title: none yet. $none" else "$title: ${value(b)}. ${who(b)}"
                InfoText(legend("⚔️ Most enemies in one run", o("bestKills"), { "${str(it, "kills")} kills" },
                    { "${str(it, "name")}, ${str(it, "race")} ${str(it, "cls")}, ${str(it, "dungeon")}" }, "Complete a run to set this record."))
                InfoText(legend("🪙 Most gold in one run", o("bestGold"), { "${str(it, "gold")} gold" },
                    { "${str(it, "name")}, ${str(it, "race")} ${str(it, "cls")}" }, "Complete a run to set this record."))
                InfoText(legend("🗺️ Deepest floor reached", o("deepestFloor"), { "floor ${str(it, "floor")}" },
                    { "${str(it, "name")}, ${str(it, "dungeon")}" }, "Enter a dungeon to set this record."))
                InfoText(legend("💥 Highest single hit", o("bestDmg"), { "${str(it, "dmg")} damage" },
                    { "${str(it, "name")}, ${str(it, "dungeon")}" }, "Deal damage in combat to set this record."))
                Heading("First Completions")
                val fc = o("firstClears")
                for (d in GameData.dungeons) {
                    val x = fc?.get(d) as? JsonObject
                    InfoText(if (x == null) "🔒 $d: not yet conquered." else "👑 $d: ${str(x, "name")}, ${str(x, "race")} ${str(x, "cls")}, ${str(x, "date")}")
                }
            }
        }
    }
}

/** The Codex (CodexView.swift): world lore, enemy lore and artifacts, each unlocked by something done in the game. */
@Composable
fun CodexScreen(game: GameModel, back: () -> Unit) {
    val codex = com.dungeon.descent.core.UIText.shared.codex
    var tab by remember { mutableStateOf("world") }
    val kills = remember { game.bestiaryKills }
    fun stat(k: String) = game.achievements.stat(k)
    fun n(k: String) = com.dungeon.descent.core.jsParseInt(game.store.getItem(k)) ?: 0
    fun open(id: String): Boolean = when (id) {
        "codex-w-crypt" -> stat("dungeonClears") >= 1 || (kills["crypt-skeleton"] ?: 0) >= 1
        "codex-w-ashbound" -> (kills["ash-cinder-hound"] ?: 0) >= 1 || stat("ashComplete") >= 1
        "codex-w-frosthold" -> (kills["frost-ice-wraith"] ?: 0) >= 1 || stat("frostComplete") >= 1
        "codex-w-hollow" -> (kills["hollow-grief-shade"] ?: 0) >= 1 || stat("hollowComplete") >= 1
        "codex-w-mine" -> stat("mineMaxDepth") >= 5
        "codex-w-spire" -> stat("spireFloor") >= 10
        "codex-w-dddi" -> n("dd_stories_read") >= 3 || stat("storiesRead") >= 3
        "codex-w-void" -> n("dd_void_fragments") >= 5
        "codex-e-skeletons" -> (kills["crypt-skeleton"] ?: 0) >= 10
        "codex-e-void-wraith" -> (kills["void-wraith"] ?: 0) >= 1
        "codex-e-mine-bosses" -> stat("mineMaxDepth") >= 10
        "codex-a-music-box" -> game.globalInventory.items.any { it.name == "Music Box" || it.type == "music-box" }
        "codex-a-void-fragments" -> n("dd_void_fragments") >= 1
        "codex-a-guns" -> runCatching { (GameJson.parseToJsonElement(game.store.getItem("dd_owned_guns") ?: "[]") as JsonArray).isNotEmpty() }.getOrDefault(false)
        else -> false
    }
    val all = codex?.let { it.world + it.enemy + it.artifacts } ?: emptyList()
    val unlocked = all.count { open(it.id) }
    LaunchedEffect(Unit) { Speech.announce("The Codex. $unlocked of ${all.size} entries unlocked.", 0.6) }
    Place("📚 The Codex", back) {
        InfoText("Knowledge earned through descent. Lore unlocked through experience.", color = Dim)
        InfoText("$unlocked of ${all.size} entries unlocked (${if (all.isEmpty()) 0 else com.dungeon.descent.core.jsRound(unlocked * 100.0 / all.size)}%).")
        ChoiceGroup(listOf(Choice("world", "📖 World Lore"), Choice("enemy", "💀 Enemy Lore"), Choice("artifacts", "⚗️ Artifacts")), tab) { tab = it }
        val entries = when (tab) { "world" -> codex?.world; "enemy" -> codex?.enemy; else -> codex?.artifacts } ?: emptyList()
        for (e in entries) {
            if (open(e.id)) {
                Heading("${e.icon} ${e.title}")
                InfoText(e.body)
            } else InfoText("🔒 ${e.unlockHint}", spoken = "Locked entry. ${e.unlockHint}", color = Dim)
        }
    }
}

/** High Score (HighScoreView.swift): your score and where it came from. The leaderboard and inbox come with the online features. */
@Composable
fun HighScoreScreen(game: GameModel, back: () -> Unit) {
    val s = com.dungeon.descent.core.HighScore.load(game.store)
    val rank = com.dungeon.descent.core.HighScore.rank(s.total)
    val shown = com.dungeon.descent.core.HighScore.categories.filter { (s.breakdown[it.key] ?: 0) != 0 }
    LaunchedEffect(Unit) { Speech.announce("High Score. Total: ${s.total} points. Rank: ${rank.label}. ${shown.size} score categories active.", 0.6) }
    Place("🏆 High Score", back) {
        InfoText("${s.total} points", color = Gold)
        InfoText("Rank: ${rank.label}")
        InfoText("💰 Global gold: ${game.gold}. 🏆 Trophies: ${game.achievements.trophies}.",
            spoken = "Global gold: ${game.gold}. Trophies: ${game.achievements.trophies}.")
        InfoText("Every kill, every achievement, every dungeon cleared earns points. This is your legacy.", color = Dim)
        InfoText("The global leaderboard and the developer's inbox come to Android with online play.", color = Dim)
        if (shown.isEmpty()) InfoText("Play the game to earn score points. Every action counts.")
        for (c in shown) InfoText("${c.icon} ${c.label}: ${s.breakdown[c.key] ?: 0} points", spoken = "${c.label}: ${s.breakdown[c.key] ?: 0} points")
    }
}

/** The Death Log (DeathLogView): every character's falls. */
@Composable
fun DeathLogScreen(game: GameModel, back: () -> Unit) {
    val chars = game.characters
    val total = chars.sumOf { it.deaths.size }
    LaunchedEffect(Unit) {
        Speech.announce(if (chars.isEmpty()) "No characters found." else
            "Death Log. ${chars.size} character${if (chars.size != 1) "s" else ""}. $total total deaths.", 0.6)
    }
    Place("☠ Death Log", back) {
        InfoText("Every fall. Every run. Every moment the dungeon won.", color = Dim)
        if (chars.isEmpty()) InfoText("No characters yet.")
        for (ch in chars) {
            val deaths = ch.deaths
            Heading("${ch.name}, level ${ch.persistLevel ?: 1} ${ch.cls}")
            InfoText("☠ ${deaths.size} death${if (deaths.size != 1) "s" else ""}")
            if (deaths.isEmpty()) InfoText("${ch.name} still lives. No deaths recorded.", color = Dim)
            deaths.forEachIndexed { n, d ->
                InfoText("☠ Floor ${d.floor}, ${d.killedBy}. ${d.date}\n${d.dungeon}${if (d.diff.isEmpty()) "" else " · ${d.diff}"} · Lv ${maxOf(d.level, 1)}\n" +
                    "⚔ ${d.kills} kills · 💰 ${d.gold}g" + (if (d.bestDmg > 0) " · 💥 ${d.bestDmg} best" else "") + "\n${d.flavor}",
                    spoken = "Death ${n + 1}. ${d.dungeon.ifEmpty { "Unknown" }}. Floor ${d.floor}. Killed by ${d.killedBy}. Level ${maxOf(d.level, 1)}. " +
                        "${d.kills} kills. ${d.date}. ${d.flavor}")
            }
        }
        if (chars.isNotEmpty()) InfoText("Total: $total death${if (total != 1) "s" else ""} across ${chars.size} characters.", color = Danger)
    }
}
