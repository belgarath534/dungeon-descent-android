package com.dungeon.descent

import com.dungeon.descent.core.AudioMap
import com.dungeon.descent.core.Compass
import com.dungeon.descent.core.RoomGraph
import com.dungeon.descent.Tones.Voice
import com.dungeon.descent.Tones.Wave
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 3D Mode's sound on Android (SpatialAudio.swift). iOS places sounds with
 * HRTF; here each sound is panned left or right, quieter further off, and
 * pitched up ahead and down behind, so front and back are easy to tell
 * apart in plain stereo. You always face north: north is in front of you,
 * south behind, east to your right, west to your left.
 */
object Spatial {
    /** A place in the room, in meters: x to the right, z behind you (-z is in front). */
    data class Point(val x: Double, val z: Double) {
        val pan: Float get() = (x / (abs(x) + 0.8)).toFloat().coerceIn(-1f, 1f)
        val dist: Double get() = sqrt(x * x + z * z)
        /** Quieter further away, and a little quieter behind. */
        val volume: Double get() = (1.0 / (1 + 0.15 * dist)) * (if (z > 0.5) 0.8 else 1.0)
        /** Ahead a little higher, behind a little lower (ROOM3D_DOOR_AUDIO). */
        val lift: Double get() = if (z < -0.5) 1.12 else if (z > 0.5) 0.88 else 1.0
    }

    fun point(d: Compass, meters: Double) = Point(d.dx * meters, d.dy * meters)

    /** Door cues: pitched up ahead, down behind. */
    fun pitch(d: Compass) = if (d == Compass.north) 1.18 else if (d == Compass.south) 0.82 else 1.0

    private fun file(res: Int, p: Point, volume: Double = 1.0, pitch: Double = 1.0, delay: Double = 0.0) =
        Sfx.play(res, (volume * p.volume).toFloat(), p.pan, pitch.toFloat(), delay)

    private fun v(wave: Wave, f: Double, s: Double, peak: Double, p: Point, delay: Double = 0.0, volume: Double = 1.0) =
        Voice(wave, f, s, peak, p.pan, volume * p.volume, delay)

    /** play3DExitCues: one blip from each open door, in turn, after TalkBack has had its say. */
    fun exitCues(cell: RoomGraph.Cell, after: Double = 1.8) {
        var i = 0
        for (d in Compass.entries) if (cell.has(d)) {
            file(R.raw.sfx_hover, point(d, 2.0), 0.9, pitch(d), after + i * 0.16)
            i++
        }
    }

    /** Bumping a wall: the thud comes from that wall. */
    fun wallBump(d: Compass) = file(R.raw.sfx_heavy_miss, point(d, 1.0))

    /** Walking through a door: footsteps going that way. */
    fun footsteps(d: Compass) {
        for (i in 0 until 3) file(R.raw.sfx_footstep, point(d, 0.6 + i * 0.7), 0.8, delay = i * 0.28)
    }

    /**
     * The hunter walks (hunterSteps on iOS): slow, faint steps far away, fast
     * ones right behind you, and a growl from two rooms.
     */
    fun hunterSteps(dist: Int, from: Compass) {
        Sfx.stopWalk()
        val count = if (dist >= 8) 2 else if (dist >= 5) 3 else if (dist >= 3) 4 else 6
        val gap = if (dist >= 8) 1.3 else if (dist >= 5) 1.0 else if (dist >= 3) 0.65 else 0.42
        val p = point(from, 1 + maxOf(1, dist) * 0.9)
        fun play(res: Int, volume: Double, delay: Double) = Sfx.walk(res, (volume * p.volume).toFloat(), p.pan, p.lift.toFloat(), delay)
        for (i in 0 until count) play(if (i % 2 == 0) R.raw.hunter_step_one else R.raw.hunter_step_two, 1.25, 0.3 + i * gap)
        if (dist <= 2) play(R.raw.hunter_growl, if (dist <= 1) 1.25 else 0.9, 0.6)
    }

    /** An enemy's cry from the doorway you walked through. */
    fun enemy(name: String, from: Compass?) {
        val p = point(from ?: Compass.north, 3.0)
        Sfx.cry(name, p.volume.toFloat(), p.pan)
    }

    /** echoLocate: a ping, then each direction answers. */
    fun echo(e: RoomGraph.Echo) {
        val c = point(Compass.north, 0.01)
        val out = mutableListOf(v(Wave.sine, 300.0, 0.16, 0.55, c), v(Wave.sine, 900.0, 0.12, 0.35, c, 0.05))
        Compass.entries.forEachIndexed { i, d ->
            val delay = 0.22 + i * 0.11
            val pitch = pitch(d)
            val o = e.open.firstOrNull { it.dir == d }
            if (o != null) {
                val dur = 0.32 + o.depth * 0.14
                // Further out down a longer corridor.
                out += v(Wave.sine, 420 * pitch, dur, 0.3, point(d, 2 + o.depth * 1.5), delay)
                if (o.depth >= 2) out += v(Wave.sine, 420 * pitch, dur * 0.7, 0.16, point(d, 6.0), delay + dur * 0.55)
                o.ahead?.let { out += ahead(it, point(d, 4.0), delay + 0.36) }
            } else {
                out += v(Wave.square, 950 * pitch, 0.07, 0.22, point(d, 1.0), delay)
            }
        }
        Tones.mix(out)
    }

    /** _echoAheadCue: what waits in the next new room. */
    private fun ahead(a: RoomGraph.Ahead, p: Point, delay: Double): List<Voice> = when (a) {
        RoomGraph.Ahead.danger -> listOf(v(Wave.sawtooth, 85.0, 0.55, 0.34, p, delay), v(Wave.sawtooth, 110.0, 0.45, 0.26, p, delay + 0.08))
        RoomGraph.Ahead.good -> listOf(v(Wave.sine, 1300.0, 0.18, 0.24, p, delay), v(Wave.sine, 1700.0, 0.2, 0.24, p, delay + 0.09))
        RoomGraph.Ahead.mystery -> listOf(v(Wave.sine, 700.0, 0.3, 0.22, p, delay), v(Wave.sine, 735.0, 0.3, 0.22, p, delay))
    }

    /** 12.0 Audio Map: every cue from where it is, one after another. */
    fun audioMap(m: AudioMap.Map) {
        val out = mutableListOf<Voice>()
        for (c in m.cues) {
            val d = sqrt(c.x * c.x + c.z * c.z)
            // Far rooms are pulled in a little so the whole floor stays audible.
            val r = if (d > 0) (1 + 0.45 * d) / d else 0.0
            val p = Point(c.x * r, c.z * r)
            val vol = min(1.0, 0.55 + 0.12 * d * r)
            val lift = p.lift
            val t = c.delay
            out += when (c.kind) {
                AudioMap.Kind.you -> listOf(v(Wave.sine, 660.0, 0.16, 0.45, p, t, vol), v(Wave.sine, 990.0, 0.12, 0.25, p, t + 0.06, vol))
                AudioMap.Kind.explored -> listOf(v(Wave.sine, 294 * lift, 0.18, 0.4, p, t, vol))
                AudioMap.Kind.unexplored -> listOf(v(Wave.square, 740 * lift, 0.07, 0.2, p, t, vol))
                AudioMap.Kind.stairs -> listOf(784.0, 587.0, 392.0).mapIndexed { i, f -> v(Wave.sine, f, 0.12, 0.35, p, t + i * 0.09, vol) }
                AudioMap.Kind.boss -> listOf(v(Wave.sawtooth, 62.0, 0.6, 0.45, p, t, vol), v(Wave.sawtooth, 93.0, 0.5, 0.25, p, t + 0.05, vol))
                AudioMap.Kind.enemy -> listOf(v(Wave.sawtooth, 165.0, 0.28, 0.3, p, t, vol))
                AudioMap.Kind.hunter -> listOf(v(Wave.sine, 70.0, 0.35, 0.6, p, t, vol))
            }
        }
        Tones.mix(out)
    }

    fun descent() = Tones.descent()
}
