package com.dungeon.descent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.dungeon.descent.ui.CreateScreen
import com.dungeon.descent.ui.DungeonScreen
import com.dungeon.descent.ui.EndlessScreen
import com.dungeon.descent.ui.MenuScreen

/** Where the player is. One screen at a time, like the iOS app's NavigationStack root. */
sealed class Screen {
    data object Menu : Screen()
    data object Create : Screen()
    data class Dungeon(val index: Int, val resume: Boolean) : Screen()
    data object Endless : Screen()
    data object Settings : Screen()
    /** A main menu place: "graveyard", "bestiary", "help", "credits", "whatsnew". */
    data class Place(val id: String) : Screen()
}

class MainActivity : ComponentActivity() {
    private lateinit var game: GameModel
    private var current: RunModel? = null
    /** Set when a notification opens the app: go to Endless Descent. */
    private val openEndless = mutableStateOf(false)
    /** The run to start once the notification permission has been answered. */
    private var pendingBeyond = false
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Speech.announce("Notifications are off. Endless Descent still runs; open the app to see how far you fell.", 1.0)
        game.afk.begin(pendingBeyond)
    }

    /** Endless Descent asks for notifications the first time a run starts (Android 13+). */
    private fun beginEndless(beyond: Boolean) {
        pendingBeyond = beyond
        val need = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (need) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else game.afk.begin(beyond)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = GameModel.get(applicationContext)
        openEndless.value = intent?.getBooleanExtra(OPEN_ENDLESS, false) == true
        Speech.attach(window.decorView)
        Sfx.attach(this)
        Haptics.attach(this, game.settings)
        Music.attach(this)
        Narrator.attach(this)
        PlayGames.attach(this) { com.dungeon.descent.core.AchievementBook.all.filter { it.id in game.achievements.unlockedIDs } }
        // The shared Void Reaper: its banner, the curse, and the reward when it falls.
        VoidReaperLive.onReward = { gold, coins ->
            game.wallet.addGold(gold)
            game.addMysteryCoins(coins)
            Speech.announce("The Void Reaper has fallen! As one who struck it, you earn $gold gold and $coins Mystery Coins.", 1.0)
        }
        if (Online.enabled) {
            VoidReaperLive.start(game, FirebaseRecord(game, "void_reaper"))
            Cloud.start(game)
            Account.start(game)
            Presence.start(game)
        }
        Sfx.apply(game.settings)
        Music.apply(game.settings)
        ConductorAudio.attach(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    var screen by remember { mutableStateOf<Screen>(Screen.Menu) }
                    // Opened from the Endless Descent notification.
                    val fromNotification by openEndless
                    LaunchedEffect(fromNotification) {
                        if (fromNotification) {
                            openEndless.value = false
                            if (screen !is Screen.Dungeon) {
                                screen = Screen.Endless
                                game.afk.resume()
                            }
                        }
                    }
                    fun go(to: Screen, spoken: String) {
                        screen = to
                        Speech.announce(spoken, 0.6)
                    }
                    if (CloudSave.choosing) androidx.compose.material3.AlertDialog(
                        onDismissRequest = {},
                        title = { androidx.compose.material3.Text("Choose a save") },
                        text = { androidx.compose.material3.Text("You played on this device and on another one since they last matched. The cloud save replaces what's on this device. Keeping this device's save uploads it over the cloud one.") },
                        confirmButton = { androidx.compose.material3.TextButton({ CloudSave.keepCloud(game) }) { androidx.compose.material3.Text("Use the cloud save") } },
                        dismissButton = { androidx.compose.material3.TextButton({ CloudSave.keepDevice(game) }) { androidx.compose.material3.Text("Keep this device's save") } },
                    )
                    // Each screen's music (the dungeon and Endless Descent choose their own).
                    LaunchedEffect(screen) {
                        // 12.8: what you're doing, for friends' Who's Online.
                        Friends.doing(when (val s = screen) {
                            is Screen.Dungeon -> game.characters.getOrNull(s.index)?.let { "exploring ${it.dungeon}" } ?: "in a dungeon"
                            Screen.Endless -> "in Endless Descent"
                            Screen.Create -> "making a character"
                            is Screen.Place -> when (s.id) { "heists" -> "planning a heist"; "guilds" -> "with their guild"; "chat" -> "in Global Chat"; "coop" -> "in co-op"; "pvp" -> "in the PvP arena"; "worldboss" -> "fighting the World Boss"; else -> "in the menus" }
                            else -> "in the menus"
                        })
                        when (val s = screen) {
                            Screen.Menu -> Music.enter("menu")
                            Screen.Create -> Music.enter("create")
                            Screen.Settings -> Music.enter("settings")
                            is Screen.Place -> Music.enter(s.id)
                            else -> {}
                        }
                    }
                    when (val s = screen) {
                        Screen.Menu -> {
                            current = null
                            MenuScreen(game,
                                onPlay = { i, resume -> screen = Screen.Dungeon(i, resume) },
                                onCreate = { go(Screen.Create, "Forge your legend. Character creation.") },
                                onSettings = { go(Screen.Settings, "Settings.") },
                                onPlace = { screen = Screen.Place(it) },
                                onEndless = {
                                    screen = Screen.Endless
                                    if (game.afk.isRunning) game.afk.resume()
                                    else Speech.announce("Endless Descent. Choose your champion.", 0.6)
                                })
                        }
                        Screen.Create -> {
                            BackHandler { go(Screen.Menu, "Character list.") }
                            CreateScreen(game) { screen = Screen.Menu }
                        }
                        is Screen.Place -> {
                            val back = { go(Screen.Menu, "Main menu.") }
                            BackHandler { back() }
                            when (s.id) {
                                "graveyard" -> com.dungeon.descent.ui.GraveyardScreen(game, back)
                                "bestiary" -> com.dungeon.descent.ui.BestiaryScreen(game, back) { screen = Screen.Place("enemycreator") }
                                "enemycreator" -> com.dungeon.descent.ui.EnemyCreatorScreen(game, back)
                                "help" -> com.dungeon.descent.ui.HelpScreen(back)
                                "credits" -> com.dungeon.descent.ui.CreditsScreen(back)
                                "whatsnew" -> com.dungeon.descent.ui.WhatsNewScreen(back)
                                "coinshop" -> com.dungeon.descent.ui.CoinShopScreen(game, back)
                                "quests" -> com.dungeon.descent.ui.QuestsScreen(game, back)
                                "records" -> com.dungeon.descent.ui.RecordsScreen(game, back)
                                "codex" -> com.dungeon.descent.ui.CodexScreen(game, back)
                                "character" -> com.dungeon.descent.ui.CharacterScreen(game, back)
                                "events" -> com.dungeon.descent.ui.EventsScreen(back)
                                "siege" -> com.dungeon.descent.ui.SiegeScreen(game, back)
                                "mine" -> com.dungeon.descent.ui.MineScreen(game, back)
                                "chat" -> {
                                    val chat = remember { GlobalChat(game.store, game.chatBackend) }
                                    com.dungeon.descent.ui.ChatScreen(chat, back)
                                }
                                "voidreaper" -> com.dungeon.descent.ui.VoidReaperScreen(game, back)
                                "raid" -> com.dungeon.descent.ui.RaidScreen(game, back)
                                "obituary" -> com.dungeon.descent.ui.ObituaryScreen(game, back)
                                "community" -> com.dungeon.descent.ui.CommunityDungeonsScreen(game, back, { i -> screen = Screen.Dungeon(i, false) }) { screen = Screen.Place("enemycreator") }
                                "heists" -> com.dungeon.descent.ui.LairScreen(game, back) { i -> screen = Screen.Dungeon(i, false) }
                                "coop" -> com.dungeon.descent.ui.CoopScreen(game, back)
                                "pvp" -> com.dungeon.descent.ui.PvPScreen(game, back)
                                "account" -> com.dungeon.descent.ui.AccountScreen(game, back)
                                "worldboss" -> com.dungeon.descent.ui.WorldBossScreen(game, back)
                                "guilds" -> com.dungeon.descent.ui.GuildsScreen(game, back)
                                "friends" -> com.dungeon.descent.ui.FriendsScreen(game, back)
                                "familiar" -> com.dungeon.descent.ui.FamiliarScreen(game, back)
                                "tournament" -> com.dungeon.descent.ui.TournamentScreen(game, back)
                                "daily" -> com.dungeon.descent.ui.DailyScreen(game, back)
                                "commandcenter" -> com.dungeon.descent.ui.CommandCenterScreen(game, back) { a ->
                                    val endless = { screen = Screen.Endless; if (game.afk.isRunning) game.afk.resume() }
                                    when (a) {
                                        is com.dungeon.descent.core.CommandCenter.Action.Go -> when (a.place) {
                                            "settings" -> screen = Screen.Settings
                                            "menu" -> screen = Screen.Menu
                                            "hall of records" -> screen = Screen.Place("records")
                                            else -> screen = Screen.Place(a.place)
                                        }
                                        com.dungeon.descent.core.CommandCenter.Action.AFK -> endless()
                                        is com.dungeon.descent.core.CommandCenter.Action.Create -> { game.refresh(); endless() }
                                        is com.dungeon.descent.core.CommandCenter.Action.ScheduleAFK ->
                                            com.dungeon.descent.ui.CommandSchedule.schedule(a.at) {
                                                endless()
                                                Speech.announce("Scheduled AFK run starting now. Good morning, Descender.", 0.6)
                                            }
                                        com.dungeon.descent.core.CommandCenter.Action.CancelSchedule -> com.dungeon.descent.ui.CommandSchedule.cancel()
                                        com.dungeon.descent.core.CommandCenter.Action.Daily -> screen = Screen.Place("daily")
                                        is com.dungeon.descent.core.CommandCenter.Action.Play -> Music.track(a.track)
                                        com.dungeon.descent.core.CommandCenter.Action.StopMusic -> Music.stop()
                                    }
                                }
                                "hideseek" -> com.dungeon.descent.ui.HideSeekScreen(game, back)
                                "arcane" -> com.dungeon.descent.ui.MenuSpellsScreen(game, back, startWithBook = false)
                                "spellbook" -> com.dungeon.descent.ui.MenuSpellsScreen(game, back, startWithBook = true)
                                "sanctum" -> com.dungeon.descent.ui.SanctumScreen(game, back)
                                "shadowrealm" -> com.dungeon.descent.ui.ShadowRealmScreen(game, back)
                                "voidmode" -> com.dungeon.descent.ui.VoidModeScreen(game, back)
                                "spire" -> com.dungeon.descent.ui.SpireScreen(game, back) { screen = Screen.Endless; Speech.announce("The Spire Beyond. Choose the Spire Beyond to climb past floor 1800.", 0.6) }
                                "bossrush" -> com.dungeon.descent.ui.BossRushScreen(game, back)
                                "bounty" -> com.dungeon.descent.ui.BountyBoardScreen(game, back) { screen = Screen.Place("hunting") }
                                "hunting" -> com.dungeon.descent.ui.HuntingGroundsScreen(game) { screen = Screen.Place("bounty"); Speech.announce("Bounty Board.", 0.6) }
                                "battlepass" -> com.dungeon.descent.ui.BattlePassScreen(game, back)
                                "challenges" -> com.dungeon.descent.ui.ChallengesScreen(game, back) { i -> screen = Screen.Dungeon(i, false) }
                                "seasonalshop" -> com.dungeon.descent.ui.SeasonalShopScreen(game, back)
                                "advent" -> com.dungeon.descent.ui.AdventScreen(game, back)
                                "chronicles" -> com.dungeon.descent.ui.ChroniclesScreen(game, back)
                                "highscore" -> com.dungeon.descent.ui.HighScoreScreen(game, back)
                                "deathlog" -> com.dungeon.descent.ui.DeathLogScreen(game, back)
                                "blacksmith" -> {
                                    val smith = remember { BlacksmithModel.menu(game) }
                                    com.dungeon.descent.ui.BlacksmithScreen(smith) { game.refresh(); back() }
                                }
                                else -> back()
                            }
                        }
                        Screen.Settings -> {
                            BackHandler { go(Screen.Menu, "Character list.") }
                            com.dungeon.descent.ui.SettingsScreen(game) { go(Screen.Menu, "Character list.") }
                        }
                        Screen.Endless -> {
                            val back = { if (game.afk.phase != AFKModel.Phase.running) game.afk.phase = AFKModel.Phase.setup; go(Screen.Menu, "Character list.") }
                            BackHandler { back() }
                            val running = game.afk.phase == AFKModel.Phase.running
                            LaunchedEffect(running) { Music.ambient(null); Music.track(if (running) "afk" else "menu") }
                            EndlessScreen(game, onBegin = ::beginEndless, onBack = back)
                        }
                        is Screen.Dungeon -> key(s) {
                            val model = remember { RunModel(game, s.index, s.resume).also { current = it; it.wake() } }
                            val leave = {
                                model.fleeDungeon()
                                game.refresh()
                                go(Screen.Menu, "Character list.")
                            }
                            BackHandler { leave() }
                            DungeonScreen(model, onLeave = leave)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        game.afk.inForeground = true
        game.afk.catchUp()
        game.afk.startTicking()
        current?.wake()
        Music.resume()
        CloudSave.check(game, launch = false)
        CloudSave.autoSync(game)
        Friends.cameBack()
    }

    /** Leaving the app (home button, a call, the app switcher) saves the run and the store to disk. */
    override fun onPause() {
        super.onPause()
        game.afk.inForeground = false
        game.afk.stopTicking()
        current?.fleeDungeon()
        Music.pause()
        game.saveNow()
        CloudSave.syncOnLeave(game)
        Friends.wentToBackground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(OPEN_ENDLESS, false)) openEndless.value = true
    }

    companion object {
        const val OPEN_ENDLESS = "open_endless"
    }
}
