package com.dungeon.descent

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper

/**
 * The game's own sound effects (the same files as iOS and the web version),
 * with a left-right pan and a pitch.
 *
 * MediaPlayer, not SoundPool: SoundPool only holds about six seconds of
 * decoded sound per file, and the growl, heartbeat and jump scares are
 * longer, so they would have been silent on a phone.
 */
object Sfx {
    private var app: Context? = null
    private val main = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    fun attach(c: Context) { app = c.applicationContext }

    /** Settings, Audio: sound effects on or off, and how loud. */
    @Volatile var on = true
    @Volatile var level = 0.8f

    fun apply(s: Settings) {
        on = s.sfxOn
        level = s.sfxVolume
    }

    private fun sides(volume: Float, pan: Float): Pair<Float, Float> {
        val v = (volume * level).coerceIn(0f, 1f)
        return v * minOf(1f, 1f - pan) to v * minOf(1f, 1f + pan)
    }

    private fun open(res: Int, volume: Float, pan: Float, rate: Float): MediaPlayer? = try {
        app?.let { c -> MediaPlayer.create(c, res, attrs, 0) }?.apply {
            val (l, r) = sides(volume, pan)
            setVolume(l, r)
            if (rate != 1f) playbackParams = PlaybackParams().setSpeed(rate).setPitch(rate)
        }
    } catch (_: Exception) {
        // No sound is better than a crash: everything is spoken anyway.
        null
    }

    /** [pan] from -1 (left) to 1 (right); [rate] raises or lowers the pitch (0.5 to 2). */
    fun play(res: Int, volume: Float = 1f, pan: Float = 0f, rate: Float = 1f, delaySeconds: Double = 0.0) {
        if (!on) return
        if (delaySeconds > 0) { main.postDelayed({ play(res, volume, pan, rate) }, (delaySeconds * 1000).toLong()); return }
        val p = open(res, volume, pan, rate.coerceIn(0.5f, 2f)) ?: return
        p.setOnCompletionListener { it.release() }
        try { p.start() } catch (_: Exception) { p.release() }
    }

    /** One sound on repeat (the stalker's growl). */
    private var loop: MediaPlayer? = null

    fun startLoop(res: Int, volume: Float, pan: Float) {
        stopLoop()
        if (!on) return
        loop = open(res, volume, pan, 1f)?.apply {
            isLooping = true
            try { start() } catch (_: Exception) {}
        }
    }

    /** Moves the loop: louder as it comes, and to the side it is on. */
    fun moveLoop(volume: Float, pan: Float) {
        val (l, r) = sides(volume, pan)
        try { loop?.setVolume(l, r) } catch (_: Exception) {}
    }

    fun stopLoop() {
        try { loop?.release() } catch (_: Exception) {}
        loop = null
    }

    /** The place's background (the Hunting Grounds' forest), quieter than the effects. */
    private var ambience: MediaPlayer? = null
    private var ambienceRes = 0

    fun ambient(res: Int?) {
        if (res != null && res == ambienceRes && ambience != null) return
        try { ambience?.release() } catch (_: Exception) {}
        ambience = null
        ambienceRes = 0
        if (res == null || !on) return
        ambienceRes = res
        ambience = open(res, 0.45f, 0f, 1f)?.apply {
            isLooping = true
            try { start() } catch (_: Exception) {}
        }
    }
}
