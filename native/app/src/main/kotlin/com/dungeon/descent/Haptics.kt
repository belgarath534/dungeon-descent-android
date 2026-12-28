package com.dungeon.descent

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * 12.9 VIBRATION (Feedback and Haptics in the iPhone app): each moment has its
 * own feel. Off with Settings, Vibration.
 */
object Haptics {
    enum class Kind { TAP, HIT, CRIT, HURT, SUCCESS, WARNING, HEARTBEAT, BOSS }

    private var vibrator: Vibrator? = null
    private var settings: Settings? = null

    fun attach(c: Context, s: Settings) {
        settings = s
        vibrator = if (Build.VERSION.SDK_INT >= 31) (c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        else @Suppress("DEPRECATION") (c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
    }

    fun play(kind: Kind) {
        if (settings?.haptics == false) return
        val v = vibrator?.takeIf { it.hasVibrator() } ?: return
        runCatching {
            val e = when (kind) {
                Kind.TAP -> VibrationEffect.createOneShot(15, 80)
                Kind.HIT -> VibrationEffect.createOneShot(30, 140)
                Kind.CRIT -> VibrationEffect.createWaveform(longArrayOf(0, 40, 50, 60), intArrayOf(0, 255, 0, 255), -1)
                Kind.HURT -> VibrationEffect.createOneShot(70, 200)
                Kind.SUCCESS -> VibrationEffect.createWaveform(longArrayOf(0, 25, 60, 25), intArrayOf(0, 120, 0, 200), -1)
                Kind.WARNING -> VibrationEffect.createWaveform(longArrayOf(0, 60, 80, 60), intArrayOf(0, 180, 0, 180), -1)
                Kind.HEARTBEAT -> VibrationEffect.createWaveform(longArrayOf(0, 50, 120, 35), intArrayOf(0, 255, 0, 150), -1)
                Kind.BOSS -> VibrationEffect.createWaveform(longArrayOf(0, 200, 100, 300), intArrayOf(0, 200, 0, 255), -1)
            }
            v.vibrate(e)
        }
    }
}
