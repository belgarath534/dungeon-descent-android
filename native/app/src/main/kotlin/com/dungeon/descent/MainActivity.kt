package com.dungeon.descent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.dungeon.descent.ui.CreateScreen
import com.dungeon.descent.ui.DungeonScreen
import com.dungeon.descent.ui.MenuScreen

/** Where the player is. One screen at a time, like the iOS app's NavigationStack root. */
sealed class Screen {
    data object Menu : Screen()
    data object Create : Screen()
    data class Dungeon(val index: Int, val resume: Boolean) : Screen()
}

class MainActivity : ComponentActivity() {
    private lateinit var game: GameModel
    private var current: RunModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = GameModel(applicationContext)
        Speech.attach(window.decorView)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    var screen by remember { mutableStateOf<Screen>(Screen.Menu) }
                    fun go(to: Screen, spoken: String) {
                        screen = to
                        Speech.announce(spoken, 0.6)
                    }
                    when (val s = screen) {
                        Screen.Menu -> {
                            current = null
                            MenuScreen(game,
                                onPlay = { i, resume -> screen = Screen.Dungeon(i, resume) },
                                onCreate = { go(Screen.Create, "Forge your legend. Character creation.") })
                        }
                        Screen.Create -> {
                            BackHandler { go(Screen.Menu, "Character list.") }
                            CreateScreen(game) { screen = Screen.Menu }
                        }
                        is Screen.Dungeon -> key(s) {
                            val model = remember { RunModel(game, s.index, s.resume).also { current = it } }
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

    /** Leaving the app (home button, a call, the app switcher) saves the run and the store to disk. */
    override fun onPause() {
        super.onPause()
        current?.fleeDungeon()
        game.saveNow()
    }
}
