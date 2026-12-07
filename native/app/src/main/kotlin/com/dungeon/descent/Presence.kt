package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.util.UUID

/**
 * initPresence (Presence.swift): this player is marked online in the shared
 * "presence" list every two minutes, and the menu counts everyone seen in
 * the last five.
 */
object Presence {
    var online by mutableIntStateOf(0); private set
    private var started = false
    private val main = Handler(Looper.getMainLooper())

    fun start(game: GameModel) {
        if (started) return
        started = true
        val store = game.store
        val id = store.getItem("dd_presence_id")?.takeIf { it.isNotEmpty() }
            ?: UUID.randomUUID().toString().replace("-", "").lowercase().take(12).also { store.setItem("dd_presence_id", it) }
        val tree = game.tree
        val me = "presence/$id"
        val beat = object : Runnable {
            override fun run() {
                tree.set(me, mapOf("online" to true, "t" to System.currentTimeMillis()))
                main.postDelayed(this, 120_000)
            }
        }
        beat.run()
        tree.removeOnDisconnect(me)
        tree.observe("presence") { v ->
            val now = System.currentTimeMillis()
            var count = 0
            for ((key, entry) in Live.map(v).orEmpty()) {
                val t = (Live.map(entry)?.get("t") as? Number)?.toLong() ?: continue
                if (now - t < 300_000) count++ else tree.remove("presence/$key")
            }
            online = count
        }
    }
}
