package com.dungeon.descent

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Sounds made on the fly: the Echo Chamber's four notes, low on the left to
 * high on the right like iOS's spatial audio, and the hunter's pulse.
 */
object Tones {
    private const val RATE = 44100
    /** C4, E4, G4, C5: the same notes as iOS. */
    private val pitches = doubleArrayOf(262.0, 330.0, 392.0, 523.0)
    /** Left to right in the headphones. */
    private val pans = floatArrayOf(-0.9f, -0.35f, 0.35f, 0.9f)

    fun echoNote(n: Int) {
        if (n !in pitches.indices) return
        val f = pitches[n]
        play(stereo(0.5, pans[n]) { t, i ->
            val env = min(1.0, i / 400.0) * exp(-3.5 * t)
            // A soft octave on top, so it rings like stone rather than beeps.
            env * (0.5 * sin(2 * PI * f * t) + 0.1 * sin(4 * PI * f * t))
        })
    }

    /** The hunter's pulse: lower and quieter far off, higher and louder up close (like iOS). */
    fun hunterPulse(dist: Int) {
        val f = when { dist >= 6 -> 60.0; dist >= 4 -> 80.0; dist >= 2 -> 110.0; else -> 140.0 }
        val vol = when { dist >= 6 -> 0.3; dist >= 4 -> 0.5; dist >= 2 -> 0.75; else -> 1.0 }
        val twice = dist <= 2
        play(stereo(if (twice) 0.7 else 0.3, 0f) { t, i ->
            val local = if (t < 0.4) t else t - 0.4
            val g = if (!twice && t >= 0.3) 0.0 else if (t in 0.3..0.4) 0.0 else 1.0
            val ff = if (t >= 0.4) f * 1.1 else f
            g * vol * 0.6 * min(1.0, i / 300.0) * exp(-6 * local) * sin(2 * PI * ff * t)
        })
    }

    /** A wrong note in the Echo Chamber: the growl from the dark (the game's own sound), louder as it comes closer. */
    fun echoGrowl(missesLeft: Int) {
        Sfx.play(R.raw.monster_growl, volume = when { missesLeft >= 2 -> 0.35f; missesLeft == 1 -> 0.65f; else -> 1f })
    }

    /** A beat of the abyss's rhythm (160 Hz, like iOS). Your own taps answer more softly. */
    fun abyssBeat(quiet: Boolean = false) {
        val vol = if (quiet) 0.25 else 0.5
        play(stereo(0.2, 0f) { t, i -> vol * min(1.0, i / 80.0) * min(1.0, (0.2 - t) * 40) * sin(2 * PI * 160 * t) })
    }

    /** The Clock strikes: a low bell with a long ring. */
    fun clockStrike() {
        play(stereo(1.2, 0f) { t, i ->
            min(1.0, i / 100.0) * exp(-3.0 * t) * (0.45 * sin(2 * PI * 196 * t) + 0.2 * sin(2 * PI * 392 * t) + 0.1 * sin(2 * PI * 587 * t))
        })
    }

    /** Builds [seconds] of 16-bit stereo; [pan] from -1 (left) to 1 (right). */
    private fun stereo(seconds: Double, pan: Float, wave: (t: Double, i: Int) -> Double): ShortArray {
        val n = (RATE * seconds).toInt()
        val left = (1 - pan) / 2
        val right = (1 + pan) / 2
        val out = ShortArray(n * 2)
        for (i in 0 until n) {
            val v = wave(i.toDouble() / RATE, i).coerceIn(-1.0, 1.0) * Short.MAX_VALUE
            out[2 * i] = (v * left).toInt().toShort()
            out[2 * i + 1] = (v * right).toInt().toShort()
        }
        return out
    }

    private fun play(pcm: ShortArray) {
        try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            track.write(pcm, 0, pcm.size)
            track.setNotificationMarkerPosition(pcm.size / 2)
            track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(t: AudioTrack) { t.release() }
                override fun onPeriodicNotification(t: AudioTrack) {}
            })
            track.play()
        } catch (_: Exception) {
            // No sound is better than a crash: the game says every note too.
        }
    }
}
