package com.dungeon.descent

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Sounds made on the fly (no sound files): the Echo Chamber's four notes,
 * low on the left to high on the right like iOS's spatial audio, and the
 * growl of a wrong note, louder as the beast comes closer.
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

    fun echoGrowl(missesLeft: Int) {
        val loud = when { missesLeft >= 2 -> 0.25; missesLeft == 1 -> 0.5; else -> 0.85 }
        val rnd = Random(7)
        var low = 0.0
        play(stereo(1.1, 0f) { t, _ ->
            // Low-passed noise with a slow throb: a rumble from the dark.
            low += (rnd.nextDouble(-1.0, 1.0) - low) * 0.04
            val env = min(1.0, t * 6) * min(1.0, (1.1 - t) * 4)
            loud * env * (0.6 + 0.4 * sin(2 * PI * 7 * t)) * (low * 5 + 0.3 * sin(2 * PI * 55 * t))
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
