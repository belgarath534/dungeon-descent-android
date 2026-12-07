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
            .build().also { p -> p.setOnLoadCompleteListener { _, id, status ->
                if (status != 0) return@setOnLoadCompleteListener
                loaded += id
                // A loop asked for before its sound was ready.
                if (loopStream == 0 && loopRes != 0 && ids[loopRes] == id) loopStream = p.play(id, loopSides.first, loopSides.second, 2, -1, 1f)
            } }
        for (res in listOf(R.raw.hunter_heartbeat, R.raw.hunter_jumpscare, R.raw.monster_growl, R.raw.monster_footstep, R.raw.jump_scare, R.raw.ambient_whisper)) {
            ids[res] = pool!!.load(app, res, 1)
        }
    }

    /** [pan] from -1 (left) to 1 (right). */
    fun play(res: Int, volume: Float = 1f, pan: Float = 0f) {
        val p = pool ?: return
        val id = ids[res] ?: return
        if (id !in loaded) return
        val (left, right) = sides(volume, pan)
        p.play(id, left, right, 1, 0, 1f)
    }

    private fun sides(volume: Float, pan: Float): Pair<Float, Float> {
        val v = volume.coerceIn(0f, 1f)
        return v * minOf(1f, 1f - pan) to v * minOf(1f, 1f + pan)
    }

    /** One sound on repeat (the stalker's growl). Wanted even if it hasn't loaded yet: it starts when it does. */
    private var loopStream = 0
    private var loopRes = 0
    private var loopSides = 0f to 0f

    fun startLoop(res: Int, volume: Float, pan: Float) {
        stopLoop()
        loopRes = res
        loopSides = sides(volume, pan)
        val p = pool ?: return
        val id = ids[res] ?: return
        if (id in loaded) loopStream = p.play(id, loopSides.first, loopSides.second, 2, -1, 1f)
    }

    /** Moves the loop: louder as it comes, and to the side it is on. */
    fun moveLoop(volume: Float, pan: Float) {
        loopSides = sides(volume, pan)
        if (loopStream != 0) pool?.setVolume(loopStream, loopSides.first, loopSides.second)
        else if (loopRes != 0) startLoop(loopRes, volume, pan)
    }

    fun stopLoop() {
        if (loopStream != 0) pool?.stop(loopStream)
        loopStream = 0
        loopRes = 0
    }
}
