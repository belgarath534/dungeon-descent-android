package com.dungeon.descent

import android.app.Activity
import com.dungeon.descent.core.Achievement
import com.google.android.gms.games.PlayGames
import com.google.android.gms.games.PlayGamesSdk
import java.lang.ref.WeakReference

/**
 * Google Play Games (the old Android app's GameConnect sign-in): achievements
 * unlock on Google Play as well as in the game. Play Games signs players in on
 * its own when the app opens; if they're signed in, every achievement already
 * earned is sent again (unlocking twice does nothing), so nothing earned
 * before is lost. The game's own achievements work the same without it.
 */
object PlayGames {
    var signedIn = false; private set
    private var activity: WeakReference<Activity>? = null
    private var allUnlocked: () -> List<Achievement> = { emptyList() }

    /** Called from MainActivity.onCreate. */
    fun attach(a: Activity, unlocked: () -> List<Achievement>) {
        if (!Online.enabled) return
        activity = WeakReference(a)
        allUnlocked = unlocked
        try {
            PlayGamesSdk.initialize(a.applicationContext)
            PlayGames.getGamesSignInClient(a).isAuthenticated.addOnCompleteListener { t ->
                signedIn = t.isSuccessful && t.result?.isAuthenticated == true
                if (signedIn) catchUp()
            }
        } catch (_: Exception) {}
    }

    /** The "Sign in to Google Play Games" button, for players who skipped it at launch. */
    fun signIn(done: (Boolean) -> Unit = {}) {
        val a = activity?.get() ?: return done(false)
        try {
            PlayGames.getGamesSignInClient(a).signIn().addOnCompleteListener { t ->
                signedIn = t.isSuccessful && t.result?.isAuthenticated == true
                if (signedIn) catchUp()
                done(signedIn)
            }
        } catch (_: Exception) { done(false) }
    }

    fun unlock(list: List<Achievement>) {
        if (!signedIn) return
        val a = activity?.get() ?: return
        try {
            val client = PlayGames.getAchievementsClient(a)
            for (x in list) x.gpId?.let { client.unlock(it) }
        } catch (_: Exception) {}
    }

    private fun catchUp() = unlock(allUnlocked())

    /** Google Play's own achievements list. */
    fun showAchievements() {
        val a = activity?.get() ?: return
        try {
            PlayGames.getAchievementsClient(a).achievementsIntent.addOnSuccessListener { a.startActivityForResult(it, 9003) }
        } catch (_: Exception) {}
    }
}
