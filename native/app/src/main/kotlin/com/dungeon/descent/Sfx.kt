package com.dungeon.descent

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

/**
 * The game's own sound effects (the same files as iOS and the web version),
 * played with a left-right pan. Loaded once, on first use.
 */
object Sfx {
    private var pool: SoundPool? = null
    private val ids = mutableMapOf<Int, Int>()
    private val loaded = mutableSetOf<Int>()
    private var app: Context? = null

    fun attach(c: Context) {
        if (pool != null) return
        app = c.applicationContext
        pool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .build().also { p -> p.setOnLoadCompleteListener { _, id, status -> if (status == 0) loaded += id } }
        for (res in listOf(R.raw.hunter_heartbeat, R.raw.hunter_jumpscare, R.raw.monster_growl)) {
            ids[res] = pool!!.load(app, res, 1)
        }
    }

    /** [pan] from -1 (left) to 1 (right). */
    fun play(res: Int, volume: Float = 1f, pan: Float = 0f) {
        val p = pool ?: return
        val id = ids[res] ?: return
        if (id !in loaded) return
        val v = volume.coerceIn(0f, 1f)
        val left = v * minOf(1f, 1f - pan)
        val right = v * minOf(1f, 1f + pan)
        p.play(id, left, right, 1, 0, 1f)
    }
}
