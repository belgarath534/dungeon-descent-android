package com.dungeon.descent

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.dungeon.descent.core.HuntLines

/**
 * The Hunting Grounds narrator (Narrator.swift): Lewis, recorded with Kokoro
 * and shipped in the game (assets/hunt/en/<id>.mp3). One line at a time; a
 * line with no recording (or with sound effects off) is read by TalkBack.
 */
object Narrator {
    private var app: Context? = null
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<String>()
    private var playing = false
    private var player: MediaPlayer? = null
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    /** Each line's id, by its English words, for the text the relaxing hunt builds. */
    private val ids: Map<String, String> by lazy {
        HuntLines.all.mapNotNull { (id, l) -> l["en"]?.let { it to id } }.toMap()
    }

    fun attach(c: Context) { app = c.applicationContext }

    fun text(id: String) = HuntLines.text(id)

    /** Speaks lines by id, in order. */
    fun say(ids: List<String>) {
        queue.addAll(ids)
        if (!playing) next()
    }

    /** Speaks English text: each sentence with a recording is spoken, the rest goes to TalkBack. */
    fun say(text: String) {
        ids[text]?.let { say(listOf(it)); return }
        val parts = mutableListOf<String>()
        var cur = ""
        for (w in text.split(" ").filter { it.isNotEmpty() }) {
            cur += (if (cur.isEmpty()) "" else " ") + w
            if (w.last() in ".!?") { parts += cur; cur = "" }
        }
        if (cur.isNotEmpty()) parts += cur
        say(parts.map { ids[it] ?: "text:$it" })
    }

    fun stop() {
        queue.clear()
        main.removeCallbacksAndMessages(null)
        try { player?.release() } catch (_: Exception) {}
        player = null
        playing = false
    }

    private fun open(id: String): MediaPlayer? = try {
        app?.assets?.openFd("hunt/en/$id.mp3")?.use { fd ->
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                prepare()
                setVolume(Sfx.narratorLevel, Sfx.narratorLevel)
            }
        }
    } catch (_: Exception) { null }

    private fun next() {
        val item = queue.removeFirstOrNull() ?: run { playing = false; return }
        playing = true
        if (!item.startsWith("text:") && Sfx.on) {
            val p = open(item)
            if (p != null) {
                player = p
                p.setOnCompletionListener {
                    it.release()
                    if (player === it) player = null
                    main.postDelayed(::next, 150)
                }
                try { p.start(); return } catch (_: Exception) { p.release(); player = null }
            }
        }
        // No recording, or sound off: TalkBack reads it.
        val words = if (item.startsWith("text:")) item.removePrefix("text:") else text(item)
        Speech.announce(words)
        main.postDelayed(::next, (minOf(4.0, 0.9 + words.length * 0.055) * 1000).toLong())
    }
}
