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

    @Volatile var ambientOn = true
    @Volatile var ambientLevel = 0.6f
    @Volatile var narratorLevel = 1f

    fun apply(s: Settings) {
        on = s.sfxOn
        level = s.sfxVolume
        ambientOn = s.ambientOn
        ambientLevel = s.ambientVolume
        narratorLevel = s.narratorVolume
        // A change in Settings reaches the forest at once.
        ambience?.let { a -> val v = ambientLevel * 0.6f; try { a.setVolume(v, v) } catch (_: Exception) {} }
        if (!ambientOn && ambience != null) { val r = ambienceRes; ambient(null); ambienceWanted = r }
        else if (ambientOn && ambience == null && ambienceWanted != 0) ambient(ambienceWanted)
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

    /** A sound by its iOS and web name ("sfx-heavy-hit"); one Android doesn't have is skipped. */
    fun named(name: String, volume: Float = 1f) {
        val res = id(name)
        heard?.invoke(name, res)
        if (res != 0) play(res, volume)
    }

    /** Tests listen here: each sound asked for by name, and its file (0 if there's none). */
    internal var heard: ((String, Int) -> Unit)? = null

    /** The file of a sound's iOS and web name; 0 if Android doesn't have it. */
    @android.annotation.SuppressLint("DiscouragedApi")
    internal fun id(name: String): Int =
        app?.let { it.resources.getIdentifier(name.replace('-', '_'), "raw", it.packageName) } ?: 0

    /** An enemy's cry. They can be long: the next one, or leaving, ends it. */
    private var cry: MediaPlayer? = null

    fun cry(name: String, volume: Float = 1f, pan: Float = 0f) {
        stopCry()
        val res = id(name)
        heard?.invoke(name, res)
        if (!on || res == 0) return
        val p = open(res, volume, pan, 1f) ?: return
        cry = p
        p.setOnCompletionListener { if (cry === it) cry = null; it.release() }
        try { p.start() } catch (_: Exception) { stopCry() }
    }

    fun stopCry() {
        try { cry?.release() } catch (_: Exception) {}
        cry = null
    }

    /** The hunter's walk: his steps and growl, playing or still to come, that stop together. */
    private val walkWaiting = mutableListOf<Runnable>()
    private val walkPlaying = mutableListOf<MediaPlayer>()
    internal val walkSounds get() = walkWaiting.size + walkPlaying.size

    fun walk(res: Int, volume: Float, pan: Float, rate: Float, delaySeconds: Double) {
        if (!on) return
        lateinit var step: Runnable
        step = Runnable {
            walkWaiting.remove(step)
            val p = (if (on) open(res, volume, pan, rate.coerceIn(0.5f, 2f)) else null) ?: return@Runnable
            walkPlaying += p
            p.setOnCompletionListener { walkPlaying.remove(it); it.release() }
            try { p.start() } catch (_: Exception) { walkPlaying.remove(p); p.release() }
        }
        walkWaiting += step
        main.postDelayed(step, (delaySeconds * 1000).toLong())
    }

    fun stopWalk() {
        walkWaiting.forEach { main.removeCallbacks(it) }
        walkWaiting.clear()
        walkPlaying.forEach { try { it.release() } catch (_: Exception) {} }
        walkPlaying.clear()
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

    /** What should be playing, even while ambient sound is off. */
    private var ambienceWanted = 0

    fun ambient(res: Int?) {
        ambienceWanted = res ?: 0
        if (res != null && res == ambienceRes && ambience != null) return
        try { ambience?.release() } catch (_: Exception) {}
        ambience = null
        ambienceRes = 0
        if (res == null || !ambientOn) return
        ambienceRes = res
        // Its own volume, not the effects' (open() scales by the effects level).
        ambience = try {
            app?.let { c -> MediaPlayer.create(c, res, attrs, 0) }?.apply {
                val v = ambientLevel * 0.6f
                setVolume(v, v)
                isLooping = true
                start()
            }
        } catch (_: Exception) { null }
    }
}
