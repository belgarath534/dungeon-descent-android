package com.dungeon.descent

import com.dungeon.descent.core.Difficulty
import com.dungeon.descent.core.Enemy
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.PlayerCharacter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Which music plays where. The tests have no music pack, so they check what's asked for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MusicTest {
    private lateinit var game: GameModel

    @Before fun setUp() {
        java.io.File(RuntimeEnvironment.getApplication().filesDir, "dd_store.json").delete()
        game = GameModel(RuntimeEnvironment.getApplication())
        game.settings.clear()
        Music.attach(RuntimeEnvironment.getApplication())
        Music.reset()
        Music.apply(game.settings)
    }

    @After fun tearDown() = Music.reset()

    private fun enemy(boss: Boolean = false, name: String = "Skeleton") =
        Enemy(name = name, icon = "💀", hp = 10, maxHp = 10, atk = 1..2, gold = 1..2, isBoss = boss)

    @Test fun eachPlaceHasItsTrack() {
        assertEquals("menu", Music.forPlace("menu"))
        assertEquals("tavern", Music.forPlace("guilds"))
        assertEquals("home", Music.forPlace("chat"))
        assertEquals("void-reaper", Music.forPlace("siege"))
        assertEquals("", Music.forPlace("deathlog"))
        assertNull(Music.forPlace("records"))
        Music.enter("bestiary")
        assertEquals("bestiary", Music.wanted)
        Music.enter("records") // keeps what's playing
        assertEquals("bestiary", Music.wanted)
        Music.enter("deathlog")
        assertNull(Music.wanted)
    }

    @Test fun theMusicPlayerKeepsItsTrackUntilStopped() {
        Music.choose("frost-boss")
        Music.enter("menu")
        assertEquals("frost-boss", Music.wanted)
        Music.stop()
        assertFalse(Music.playerActive)
        Music.enter("menu")
        assertEquals(com.dungeon.descent.core.Soundtrack.menuTrack(), Music.wanted)
    }

    @Test fun musicOffStillRemembersTheTrackForLater() {
        game.settings.set("music_on", false)
        Music.apply(game.settings)
        Music.track("codex")
        assertEquals("codex", Music.wanted)
        game.settings.set("music_on", true)
        Music.apply(game.settings)
        assertEquals("codex", Music.wanted)
        Music.pause(); Music.resume()
        assertEquals("codex", Music.wanted)
    }

    @Test fun theRunPlaysExplorationBattleAndBossMusic() {
        game.create(PlayerCharacter.create("Bard", "Warrior", "Human", "Thief", GameData.dungeons[0], Difficulty.WANDERER))
        val m = RunModel(game, game.characters.indexOfFirst { it.name == "Bard" }, resume = false)
        val r = m.run
        r.enemy = null; r.inCombat = false; r.floor = 1; r.stalker = null; r.hunter = null; r.conductor = null
        val d = r.dungeon
        assertEquals(com.dungeon.descent.core.Soundtrack.exploreTrack(d, 1), m.musicTrack)
        r.enemy = enemy(); r.inCombat = true
        assertEquals(com.dungeon.descent.core.Soundtrack.battleTrack(d), m.musicTrack)
        r.enemy = enemy(boss = true)
        assertEquals(com.dungeon.descent.core.Soundtrack.bossTrack(d, r.bossPhase), m.musicTrack)
        r.enemy = enemy(name = "The Hunter")
        assertEquals("battle", m.musicTrack)
        r.enemy = null; r.inCombat = false
        r.hunter = com.dungeon.descent.core.Hunter.State(dist = 2)
        assertEquals("hunter-theme", m.musicTrack)
        assertEquals(com.dungeon.descent.core.Soundtrack.ambientKey(d, r.difficulty), m.ambientKey)
    }
}
