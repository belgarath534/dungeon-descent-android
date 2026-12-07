package com.dungeon.descent

import android.content.Context
import android.os.Build
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.database.FirebaseDatabase

/**
 * The shared Realtime Database the iPhone and web versions use, so Android
 * players are in the same chat and fight the same bosses. The settings are the
 * web version's public ones (www/index.html); no sign-in is needed for the
 * paths the game writes.
 */
object Online {
    /** Off under unit tests (Robolectric), which have no network. */
    var enabled = Build.FINGERPRINT != "robolectric"

    private var app: FirebaseApp? = null

    fun db(context: Context): FirebaseDatabase? {
        if (!enabled) return null
        val a = app ?: try {
            FirebaseApp.getApps(context).firstOrNull { it.name == NAME } ?: FirebaseApp.initializeApp(
                context.applicationContext,
                FirebaseOptions.Builder()
                    .setApiKey("AIzaSyBnsSoUysT_T_rzdEnbZB4ybyL6Uprw1I4")
                    .setApplicationId("1:109323203666:web:47b6fb68e1492d1058db8b")
                    .setProjectId("dungeon-descent-fbaf2")
                    .setDatabaseUrl("https://dungeon-descent-fbaf2-default-rtdb.firebaseio.com")
                    .build(),
                NAME,
            )
        } catch (_: Exception) { null }
        app = a
        return a?.let { FirebaseDatabase.getInstance(it) }
    }

    private const val NAME = "dungeon-descent"
}
