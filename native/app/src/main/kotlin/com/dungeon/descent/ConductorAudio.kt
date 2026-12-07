package com.dungeon.descent

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper

/**
 * 12.1: the Conductor's lullaby (ConductorAudio.swift). Not the normal music,
 * because the song has to stop on any note, drag and go out of tune (slower
 * and lower, like a music box winding down), and pick up where it stopped.
 * Far away it's Goodbye Lullaby; for the last steps, Witch's Dancing Doll.
 */
object ConductorAudio {
    private var app: Context? = null
    private var player: MediaPlayer? = null
    private var song = 0
    private var tempo = 1f
    private val main = Handler(Looper.getMainLooper())
    private var dragging: Runnable? = null

    fun attach(c: Context) { app = c.applicationContext }

    /** Start (or switch to) the far or near song. The same song picks up where it stopped. */
    fun play(near: Boolean, tempo: Double) {
        this.tempo = tempo.toFloat()
        val res = if (near) R.raw.conductor_near else R.raw.conductor_far
        try {
            if (res != song || player == null) {
                stop()
                val c = app ?: return
                player = MediaPlayer.create(c, res, AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(), 0)?.apply { isLooping = true }
                song = res
            }
            rate(this.tempo)
            player?.start()
        } catch (_: Exception) {
            // No song is better than a crash: every step is spoken anyway.
        }
    }

    /** Speed and pitch together, like a varispeed. */
    private fun rate(r: Float) {
        try {
            player?.playbackParams = PlaybackParams().setSpeed(r).setPitch(r)
        } catch (_: Exception) {}
    }

    /** The music box winds down: slower and flatter over [seconds]. */
    fun drag(seconds: Double) {
        dragging?.let { main.removeCallbacks(it) }
        val start = System.currentTimeMillis()
        val tick = object : Runnable {
            override fun run() {
                val p = minOf(1.0, (System.currentTimeMillis() - start) / (seconds * 1000))
                rate(tempo * (1 - 0.45 * p).toFloat())
                if (p < 1) main.postDelayed(this, 50) else dragging = null
            }
        }
        dragging = tick
        main.post(tick)
    }

    /** The fake-out: it catches itself and plays on. */
    fun recover() {
        dragging?.let { main.removeCallbacks(it) }
        dragging = null
        rate(tempo)
    }

    /** Silence, right on the note it reached. */
    fun pause() {
        recover()
        try { player?.takeIf { it.isPlaying }?.pause() } catch (_: Exception) {}
    }

    fun stop() {
        dragging?.let { main.removeCallbacks(it) }
        dragging = null
        try { player?.release() } catch (_: Exception) {}
        player = null
        song = 0
    }
}
