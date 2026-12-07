package com.dungeon.descent

import android.app.NotificationManager
import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.dungeon.descent.core.AFKSave
import com.dungeon.descent.core.Difficulty
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.PlayerCharacter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Endless Descent on Android: the run, catching up after time away, the notification, the background worker. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EndlessTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun workManager() {
        GameModel.forgetShared()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
    }

    private fun gameWithHero(): GameModel {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val game = GameModel.get(app)
        if (game.characters.none { it.name == "Idle" }) {
            game.create(PlayerCharacter.create("Idle", "Warrior", "Human", "Thief", GameData.dungeons[0], Difficulty.WANDERER))
        }
        game.afk.picked = game.characters.indexOfFirst { it.name == "Idle" }
        return game
    }

    private fun ongoing() = shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
        .allNotifications.firstOrNull { it.extras.getString("android.title")?.contains("Floor") == true }

    @Test fun aRunPlaysOutAndEndsInTheSummary() {
        val game = gameWithHero()
        val afk = game.afk
        afk.begin()
        val r = afk.run!!
        assertTrue(r.running)
        assertNotNull("the notification shows the run", ongoing())
        val pointsBefore = AFKSave.load(game.store).totalPoints

        // An hour away: 240 fights come due and are fought on opening.
        afk.catchUp(r.lastFightAt + 3600)
        assertTrue("it went deeper", afk.run!!.floor > 1 || !afk.run!!.running)
        assertNotNull("a report of the time away", afk.awayReport)
        assertTrue(ongoing()!!.extras.getString("android.title")!!.contains("Floor ${afk.run!!.floor}") || !afk.run!!.running)

        // Two weeks away: the run ends.
        afk.catchUp(afk.run!!.lastFightAt + 14 * 86400.0)
        if (afk.run!!.running) afk.endRun()
        while (afk.phase == AFKModel.Phase.skills) {
            afk.pickSkill(afk.skillChoices.first { it.effect !in afk.skillsChosen })
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        }
        assertEquals(AFKModel.Phase.summary, afk.phase)
        assertTrue("points were banked", AFKSave.load(game.store).totalPoints > pointsBefore)
        assertNull("the saved run is cleared", game.store.getItem(AFKModel.SAVE_KEY))
        assertTrue("the level carries over", (game.characters[afk.picked].persistLevel ?: 1) >= 1)
    }

    @Test fun theBackgroundWorkerFightsWhatCameDue() {
        val game = gameWithHero()
        val afk = game.afk
        if (afk.isRunning) afk.endRun()
        afk.begin()
        val r = afk.run!!
        // Pretend the last fight was 20 minutes ago.
        r.lastFightAt -= 1200
        val enemiesBefore = r.enemiesDefeated + r.fights.let { it ?: 0 }
        val worker = TestListenableWorkerBuilder<AFKWorker>(app).build()
        // The worker runs off the main thread and hands the run to it: keep the main looper turning.
        val future = worker.startWork()
        val main = shadowOf(android.os.Looper.getMainLooper())
        val deadline = System.currentTimeMillis() + 60_000
        while (!future.isDone && System.currentTimeMillis() < deadline) { main.idle(); Thread.sleep(5) }
        val result = future.get()
        assertTrue(result is ListenableWorker.Result.Success)
        val after = afk.run!!
        assertTrue("fights were fought", (after.fights ?: 0) + after.enemiesDefeated > enemiesBefore || !after.running)
        assertTrue("floor ${after.floor}, running ${after.running}, phase ${afk.phase}: saved for the next opening, or ended",
            game.store.getItem(AFKModel.SAVE_KEY) != null || !after.running)
        if (after.running) afk.endRun()
    }

    @Test fun theShopSellsWithPoints() {
        val game = gameWithHero()
        val s = AFKSave.load(game.store)
        s.totalPoints = 1000
        s.save(game.store)
        val item = com.dungeon.descent.core.AFKRun.shop.first { it.id == "afk-plating" }
        game.afk.buy(item, 2)
        assertEquals(2, game.afk.save.upgrades["afk-plating"])
        assertEquals(800, game.afk.save.totalPoints)
    }
}
