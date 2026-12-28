package com.dungeon.descent

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.Gun
import com.dungeon.descent.core.GunState
import com.dungeon.descent.core.Guns

/** The equipped gun's charge and reload, shared by every mode (GunViews.swift's GunBelt). */
object GunBelt {
    var state by mutableStateOf(GunState()); private set
    var reloadLeft by mutableIntStateOf(0); private set
    private val main = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            reloadLeft = state.reloading()
            if (reloadLeft > 0) { main.postDelayed(this, 1000); return }
            Sfx.play(R.raw.sfx_unlock, 0.6f)
            Haptics.play(Haptics.Kind.TAP)  // 12.9: felt too
            Speech.announce("Gun ready. You can charge again.")
        }
    }

    /** The gun button: charge (free), fire, or "still reloading". */
    fun pull(g: Gun): GunState.Step {
        val s = state.copy()
        val step = s.pull(g)
        state = s
        when (step) {
            GunState.Step.Charged -> Sfx.play(R.raw.sfx_gun_charge)
            GunState.Step.Fire -> {
                shotSound(g)
                if (s.reloadUntil > 0) {
                    reloadLeft = s.reloading()
                    main.removeCallbacks(tick)
                    main.postDelayed(tick, 1000)
                }
            }
            is GunState.Step.Reloading -> {}
        }
        return step
    }

    /** A new fight starts with the gun uncharged. */
    fun reset() = killed()

    /** A kill drops the charge. */
    fun killed() {
        state = GunState()
        reloadLeft = 0
        main.removeCallbacks(tick)
    }

    /** The button's text and TalkBack label. */
    fun label(g: Gun): Pair<String, String> = when {
        reloadLeft > 0 -> "🔫 Reloading... ${reloadLeft}s" to "Gun reloading. $reloadLeft seconds remaining."
        state.charged && state.shotsLeft > 0 ->
            ("🔫 Shoot" + if (state.shotsLeft > 1) " (${state.shotsLeft} shots left)" else "") to
                "Shoot ${g.name}. ${state.shotsLeft} shot${if (state.shotsLeft == 1) "" else "s"} remaining."
        else -> "🔫 Charge Gun" to "Charge ${g.name} before shooting."
    }

    /** 12.2: each gun's own shot: the file at its pitch, and an echo or a second sound. */
    private fun shotSound(g: Gun) {
        val s = Guns.sound(g.id)
        res(s.file)?.let { Sfx.play(it, 1f, 0f, s.pitch.toFloat()) }
        s.after?.let { a -> res(a)?.let { Sfx.play(it, s.afterVolume, 0f, s.afterPitch.toFloat(), s.afterDelay) } }
    }

    private fun res(file: String) = when (file) {
        "sfx-gun-shot.mp3" -> R.raw.sfx_gun_shot
        "sfx-gun-charge.mp3" -> R.raw.sfx_gun_charge
        "sfx-gun-revolver.mp3" -> R.raw.sfx_gun_revolver
        "sfx-gun-repeater.mp3" -> R.raw.sfx_gun_repeater
        "sfx-attack.mp3" -> R.raw.sfx_attack
        "sfx-heavy-hit.mp3" -> R.raw.sfx_heavy_hit
        "sfx-firework.mp3" -> R.raw.sfx_firework
        "sfx-enemy-fire.mp3" -> R.raw.sfx_enemy_fire
        else -> null
    }
}
