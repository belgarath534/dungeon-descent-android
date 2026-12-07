package com.dungeon.descent

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Endless Descent while the app is closed (iOS's AFKBackground). Android
 * wakes this about every 15 minutes with a run going; each wake fights the
 * fights that came due, saves, and updates the notification. Nothing runs in
 * between, which keeps the battery and Google Play's background rules happy:
 * the run is worked out from the clock, so it comes out the same either way.
 */
class AFKWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
        val game = GameModel.get(applicationContext)
        val afk = game.afk
        if (!afk.isRunning) {
            cancel(applicationContext)
            return@withContext Result.success()
        }
        afk.catchUp()
        game.saveNow()
        Result.success()
    }

    companion object {
        private const val NAME = "endless-descent"

        fun schedule(c: Context) {
            val req = PeriodicWorkRequestBuilder<AFKWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(c).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun cancel(c: Context) {
            WorkManager.getInstance(c).cancelUniqueWork(NAME)
        }
    }
}
