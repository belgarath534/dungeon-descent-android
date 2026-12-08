package com.dungeon.descent

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.dungeon.descent.core.AFKRun

/**
 * Endless Descent on the lock screen and in the notification shade: the
 * Android side of iOS's Live Activity.
 *
 * On Android 16 and newer it asks to be a Live Update (a promoted ongoing
 * notification): it then also shows as a chip in the status bar. Its bar is
 * the way to the next boss (every 25 floors), with marks at the full heals
 * on floors 10 and 20. On older Android it is an ordinary ongoing
 * notification with the same text.
 *
 * Big moments (a boss, a level, the end) alert once on their own channel
 * when the app isn't open. TalkBack reads all of it from the shade.
 */
object AFKNotification {
    private const val ID = 4100
    private const val ALERT_ID = 4101
    private const val CHANNEL = "endless"
    private const val ALERT_CHANNEL = "endless_alerts"
    private const val BOSS_EVERY = 25

    private fun allowed(c: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun channels(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val m = c.getSystemService(NotificationManager::class.java) ?: return
        m.createNotificationChannel(NotificationChannel(CHANNEL, "Endless Descent", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Your Endless Descent run while it plays: floor, HP and the next fight."
        })
        m.createNotificationChannel(NotificationChannel(ALERT_CHANNEL, "Endless Descent alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Bosses, level ups and the end of a run, when the app isn't open."
        })
    }

    private fun openApp(c: Context): PendingIntent = PendingIntent.getActivity(
        c, 0,
        Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.OPEN_ENDLESS, true),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The line TalkBack and the notification share. */
    fun summary(r: AFKRun) =
        "HP ${r.hp} of ${r.maxHp}. Level ${r.level}. ${r.points} points. ${r.potions} potion${if (r.potions == 1) "" else "s"}."

    private fun title(r: AFKRun) = (if (r.beyond == true) "The Spire Beyond" else "Endless Descent") + " · Floor ${r.floor}"

    /** Shows the run as it is now; [alert] also alerts once for a big moment. */
    fun show(c: Context, r: AFKRun, alert: String? = null) {
        if (!allowed(c)) return
        channels(c)
        val nextBoss = ((r.floor / BOSS_EVERY) + 1) * BOSS_EVERY
        val into = r.floor % BOSS_EVERY
        val status = r.log.firstOrNull()?.text.orEmpty()
        val nextFight = ((r.lastFightAt + r.fightSeconds) * 1000).toLong()
        val progress = NotificationCompat.ProgressStyle()
            .setProgressSegments(listOf(
                NotificationCompat.ProgressStyle.Segment(10),
                NotificationCompat.ProgressStyle.Segment(10),
                NotificationCompat.ProgressStyle.Segment(5),
            ))
            .setProgressPoints(listOf(
                NotificationCompat.ProgressStyle.Point(10),
                NotificationCompat.ProgressStyle.Point(20),
            ))
            .setProgress(into)
        // Endless Rivals: who's next above you, and who you just passed (not in the Spire Beyond).
        val rival = if (r.beyond == true) null
            else com.dungeon.descent.core.AFKRivals.line(r.floor, com.dungeon.descent.core.AFKRivals.load(GameModel.get(c).store))
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_descent)
            .setContentTitle(title(r))
            .setContentText(if (rival != null) "${summary(r)} $rival" else summary(r))
            .setSubText("Boss on floor $nextBoss")
            .setStyle(progress)
            .setShortCriticalText("F${r.floor}")
            .setRequestPromotedOngoing(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // The next fight, counting down.
            .setWhen(nextFight)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setContentIntent(openApp(c))
            .apply { if (status.isNotEmpty()) setTicker(status) }
            .build()
        post(c, ID, n)
        if (alert != null) alertOnce(c, title(r), "$alert. ${summary(r)}")
    }

    /** The run is over: the last floor stays for half an hour, like iOS. */
    fun ended(c: Context, r: AFKRun) {
        if (!allowed(c)) return
        channels(c)
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_descent)
            .setContentTitle("The Descent Ends · Floor ${r.floor}")
            .setContentText("Level ${r.level}. ${r.points} descent points earned. Open Dungeon Descent to see the summary.")
            .setOngoing(false)
            .setAutoCancel(true)
            .setSilent(true)
            .setTimeoutAfter(30 * 60 * 1000L)
            .setContentIntent(openApp(c))
            .build()
        post(c, ID, n)
    }

    private fun alertOnce(c: Context, title: String, text: String) {
        val n = NotificationCompat.Builder(c, ALERT_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_descent)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setTimeoutAfter(15 * 60 * 1000L)
            .setContentIntent(openApp(c))
            .build()
        post(c, ALERT_ID, n)
    }

    fun cancel(c: Context) {
        NotificationManagerCompat.from(c).cancel(ID)
    }

    private fun post(c: Context, id: Int, n: android.app.Notification) {
        try {
            NotificationManagerCompat.from(c).notify(id, n)
        } catch (_: SecurityException) {
            // The permission was taken away while the run went on: nothing to show.
        }
    }
}
